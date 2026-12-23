package com.example.rokidev

import android.graphics.Color

/**
 * Colors and waveguide insets for the monochrome HUD. Everything is drawn as a white
 * outline over the opaque black window, so the wearer sees the scene through the glyphs.
 * The only solid shape is the highlighted priority chip. Phone values are a debug
 * convenience with a smaller inset.
 */
internal data class HudTheme(
    val textColor: Int,
    val hollowFill: Int,
    val windowColor: Int,
    val highlightFill: Int,
    val focusStrokeAlpha: Int,
    val idleStrokeAlpha: Int,
    val strokeFraction: Float,
    val minStrokePx: Float,
    val maxStrokePx: Float,
    val safeHorizontalFraction: Float,
    val safeVerticalFraction: Float
) {
    fun ringColor(focused: Boolean): Int {
        val alpha = if (focused) focusStrokeAlpha else idleStrokeAlpha
        return (alpha shl 24) or (textColor and 0x00FFFFFF)
    }

    /**
     * Visible outline width for text of [textPx]. It follows the type size for small
     * text but stops growing, so large digits keep the gaps between their strokes.
     */
    fun strokePx(textPx: Float): Float =
        (textPx * strokeFraction).coerceIn(minStrokePx, maxStrokePx)
}

internal object MonochromeHudTheme {
    fun forDevice(glass: Boolean): HudTheme = if (glass) glass() else phone()

    /** The design guide only reserves 80 px at the top and bottom; the full width is usable. */
    fun glass(): HudTheme = HudTheme(
        textColor = Color.WHITE,
        hollowFill = Color.BLACK,
        windowColor = Color.BLACK,
        highlightFill = Color.WHITE,
        focusStrokeAlpha = 255,
        idleStrokeAlpha = 72,
        strokeFraction = 0.09f,
        minStrokePx = 1.5f,
        maxStrokePx = 3f,
        safeHorizontalFraction = 0f,
        safeVerticalFraction = 0.10f
    )

    fun phone(): HudTheme = glass().copy(
        safeHorizontalFraction = 0.02f,
        safeVerticalFraction = 0.02f
    )
}
