package com.example.rokidev

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExposureMathTest {
    @Test fun referenceEv() {
        assertEquals(10.965784, ExposureMath.ev100(4.0, 1.0 / 125, 100), 0.000001)
    }

    @Test fun isoNormalization() {
        val ev = ExposureMath.ev100(4.0, 1.0 / 125, 100)
        assertEquals(ev - 1, ExposureMath.ev100(4.0, 1.0 / 125, 200), 0.000001)
    }

    @Test fun recommendationRoundTrip() {
        for (iso in ExposureMath.isoValues) {
            for (seconds in ExposureMath.shutterSeconds) {
                val ev = ExposureMath.ev100(2.8, seconds, iso)
                assertEquals(seconds, ExposureMath.recommendSeconds(ev, 2.8, iso, 0.0), 0.000001)
            }
        }
    }

    @Test fun positiveCompensationDoublesTime() {
        val seconds = ExposureMath.recommendSeconds(10.0, 2.8, 100, 0.0)
        assertEquals(seconds * 2, ExposureMath.recommendSeconds(10.0, 2.8, 100, 1.0), 0.000001)
        assertEquals(seconds / 2, ExposureMath.recommendSeconds(10.0, 2.8, 200, 0.0), 0.000001)
    }

    @Test fun positiveCalibrationShortensRecommendation() {
        val ev = ExposureMath.ev100(2.8, 0.01, 100)
        assertEquals(0.005, ExposureMath.recommendSeconds(ev + 1, 2.8, 100, 0.0), 0.000001)
    }

    @Test fun roundingAndRange() {
        assertEquals(1.0 / 125, ExposureMath.nearestShutter(1.0 / 123), 0.000001)
        assertFalse(ExposureMath.outsideShutterRange(30.0))
        assertFalse(ExposureMath.outsideShutterRange(1.0 / 8000))
        assertTrue(ExposureMath.outsideShutterRange(31.0))
        assertTrue(ExposureMath.outsideShutterRange(1.0 / 9000))
        assertEquals("1/125 s", ExposureMath.formatShutter(1.0 / 125))
        assertEquals("30 s", ExposureMath.formatShutter(30.0))
    }

    @Test fun apertureRecommendationRoundTrip() {
        for (iso in ExposureMath.isoValues) {
            for (seconds in ExposureMath.shutterSeconds) {
                for (aperture in ExposureMath.apertureValues) {
                    val ev = ExposureMath.ev100(aperture, seconds, iso)
                    val result = ExposureMath.recommendAperture(ev, iso, seconds, 0.0)
                    assertEquals(aperture, ExposureMath.nearestAperture(result), 0.000001)
                }
            }
        }
    }

    @Test fun positiveCompensationOpensTheAperture() {
        val aperture = ExposureMath.recommendAperture(10.0, 100, 1.0 / 125, 0.0)
        assertEquals(aperture / kotlin.math.sqrt(2.0),
            ExposureMath.recommendAperture(10.0, 100, 1.0 / 125, 1.0), 0.000001)
        assertEquals(aperture * kotlin.math.sqrt(2.0),
            ExposureMath.recommendAperture(11.0, 100, 1.0 / 125, 0.0), 0.000001)
    }

    @Test fun apertureRoundingAndRange() {
        assertEquals(2.8, ExposureMath.nearestAperture(2.9), 0.000001)
        assertEquals(11.0, ExposureMath.nearestAperture(10.5), 0.000001)
        assertFalse(ExposureMath.outsideApertureRange(1.0))
        assertFalse(ExposureMath.outsideApertureRange(22.0))
        assertTrue(ExposureMath.outsideApertureRange(0.9))
        assertTrue(ExposureMath.outsideApertureRange(23.0))
        assertEquals("f/2.8", ExposureMath.formatAperture(2.8))
        assertEquals("f/16", ExposureMath.formatAperture(16.0))
    }

    @Test fun invalidInputsAreRejected() {
        val invalid = listOf<() -> Unit>(
            { ExposureMath.ev100(0.0, 0.01, 100) },
            { ExposureMath.ev100(2.8, -1.0, 100) },
            { ExposureMath.ev100(2.8, 0.01, 0) },
            { ExposureMath.ev100(Double.NaN, 0.01, 100) },
            { ExposureMath.recommendSeconds(Double.POSITIVE_INFINITY, 2.8, 100, 0.0) },
            { ExposureMath.recommendSeconds(10.0, 2.8, 100, Double.NaN) },
            { ExposureMath.recommendSeconds(-2000.0, 2.8, 100, 0.0) },
            { ExposureMath.nearestShutter(0.0) },
            { ExposureMath.recommendAperture(Double.NaN, 100, 0.01, 0.0) },
            { ExposureMath.recommendAperture(10.0, 100, 0.0, 0.0) },
            { ExposureMath.recommendAperture(10.0, 0, 0.01, 0.0) },
            { ExposureMath.nearestAperture(0.0) }
        )
        invalid.forEach { operation ->
            var rejected = false
            try { operation() } catch (_: IllegalArgumentException) { rejected = true }
            assertTrue("Invalid exposure must be rejected", rejected)
        }
    }
}
