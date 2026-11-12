package org.foyue.lotus.core

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VolumeKeysTest {
    @Test
    fun theVolumeKeysTurnTheReadersPagesButNeverCount() {
        assertEquals(true, keyUp(KeyEvent.KEYCODE_VOLUME_UP, fromKeyboard = false, volume = true))
        assertEquals(false, keyUp(KeyEvent.KEYCODE_VOLUME_DOWN, fromKeyboard = true, volume = true))
        assertNull(keyUp(KeyEvent.KEYCODE_VOLUME_UP, fromKeyboard = false))
        assertNull(keyUp(KeyEvent.KEYCODE_VOLUME_DOWN, fromKeyboard = false))
    }

    @Test
    fun aRingOrClickerCountsButATypingKeyboardStillMovesThroughThePage() {
        assertEquals(false, keyUp(KeyEvent.KEYCODE_PAGE_DOWN, fromKeyboard = false))
        assertEquals(true, keyUp(KeyEvent.KEYCODE_PAGE_UP, fromKeyboard = false))
        assertEquals(false, keyUp(KeyEvent.KEYCODE_ENTER, fromKeyboard = false))
        assertEquals(false, keyUp(KeyEvent.KEYCODE_CAMERA, fromKeyboard = false))
        assertNull(keyUp(KeyEvent.KEYCODE_ENTER, fromKeyboard = true))
        assertNull(keyUp(KeyEvent.KEYCODE_DPAD_RIGHT, fromKeyboard = true))
        assertNull(keyUp(KeyEvent.KEYCODE_A, fromKeyboard = false))
        // A clicker that says it is a whole keyboard still turns, and counts, with its page keys.
        assertEquals(false, keyUp(KeyEvent.KEYCODE_PAGE_DOWN, fromKeyboard = true))
    }
}
