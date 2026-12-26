package com.example.rokidev

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MeteringAreaTest {
    @Test fun spotIsATenthAndAverageIsAThirdOfTheFrame() {
        assertEquals(1.0f / 10.0f, MeteringArea.SPOT_FRACTION, 0.0001f)
        assertEquals(1.0f / 3.0f, MeteringArea.AVERAGE_FRACTION, 0.0001f)
        assertEquals(MeteringArea.SPOT_FRACTION, MeteringArea.fraction(MeteringMode.SPOT), 0f)
        assertEquals(MeteringArea.AVERAGE_FRACTION, MeteringArea.fraction(MeteringMode.AVERAGE), 0f)
        assertEquals("No frame is the same metering as average",
            MeteringArea.fraction(MeteringMode.AVERAGE), MeteringArea.fraction(MeteringMode.AVERAGE_PLAIN), 0f)
    }

    @Test fun regionsAreCentredSquaresOfTheRequestedShare() {
        val spot = MeteringArea.centered(1280, 720, MeteringArea.SPOT_FRACTION)
        assertEquals(128, spot.width)
        assertEquals(72, spot.height)
        assertEquals((1280 - 128) / 2, spot.left)
        assertEquals((720 - 72) / 2, spot.top)
        assertEquals(spot.left + spot.width + spot.left, 1280)

        val average = MeteringArea.centered(640, 480, MeteringArea.AVERAGE_FRACTION)
        assertEquals(213, average.width)
        assertEquals(160, average.height)
        assertTrue(average.left + average.width <= 640)
        assertTrue(average.top + average.height <= 480)
    }

    @Test fun oddAndTinyFramesStillGetARegion() {
        val odd = MeteringArea.centered(101, 57, 0.5f)
        assertEquals(50, odd.width)
        assertEquals(28, odd.height)
        assertEquals(25, odd.left)
        val tiny = MeteringArea.centered(1, 1, MeteringArea.SPOT_FRACTION)
        assertEquals(1, tiny.width)
        assertEquals(0, tiny.left)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aFrameMustBePositive() {
        MeteringArea.centered(0, 480, MeteringArea.AVERAGE_FRACTION)
    }
}
