package org.foyue.lotus.core

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The whole of 離線聽寫 on a device, short of the microphone: the native library loads, the model
 * in place is read, and Chinese comes out of a recording (docs/VOICE-OFFLINE.md).
 *
 * It needs the pack and a spoken take on the device, which no build puts there, so it stands
 * aside unless they have been placed by hand. To run it, with the model's own download unpacked
 * (the folder `sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2024-07-17`):
 *
 *     adb push <that folder>/model.int8.onnx <that folder>/tokens.txt /data/local/tmp/
 *     adb push <that folder>/test_wavs/zh.wav /data/local/tmp/lotus-voice.wav
 *     adb shell run-as org.foyue.lotus.dev sh -c '
 *       mkdir -p files/voice/sense-voice-2024-07-17 &&
 *       cp /data/local/tmp/model.int8.onnx /data/local/tmp/tokens.txt files/voice/sense-voice-2024-07-17/ &&
 *       : > files/voice/sense-voice-2024-07-17/done'
 *
 * What it does not reach: the microphone itself. An emulator has none, so a person speaking
 * Chinese into a real phone is still the one thing only the user can try.
 */
@RunWith(AndroidJUnit4::class)
class SherpaVoiceTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Test
    fun aRecordingOfChineseComesBackAsChinese() = runBlocking {
        val wav = File("/data/local/tmp/lotus-voice.wav")
        val pack = VoicePack(OkHttpClient(), File(context.filesDir, "voice"), context.cacheDir)
        assumeTrue("the voice pack is not on this device", pack.placed() != null)
        assumeTrue("no take at ${wav.path}", wav.exists())
        val voice = SherpaVoice(pack, scope)
        assertTrue("the pack should be here", voice.here)
        val began = System.currentTimeMillis()
        val said = voice.words(wav.readBytes())
        // So a hand-run says what was heard and how long it took, which is the point of running it.
        android.util.Log.i("SherpaVoiceTest", "heard in ${System.currentTimeMillis() - began} ms: $said")
        assertTrue("nothing came back", !said.isNullOrBlank())
        // The take is Chinese, so what comes back should be: at least one Han character.
        assertTrue("not Chinese: $said", said!!.any { it.code in 0x4E00..0x9FFF })
    }
}
