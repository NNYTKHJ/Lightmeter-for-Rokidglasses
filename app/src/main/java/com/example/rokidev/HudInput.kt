package com.example.rokidev

import kotlin.math.roundToInt

/** Which setting the wearer is shooting with. It decides what the readout line recommends. */
internal enum class Priority { NONE, SHUTTER, APERTURE }

/**
 * How much of the frame the camera meters, and what the HUD draws to help aim:
 * a spot with a parallax scale, the centre third with a reference frame, or the
 * same centre third with nothing drawn.
 */
internal enum class MeteringMode {
    SPOT, AVERAGE, AVERAGE_PLAIN;

    /** A tap on the mode chip cycles spot → average → average without frame → spot. */
    fun next(): MeteringMode = entries[(ordinal + 1) % entries.size]

    val showsScale: Boolean get() = this == SPOT
    val showsFrame: Boolean get() = this == AVERAGE
    val labelRes: Int get() = when (this) {
        SPOT -> R.string.slot_mode_spot
        AVERAGE -> R.string.slot_mode_average
        AVERAGE_PLAIN -> R.string.slot_mode_average_plain
    }
}

/** Main-row slots, left to right. */
internal enum class MainSlot { METER, METERING_MODE, ISO, SHUTTER, APERTURE, COMPENSATION, CALIBRATION }

internal enum class AdjustField { ISO, SHUTTER, APERTURE, COMPENSATION, CALIBRATION }

/** Calibration is meter, then freeze the reading, then step the offset, then confirm. */
internal enum class CalibratePhase { FREEZE, OFFSET }

internal data class HudNav(
    val priority: Priority = Priority.APERTURE,
    val meteringMode: MeteringMode = MeteringMode.AVERAGE_PLAIN,
    val mainIndex: Int = 0,
    val adjusting: AdjustField? = null,
    val calibratePhase: CalibratePhase = CalibratePhase.FREEZE,
    val frozenEv: Double? = null,
    val hintVisible: Boolean = false
)

internal data class HudResult(
    val nav: HudNav,
    val meter: Boolean = false,
    val stepDelta: Int? = null,
    /** Field a [stepDelta] applies to when it is not the one being adjusted. */
    val stepField: AdjustField? = null,
    val dismissHint: Boolean = false,
    val persist: Boolean = false,
    val freezeReading: Boolean = false
)

internal object HudInput {
    val slots: List<MainSlot> = MainSlot.entries.toList()

    fun onStrip(nav: HudNav, delta: Int): HudResult {
        if (nav.hintVisible) return HudResult(nav.copy(hintVisible = false), dismissHint = true)
        if (nav.adjusting != null) return onAdjustStrip(nav, delta)
        return onMainStrip(nav, delta)
    }

    /** Long press swaps shutter and aperture priority and leaves the focus where it is. */
    fun onLongPress(nav: HudNav): HudResult {
        if (nav.hintVisible) return HudResult(nav.copy(hintVisible = false), dismissHint = true)
        val next = when (nav.priority) {
            Priority.SHUTTER -> Priority.APERTURE
            else -> Priority.SHUTTER
        }
        return HudResult(nav.copy(priority = next), persist = true)
    }

    /**
     * Two-finger swipe steps the setting the current priority is about, straight from
     * the main row. It is ignored during calibration so the frozen reading stays put.
     */
    fun onTwoFinger(nav: HudNav, delta: Int): HudResult {
        if (nav.hintVisible) return HudResult(nav.copy(hintVisible = false), dismissHint = true)
        if (nav.adjusting == AdjustField.CALIBRATION) return HudResult(nav)
        val field = when (nav.priority) {
            Priority.SHUTTER -> AdjustField.SHUTTER
            else -> AdjustField.APERTURE
        }
        return HudResult(nav, stepDelta = delta, stepField = field, persist = true)
    }

    fun enterCalibration(nav: HudNav): HudNav = syncFocus(
        nav.copy(
            adjusting = AdjustField.CALIBRATION,
            calibratePhase = CalibratePhase.FREEZE,
            frozenEv = null
        )
    )

    fun freeze(nav: HudNav, measured: Double): HudNav {
        require(measured.isFinite())
        return nav.copy(
            adjusting = AdjustField.CALIBRATION,
            calibratePhase = CalibratePhase.OFFSET,
            frozenEv = measured
        )
    }

    /** Keeps the ring on the slot being adjusted; the row itself never changes. */
    fun syncFocus(nav: HudNav): HudNav {
        val preferred = when (nav.adjusting) {
            AdjustField.ISO -> MainSlot.ISO
            AdjustField.SHUTTER -> MainSlot.SHUTTER
            AdjustField.APERTURE -> MainSlot.APERTURE
            AdjustField.COMPENSATION -> MainSlot.COMPENSATION
            AdjustField.CALIBRATION -> MainSlot.CALIBRATION
            null -> null
        }
        val index = preferred?.let { slots.indexOf(it) }?.takeIf { it >= 0 }
            ?: nav.mainIndex.coerceIn(0, slots.lastIndex)
        return nav.copy(mainIndex = index)
    }

    fun wrap(index: Int, delta: Int, size: Int): Int {
        if (size <= 0) return 0
        return Math.floorMod(index + delta, size)
    }

    fun clampStep(index: Int, delta: Int, size: Int): Int {
        if (size <= 0) return 0
        return (index + delta).coerceIn(0, size - 1)
    }

    fun stepCompensation(steps: Int, delta: Int): Int = (steps + delta).coerceIn(-9, 9)

    /** One swipe moves a third-stop, and the result stays inside [min, max]. */
    fun stepThirds(current: Double, delta: Int, min: Double, max: Double): Double {
        val minThirds = (min * 3.0).roundToInt()
        val maxThirds = (max * 3.0).roundToInt()
        val thirds = ((current * 3.0).roundToInt() + delta).coerceIn(minThirds, maxThirds)
        return thirds / 3.0
    }

    fun isCameraFailure(statusRes: Int): Boolean = statusRes in CAMERA_FAILURES

    /** A settled reading speaks for itself; only warm-up and failures get a status line. */
    fun showsStatusLine(statusRes: Int): Boolean = statusRes != R.string.ready

    /** The slot drawn as a solid chip: the setting that drives the readout recommendation. */
    fun highlighted(nav: HudNav): MainSlot? = when (nav.priority) {
        Priority.SHUTTER -> MainSlot.SHUTTER
        Priority.APERTURE -> MainSlot.APERTURE
        Priority.NONE -> null
    }

    private fun leaveAdjust(nav: HudNav) = nav.copy(
        adjusting = null,
        calibratePhase = CalibratePhase.FREEZE,
        frozenEv = null
    )

    private fun confirm(nav: HudNav) = HudResult(leaveAdjust(nav), persist = true)

    private fun onAdjustStrip(nav: HudNav, delta: Int): HudResult {
        if (nav.adjusting == AdjustField.CALIBRATION && nav.calibratePhase == CalibratePhase.FREEZE) {
            return if (delta == 0) HudResult(nav, freezeReading = true) else HudResult(nav)
        }
        return if (delta == 0) confirm(nav) else HudResult(nav, stepDelta = delta, persist = true)
    }

    private fun onMainStrip(nav: HudNav, delta: Int): HudResult {
        if (delta != 0) return HudResult(nav.copy(mainIndex = wrap(nav.mainIndex, delta, slots.size)))
        return when (slots[nav.mainIndex.coerceIn(0, slots.lastIndex)]) {
            MainSlot.METER -> HudResult(nav, meter = true)
            // The mode chip cycles on the tap itself: no adjust session, no confirm.
            MainSlot.METERING_MODE -> HudResult(
                nav.copy(meteringMode = nav.meteringMode.next()), persist = true
            )
            MainSlot.CALIBRATION -> HudResult(enterCalibration(nav))
            MainSlot.ISO -> HudResult(syncFocus(nav.copy(adjusting = AdjustField.ISO)))
            MainSlot.SHUTTER -> HudResult(syncFocus(
                nav.copy(adjusting = AdjustField.SHUTTER, priority = Priority.SHUTTER)
            ), persist = true)
            MainSlot.APERTURE -> HudResult(syncFocus(
                nav.copy(adjusting = AdjustField.APERTURE, priority = Priority.APERTURE)
            ), persist = true)
            MainSlot.COMPENSATION -> HudResult(syncFocus(nav.copy(adjusting = AdjustField.COMPENSATION)))
        }
    }

    private val CAMERA_FAILURES = setOf(
        R.string.permission_needed,
        R.string.no_camera,
        R.string.camera_setup_failed,
        R.string.camera_disconnected,
        R.string.camera_error,
        R.string.capture_failed
    )
}
