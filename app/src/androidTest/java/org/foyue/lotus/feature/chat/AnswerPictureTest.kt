package org.foyue.lotus.feature.chat

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AnswerPictureTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun anAnswerIsDrawnOnWhiteAndGrowsWithItsWords() = runBlocking {
        val short = AnswerPicture.write(context, "念佛要信願[1]。", "[1] 《印光大師文鈔》〈復某居士書〉\n——蓮寶的回答（AI，可能出錯；經典請以原文為準）")
        val a = BitmapFactory.decodeFile(short.path)
        assertEquals(1080, a.width)
        assertEquals(Color.WHITE, a.getPixel(4, 4))
        val long = AnswerPicture.write(context, "念佛要信願。".repeat(80), "——蓮寶的回答")
        val b = BitmapFactory.decodeFile(long.path)
        assertTrue(b.height > a.height)
        // Even a very long answer stays a picture one can read and send.
        val longest = AnswerPicture.write(context, "念".repeat(20_000), "——蓮寶的回答")
        assertTrue(BitmapFactory.decodeFile(longest.path).height < 8_000)
    }
}
