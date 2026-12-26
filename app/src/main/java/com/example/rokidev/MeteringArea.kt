package com.example.rokidev

/**
 * The part of the camera frame the auto exposure weighs. Both shapes are centred
 * squares; the fractions are of the capture stream's width and height.
 */
internal object MeteringArea {
    /** Centre third: about 39° × 30° on the glasses' 109° lens. The long-standing default. */
    const val AVERAGE_FRACTION = 1.0f / 3.0f

    /** Centre tenth: about 6° × 5°. Small enough to single out a subject. */
    const val SPOT_FRACTION = 1.0f / 10.0f

    fun fraction(mode: MeteringMode): Float = if (mode == MeteringMode.SPOT) SPOT_FRACTION else AVERAGE_FRACTION

    /**
     * The centred rectangle for a [fraction] of a [width] × [height] frame. The
     * remainder is split evenly, so an odd pixel stays outside the rectangle.
     */
    fun centered(width: Int, height: Int, fraction: Float): Rect {
        require(width > 0 && height > 0) { "Frame must be positive: ${width}x$height" }
        val w = (width * fraction).toInt().coerceIn(1, width)
        val h = (height * fraction).toInt().coerceIn(1, height)
        return Rect((width - w) / 2, (height - h) / 2, w, h)
    }

    data class Rect(val left: Int, val top: Int, val width: Int, val height: Int)
}
