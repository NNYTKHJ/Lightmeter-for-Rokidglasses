package com.example.rokidev

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HudTypeScaleTest {
    @Test fun mostOfTheFrameStaysSeeThroughWhenOnlyTheReadoutIsUp() {
        val free = HudTypeScale.freeFraction(adjust = false, status = false)
        assertTrue(free > 0.65f)
    }

    @Test fun everyRowStillFitsWhenTheAdjustBannerAndStatusAreUp() {
        val free = HudTypeScale.freeFraction(adjust = true, status = true)
        assertTrue(free > 0.45f)
        assertTrue(HudTypeScale.fixedFraction(true, true) < 0.55f)
        assertTrue("The readout row is always present", HudTypeScale.fixedFraction(false, false) >=
            HudTypeScale.CHIP + HudTypeScale.ADVICE)
    }

    @Test fun sevenChipsAndTheReadoutStayLegibleOnA480PixelWideFrame() {
        assertEquals(7, HudTypeScale.CHIP_COUNT)
        assertEquals(HudInput.slots.size, HudTypeScale.CHIP_COUNT)
        assertTrue(HudTypeScale.CHIP * HudTypeScale.CHIP_LABEL > 0.035f)
        assertTrue(HudTypeScale.CHIP * HudTypeScale.CHIP_VALUE > 0.05f)
        assertTrue(HudTypeScale.FOCUS_STROKE >= 0.018f)
        assertTrue(HudTypeScale.FOCUS_STROKE > HudTypeScale.IDLE_STROKE * 4f)
        assertTrue(HudTypeScale.ADJUST_STROKE > HudTypeScale.FOCUS_STROKE)
        assertTrue(HudTypeScale.ADJUST * HudTypeScale.TEXT_IN_ROW > 0.07f)
    }
}
