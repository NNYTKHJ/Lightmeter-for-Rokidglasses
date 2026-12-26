package com.example.rokidev

import android.view.KeyEvent

/**
 * TouchPad input as YodaOS-Sprite reports it to a bare app:
 *
 * - single tap: `KEYCODE_ENTER` on key up;
 * - double tap: `KEYCODE_BACK`, which the Activity handles by finishing itself;
 * - long press: [LONG_PRESS_KEY] plus the [AI_START] broadcast, which starts the
 *   system assistant unless the app aborts it;
 * - one-finger swipe: two key presses in a row, at most [SWIPE_SEQUENCE_MS] apart;
 * - two-finger swipe: a broadcast, see [twoFingerDelta].
 *
 * The temple button is left to the system on purpose: its click takes a photo and
 * its long press starts the power-off flow.
 */
internal object GlassKeyMap {
    const val SWIPE_SEQUENCE_MS = 500L

    const val FORWARD_FIRST = KeyEvent.KEYCODE_DPAD_RIGHT
    const val FORWARD_SECOND = KeyEvent.KEYCODE_DPAD_DOWN
    const val BACK_FIRST = KeyEvent.KEYCODE_DPAD_LEFT
    const val BACK_SECOND = KeyEvent.KEYCODE_DPAD_UP

    val swipeKeys: Set<Int> = setOf(FORWARD_FIRST, FORWARD_SECOND, BACK_FIRST, BACK_SECOND)

    val tapKeys: Set<Int> = setOf(
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER
    )

    const val LONG_PRESS_KEY = KeyEvent.KEYCODE_PROG_BLUE

    const val AI_START = "com.android.action.ACTION_AI_START"
    const val TWO_FINGER_SWIPE_FORWARD = "com.android.action.ACTION_TWO_FINGER_SWIPE_FORWARD"
    const val TWO_FINGER_SWIPE_BACK = "com.android.action.ACTION_TWO_FINGER_SWIPE_BACK"

    /** Broadcasts the app listens for. Temple-button broadcasts are deliberately absent. */
    val broadcasts: List<String> = listOf(AI_START, TWO_FINGER_SWIPE_FORWARD, TWO_FINGER_SWIPE_BACK)

    /**
     * Receiver priority for those broadcasts, as in Rokid's own sample. The system
     * starts the assistant from a receiver of [AI_START] too; an ordered broadcast
     * calls receivers highest priority first, so the app must outrank it to abort.
     */
    const val RECEIVER_PRIORITY = 100

    /** +1 for a two-finger forward swipe, -1 for back, null for any other broadcast. */
    fun twoFingerDelta(action: String?): Int? = when (action) {
        TWO_FINGER_SWIPE_FORWARD -> 1
        TWO_FINGER_SWIPE_BACK -> -1
        else -> null
    }

    fun isTapKey(keyCode: Int): Boolean = keyCode in tapKeys
}

/**
 * Turns the key sequence of a one-finger swipe into single steps.
 *
 * A forward swipe arrives as FORWARD_FIRST then FORWARD_SECOND; a back swipe as
 * BACK_FIRST then BACK_SECOND. The first key is consumed so it never leaks into
 * focus navigation, and the step fires when the second key lands. If the second key
 * does not follow, [flush] still counts the first key as one swipe, which keeps a
 * plain arrow key (emulator, phone d-pad) working.
 */
internal class SwipeDetector(private val onSwipe: (Int) -> Unit) {
    /** 0 when idle, otherwise the direction of the first key still waiting for its pair. */
    private var pending = 0

    val waiting: Boolean get() = pending != 0

    /** Call for each ACTION_DOWN. Returns true when the key belongs to a swipe. */
    fun onKeyDown(keyCode: Int): Boolean {
        if (keyCode !in GlassKeyMap.swipeKeys) return false
        val first = when (keyCode) {
            GlassKeyMap.FORWARD_FIRST -> 1
            GlassKeyMap.BACK_FIRST -> -1
            else -> 0
        }
        if (first != 0) {
            // Two first keys without their pairs are two swipes, as on a plain arrow key.
            if (pending != 0) fire(pending)
            pending = first
        } else if (pending != 0) {
            fire(pending)
        } else {
            // A second key on its own: later firmware reports the swipe with it alone.
            onSwipe(if (keyCode == GlassKeyMap.FORWARD_SECOND) 1 else -1)
        }
        return true
    }

    /** Call when no second key followed within [GlassKeyMap.SWIPE_SEQUENCE_MS]. */
    fun flush() {
        if (pending != 0) fire(pending)
    }

    private fun fire(delta: Int) {
        pending = 0
        onSwipe(delta)
    }
}

/**
 * Leading-edge debounce for touch-screen swipes, which arrive as a stream of moves
 * rather than discrete key presses.
 */
internal class StripDebounce(private val windowMs: Long = 160L) {
    private var lastEvent = Long.MIN_VALUE / 4

    fun accept(nowMs: Long): Boolean {
        val inBurst = nowMs - lastEvent < windowMs
        lastEvent = nowMs
        return !inBurst
    }
}
