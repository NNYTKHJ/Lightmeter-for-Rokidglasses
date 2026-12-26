package com.example.rokidev

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.TextPaint
import android.text.TextUtils
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.view.TextureView
import kotlin.math.abs
import kotlin.math.ln

class MainActivity : Activity() {
    /** One outlined chip in the bottom row: a small label over its value. */
    private class Chip(
        val slot: MainSlot,
        val box: LinearLayout,
        val label: OutlineTextView,
        val value: OutlineTextView
    )

    private val handler = Handler(Looper.getMainLooper())
    private val preferences by lazy { getSharedPreferences("meter", MODE_PRIVATE) }
    private val glassDevice by lazy {
        resources.getBoolean(R.bool.force_glass) ||
            GlassOrientation.isRokidGlass(GlassOrientation.deviceIdentity()) ||
            GlassOrientation.isGlassesDisplay(realDisplayWidth(), realDisplayHeight())
    }

    /** The panel's true size; the resources metrics leave out the system bars. */
    private fun realDisplayWidth(): Int = realDisplayMetrics().widthPixels

    private fun realDisplayHeight(): Int = realDisplayMetrics().heightPixels

    private fun realDisplayMetrics(): DisplayMetrics {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        return metrics
    }
    private val stripDebounce = StripDebounce()
    private lateinit var camera: MeterCamera
    private lateinit var previewView: TextureView
    private lateinit var hintView: OutlineTextView
    private lateinit var adviceView: OutlineTextView
    private var adviceRowHeight = 0
    private var contentWidth = 0
    private lateinit var adjustView: OutlineTextView
    private lateinit var statusView: OutlineTextView
    private lateinit var chipRow: LinearLayout
    private lateinit var scrim: View
    private var chips: List<Chip> = emptyList()
    private var chipLabelPx = 0f
    private var chipValuePx = 0f
    private var chipRowHeight = 0
    private var nav = HudNav()
    private var iso = 100
    private var selectedShutter = 1.0 / 125
    private var aperture = 2.8
    private var compensationSteps = 0
    private var calibration = 0.0
    private var reading: MeterCamera.Reading? = null
    private var status = R.string.ready
    private var resumed = false
    private var uiReady = false
    private lateinit var themeHud: HudTheme
    private lateinit var rootView: FrameLayout
    private lateinit var hud: LinearLayout
    /** The parallax scale or reference frame, over the rows and under the hint scrim. */
    private lateinit var overlay: MeteringOverlayView
    private var buttonsRegistered = false
    private var touchSlop = 24
    private var touchDownX = 0f
    private var touchTracking = false
    /** True after a drawn dominant frame has started the short tip timer. */
    private var hintClockStarted = false
    private var hintDrawWait = false

    private val dismissHintRunnable = Runnable {
        if (!nav.hintVisible) return@Runnable
        if (!readoutLaidOut()) {
            hintClockStarted = false
            armHintDismiss()
            return@Runnable
        }
        nav = nav.copy(hintVisible = false)
        markHintSeen()
        render()
    }

    private val swipeDetector = SwipeDetector { delta -> apply(HudInput.onStrip(nav, delta)) }

    /** Fires when a swipe's first key was not followed by its pair within the sequence window. */
    private val swipeFlush = Runnable { swipeDetector.flush() }

    private var lastLongPressAt = 0L

    private val glassGestureReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action
            if (action == GlassKeyMap.AI_START) {
                // Keep the system assistant from opening for this press. Only an ordered
                // broadcast can be aborted; the key path below works either way.
                if (isOrderedBroadcast) abortBroadcast()
                deliverLongPress()
                return
            }
            GlassKeyMap.twoFingerDelta(action)?.let { apply(HudInput.onTwoFinger(nav, it)) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        themeHud = MonochromeHudTheme.forDevice(glassDevice)
        // Opaque black keeps the Camera2 surface alive; the HUD itself paints no panels.
        window.setBackgroundDrawable(ColorDrawable(themeHud.windowColor))
        touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        val pref = OrientationPref.fromStored(
            getSharedPreferences("meter", MODE_PRIVATE).getString(KEY_ORIENTATION, null)
        )
        // Glass must be portrait (90° CCW from this landscape lock). Phones stay landscape.
        if (!GlassOrientation.apply(this, pref, glassDevice)) {
            // Avoid opening the camera on a frame that is about to be recreated.
            window.decorView.post {
                if (!isFinishing && !::camera.isInitialized) startInterface()
            }
            return
        }
        startInterface()
    }

    private fun startInterface() {
        loadSettings()
        buildUi()
        uiReady = true
        camera = MeterCamera(this, previewView, { message ->
            status = message
            render()
        }, { sample ->
            reading = sample
            status = R.string.ready
            // The calibration wizard asked for a reading: freeze it as soon as it lands.
            if (nav.adjusting == AdjustField.CALIBRATION && nav.calibratePhase == CalibratePhase.FREEZE) {
                nav = HudInput.freeze(nav, sample.ev100)
            }
            render()
        })
        render()
        maybeShowHint()
    }

    private fun loadSettings() {
        iso = preferences.getInt("iso", 100).takeIf { it in ExposureMath.isoValues } ?: 100
        selectedShutter = preferences.getFloat("shutter", (1.0 / 125).toFloat()).toDouble()
            .takeIf { it.isFinite() && it >= 1.0 / 8000 && it <= 30 } ?: (1.0 / 125)
        aperture = preferences.getFloat("aperture", 2.8f).toDouble()
            .takeIf { it.isFinite() && it in 1.0..22.0 } ?: 2.8
        compensationSteps = preferences.getInt("compensation", 0).coerceIn(-9, 9)
        calibration = preferences.getFloat("calibration", 0f).toDouble()
            .takeIf { it.isFinite() && it in -5.0..5.0 } ?: 0.0
        nav = nav.copy(priority = Priority.entries.firstOrNull {
            it.name == preferences.getString("priority", Priority.APERTURE.name)
        }?.takeIf { it != Priority.NONE } ?: Priority.APERTURE)
        nav = nav.copy(meteringMode = MeteringMode.entries.firstOrNull {
            it.name == preferences.getString(KEY_MODE, MeteringMode.AVERAGE_PLAIN.name)
        } ?: MeteringMode.AVERAGE_PLAIN)
    }

    private fun saveSettings() {
        preferences.edit().putInt("iso", iso).putFloat("shutter", selectedShutter.toFloat())
            .putFloat("aperture", aperture.toFloat()).putInt("compensation", compensationSteps)
            .putFloat("calibration", calibration.toFloat())
            .putString("priority", nav.priority.name)
            .putString(KEY_MODE, nav.meteringMode.name).apply()
    }

    @Suppress("DEPRECATION")
    override fun onResume() {
        super.onResume()
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        resumed = true
        registerGlassButtons()
        checkCameraPermission()
    }

    /** The camera only runs during a metering run; permission is sorted out up front. */
    private fun checkCameraPermission() {
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) return
        status = R.string.permission_needed
        render()
        if (!preferences.getBoolean("permission_requested", false)) requestCameraPermission()
    }

    override fun onPause() {
        resumed = false
        handler.removeCallbacks(swipeFlush)
        handler.removeCallbacks(dismissHintRunnable)
        if (nav.hintVisible) nav = nav.copy(hintVisible = false)
        unregisterGlassButtons()
        if (::camera.isInitialized) camera.stop()
        if (status == R.string.camera_warming) status = R.string.ready
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacks(swipeFlush)
        handler.removeCallbacks(dismissHintRunnable)
        unregisterGlassButtons()
        if (::camera.isInitialized) camera.stop()
        super.onDestroy()
    }

    private fun requestCameraPermission() {
        preferences.edit().putBoolean("permission_requested", true).apply()
        requestPermissions(arrayOf(Manifest.permission.CAMERA), CAMERA_REQUEST)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == CAMERA_REQUEST) {
            status = if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) R.string.ready
            else R.string.permission_needed
            render()
        }
    }

    private fun retryCamera() {
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            meter()
        } else if (shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) ||
            !preferences.getBoolean("permission_requested", false)) {
            requestCameraPermission()
        } else {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:$packageName")))
        }
    }

    /** One reading on demand: clear the old number, show the working line, run the camera. */
    private fun meter() {
        if (!::camera.isInitialized || !resumed) return
        reading = null
        status = R.string.camera_warming
        render()
        camera.measure(nav.meteringMode)
    }

    private fun maybeShowHint() {
        if (preferences.getBoolean(KEY_HINT, false)) return
        nav = nav.copy(hintVisible = true)
        hintClockStarted = false
        hintDrawWait = false
        render()
        armHintDismiss()
    }

    private fun markHintSeen() {
        if (!preferences.getBoolean(KEY_HINT, false)) {
            preferences.edit().putBoolean(KEY_HINT, true).apply()
        }
    }

    /** True once the readout row has a real size, i.e. the first useful frame can be drawn. */
    private fun readoutLaidOut(): Boolean =
        ::adviceView.isInitialized && adviceView.width > 0 && adviceView.height > 0

    /**
     * Start the 3s tip only after the readout row has actually been drawn.
     * Counting from the layout pass lets a multi-second first draw eat the tip
     * before the wearer sees it.
     */
    private fun armHintDismiss() {
        if (!nav.hintVisible || !::hintView.isInitialized || !::rootView.isInitialized) return
        if (!readoutLaidOut()) {
            hintClockStarted = false
            hintDrawWait = false
            handler.removeCallbacks(dismissHintRunnable)
            return
        }
        if (hintClockStarted || hintDrawWait) return
        hintDrawWait = true
        val observer = rootView.viewTreeObserver
        observer.addOnDrawListener(object : ViewTreeObserver.OnDrawListener {
            override fun onDraw() {
                rootView.post {
                    if (observer.isAlive) observer.removeOnDrawListener(this)
                    hintDrawWait = false
                    if (!nav.hintVisible || !readoutLaidOut() || hintClockStarted) return@post
                    hintClockStarted = true
                    handler.postDelayed(dismissHintRunnable, HINT_MS)
                }
            }
        })
    }

    private fun buildUi() {
        rootView = FrameLayout(this)
        setContentView(rootView)
        // Camera2 still needs a surface to deliver exposure metadata. It is a single
        // transparent pixel: nothing of the scene is ever shown.
        previewView = TextureView(this).apply {
            id = PREVIEW_ID
            setOpaque(false)
            alpha = 0f
        }
        rootView.addView(previewView, FrameLayout.LayoutParams(1, 1, Gravity.TOP or Gravity.START))
        rootView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            rootView.post { if (!isFinishing) applyInsets() }
        }

        hud = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        // Everything sits at the bottom of the frame; the space above stays see-through.
        hud.addView(View(this), LinearLayout.LayoutParams(-1, 0, 1f))
        adviceView = readout(getString(R.string.hud_ev_empty)).apply {
            contentDescription = getString(R.string.hud_ev_label)
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> armHintDismiss() }
        }
        adjustView = readout("").apply { strokeWeight = FINE_TEXT }
        statusView = readout("").apply {
            strokeWeight = FINE_TEXT
            setOnClickListener { if (HudInput.isCameraFailure(status)) retryCamera() }
        }
        listOf(adviceView, adjustView, statusView).forEach { addReadout(hud, it) }
        chipRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        hud.addView(chipRow, LinearLayout.LayoutParams(-1, LinearLayout.LayoutParams.WRAP_CONTENT))
        rootView.addView(hud, FrameLayout.LayoutParams(-1, -1))
        overlay = MeteringOverlayView(this).apply {
            id = OVERLAY_ID
            theme = themeHud
        }
        rootView.addView(overlay, FrameLayout.LayoutParams(-1, -1))

        scrim = View(this).apply {
            visibility = View.GONE
            isClickable = true
            isSoundEffectsEnabled = false
            setOnClickListener { apply(HudInput.onStrip(nav, 0)) }
        }
        rootView.addView(scrim, FrameLayout.LayoutParams(-1, -1))
        hintView = outline().apply {
            strokeWeight = FINE_TEXT
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
            visibility = View.GONE
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                if (height > 0) armHintDismiss()
            }
        }
        rootView.addView(hintView, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        chips = HudInput.slots.map { slot ->
            val label = outline().apply {
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val value = outline().apply {
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = false
                setPadding(dp(2), dp(1), dp(2), dp(1))
                setOnClickListener { activateSlot(slot) }
            }
            box.addView(label, LinearLayout.LayoutParams(-1, -2))
            box.addView(value, LinearLayout.LayoutParams(-1, -2))
            chipRow.addView(box, LinearLayout.LayoutParams(0, 1, 1f).apply {
                marginStart = dp(2)
                marginEnd = dp(2)
            })
            Chip(slot, box, label, value)
        }
    }

    private fun readout(initial: String) = outline().apply {
        gravity = Gravity.CENTER
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        text = initial
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Long press comes as its own key as well as a broadcast.
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
            event.keyCode == GlassKeyMap.LONG_PRESS_KEY) {
            deliverLongPress()
            return true
        }
        if (event.keyCode in GlassKeyMap.swipeKeys) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                swipeDetector.onKeyDown(event.keyCode)
                handler.removeCallbacks(swipeFlush)
                if (swipeDetector.waiting) handler.postDelayed(swipeFlush, GlassKeyMap.SWIPE_SEQUENCE_MS)
            }
            return true
        }
        // Single tap confirms on key up, so a long press never doubles as a tap.
        if (GlassKeyMap.isTapKey(event.keyCode)) {
            if (event.action == KeyEvent.ACTION_UP && event.repeatCount == 0 && !event.isCanceled) {
                apply(HudInput.onStrip(nav, 0))
            }
            return true
        }
        // KEYCODE_BACK is the double tap: the system back behaviour closes the activity.
        // Temple-button broadcasts are not registered at all, so the system keeps them.
        return super.dispatchKeyEvent(event)
    }

    /** One press is reported twice (key and broadcast); only the first one counts. */
    private fun deliverLongPress() {
        val now = SystemClock.uptimeMillis()
        if (now - lastLongPressAt < LONG_PRESS_DEBOUNCE_MS) return
        lastLongPressAt = now
        apply(HudInput.onLongPress(nav))
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = event.x
                touchTracking = true
            }
            MotionEvent.ACTION_UP -> {
                val dx = event.x - touchDownX
                if (touchTracking && abs(dx) > touchSlop) {
                    if (stripDebounce.accept(event.eventTime)) {
                        apply(HudInput.onStrip(nav, if (dx > 0) 1 else -1))
                    }
                    touchTracking = false
                    return true
                }
                touchTracking = false
            }
            MotionEvent.ACTION_CANCEL -> touchTracking = false
        }
        return super.dispatchTouchEvent(event)
    }

    private fun registerGlassButtons() {
        if (!glassDevice || buttonsRegistered) return
        val filter = IntentFilter().apply {
            GlassKeyMap.broadcasts.forEach { addAction(it) }
            // The assistant is started by a system receiver of the same broadcast. An
            // ordered broadcast reaches receivers by priority, so the app has to sit
            // above it to abort the press before the assistant opens.
            priority = GlassKeyMap.RECEIVER_PRIORITY
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(glassGestureReceiver, filter, RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(glassGestureReceiver, filter)
        }
        buttonsRegistered = true
    }

    private fun unregisterGlassButtons() {
        if (!buttonsRegistered) return
        unregisterReceiver(glassGestureReceiver)
        buttonsRegistered = false
    }

    private fun apply(result: HudResult) {
        if (!uiReady) return
        nav = result.nav
        if (result.dismissHint) {
            handler.removeCallbacks(dismissHintRunnable)
            hintClockStarted = false
            hintDrawWait = false
            markHintSeen()
        }
        if (result.meter) meter()
        if (result.freezeReading) {
            val measured = reading
            if (measured != null) nav = HudInput.freeze(nav, measured.ev100) else meter()
        }
        val delta = result.stepDelta
        val field = result.stepField ?: nav.adjusting
        if (delta != null && field != null) step(field, delta)
        if (result.persist || delta != null) saveSettings()
        render()
    }

    private fun activateSlot(slot: MainSlot) {
        if (nav.hintVisible) {
            apply(HudInput.onStrip(nav, 0))
            return
        }
        val index = HudInput.slots.indexOf(slot)
        if (index < 0) return
        if (nav.adjusting != null && HudInput.slots.getOrNull(nav.mainIndex) != slot) return
        nav = nav.copy(mainIndex = index)
        apply(HudInput.onStrip(nav, 0))
    }

    private fun step(field: AdjustField, delta: Int) {
        when (field) {
            AdjustField.ISO -> {
                iso = ExposureMath.isoValues[HudInput.clampStep(isoIndex(), delta, ExposureMath.isoValues.size)]
            }
            AdjustField.SHUTTER -> {
                val table = ExposureMath.shutterSeconds
                selectedShutter = table[HudInput.clampStep(shutterIndex(), delta, table.size)]
            }
            AdjustField.APERTURE -> {
                val table = ExposureMath.apertureValues
                aperture = table[HudInput.clampStep(apertureIndex(), delta, table.size)]
            }
            AdjustField.COMPENSATION -> compensationSteps = HudInput.stepCompensation(compensationSteps, delta)
            AdjustField.CALIBRATION -> calibration = HudInput.stepThirds(calibration, delta, -5.0, 5.0)
        }
    }

    private fun render() {
        if (!uiReady) return
        nav = HudInput.syncFocus(nav)
        paintChrome()
        paintReadout()
        renderChips()
        paintOverlay()
    }

    /**
     * The aiming aid follows the metering mode; the frame ends just above the readout row.
     * That row only moves when the adjust row opens, never on a meter key press, because
     * the status row below it keeps its height (see [showStatusLine]).
     */
    private fun paintOverlay() {
        if (!::overlay.isInitialized) return
        overlay.mode = nav.meteringMode
        show(overlay, nav.meteringMode != MeteringMode.AVERAGE_PLAIN)
        if (::adviceView.isInitialized && adviceView.height > 0) {
            overlay.readoutBottom = hud.top + adviceView.bottom
        }
    }

    /** Numbers and status only. Fixed-height rows so a new reading does not relayout the HUD. */
    private fun paintReadout() {
        val frozen = nav.frozenEv
        val ev = when {
            nav.adjusting == AdjustField.CALIBRATION &&
                nav.calibratePhase == CalibratePhase.OFFSET && frozen != null -> frozen + calibration
            else -> reading?.ev100?.plus(calibration)
        }
        setText(adviceView, readoutLine(ev))
        fitAdvice()
        val statusText = if (HudInput.showsStatusLine(status)) getString(status) else null
        showStatusLine(statusText != null)
        if (statusText != null) setText(statusView, statusText)
        val adjusting = adjustLabel()
        show(adjustView, adjusting != null)
        if (adjusting != null) setText(adjustView, adjusting)
    }

    /**
     * One line, `light | shutter-or-aperture`: `10.8 | 1/200` in aperture priority,
     * `10.8 | f/3.2` in shutter priority, just `10.8` until a priority is chosen.
     * A recommendation outside the settable range says so instead of showing a number.
     */
    private fun readoutLine(ev: Double?): String {
        if (ev == null) return getString(R.string.hud_ev_empty)
        val light = getString(R.string.hud_ev_tenths, ev)
        val pair = when (nav.priority) {
            Priority.NONE -> return light
            Priority.SHUTTER -> {
                val n = ExposureMath.recommendAperture(ev, iso, selectedShutter, compensationSteps / 3.0)
                if (ExposureMath.outsideApertureRange(n)) getString(R.string.hud_out_of_range)
                else ExposureMath.formatAperture(ExposureMath.nearestAperture(n))
            }
            Priority.APERTURE -> {
                val seconds = ExposureMath.recommendSeconds(ev, aperture, iso, compensationSteps / 3.0)
                if (ExposureMath.outsideShutterRange(seconds)) getString(R.string.hud_out_of_range)
                else ExposureMath.formatShutter(ExposureMath.nearestShutter(seconds), compact = true)
            }
        }
        return getString(R.string.hud_pair, light, pair)
    }

    private fun paintChrome() {
        applyInsets()
        show(hintView, nav.hintVisible)
        if (nav.hintVisible) setText(hintView, getString(R.string.hint_keymap))
        show(scrim, nav.hintVisible)
    }

    private fun adjustLabel(): String? {
        val field = nav.adjusting ?: return null
        if (field == AdjustField.CALIBRATION) return calibrationLabel()
        val value = when (field) {
            AdjustField.ISO -> "ISO $iso"
            AdjustField.SHUTTER -> ExposureMath.formatShutter(selectedShutter, compact = true)
            AdjustField.APERTURE -> ExposureMath.formatAperture(aperture)
            AdjustField.COMPENSATION -> getString(R.string.slot_compensation_value, compensationSteps / 3.0)
            AdjustField.CALIBRATION -> return calibrationLabel()
        }
        return value + " · " + getString(R.string.adjust_banner)
    }

    private fun calibrationLabel(): String {
        val frozen = nav.frozenEv
        if (nav.calibratePhase == CalibratePhase.FREEZE || frozen == null) {
            val live = reading
            return if (live == null) getString(R.string.calibrate_freeze_wait)
            else getString(R.string.calibrate_freeze_ready, live.ev100)
        }
        return getString(R.string.calibrate_offset, frozen, frozen + calibration)
    }

    private fun renderChips() {
        val highlight = HudInput.highlighted(nav)
        chips.forEachIndexed { index, chip ->
            val focused = index == nav.mainIndex
            chip.label.text = chipLabel(chip.slot)
            val value = chipValue(chip.slot)
            chip.value.text = value.orEmpty()
            show(chip.value, value != null)
            styleChip(chip, focused = focused, adjusting = focused && nav.adjusting != null,
                highlighted = chip.slot == highlight)
        }
    }

    private fun chipLabel(slot: MainSlot): String = when (slot) {
        MainSlot.METER -> getString(R.string.slot_meter)
        MainSlot.METERING_MODE -> getString(nav.meteringMode.labelRes)
        MainSlot.ISO -> getString(R.string.slot_iso_label)
        MainSlot.SHUTTER -> getString(R.string.slot_shutter_label)
        MainSlot.APERTURE -> getString(R.string.slot_aperture_label)
        MainSlot.COMPENSATION -> getString(R.string.slot_compensation_label)
        MainSlot.CALIBRATION -> getString(R.string.slot_calibration_label)
    }

    private fun chipValue(slot: MainSlot): String? = when (slot) {
        MainSlot.METER -> null
        MainSlot.METERING_MODE -> null
        MainSlot.ISO -> getString(R.string.slot_iso_value, iso)
        MainSlot.SHUTTER -> getString(R.string.slot_shutter_value, ExposureMath.formatShutter(selectedShutter, compact = true))
        MainSlot.APERTURE -> getString(R.string.slot_aperture_value, ExposureMath.formatAperture(aperture).removePrefix("f/"))
        MainSlot.COMPENSATION -> getString(R.string.slot_compensation_value, compensationSteps / 3.0)
        MainSlot.CALIBRATION -> getString(R.string.slot_calibration_value, calibration)
    }

    private fun isoIndex(): Int {
        val index = ExposureMath.isoValues.indexOf(iso)
        return if (index >= 0) index else ExposureMath.isoValues.indexOf(100).coerceAtLeast(0)
    }

    private fun shutterIndex(): Int = nearestIndex(ExposureMath.shutterSeconds, selectedShutter)

    private fun apertureIndex(): Int = nearestIndex(ExposureMath.apertureValues, aperture)

    private fun nearestIndex(table: DoubleArray, value: Double): Int {
        var best = 0
        var bestScore = Double.POSITIVE_INFINITY
        table.forEachIndexed { index, candidate ->
            val score = abs(ln(candidate / value))
            if (score < bestScore) {
                bestScore = score
                best = index
            }
        }
        return best
    }

    private fun outline() = OutlineTextView(this).apply {
        setTextColor(themeHud.textColor)
        strokeColor = themeHud.textColor
        fillColor = themeHud.hollowFill
        setPadding(dp(2), dp(1), dp(2), dp(1))
    }

    private fun styleChip(chip: Chip, focused: Boolean, adjusting: Boolean, highlighted: Boolean) {
        val screen = if (::rootView.isInitialized) rootView.height else 0
        val key = ((if (adjusting) 4 else 0) + (if (focused) 2 else 0) + (if (highlighted) 8 else 0)) * 10000 + screen
        if (chip.box.tag == key) return
        chip.box.tag = key
        val fraction = when {
            adjusting -> HudTypeScale.ADJUST_STROKE
            focused -> HudTypeScale.FOCUS_STROKE
            else -> HudTypeScale.IDLE_STROKE
        }
        val width = if (screen > 0) (screen * fraction).toInt().coerceAtLeast(1) else dp(2)
        chip.box.background = GradientDrawable().apply {
            setColor(if (highlighted) themeHud.highlightFill else android.graphics.Color.TRANSPARENT)
            setStroke(width.coerceAtLeast(1), themeHud.ringColor(focused || adjusting))
            cornerRadius = dp(8).toFloat()
        }
    }

    private fun addReadout(parent: LinearLayout, view: TextView) {
        parent.addView(view, LinearLayout.LayoutParams(-1, 1))
    }

    private fun applyInsets() {
        if (!::rootView.isInitialized || !::hud.isInitialized) return
        val width = rootView.width
        val height = rootView.height
        if (width <= 0 || height <= 0) return
        val safeH = (width * themeHud.safeHorizontalFraction).toInt()
        val safeV = (height * themeHud.safeVerticalFraction).toInt()
        if (hud.paddingLeft != safeH || hud.paddingTop != safeV ||
            hud.paddingRight != safeH || hud.paddingBottom != safeV) {
            hud.setPadding(safeH, safeV, safeH, safeV)
        }
        val hintParams = hintView.layoutParams as FrameLayout.LayoutParams
        if (hintParams.leftMargin != safeH || hintParams.topMargin != safeV) {
            hintParams.leftMargin = safeH
            hintParams.rightMargin = safeH
            hintParams.topMargin = safeV
            hintView.layoutParams = hintParams
        }
        applyTypeScale(width - safeH * 2, height - safeV * 2)
    }

    /** Sizes are a fraction of the safe frame; the rows keep their height whatever the text. */
    private fun applyTypeScale(contentW: Int, contentH: Int) {
        if (contentW <= 0 || contentH <= 0) return
        val chipH = (contentH * HudTypeScale.CHIP).toInt().coerceAtLeast(1)
        contentWidth = contentW
        adviceRowHeight = (contentH * HudTypeScale.ADVICE).toInt().coerceAtLeast(1)
        sizeLine(adjustView, (contentH * HudTypeScale.ADJUST).toInt().coerceAtLeast(1), contentW, "冻结 00.00 → 00.00")
        sizeLine(statusView, (contentH * HudTypeScale.STATUS).toInt().coerceAtLeast(1), contentW, "需要相机权限")
        val hintPx = fitPx(contentH * HudTypeScale.HINT, contentW.toFloat(), "滑动移焦 · 轻点进入")
        setTextPx(hintView, hintPx)
        val chipW = contentW / HudTypeScale.CHIP_COUNT.toFloat() - dp(8)
        // Every label is two or three glyphs, so one size fits them all; values are
        // fitted to the widest one so nothing is ellipsized.
        chipLabelPx = fitPx(chipH * HudTypeScale.CHIP_LABEL, chipW, "快门")
        chipValuePx = fitPx(chipH * HudTypeScale.CHIP_VALUE, chipW, "1/8000")
        chipRowHeight = chipH
        chips.forEach { chip ->
            chip.label.textScaleX = 1f
            setTextPx(chip.label, chipLabelPx)
            setTextPx(chip.value, chipValuePx)
            val params = chip.box.layoutParams as? LinearLayout.LayoutParams ?: return@forEach
            if (params.height != chipH) {
                params.height = chipH
                chip.box.layoutParams = params
            }
        }
        val row = chipRow.layoutParams
        if (row != null && row.height != chipH) {
            row.height = chipH
            chipRow.layoutParams = row
        }
        fitAdvice()
        armHintDismiss()
    }

    /**
     * The readout is sized from the text actually on it, so `10.8 | 1/200` gets the
     * largest size that still fits one line instead of being shrunk for a worst case.
     */
    private fun fitAdvice() {
        if (!::adviceView.isInitialized || adviceRowHeight <= 0 || contentWidth <= 0) return
        val probe = adviceView.text?.toString()?.takeIf { it.isNotBlank() } ?: getString(R.string.hud_ev_empty)
        sizeLine(adviceView, adviceRowHeight, contentWidth, probe)
    }

    private fun sizeLine(view: TextView, rowHeight: Int, widthPx: Int, probe: String) {
        // A little slack keeps a real value from ellipsizing where the probe only just fit.
        setTextPx(view, fitPx(rowHeight * HudTypeScale.TEXT_IN_ROW, widthPx * 0.9f, probe))
        val params = view.layoutParams as? LinearLayout.LayoutParams ?: return
        if (params.height != rowHeight || params.weight != 0f) {
            params.height = rowHeight
            params.weight = 0f
            view.layoutParams = params
        }
    }

    private fun fitPx(preferred: Float, widthPx: Float, probe: String): Float {
        if (preferred <= 0f) return 1f
        if (probe.isEmpty() || widthPx <= 0f) return preferred
        val paint = TextPaint()
        paint.textSize = preferred
        val measured = paint.measureText(probe)
        if (measured <= widthPx || measured <= 0f) return preferred
        return preferred * widthPx / measured
    }

    /** The stroke is drawn at twice the visible ring width; see [OutlineTextView]. */
    private fun setTextPx(view: TextView, px: Float) {
        if (abs(view.textSize - px) < 0.5f) return
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, px)
        // Very large glyphs keep a bounded ring so a thin mark such as "—" stays hollow.
        // The stroke is drawn at twice the visible ring width; see [OutlineTextView].
        val outlineView = view as? OutlineTextView ?: return
        outlineView.strokeWidthPx = themeHud.strokePx(px) * outlineView.strokeWeight * 2f
    }

    /**
     * The status row keeps its height while empty. It comes and goes with every
     * reading (`测光中`), and if it collapsed the rows above it, the EV number and
     * the reference frame would jump on every press of the meter key.
     */
    private fun showStatusLine(visible: Boolean) {
        statusView.visibility = if (visible) View.VISIBLE else View.INVISIBLE
        // An invisible view still takes clicks; only a shown failure line retries the camera.
        statusView.isClickable = visible
    }

    private fun show(view: View, visible: Boolean) {
        val next = if (visible) View.VISIBLE else View.GONE
        if (view.visibility != next) view.visibility = next
    }

    private fun setText(view: TextView, value: String) {
        if (view.text != value) view.text = value
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val CAMERA_REQUEST = 10
        private const val PREVIEW_ID = 1001
        private const val OVERLAY_ID = 1002
        private const val KEY_HINT = "keymap_hint_seen_v2"
        private const val KEY_ORIENTATION = "orientation_pref"
        private const val KEY_MODE = "metering_mode"
        private const val HINT_MS = 3000L
        private const val FINE_TEXT = 0.65f
        private const val LONG_PRESS_DEBOUNCE_MS = 600L
    }
}
