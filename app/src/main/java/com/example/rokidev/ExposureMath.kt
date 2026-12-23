package com.example.rokidev

import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow

object ExposureMath {
    val isoValues = intArrayOf(25, 50, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800,
        1000, 1250, 1600, 2000, 2500, 3200, 4000, 5000, 6400)
    val shutterSeconds = doubleArrayOf(30.0, 25.0, 20.0, 15.0, 13.0, 10.0, 8.0, 6.0, 5.0,
        4.0, 3.2, 2.5, 2.0, 1.6, 1.3, 1.0, 0.8, 0.6, 0.5, 0.4, 0.3,
        1.0 / 4, 1.0 / 5, 1.0 / 6, 1.0 / 8, 1.0 / 10, 1.0 / 13, 1.0 / 15,
        1.0 / 20, 1.0 / 25, 1.0 / 30, 1.0 / 40, 1.0 / 50, 1.0 / 60, 1.0 / 80,
        1.0 / 100, 1.0 / 125, 1.0 / 160, 1.0 / 200, 1.0 / 250, 1.0 / 320,
        1.0 / 400, 1.0 / 500, 1.0 / 640, 1.0 / 800, 1.0 / 1000, 1.0 / 1250,
        1.0 / 1600, 1.0 / 2000, 1.0 / 2500, 1.0 / 3200, 1.0 / 4000, 1.0 / 5000,
        1.0 / 6400, 1.0 / 8000)

    /** Standard third-stop f-numbers, widest first. */
    val apertureValues = doubleArrayOf(1.0, 1.1, 1.2, 1.3, 1.4, 1.5, 1.6, 1.8, 2.0, 2.2, 2.5,
        2.8, 3.2, 3.5, 4.0, 4.5, 5.0, 5.6, 6.3, 7.1, 8.0, 9.0, 10.0, 11.0, 13.0, 14.0, 16.0,
        18.0, 20.0, 22.0)

    fun ev100(aperture: Double, seconds: Double, iso: Int): Double {
        require(aperture.isFinite() && aperture > 0)
        require(seconds.isFinite() && seconds > 0)
        require(iso > 0)
        return 2 * log2(aperture) - log2(seconds) - log2(iso / 100.0)
    }

    fun recommendSeconds(ev100: Double, aperture: Double, iso: Int, compensation: Double): Double {
        require(ev100.isFinite() && compensation.isFinite())
        require(aperture.isFinite() && aperture > 0 && iso > 0)
        val seconds = aperture * aperture * 100 / iso * 2.0.pow(compensation - ev100)
        require(seconds.isFinite() && seconds > 0)
        return seconds
    }

    fun nearestShutter(seconds: Double): Double {
        require(seconds.isFinite() && seconds > 0)
        return shutterSeconds.minBy { abs(ln(it / seconds)) }
    }

    fun outsideShutterRange(seconds: Double): Boolean =
        seconds < shutterSeconds.last() || seconds > shutterSeconds.first()

    /** Shutter priority: the f-number that exposes correctly at [seconds] and [iso]. */
    fun recommendAperture(ev100: Double, iso: Int, seconds: Double, compensation: Double): Double {
        require(ev100.isFinite() && compensation.isFinite())
        require(seconds.isFinite() && seconds > 0 && iso > 0)
        val aperture = kotlin.math.sqrt(seconds * iso / 100.0 * 2.0.pow(ev100 - compensation))
        require(aperture.isFinite() && aperture > 0)
        return aperture
    }

    fun nearestAperture(aperture: Double): Double {
        require(aperture.isFinite() && aperture > 0)
        return apertureValues.minBy { abs(ln(it / aperture)) }
    }

    fun outsideApertureRange(aperture: Double): Boolean =
        aperture < apertureValues.first() || aperture > apertureValues.last()

    fun formatAperture(aperture: Double): String {
        require(aperture.isFinite() && aperture > 0)
        return if (aperture < 10.0) String.format(Locale.US, "f/%.1f", aperture)
        else String.format(Locale.US, "f/%.0f", aperture)
    }

    /** [compact] drops the unit so the value fits a chip: `1/125`, `2.5"`. */
    fun formatShutter(seconds: Double, compact: Boolean = false): String {
        require(seconds.isFinite() && seconds > 0)
        if (seconds < 0.3) return String.format(Locale.US, if (compact) "1/%.0f" else "1/%.0f s", 1 / seconds)
        val text = String.format(Locale.US, "%.2f", seconds).replace(".00", "")
        return if (compact) text + "\"" else text + " s"
    }
}
