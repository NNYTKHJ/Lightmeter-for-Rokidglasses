package com.example.rokidev

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassKeyMapTest {
    private fun detector(steps: MutableList<Int>) = SwipeDetector { steps += it }

    @Test fun oneFingerSwipeIsTwoKeysAndCountsOnce() {
        val steps = mutableListOf<Int>()
        val detector = detector(steps)
        assertTrue(detector.onKeyDown(GlassKeyMap.FORWARD_FIRST))
        assertTrue(detector.onKeyDown(GlassKeyMap.FORWARD_SECOND))
        assertEquals(listOf(1), steps)
        assertFalse(detector.waiting)
        assertTrue(detector.onKeyDown(GlassKeyMap.BACK_FIRST))
        assertTrue(detector.onKeyDown(GlassKeyMap.BACK_SECOND))
        assertEquals(listOf(1, -1), steps)
    }

    @Test fun firstKeyWithoutItsPairStillCountsAsOneSwipe() {
        val steps = mutableListOf<Int>()
        val detector = detector(steps)
        assertTrue(detector.onKeyDown(GlassKeyMap.FORWARD_FIRST))
        assertTrue(detector.waiting)
        assertEquals(emptyList<Int>(), steps)
        detector.flush()
        assertEquals(listOf(1), steps)
        assertFalse(detector.waiting)
        detector.flush()
        assertEquals("Flushing twice must not add a step", listOf(1), steps)
    }

    @Test fun repeatedFirstKeysAreSeparateSwipes() {
        val steps = mutableListOf<Int>()
        val detector = detector(steps)
        detector.onKeyDown(GlassKeyMap.BACK_FIRST)
        detector.onKeyDown(GlassKeyMap.BACK_FIRST)
        assertEquals(listOf(-1), steps)
        detector.flush()
        assertEquals(listOf(-1, -1), steps)
    }

    @Test fun keysOutsideASwipeAreNotConsumed() {
        val detector = detector(mutableListOf())
        assertFalse(detector.onKeyDown(KeyEvent.KEYCODE_ENTER))
        assertFalse(detector.onKeyDown(KeyEvent.KEYCODE_BACK))
        assertFalse(detector.onKeyDown(KeyEvent.KEYCODE_VOLUME_UP))
        assertFalse(detector.waiting)
    }

    @Test fun tapLongPressAndDoubleTapHaveDistinctSignals() {
        assertTrue(GlassKeyMap.isTapKey(KeyEvent.KEYCODE_ENTER))
        assertTrue(GlassKeyMap.isTapKey(KeyEvent.KEYCODE_DPAD_CENTER))
        assertFalse(GlassKeyMap.isTapKey(KeyEvent.KEYCODE_BACK))
        assertFalse(GlassKeyMap.isTapKey(KeyEvent.KEYCODE_PROG_BLUE))
        assertEquals(KeyEvent.KEYCODE_PROG_BLUE, GlassKeyMap.LONG_PRESS_KEY)
        assertTrue(GlassKeyMap.SWIPE_SEQUENCE_MS <= 500L)
    }

    @Test fun onlyAssistantAndTwoFingerBroadcastsAreListenedTo() {
        assertEquals(
            listOf(GlassKeyMap.AI_START, GlassKeyMap.TWO_FINGER_SWIPE_FORWARD, GlassKeyMap.TWO_FINGER_SWIPE_BACK),
            GlassKeyMap.broadcasts
        )
        assertEquals(1, GlassKeyMap.twoFingerDelta("com.android.action.ACTION_TWO_FINGER_SWIPE_FORWARD"))
        assertEquals(-1, GlassKeyMap.twoFingerDelta("com.android.action.ACTION_TWO_FINGER_SWIPE_BACK"))
        assertNull(GlassKeyMap.twoFingerDelta("com.android.action.ACTION_SPRITE_BUTTON_CLICK"))
        assertNull(GlassKeyMap.twoFingerDelta("com.android.action.ACTION_SPRITE_BUTTON_LONG_PRESS"))
        // The app has to hear the assistant broadcast before the system does to abort it.
        assertTrue(GlassKeyMap.RECEIVER_PRIORITY > 0)
    }

    @Test fun burstOfTouchEventsCountsOnce() {
        val debounce = StripDebounce(100)
        assertTrue(debounce.accept(0))
        assertFalse(debounce.accept(40))
        assertFalse(debounce.accept(90))
        assertFalse(debounce.accept(180))
        assertTrue(debounce.accept(280))
    }
}
