package com.example.rokidev

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.Gravity
import android.widget.TextView

/**
 * A hollow glyph: the outline is stroked at twice its visible width and then the
 * glyph is filled in the window color, which leaves a ring of half the stroke
 * outside the letterform and the scene showing through the middle. A blurred shadow
 * or a filled panel behind the text reads as fog on a monochrome panel.
 */
internal class OutlineTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : TextView(context, attrs) {
    var strokeColor: Int = Color.WHITE
    var fillColor: Int = Color.BLACK
    var strokeWidthPx: Float = 0f
    /**
     * Multiplier on the outline width for this view. Dense CJK text needs a lighter
     * ring than digits, otherwise neighbouring strokes of a character join up.
     */
    var strokeWeight: Float = 1f

    init {
        setTextColor(Color.WHITE)
        includeFontPadding = false
    }

    override fun onDraw(canvas: Canvas) {
        val textLayout = layout
        if (textLayout == null || strokeWidthPx <= 0f) {
            super.onDraw(canvas)
            return
        }
        canvas.save()
        val extra = height - totalPaddingTop - totalPaddingBottom - textLayout.height
        val vertical = when (gravity and Gravity.VERTICAL_GRAVITY_MASK) {
            Gravity.CENTER_VERTICAL -> extra / 2
            Gravity.BOTTOM -> extra
            else -> 0
        }
        canvas.translate(totalPaddingLeft.toFloat(), (totalPaddingTop + vertical).toFloat())
        paint.style = Paint.Style.FILL_AND_STROKE
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeWidth = strokeWidthPx
        paint.color = strokeColor
        textLayout.draw(canvas)
        paint.style = Paint.Style.FILL
        paint.color = fillColor
        textLayout.draw(canvas)
        canvas.restore()
    }
}
