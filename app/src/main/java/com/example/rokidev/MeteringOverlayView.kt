package com.example.rokidev

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import java.util.Locale

/**
 * Draws what helps aim the meter: the parallax scale in spot mode, a dashed 4:3
 * reference frame in average mode, nothing in average mode without the frame.
 * Like the rest of the HUD, lines are white and text is hollow.
 *
 * It sits over the readout rows, so the frame's bottom edge is given as
 * [readoutBottom] (the bottom of the readout row in this view's coordinates)
 * rather than guessed from the view height.
 */
internal class MeteringOverlayView(context: Context) : View(context) {
    enum class Shape { SCALE, FRAME, NONE }

    var theme: HudTheme = MonochromeHudTheme.glass()
        set(value) {
            field = value
            textPaint.color = value.textColor
            invalidate()
        }

    var mode: MeteringMode = MeteringMode.SPOT
        set(value) {
            field = value
            invalidate()
        }

    /** Bottom of the readout row in this view's coordinates; the frame ends just above it. */
    var readoutBottom: Int = 0
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    /** The frame drawn by the last pass, for layout checks. */
    var lastFrame: RectF? = null
        private set

    /** The scale drawn by the last pass, for layout checks. */
    var lastScale: ParallaxScale.Layout? = null
        private set

    val shape: Shape get() = when (mode) {
        MeteringMode.SPOT -> Shape.SCALE
        MeteringMode.AVERAGE -> Shape.FRAME
        MeteringMode.AVERAGE_PLAIN -> Shape.NONE
    }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
        strokeCap = Paint.Cap.BUTT
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        isFakeBoldText = false
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        lastFrame = null
        lastScale = null
        when (shape) {
            Shape.SCALE -> drawScale(canvas)
            Shape.FRAME -> drawFrame(canvas)
            Shape.NONE -> Unit
        }
    }

    private fun drawScale(canvas: Canvas) {
        val layout = ParallaxScale.layout(width, height)
        if (layout.scale <= 0f) return
        val s = layout.scale
        lastScale = layout

        linePaint.strokeWidth = ParallaxScale.LINE_WIDTH * s
        linePaint.pathEffect = dashes(s)

        // Dashed line from the centre dot to the foot of the nearest tick.
        canvas.drawLine(layout.centre.x, layout.centre.y, layout.nearest.x, layout.nearest.y, linePaint)

        linePaint.pathEffect = null
        layout.numbered.forEachIndexed { index, p ->
            val length = ParallaxScale.LONG_TICK * s
            canvas.drawLine(p.x, p.y, p.x, p.y - length, linePaint)
            val label = String.format(Locale.US, "%.1f", ParallaxScale.NUMBERED_METRES[index])
            hollowText(canvas, label, p.x, p.y - ParallaxScale.LABEL_RISE * s)
        }
        layout.plain.forEach { p ->
            val length = ParallaxScale.SHORT_TICK * s
            canvas.drawLine(p.x, p.y, p.x, p.y - length, linePaint)
        }

        canvas.drawCircle(layout.centre.x, layout.centre.y, ParallaxScale.DOT_RADIUS * s, fillPaint)
        textPaint.textAlign = Paint.Align.LEFT
        hollowText(
            canvas, ParallaxScale.FAR_LABEL,
            layout.centre.x + ParallaxScale.FAR_LABEL_DX * s,
            layout.centre.y + ParallaxScale.FAR_LABEL_DY * s
        )
        textPaint.textAlign = Paint.Align.CENTER
    }

    /** A 4:3 dashed frame as wide as the view, ending just above the readout row. */
    private fun drawFrame(canvas: Canvas) {
        val s = ParallaxScale.scaleFor(width, height)
        if (s <= 0f) return
        val frameWidth = width.toFloat()
        val frameHeight = frameWidth * 3f / 4f
        val bottom = (readoutBottom.takeIf { it > 0 } ?: height).toFloat() - FRAME_GAP * s
        val top = (bottom - frameHeight).coerceAtLeast(0f)
        val frame = RectF(0f, top, frameWidth, bottom)
        lastFrame = frame

        linePaint.strokeWidth = ParallaxScale.LINE_WIDTH * s
        linePaint.pathEffect = dashes(s)
        canvas.drawRect(frame, linePaint)
        linePaint.pathEffect = null
    }

    private fun dashes(scale: Float) = DashPathEffect(
        floatArrayOf(ParallaxScale.DASH_LENGTH * scale, ParallaxScale.DASH_LENGTH * scale), 0f
    )

    /** Outline first at twice the visible width, then the window colour inside, as the chips do. */
    private fun hollowText(canvas: Canvas, text: String, x: Float, y: Float) {
        val size = ParallaxScale.TEXT_SIZE * (lastScale?.scale ?: ParallaxScale.scaleFor(width, height))
        textPaint.textSize = size
        textPaint.style = Paint.Style.FILL_AND_STROKE
        textPaint.strokeJoin = Paint.Join.ROUND
        textPaint.strokeWidth = theme.strokePx(size) * 2f
        textPaint.color = theme.textColor
        canvas.drawText(text, x, y, textPaint)
        textPaint.style = Paint.Style.FILL
        textPaint.color = theme.hollowFill
        canvas.drawText(text, x, y, textPaint)
    }

    private companion object {
        /** Clearance between the frame's bottom edge and the readout row, in reference pixels. */
        const val FRAME_GAP = 2f
    }
}
