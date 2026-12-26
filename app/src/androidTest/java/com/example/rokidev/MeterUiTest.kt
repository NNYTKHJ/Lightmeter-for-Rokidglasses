package com.example.rokidev

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.RectF
import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.view.TextureView
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withClassName
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.equalTo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MeterUiTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private lateinit var activity: MainActivity

    @Before fun launch() {
        val command = instrumentation.uiAutomation.executeShellCommand(
            "pm grant ${context.packageName} android.permission.CAMERA")
        val output = ParcelFileDescriptor.AutoCloseInputStream(command).bufferedReader().use { it.readText() }
        assertTrue("Failed to grant camera permission: $output", output.isBlank())
        context.getSharedPreferences("meter", 0).edit().clear()
            .putBoolean("permission_requested", true)
            .putBoolean("keymap_hint_seen_v2", true)
            .commit()
        activity = launchActivity()
    }

    private fun launchActivity(): MainActivity {
        val started = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as MainActivity
        instrumentation.waitForIdleSync()
        // The glasses layout locks portrait, which recreates the first (landscape) window.
        // Wait for that hand-over so Espresso never targets the discarded root.
        val deadline = System.currentTimeMillis() + 8000
        while (System.currentTimeMillis() < deadline) {
            var portrait = false
            instrumentation.runOnMainSync {
                portrait = context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
            }
            if (portrait) break
            Thread.sleep(100)
        }
        instrumentation.waitForIdleSync()
        return started
    }

    @After fun finish() {
        instrumentation.runOnMainSync { activity.finish() }
        instrumentation.waitForIdleSync()
    }

    @Test fun debugBuildRendersTheGlassesLayoutInPortrait() {
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, activity.requestedOrientation)
        assertEquals(Configuration.ORIENTATION_PORTRAIT, activity.resources.configuration.orientation)
    }

    @Test fun hudHasNoPreviewPanelsOrDenseButtons() {
        instrumentation.runOnMainSync {
            val content = activity.findViewById<ViewGroup>(android.R.id.content)
            assertFalse(contains(content) { it is Button })
            assertFalse(contains(content) { it is EditText })
            val preview = content.findViewById<TextureView>(1001)
            assertNotNull("Camera2 still needs its surface", preview)
            assertTrue("The camera surface must never be seen", preview.width <= 2 && preview.height <= 2)
            assertTrue(preview.alpha == 0f)
            // The one solid shape allowed is the priority chip inside the chip row.
            val chipRow = textViews(content).first { it.text.toString() == context.getString(R.string.slot_meter) }
                .parent.parent as View
            walk(content.getChildAt(0), allowSolid = false, skip = chipRow)
        }
        onView(withText("菜单")).check(doesNotExist())
        onView(withText("锁定")).check(doesNotExist())
        onView(withText(R.string.slot_meter)).check(matches(isDisplayed()))
        onView(withText(R.string.slot_shutter_label)).check(matches(isDisplayed()))
        onView(withText(R.string.slot_aperture_label)).check(matches(isDisplayed()))
        onView(withText(R.string.slot_calibration_label)).check(matches(isDisplayed()))
        instrumentation.runOnMainSync {
            val content = activity.findViewById<ViewGroup>(android.R.id.content)
            assertNotNull("The readout row shows a placeholder before any reading", readoutLine())
            val biggest = textViews(content).filter { it.textSize > 0f }.maxOfOrNull { it.textSize } ?: 0f
            assertTrue("No oversized number dominates the HUD ($biggest)", biggest <= content.height * 0.25f)
        }
    }

    @Test fun meterChipProducesOneReadingAndNothingRunsBeforeThat() {
        instrumentation.runOnMainSync {
            assertNull("No reading before the wearer asks for one", readingEv())
        }
        onView(withText(R.string.slot_meter)).perform(click())
        awaitNumericEv()
        var line = ""
        instrumentation.runOnMainSync { line = readoutLine().orEmpty() }
        assertTrue("Aperture priority is the default, got `$line`",
            Regex("-?\\d+\\.\\d \\| 1/\\d+").matches(line))
        assertChipFilled(MainSlot.APERTURE, filled = true)
        assertChipFilled(MainSlot.SHUTTER, filled = false)
        onView(withText(containsString("建议"))).check(doesNotExist())
    }

    @Test fun longPressSwapsPriorityWithoutMovingFocus() {
        onView(withText(R.string.slot_meter)).perform(click())
        key(KeyEvent.KEYCODE_PROG_BLUE)
        assertChipFilled(MainSlot.SHUTTER, filled = true)
        assertChipFilled(MainSlot.APERTURE, filled = false)
        // The ring is still on the meter chip, so a plain tap meters.
        key(KeyEvent.KEYCODE_ENTER)
        awaitNumericEv()
        key(KeyEvent.KEYCODE_PROG_BLUE)
        assertChipFilled(MainSlot.APERTURE, filled = true)
    }

    @Test fun longPressBroadcastSwapsPriorityToo() {
        onView(withText(R.string.slot_meter)).perform(click())
        broadcast("com.android.action.ACTION_AI_START")
        assertChipFilled(MainSlot.SHUTTER, filled = true)
        // One press arrives as both a key and a broadcast and counts once inside 600 ms.
        Thread.sleep(700)
        broadcast("com.android.action.ACTION_AI_START")
        assertChipFilled(MainSlot.APERTURE, filled = true)
    }

    @Test fun tappingTheModeChipCyclesPlainSpotAndAverageWithoutAdjusting() {
        onView(withText(R.string.slot_mode_average_plain)).check(matches(isDisplayed()))
        onView(withText(R.string.slot_compensation_label)).check(matches(isDisplayed()))
        assertEquals(MeteringOverlayView.Shape.NONE, overlayShape())
        assertFalse("Nothing is drawn on launch", overlayShown())

        onView(withText(R.string.slot_mode_average_plain)).perform(click())
        onView(withText(R.string.slot_mode_spot)).check(matches(isDisplayed()))
        onView(withText(R.string.slot_mode_average_plain)).check(doesNotExist())
        assertEquals(MeteringOverlayView.Shape.SCALE, overlayShape())
        assertTrue(overlayShown())

        onView(withText(R.string.slot_mode_spot)).perform(click())
        onView(withText(R.string.slot_mode_average)).check(matches(isDisplayed()))
        onView(withText(R.string.slot_mode_spot)).check(doesNotExist())
        assertEquals(MeteringOverlayView.Shape.FRAME, overlayShape())
        assertTrue(overlayShown())

        onView(withText(R.string.slot_mode_average)).perform(click())
        onView(withText(R.string.slot_mode_average_plain)).check(matches(isDisplayed()))
        assertEquals(MeteringOverlayView.Shape.NONE, overlayShape())
        assertFalse("No frame is drawn in the plain mode", overlayShown())
        instrumentation.runOnMainSync {
            assertFalse("A mode tap must not open an adjust session", adjustBanner())
        }
    }

    @Test fun theSpotScaleIsCentredAndTheAverageFrameIsCentredOnTheScreen() {
        onView(withText(R.string.slot_mode_average_plain)).perform(click())
        onView(withText(R.string.slot_mode_spot)).check(matches(isDisplayed()))
        var scale: ParallaxScale.Layout? = null
        var centreX = 0f
        instrumentation.runOnMainSync {
            val overlay = overlay()
            scale = overlay.lastScale
            centreX = overlay.width / 2f
        }
        val layout = requireNotNull(scale) { "The spot scale must be drawn in spot mode" }
        assertEquals("The centre dot sits in the middle of the frame", centreX, layout.centre.x, 0.01f)
        assertTrue("The nearest tick is up and to the left of the dot", layout.nearest.x < layout.centre.x && layout.nearest.y < layout.centre.y)
        assertTrue("The nearest tick stays inside the frame", layout.nearest.x > 0f && layout.nearest.y > 0f)

        onView(withText(R.string.slot_mode_spot)).perform(click())
        onView(withText(R.string.slot_mode_average)).check(matches(isDisplayed()))
        var frame: RectF? = null
        var viewWidth = 0
        var viewHeight = 0
        instrumentation.runOnMainSync {
            val overlay = overlay()
            frame = overlay.lastFrame
            viewWidth = overlay.width
            viewHeight = overlay.height
        }
        val drawn = requireNotNull(frame) { "The reference frame must be drawn in average mode" }
        assertEquals("The frame is as wide as the view", viewWidth.toFloat(), drawn.width(), 0.01f)
        assertEquals("The frame is 4:3", drawn.width() * 3f / 4f, drawn.height(), 0.01f)
        assertEquals("The frame's centre is the screen's centre", viewHeight / 2f, drawn.centerY(), 0.01f)
        assertEquals("The frame's centre is the screen's centre", viewWidth / 2f, drawn.centerX(), 0.01f)
        assertTrue(viewWidth > 0)
    }

    @Test fun meteringModeSurvivesRelaunch() {
        onView(withText(R.string.slot_mode_average_plain)).perform(click())
        onView(withText(R.string.slot_mode_spot)).check(matches(isDisplayed()))
        instrumentation.runOnMainSync { activity.finish() }
        instrumentation.waitForIdleSync()
        activity = launchActivity()
        onView(withText(R.string.slot_mode_spot)).check(matches(isDisplayed()))
        onView(withText(R.string.slot_mode_average_plain)).check(doesNotExist())
        assertEquals(MeteringOverlayView.Shape.SCALE, overlayShape())
        assertTrue(overlayShown())
        onView(withText(R.string.slot_mode_spot)).perform(click())
        onView(withText(R.string.slot_mode_average)).check(matches(isDisplayed()))
    }

    @Test fun theAverageFrameStaysPutWhileTheWorkingLineShowsAtTheTop() {
        onView(withText(R.string.slot_mode_average_plain)).perform(click())
        onView(withText(R.string.slot_mode_spot)).perform(click())
        onView(withText(R.string.slot_mode_average)).check(matches(isDisplayed()))
        var resting: RectF? = null
        instrumentation.runOnMainSync { resting = RectF(requireNotNull(overlay().lastFrame)) }
        onView(withText(R.string.slot_meter)).perform(click())
        // The working line only shows until the camera answers; catch it while it is still up.
        val deadline = System.currentTimeMillis() + 2000
        while (System.currentTimeMillis() < deadline) {
            var shown = false
            instrumentation.runOnMainSync {
                val line = textViews(activity.window.decorView).firstOrNull {
                    it.isShown && it.text.toString() == context.getString(R.string.camera_warming)
                }
                if (line != null) {
                    shown = true
                    assertTrue("The working line sits above the frame, got ${line.bottom} vs ${overlay().lastFrame?.top}",
                        line.bottom <= requireNotNull(overlay().lastFrame).top)
                }
            }
            if (shown) break
            Thread.sleep(50)
        }
        awaitNumericEv()
        instrumentation.runOnMainSync {
            assertEquals("The frame is where it was before the meter key", resting, overlay().lastFrame)
        }
    }

    private fun overlay(): MeteringOverlayView = activity.findViewById(1002)

    private fun overlayShape(): MeteringOverlayView.Shape {
        var shape: MeteringOverlayView.Shape? = null
        instrumentation.runOnMainSync { shape = overlay().shape }
        return requireNotNull(shape)
    }

    private fun overlayShown(): Boolean {
        var shown = false
        instrumentation.runOnMainSync { shown = overlay().isShown }
        return shown
    }

    @Test fun twoFingerSwipeStepsTheApertureFromTheMainRow() {
        var line = ""
        onView(withText(R.string.slot_meter)).perform(click())
        awaitNumericEv()
        broadcast("com.android.action.ACTION_TWO_FINGER_SWIPE_FORWARD")
        onView(withText("f/3.2")).check(matches(isDisplayed()))
        onView(withText(R.string.slot_meter)).perform(click())
        awaitNumericEv()
        instrumentation.runOnMainSync { line = readoutLine().orEmpty() }
        assertTrue("A smaller aperture needs a slower shutter, got `$line`",
            Regex("-?\\d+\\.\\d \\| 1/\\d+").matches(line))
        broadcast("com.android.action.ACTION_TWO_FINGER_SWIPE_BACK")
        onView(withText("f/2.8")).check(matches(isDisplayed()))
        instrumentation.runOnMainSync {
            assertFalse("No adjust session was opened", adjustBanner())
        }
    }

    @Test fun doubleTapClosesTheAppFromAnywhere() {
        onView(withText(R.string.slot_aperture_label)).perform(click())
        onView(withText(containsString("确定"))).check(matches(isDisplayed()))
        key(KeyEvent.KEYCODE_BACK)
        instrumentation.waitForIdleSync()
        var closed = false
        instrumentation.runOnMainSync {
            val resumed = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
            closed = resumed.none { it.javaClass == MainActivity::class.java }
        }
        assertTrue("Double tap must close the app from inside an adjustment", closed)
    }

    private fun broadcast(action: String) {
        val command = instrumentation.uiAutomation.executeShellCommand("am broadcast -a $action")
        ParcelFileDescriptor.AutoCloseInputStream(command).bufferedReader().use { it.readText() }
        Thread.sleep(400)
        instrumentation.waitForIdleSync()
    }

    private fun adjustBanner(): Boolean {
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        return textViews(content).any { it.text.contains(context.getString(R.string.adjust_banner)) && it.isShown }
    }

    @Test fun openingShutterSwitchesToShutterPriorityAndFillsThatChip() {
        onView(withText(R.string.slot_shutter_label)).perform(click())
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        key(KeyEvent.KEYCODE_ENTER)
        onView(withText(R.string.slot_meter)).perform(click())
        awaitNumericEv()
        var line = ""
        instrumentation.runOnMainSync { line = readoutLine().orEmpty() }
        assertTrue("Expected `light | aperture`, got `$line`", Regex("-?\\d+\\.\\d \\| f/[\\d.]+").matches(line))
        assertChipFilled(MainSlot.SHUTTER, filled = true)
        assertChipFilled(MainSlot.APERTURE, filled = false)
    }

    @Test fun readoutFollowsTheShutterSettingWhileItIsBeingAdjusted() {
        onView(withText(R.string.slot_meter)).perform(click())
        awaitNumericEv()
        onView(withText(R.string.slot_shutter_label)).perform(click())
        var before = ""
        var after = ""
        instrumentation.runOnMainSync { before = readoutLine().orEmpty() }
        repeat(6) { key(KeyEvent.KEYCODE_DPAD_RIGHT) }
        instrumentation.runOnMainSync { after = readoutLine().orEmpty() }
        val light = Regex("^-?\\d+\\.\\d").find(before)?.value.orEmpty()
        assertTrue("Light value stays put while the shutter changes ($before -> $after)", after.startsWith(light))
        assertNotEquals("A slower shutter needs a smaller aperture", before, after)
        key(KeyEvent.KEYCODE_ENTER)
    }

    @Test fun openingApertureSwitchesToAperturePriorityAndFillsThatChip() {
        onView(withText(R.string.slot_aperture_label)).perform(click())
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        key(KeyEvent.KEYCODE_ENTER)
        onView(withText(R.string.slot_meter)).perform(click())
        awaitNumericEv()
        var line = ""
        instrumentation.runOnMainSync { line = readoutLine().orEmpty() }
        assertTrue("Expected `light | shutter`, got `$line`", Regex("-?\\d+\\.\\d \\| 1/\\d+").matches(line))
        assertChipFilled(MainSlot.APERTURE, filled = true)
        assertChipFilled(MainSlot.SHUTTER, filled = false)
    }

    @Test fun settingsAndPriorityPersistThroughCalibration() {
        onView(withText(R.string.slot_calibration_label)).perform(click())
        onView(withText(containsString("冻结"))).check(matches(isDisplayed()))
        key(KeyEvent.KEYCODE_ENTER)
        awaitNumericEv()
        key(KeyEvent.KEYCODE_DPAD_LEFT)
        key(KeyEvent.KEYCODE_ENTER)
        onView(withText("100")).perform(click())
        repeat(6) { key(KeyEvent.KEYCODE_DPAD_RIGHT) }
        key(KeyEvent.KEYCODE_ENTER)
        onView(withText(R.string.slot_shutter_label)).perform(click())
        key(KeyEvent.KEYCODE_ENTER)
        onView(withText(context.getString(R.string.slot_calibration_value, -1.0 / 3.0))).check(matches(isDisplayed()))
        instrumentation.runOnMainSync { activity.finish() }
        instrumentation.waitForIdleSync()
        activity = launchActivity()
        onView(withText("400")).check(matches(isDisplayed()))
        assertChipFilled(MainSlot.SHUTTER, filled = true)
        onView(withText(context.getString(R.string.slot_calibration_value, -1.0 / 3.0))).check(matches(isDisplayed()))
    }

    @Test fun isoShutterApertureAndPrioritySurviveRelaunch() {
        onView(withText(R.string.slot_aperture_label)).perform(click())
        repeat(3) { key(KeyEvent.KEYCODE_DPAD_RIGHT) }
        key(KeyEvent.KEYCODE_ENTER)
        onView(withText(R.string.slot_shutter_label)).perform(click())
        repeat(3) { key(KeyEvent.KEYCODE_DPAD_RIGHT) }
        key(KeyEvent.KEYCODE_ENTER)
        onView(withText(R.string.slot_iso_label)).perform(click())
        repeat(6) { key(KeyEvent.KEYCODE_DPAD_RIGHT) }
        key(KeyEvent.KEYCODE_ENTER)
        instrumentation.runOnMainSync { activity.finish() }
        instrumentation.waitForIdleSync()
        activity = launchActivity()
        onView(withText("f/4.0")).check(matches(isDisplayed()))
        onView(withText("1/250")).check(matches(isDisplayed()))
        onView(withText("400")).check(matches(isDisplayed()))
        assertChipFilled(MainSlot.SHUTTER, filled = true)
        onView(withText(R.string.slot_meter)).perform(click())
        awaitNumericEv()
        var line = ""
        instrumentation.runOnMainSync { line = readoutLine().orEmpty() }
        assertTrue("Shutter priority should still drive the readout with an aperture, got `$line`",
            Regex("-?\\d+\\.\\d \\| f/[\\d.]+").matches(line))
    }

    private fun key(code: Int) {
        instrumentation.sendKeyDownUpSync(code)
        // A lone arrow key only becomes a swipe once the sequence window has passed.
        Thread.sleep(220 + GlassKeyMap.SWIPE_SEQUENCE_MS)
    }

    private val linePattern = Regex("(EV|-?\\d+\\.\\d( \\| .+)?)")

    /** The single readout row: the `EV` placeholder, or `light`, or `light | value`. */
    private fun readoutLine(): String? =
        textViews(activity.window.decorView).firstOrNull { linePattern.matches(it.text) }?.text?.toString()

    /** The readout row once it carries a number. */
    private fun readingEv(): String? = readoutLine()?.takeUnless { it == "EV" }

    private fun awaitNumericEv() {
        val deadline = System.currentTimeMillis() + 15000
        while (System.currentTimeMillis() < deadline) {
            var ready = false
            instrumentation.runOnMainSync { ready = readingEv() != null }
            if (ready) return
            Thread.sleep(200)
        }
        assertTrue("Test device must expose converged Camera2 exposure metadata", false)
    }

    private fun assertChipFilled(slot: MainSlot, filled: Boolean) {
        var actual: Int? = null
        instrumentation.runOnMainSync {
            val content = activity.findViewById<ViewGroup>(android.R.id.content)
            val label = textViews(content).first { it.text.toString() == labelText(slot) }
            val box = label.parent as View
            val background = box.background
            actual = when (background) {
                is GradientDrawable -> background.color?.defaultColor ?: Color.TRANSPARENT
                else -> Color.TRANSPARENT
            }
        }
        val opaque = Color.alpha(actual ?: Color.TRANSPARENT) == 255
        assertEquals("Chip $slot fill", filled, opaque)
    }

    private fun labelText(slot: MainSlot) = when (slot) {
        MainSlot.SHUTTER -> context.getString(R.string.slot_shutter_label)
        MainSlot.APERTURE -> context.getString(R.string.slot_aperture_label)
        else -> error("No label probe for $slot")
    }

    private fun textViews(view: View): List<TextView> = when (view) {
        is ViewGroup -> (0 until view.childCount).flatMap { textViews(view.getChildAt(it)) }
        is TextView -> listOf(view)
        else -> emptyList()
    }

    private fun contains(view: View, predicate: (View) -> Boolean): Boolean {
        if (predicate(view)) return true
        if (view !is ViewGroup) return false
        return (0 until view.childCount).any { contains(view.getChildAt(it), predicate) }
    }

    /** Nothing may be filled except the highlighted priority chip. */
    private fun walk(view: View, allowSolid: Boolean, skip: View? = null) {
        if (view === skip) return
        val background = view.background
        if (background is GradientDrawable) {
            val fill = background.color?.defaultColor ?: Color.TRANSPARENT
            if (!allowSolid) assertEquals("HUD fill must stay transparent", 0, Color.alpha(fill))
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) walk(view.getChildAt(index), allowSolid, skip)
        }
    }
}
