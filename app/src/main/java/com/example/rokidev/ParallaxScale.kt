package com.example.rokidev

import kotlin.math.min
import kotlin.math.tan

/**
 * Where a target has to sit in the frame for the spot meter to land on it.
 *
 * The metering lens is not behind the display: it sits on the left temple, to the
 * left of and above the left display centre. A near target on the lens's axis is
 * therefore seen to the upper left of where the display centre points, and the
 * nearer it is, the further out it sits. The scale is drawn on the HUD so the
 * wearer can line a target up with the distance they are working at.
 *
 * Everything is expressed on the 480×640 glasses frame and scaled uniformly for
 * other sizes by [scaleFor], so the ruler keeps its proportions on a phone.
 */
internal object ParallaxScale {
    // Calibration constants. The two offsets are measured on the glasses; the two
    // angles come from the official 30° diagonal (18.3° across, 24.2° tall).
    // Adjust these four numbers after a real-device calibration; nothing else moves.
    /** The metering lens is this far left of the left display centre. */
    const val CAMERA_LEFT_CM = 3.5f
    /** The metering lens is this far above the left display centre. */
    const val CAMERA_UP_CM = 1.5f
    /** Half the horizontal display angle, in degrees. */
    const val HALF_HORIZONTAL_DEGREES = 9.13f
    /** Half the vertical display angle, in degrees. */
    const val HALF_VERTICAL_DEGREES = 12.1f

    const val REFERENCE_WIDTH = 480f
    const val REFERENCE_HEIGHT = 640f

    private const val DEGREES_TO_RADIANS = (Math.PI / 180.0).toFloat()

    /** How far left of centre a target 1 m away sits, in reference pixels (≈ 52.2). */
    val reachX: Float = CAMERA_LEFT_CM / 100f / tan(HALF_HORIZONTAL_DEGREES * DEGREES_TO_RADIANS) *
        (REFERENCE_WIDTH / 2f)

    /** How far above centre a target 1 m away sits, in reference pixels (≈ 22.4). */
    val reachY: Float = CAMERA_UP_CM / 100f / tan(HALF_VERTICAL_DEGREES * DEGREES_TO_RADIANS) *
        (REFERENCE_HEIGHT / 2f)

    /** Ticks with a distance label. */
    val NUMBERED_METRES = listOf(0.3f, 0.5f, 1.0f)

    /** Ticks without a label, between the numbered ones. */
    val PLAIN_METRES = listOf(0.4f, 0.75f, 1.5f)

    /** Everything from here to infinity lands on the centre dot. */
    const val FAR_METRES = 3f
    const val FAR_LABEL = "3~∞"

    /** Nearest distance that still has a tick; the connecting line ends on it. */
    const val NEAREST_METRES = 0.3f

    // Sizes in reference pixels.
    const val LINE_WIDTH = 2f
    const val DASH_LENGTH = 4f
    const val LONG_TICK = 16f
    const val SHORT_TICK = 8f
    const val TEXT_SIZE = 16f
    /** Baseline offset above a long tick for its label. */
    const val LABEL_RISE = 20f
    const val DOT_RADIUS = 2.5f
    /** The far label starts this far right of the dot. */
    const val FAR_LABEL_DX = 11f
    const val FAR_LABEL_DY = 5.5f

    data class Point(val x: Float, val y: Float)

    fun centreX(): Float = REFERENCE_WIDTH / 2f

    fun centreY(): Float = REFERENCE_HEIGHT / 2f

    /** Aim point for a target [metres] away: left of centre, higher the nearer it is. */
    fun x(metres: Float): Float = centreX() - reachX / metres

    fun y(metres: Float): Float = centreY() - reachY / metres

    fun point(metres: Float): Point = Point(x(metres), y(metres))

    /** Uniform factor that fits the reference frame into a [width] × [height] view. */
    fun scaleFor(width: Int, height: Int): Float =
        if (width <= 0 || height <= 0) 0f else min(width / REFERENCE_WIDTH, height / REFERENCE_HEIGHT)

    /** The reference ruler drawn in the middle of a [width] × [height] view, scaled to fit. */
    fun layout(width: Int, height: Int): Layout {
        val scale = scaleFor(width, height)
        val dx = width / 2f
        val dy = height / 2f
        fun map(p: Point) = Point(dx + (p.x - centreX()) * scale, dy + (p.y - centreY()) * scale)
        return Layout(
            scale = scale,
            centre = Point(dx, dy),
            nearest = map(point(NEAREST_METRES)),
            numbered = NUMBERED_METRES.map { map(point(it)) },
            plain = PLAIN_METRES.map { map(point(it)) }
        )
    }

    /** The scale's points in view coordinates, ready to draw. */
    data class Layout(
        val scale: Float,
        val centre: Point,
        val nearest: Point,
        val numbered: List<Point>,
        val plain: List<Point>
    )
}
