package com.example.rokidev

/**
 * Row heights as fractions of the safe content box (after the waveguide inset).
 * The rows sit at the bottom of the frame; whatever is left above them stays
 * empty. Fractions are chosen so a 480×640 frame fits every row without clipping.
 */
internal object HudTypeScale {
    const val CHIP = 0.13f
    const val ADVICE = 0.17f
    const val ADJUST = 0.13f
    const val STATUS = 0.07f
    const val HINT = 0.07f
    const val TEXT_IN_ROW = 0.74f
    const val CHIP_LABEL = 0.30f
    const val CHIP_VALUE = 0.42f
    const val FOCUS_STROKE = 0.020f
    const val ADJUST_STROKE = 0.026f
    const val IDLE_STROKE = 0.003f
    const val CHIP_COUNT = 7

    /** The readout row is always present; the other two come and go. */
    fun fixedFraction(adjust: Boolean, status: Boolean): Float {
        var sum = CHIP + ADVICE
        if (adjust) sum += ADJUST
        if (status) sum += STATUS
        return sum
    }

    fun freeFraction(adjust: Boolean, status: Boolean): Float =
        1f - fixedFraction(adjust, status)
}
