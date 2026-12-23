package com.example.rokidev

import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MonochromeHudThemeTest {
    @Test fun glassHollowGlyphsSitInsideTheWaveguide() {
        val glass = MonochromeHudTheme.glass()
        val phone = MonochromeHudTheme.phone()
        assertEquals(Color.WHITE, glass.textColor)
        assertEquals(Color.BLACK, glass.hollowFill)
        assertEquals(Color.BLACK, glass.windowColor)
        assertEquals(Color.WHITE, glass.highlightFill)
        assertTrue("The design guide reserves no left or right margin", glass.safeHorizontalFraction == 0f)
        assertTrue(glass.safeVerticalFraction > phone.safeVerticalFraction)
        assertEquals(Color.WHITE, glass.ringColor(focused = true))
        assertEquals(255, glass.ringColor(focused = true) ushr 24)
        assertTrue(glass.ringColor(focused = false) ushr 24 <= 80)
        assertTrue(glass.ringColor(focused = false) != glass.ringColor(focused = true))
        assertTrue("The smallest text still gets a visible outline", glass.strokePx(12f) >= 1.5f)
        assertTrue("Chip labels stay fine enough to keep their gaps", glass.strokePx(20f) < 2.0f)
        assertEquals("Large digits stop growing their outline", 3f, glass.strokePx(45f), 0f)
        assertEquals(3f, glass.strokePx(300f), 0f)
    }
}
