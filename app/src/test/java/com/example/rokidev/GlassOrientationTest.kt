package com.example.rokidev

import android.content.pm.ActivityInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassOrientationTest {
    @Test fun phoneAndEmulatorStayLandscape() {
        assertFalse(GlassOrientation.isRokidGlass(listOf("Google", "google", "sdk_gphone64_arm64", "emu64a")))
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
            GlassOrientation.activityOrientation(rokidGlass = false)
        )
    }

    @Test fun rokidIdentityRequestsPortrait() {
        listOf(
            listOf("Rokid", "Rokid", "Glass 2"),
            listOf("amlogic", "Rokid", "RG-glass"),
            listOf(null, null, "rokid glass 2"),
            listOf("unknown", "generic", "product", "ROKID")
        ).forEach { identity ->
            assertTrue(identity.toString(), GlassOrientation.isRokidGlass(identity))
        }
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
            GlassOrientation.activityOrientation(rokidGlass = true)
        )
    }

    @Test fun blankIdentityIsNotGlass() {
        assertFalse(GlassOrientation.isRokidGlass(listOf(null, "", "  ")))
    }

    @Test fun glassesPanelSizeIsEnoughWhenIdentitySaysNothing() {
        assertTrue(GlassOrientation.isGlassesDisplay(480, 640))
        assertTrue(GlassOrientation.isGlassesDisplay(640, 480))
        assertFalse(GlassOrientation.isGlassesDisplay(1080, 1920))
        assertFalse(GlassOrientation.isGlassesDisplay(720, 1280))
        assertFalse(GlassOrientation.isGlassesDisplay(480, 800))
        assertFalse(GlassOrientation.isGlassesDisplay(480, 320))
    }

    @Test fun orientationPrefOverridesTheAutomaticChoice() {
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
            GlassOrientation.resolve(rokidGlass = true, OrientationPref.AUTO)
        )
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
            GlassOrientation.resolve(rokidGlass = false, OrientationPref.AUTO)
        )
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT,
            GlassOrientation.resolve(rokidGlass = false, OrientationPref.REVERSE_PORTRAIT)
        )
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
            GlassOrientation.resolve(rokidGlass = true, OrientationPref.LANDSCAPE)
        )
        assertEquals(OrientationPref.PORTRAIT, OrientationPref.AUTO.next())
        assertEquals(OrientationPref.AUTO, OrientationPref.LANDSCAPE.next())
        assertEquals(OrientationPref.AUTO, OrientationPref.fromStored(null))
        assertEquals(OrientationPref.AUTO, OrientationPref.fromStored("sideways"))
        assertEquals(OrientationPref.LANDSCAPE, OrientationPref.fromStored("LANDSCAPE"))
    }
}
