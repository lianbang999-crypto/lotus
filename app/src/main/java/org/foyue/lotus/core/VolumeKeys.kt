package org.foyue.lotus.core

import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Lets one screen at a time claim the hardware volume keys, and a Bluetooth ring's or clicker's keys
 * ([keyUp]), so recitation can be counted without looking at the phone. The activity forwards key events here.
 */
class VolumeKeys {
    private var handler: ((up: Boolean) -> Unit)? = null
    private var owner: Any? = null

    fun claim(onPress: () -> Unit) {
        owner = onPress
        handler = { onPress() }
    }

    /** For turning pages: [onPress] is told which key, up or down. */
    fun claimPaging(onPress: (up: Boolean) -> Unit) {
        owner = onPress
        handler = onPress
    }

    fun release(onPress: Any) {
        if (owner === onPress) {
            owner = null
            handler = null
        }
    }

    /** Returns true when the event was consumed. */
    fun dispatch(event: KeyEvent): Boolean {
        val h = handler ?: return false
        val up = keyUp(event.keyCode, fromKeyboard = event.device?.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC) ?: return false
        // Count on the first down only; swallow repeats and the release so volume does not change.
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) h(up)
        return true
    }
}

/**
 * Whether [keyCode] is a press this page takes, and if so whether it is the "up" one (back a page, for the reader).
 * The volume and page keys always are. A Bluetooth counting ring or a foot pedal may send an arrow, enter or space
 * key instead; those are taken only when they do not come from a typing keyboard, whose enter, space and arrows
 * move through the page's buttons for those who use one.
 */
fun keyUp(keyCode: Int, fromKeyboard: Boolean): Boolean? = when (keyCode) {
    // Page keys move no focus, so they count from anything: many presentation clickers say they are a whole keyboard.
    KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_PAGE_UP -> true
    KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> false
    else -> if (fromKeyboard) null else when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT -> true
        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_SPACE,
        KeyEvent.KEYCODE_CAMERA,
        -> false
        else -> null
    }
}

val LocalVolumeKeys = staticCompositionLocalOf { VolumeKeys() }
