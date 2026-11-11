package org.foyue.lotus.core

import android.view.KeyEvent
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Lets one screen at a time claim the hardware volume keys, so recitation can be
 * counted without looking at the phone. The activity forwards key events here.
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
        if (event.keyCode != KeyEvent.KEYCODE_VOLUME_UP && event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        // Count on the first down only; swallow repeats and the release so volume does not change.
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) h(event.keyCode == KeyEvent.KEYCODE_VOLUME_UP)
        return true
    }
}

val LocalVolumeKeys = staticCompositionLocalOf { VolumeKeys() }
