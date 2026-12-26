package com.example.rokidev

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HudInputTest {
    private val order = listOf(
        MainSlot.METER, MainSlot.METERING_MODE, MainSlot.ISO, MainSlot.SHUTTER, MainSlot.APERTURE,
        MainSlot.COMPENSATION, MainSlot.CALIBRATION
    )

    @Test fun rowIsMeterModeIsoShutterApertureCompensationCalibration() {
        assertEquals(order, HudInput.slots)
        assertEquals(order.size, HudInput.slots.toSet().size)
        assertEquals(order.size, HudTypeScale.CHIP_COUNT)
    }

    @Test fun meteringModeStartsPlainAndCyclesOnEveryTap() {
        assertEquals(MeteringMode.AVERAGE_PLAIN, HudNav().meteringMode)
        val index = order.indexOf(MainSlot.METERING_MODE)
        var nav = HudNav(mainIndex = index)
        val seen = mutableListOf(nav.meteringMode)
        repeat(3) {
            val tapped = HudInput.onStrip(nav, 0)
            assertTrue("A mode tap saves the setting", tapped.persist)
            assertFalse("A mode tap does not meter", tapped.meter)
            assertNull("A mode tap opens no adjust session", tapped.nav.adjusting)
            assertEquals("A mode tap keeps the ring on the chip", index, tapped.nav.mainIndex)
            assertEquals(Priority.APERTURE, tapped.nav.priority)
            nav = tapped.nav
            seen += nav.meteringMode
        }
        assertEquals(
            listOf(
                MeteringMode.AVERAGE_PLAIN, MeteringMode.SPOT,
                MeteringMode.AVERAGE, MeteringMode.AVERAGE_PLAIN
            ),
            seen
        )
        assertEquals(MeteringMode.AVERAGE_PLAIN, MeteringMode.AVERAGE.next())
        assertEquals(MeteringMode.SPOT, MeteringMode.AVERAGE_PLAIN.next())
    }

    @Test fun eachMeteringModeDrawsItsOwnAid() {
        assertTrue(MeteringMode.SPOT.showsScale)
        assertFalse(MeteringMode.SPOT.showsFrame)
        assertFalse(MeteringMode.AVERAGE.showsScale)
        assertTrue(MeteringMode.AVERAGE.showsFrame)
        assertFalse(MeteringMode.AVERAGE_PLAIN.showsScale)
        assertFalse(MeteringMode.AVERAGE_PLAIN.showsFrame)
        assertEquals(
            listOf(R.string.slot_mode_spot, R.string.slot_mode_average, R.string.slot_mode_average_plain),
            MeteringMode.entries.map { it.labelRes }
        )
    }

    @Test fun cameraFailureStatusesStayOffTheFocusRow() {
        assertFalse(HudInput.isCameraFailure(R.string.ready))
        assertFalse(HudInput.isCameraFailure(R.string.metadata_missing))
        assertFalse(HudInput.isCameraFailure(R.string.ae_searching))
        assertTrue(HudInput.isCameraFailure(R.string.permission_needed))
        assertTrue(HudInput.isCameraFailure(R.string.camera_error))
        assertTrue(HudInput.isCameraFailure(R.string.capture_failed))
    }

    @Test fun statusLineOnlyForWarmUpAndFailures() {
        assertFalse(HudInput.showsStatusLine(R.string.ready))
        assertTrue(HudInput.showsStatusLine(R.string.camera_warming))
        assertTrue(HudInput.showsStatusLine(R.string.ae_searching))
        assertTrue(HudInput.showsStatusLine(R.string.camera_error))
    }

    @Test fun startsInAperturePriorityWithTheRingOnMeter() {
        val nav = HudNav()
        assertEquals(Priority.APERTURE, nav.priority)
        assertEquals(MainSlot.METER, HudInput.slots[nav.mainIndex])
        assertEquals(MainSlot.APERTURE, HudInput.highlighted(nav))
    }

    @Test fun swipeMovesFocusAndWrapsAcrossTheRow() {
        val fromMeter = HudInput.onStrip(HudNav(mainIndex = 0), 1)
        assertEquals(1, fromMeter.nav.mainIndex)
        assertEquals(MainSlot.METERING_MODE, HudInput.slots[fromMeter.nav.mainIndex])
        val toIso = HudInput.onStrip(HudNav(mainIndex = 1), 1)
        assertEquals(MainSlot.ISO, HudInput.slots[toIso.nav.mainIndex])
        val wrapped = HudInput.onStrip(HudNav(mainIndex = 0), -1)
        assertEquals(HudInput.slots.lastIndex, wrapped.nav.mainIndex)
        assertEquals(MainSlot.CALIBRATION, HudInput.slots[wrapped.nav.mainIndex])
        assertNull(wrapped.stepDelta)
        assertFalse(wrapped.meter)
    }

    @Test fun meterChipMetersWithoutMovingFocus() {
        val tapped = HudInput.onStrip(HudNav(mainIndex = order.indexOf(MainSlot.METER)), 0)
        assertTrue(tapped.meter)
        assertNull(tapped.nav.adjusting)
        assertEquals(0, tapped.nav.mainIndex)
    }

    @Test fun longPressSwapsPriorityAndKeepsFocus() {
        val start = HudNav(mainIndex = 3, priority = Priority.APERTURE)
        val toShutter = HudInput.onLongPress(start)
        assertEquals(Priority.SHUTTER, toShutter.nav.priority)
        assertEquals(MainSlot.SHUTTER, HudInput.highlighted(toShutter.nav))
        assertEquals("Long press must not move the ring", 3, toShutter.nav.mainIndex)
        assertTrue(toShutter.persist)
        assertNull(toShutter.nav.adjusting)

        val back = HudInput.onLongPress(toShutter.nav)
        assertEquals(Priority.APERTURE, back.nav.priority)
    }

    @Test fun longPressSwapsPriorityWhileAdjustingToo() {
        val adjusting = HudNav(mainIndex = 3, adjusting = AdjustField.APERTURE, priority = Priority.APERTURE)
        val result = HudInput.onLongPress(adjusting)
        assertEquals(Priority.SHUTTER, result.nav.priority)
        assertEquals(AdjustField.APERTURE, result.nav.adjusting)
    }

    @Test fun twoFingerSwipeStepsThePrioritySettingFromTheMainRow() {
        val forward = HudInput.onTwoFinger(HudNav(mainIndex = 0), 1)
        assertEquals(1, forward.stepDelta)
        assertEquals(AdjustField.APERTURE, forward.stepField)
        assertTrue(forward.persist)
        assertNull("No adjust session is opened", forward.nav.adjusting)
        assertEquals(0, forward.nav.mainIndex)

        val back = HudInput.onTwoFinger(HudNav(priority = Priority.SHUTTER), -1)
        assertEquals(-1, back.stepDelta)
        assertEquals(AdjustField.SHUTTER, back.stepField)
    }

    @Test fun twoFingerSwipeIsIgnoredDuringCalibration() {
        val calibrating = HudInput.freeze(HudNav(), 10.0)
        val result = HudInput.onTwoFinger(calibrating, 1)
        assertNull(result.stepDelta)
        assertEquals(calibrating, result.nav)
        assertFalse(result.persist)
    }

    @Test fun calibrationChipStartsTheWizardAndTapFreezesIt() {
        val index = order.indexOf(MainSlot.CALIBRATION)
        val entered = HudInput.onStrip(HudNav(mainIndex = index), 0)
        assertEquals(AdjustField.CALIBRATION, entered.nav.adjusting)
        assertEquals(CalibratePhase.FREEZE, entered.nav.calibratePhase)
        assertEquals(index, entered.nav.mainIndex)
        val freeze = HudInput.onStrip(entered.nav, 0)
        assertTrue(freeze.freezeReading)
        assertFalse(freeze.persist)
        val ignored = HudInput.onStrip(entered.nav, -1)
        assertNull(ignored.stepDelta)
    }

    @Test fun calibrationOffsetStepsAndConfirmsWithNoCancelGesture() {
        val offset = HudInput.freeze(HudNav(), 11.0)
        assertEquals(11.0, offset.frozenEv!!, 0.0)
        val stepped = HudInput.onStrip(offset, -3)
        assertEquals(-3, stepped.stepDelta)
        assertEquals(AdjustField.CALIBRATION, stepped.nav.adjusting)
        val confirmed = HudInput.onStrip(stepped.nav, 0)
        assertNull(confirmed.nav.adjusting)
        assertNull(confirmed.nav.frozenEv)
        assertTrue(confirmed.persist)
        val notCancelled = HudInput.onLongPress(offset)
        assertEquals(AdjustField.CALIBRATION, notCancelled.nav.adjusting)
        assertEquals(11.0, notCancelled.nav.frozenEv!!, 0.0)
    }

    @Test fun tapEntersAdjustAndSwipeStepsInsteadOfMovingFocus() {
        val index = order.indexOf(MainSlot.ISO)
        val entered = HudInput.onStrip(HudNav(mainIndex = index), 0)
        assertEquals(AdjustField.ISO, entered.nav.adjusting)
        val stepped = HudInput.onStrip(entered.nav, 1)
        assertEquals(AdjustField.ISO, stepped.nav.adjusting)
        assertEquals(index, stepped.nav.mainIndex)
        assertEquals(1, stepped.stepDelta)
        assertTrue(stepped.persist)
        val confirmed = HudInput.onStrip(stepped.nav, 0)
        assertNull(confirmed.nav.adjusting)
        assertTrue(confirmed.persist)
    }

    @Test fun openingShutterOrApertureSetsThatPriority() {
        val shutter = HudInput.onStrip(HudNav(mainIndex = order.indexOf(MainSlot.SHUTTER)), 0)
        assertEquals(AdjustField.SHUTTER, shutter.nav.adjusting)
        assertEquals(Priority.SHUTTER, shutter.nav.priority)
        assertEquals(MainSlot.SHUTTER, HudInput.highlighted(shutter.nav))

        val aperture = HudInput.onStrip(HudNav(mainIndex = order.indexOf(MainSlot.APERTURE)), 0)
        assertEquals(AdjustField.APERTURE, aperture.nav.adjusting)
        assertEquals(Priority.APERTURE, aperture.nav.priority)
    }

    @Test fun everyGestureDismissesTheHintFirst() {
        val hint = HudNav(hintVisible = true, mainIndex = 1)
        val results = listOf(
            HudInput.onStrip(hint, 1), HudInput.onStrip(hint, 0),
            HudInput.onLongPress(hint), HudInput.onTwoFinger(hint, 1)
        )
        results.forEach { result ->
            assertTrue(result.dismissHint)
            assertFalse(result.nav.hintVisible)
            assertEquals(1, result.nav.mainIndex)
            assertNull(result.stepDelta)
            assertFalse(result.meter)
            assertNull(result.nav.adjusting)
            assertEquals(Priority.APERTURE, result.nav.priority)
        }
    }

    @Test fun stepsStayInsideTheMeterRange() {
        assertEquals(0, HudInput.clampStep(0, -1, 21))
        assertEquals(20, HudInput.clampStep(20, 1, 21))
        assertEquals(-9, HudInput.stepCompensation(-9, -1))
        assertEquals(9, HudInput.stepCompensation(9, 1))
        assertEquals(1, HudInput.stepCompensation(0, 1))
        assertEquals(10.0 + 1.0 / 3.0, HudInput.stepThirds(10.0, 1, -10.0, 25.0), 0.001)
        var ev = 10.0
        ev = HudInput.stepThirds(ev, 1, -10.0, 25.0)
        ev = HudInput.stepThirds(ev, 1, -10.0, 25.0)
        assertEquals(10.0 + 2.0 / 3.0, ev, 0.001)
        assertEquals(25.0, HudInput.stepThirds(25.0, 1, -10.0, 25.0), 0.0001)
        assertEquals(-10.0, HudInput.stepThirds(-10.0, -1, -10.0, 25.0), 0.0001)
        assertEquals(-5.0, HudInput.stepThirds(-5.0, -1, -5.0, 5.0), 0.0001)
        assertEquals(5.0, HudInput.stepThirds(5.0, 1, -5.0, 5.0), 0.0001)
    }
}
