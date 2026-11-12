package org.foyue.lotus.core

import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Lets one screen at a time claim a Bluetooth ring's or clicker's keys ([keyUp]), so recitation can be counted
 * without looking at the phone, and the reader the volume keys too, to turn its pages. The volume keys never count:
 * on the counter they set the volume, as anywhere else. The activity forwards key events here.
 */
class VolumeKeys {
    private var handler: ((up: Boolean) -> Unit)? = null
    private var owner: Any? = null
    private var volume = false

    /** For counting: a ring's or clicker's keys, never the volume keys. */
    fun claim(onPress: () -> Unit) {
        owner = onPress
        handler = { onPress() }
        volume = false
    }

    /** For turning pages: [onPress] is told which key, up or down; the volume keys turn them too. */
    fun claimPaging(onPress: (up: Boolean) -> Unit) {
        owner = onPress
        handler = onPress
        volume = true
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
        val up = keyUp(event.keyCode, fromKeyboard = event.device?.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC, volume = volume) ?: return false
        // Count on the first down only; swallow repeats and the release so volume does not change.
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) h(up)
        return true
    }
}

/**
 * Whether [keyCode] is a press this page takes, and if so whether it is the "up" one (back a page, for the reader).
 * The page keys always are, and the volume keys when [volume] (the reader's pages, never the counter). A Bluetooth counting ring or a foot pedal may send an arrow, enter or space
 * key instead; those are taken only when they do not come from a typing keyboard, whose enter, space and arrows
 * move through the page's buttons for those who use one.
 */
fun keyUp(keyCode: Int, fromKeyboard: Boolean, volume: Boolean = false): Boolean? = when (keyCode) {
    KeyEvent.KEYCODE_VOLUME_UP -> if (volume) true else null
    KeyEvent.KEYCODE_VOLUME_DOWN -> if (volume) false else null
    // Page keys move no focus, so they count from anything: many presentation clickers say they are a whole keyboard.
    KeyEvent.KEYCODE_PAGE_UP -> true
    KeyEvent.KEYCODE_PAGE_DOWN -> false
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
