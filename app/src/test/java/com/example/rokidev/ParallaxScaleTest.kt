package com.example.rokidev

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ParallaxScaleTest {
    @Test fun theLensOnTheLeftPutsNearTargetsUpAndToTheLeft() {
        assertEquals(52.2f, ParallaxScale.reachX, 0.1f)
        assertEquals(22.4f, ParallaxScale.reachY, 0.1f)
        // Aim points on the 480×640 frame, in pixels.
        // The far mark: 3 m still sits a little left of centre; only infinity is the dot.
        assertEquals(222.6f, ParallaxScale.x(3f), 0.1f)
        assertEquals(66f, ParallaxScale.x(0.3f), 0.6f)
        assertEquals(245f, ParallaxScale.y(0.3f), 0.6f)
        assertEquals(136f, ParallaxScale.x(0.5f), 0.6f)
        assertEquals(188f, ParallaxScale.x(1f), 0.6f)
        assertEquals(298f, ParallaxScale.y(1f), 0.6f)
    }

    @Test fun nearerTargetsSitFurtherFromTheCentre() {
        val distances = listOf(0.3f, 0.4f, 0.5f, 0.75f, 1f, 1.5f, 3f)
        val points = distances.map { ParallaxScale.point(it) }
        assertEquals(points.size, points.toSet().size)
        for (i in 1 until points.size) {
            val nearer = points[i - 1]
            val farther = points[i]
            assertTrue(nearer.x < farther.x)
            assertTrue(nearer.y < farther.y)
        }
        // Everything from the far mark on lands on the centre dot.
        assertTrue(ParallaxScale.point(1000f).x > 239.9f)
        assertTrue(ParallaxScale.point(1000f).y > 319.9f)
    }

    @Test fun tickPositionsDoNotDependOnCalibration() {
        // The offset from centre grows as 1/d, so halving the distance doubles it,
        // whatever the calibration constants are.
        val centre = ParallaxScale.centreX()
        val one = centre - ParallaxScale.x(1f)
        val half = centre - ParallaxScale.x(0.5f)
        assertEquals(2 * one, half, 0.001f)
        assertEquals(one * 2f / 3f, centre - ParallaxScale.x(1.5f), 0.001f)
        assertEquals(centre - ParallaxScale.x(1f), (ParallaxScale.centreY() - ParallaxScale.y(1f)) *
            (ParallaxScale.reachX / ParallaxScale.reachY), 0.01f)
        assertEquals(ParallaxScale.PLAIN_METRES.size, ParallaxScale.NUMBERED_METRES.size)
        assertEquals(0.3f, ParallaxScale.NEAREST_METRES)
    }

    @Test fun everyTickStaysInsideTheReferenceFrame() {
        val all = ParallaxScale.NUMBERED_METRES + ParallaxScale.PLAIN_METRES
        all.forEach { metres ->
            val p = ParallaxScale.point(metres)
            assertTrue("x for $metres m is ${p.x}", p.x > ParallaxScale.LONG_TICK)
            assertTrue("y for $metres m is ${p.y}", p.y > ParallaxScale.TEXT_SIZE * 2f)
        }
    }

    @Test fun layoutScalesUniformlyAndCentresOnTheView() {
        val full = ParallaxScale.layout(480, 640)
        assertEquals(1f, full.scale, 0.0001f)
        assertEquals(ParallaxScale.point(0.3f), full.nearest)

        val wide = ParallaxScale.layout(960, 640)
        assertEquals(1f, wide.scale, 0.0001f)
        assertEquals(480f + ParallaxScale.x(0.3f) - 240f, wide.nearest.x, 0.01f)

        val big = ParallaxScale.layout(960, 1280)
        assertEquals(2f, big.scale, 0.0001f)
        assertEquals(480f, big.centre.x, 0.01f)
        assertEquals(640f, big.centre.y, 0.01f)
        assertEquals(2f * ParallaxScale.x(0.3f), big.nearest.x, 0.01f)
        assertEquals(0f, ParallaxScale.scaleFor(0, 640), 0f)
    }
}
