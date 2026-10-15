package org.foyue.lotus.core

import android.view.KeyEvent
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Lets one screen at a time claim the hardware volume keys, so recitation can be
 * counted without looking at the phone. The activity forwards key events here.
 */
class VolumeKeys {
    private var handler: (() -> Unit)? = null

    fun claim(onPress: () -> Unit) {
        handler = onPress
    }

    fun release(onPress: () -> Unit) {
        if (handler === onPress) handler = null
    }

    /** Returns true when the event was consumed. */
    fun dispatch(event: KeyEvent): Boolean {
        val h = handler ?: return false
        if (event.keyCode != KeyEvent.KEYCODE_VOLUME_UP && event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        // Count on the first down only; swallow repeats and the release so volume does not change.
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) h()
        return true
    }
}

val LocalVolumeKeys = staticCompositionLocalOf { VolumeKeys() }
