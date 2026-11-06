package org.foyue.lotus.core

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import androidx.annotation.RawRes

/**
 * One short sound answering a touch, for those who turn it on: two beads meeting, a drop on the water, the wooden
 * fish, a bean in the bowl. It is only sound, and neither counts nor keeps anything.
 */
class TapSound(context: Context, @RawRes sound: Int) {
    private val pool = SoundPool.Builder()
        .setMaxStreams(3)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()
    private val loaded = pool.load(context.applicationContext, sound, 1)

    fun play(volume: Float) {
        pool.play(loaded, volume, volume, 1, 0, 1f)
    }

    fun release() = pool.release()
}
