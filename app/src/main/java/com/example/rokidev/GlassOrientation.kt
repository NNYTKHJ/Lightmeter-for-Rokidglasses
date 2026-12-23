package com.example.rokidev

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build

/**
 * Phones and emulators stay in landscape so the 1280×720 layout is unchanged.
 *
 * Rokid Glass panels are landscape-first, but forcing [ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE]
 * leaves the wearer looking at a picture that still needs a quarter-turn counterclockwise.
 * [ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE] is 180° from landscape, so it cannot
 * correct a 90° error. On both natural-portrait and natural-landscape devices (with the
 * platform default `config_reverseDefaultRotation=false`), portrait is that 90° CCW step:
 * natural portrait moves ROTATION_90 → ROTATION_0, and natural landscape moves
 * ROTATION_0 → ROTATION_270.
 *
 * The whole window, including dialogs, follows the activity orientation. A root-view
 * transform would leave [android.app.AlertDialog] sideways.
 */
internal enum class OrientationPref {
    AUTO, PORTRAIT, REVERSE_PORTRAIT, LANDSCAPE;

    fun next(): OrientationPref {
        val all = values()
        return all[(ordinal + 1) % all.size]
    }

    companion object {
        fun fromStored(value: String?): OrientationPref =
            values().firstOrNull { it.name == value } ?: AUTO
    }
}

internal object GlassOrientation {
    fun isRokidGlass(identity: Iterable<String?>): Boolean =
        identity.any { it?.contains("rokid", ignoreCase = true) == true }

    /**
     * Fallback for a release build on firmware whose Build fields never say "rokid":
     * the glasses panel is exactly 480×640, which no common phone or tablet uses.
     */
    fun isGlassesDisplay(widthPx: Int, heightPx: Int): Boolean =
        minOf(widthPx, heightPx) == 480 && maxOf(widthPx, heightPx) == 640

    fun activityOrientation(rokidGlass: Boolean): Int =
        if (rokidGlass) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE

    fun resolve(rokidGlass: Boolean, pref: OrientationPref): Int = when (pref) {
        OrientationPref.AUTO -> activityOrientation(rokidGlass)
        OrientationPref.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        OrientationPref.REVERSE_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
        OrientationPref.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
    }

    fun deviceIdentity(): List<String?> = listOf(
        Build.MANUFACTURER,
        Build.BRAND,
        Build.MODEL,
        Build.DEVICE,
        Build.PRODUCT,
        Build.HARDWARE,
        Build.FINGERPRINT
    )

    /**
     * Locks the activity, then reports whether the current configuration already matches.
     * A false result means a restart is in flight, or the firmware ignored the request.
     * [forceGlass] lets a debug build take the glasses path on an emulator.
     */
    fun apply(
        activity: Activity,
        pref: OrientationPref = OrientationPref.AUTO,
        forceGlass: Boolean = false
    ): Boolean {
        val glass = forceGlass || isRokidGlass(deviceIdentity())
        val desired = resolve(glass, pref)
        if (activity.requestedOrientation != desired) activity.requestedOrientation = desired
        val orientation = activity.resources.configuration.orientation
        val portrait = desired == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT ||
            desired == ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
        return if (portrait) orientation == Configuration.ORIENTATION_PORTRAIT
        else orientation == Configuration.ORIENTATION_LANDSCAPE
    }
}
