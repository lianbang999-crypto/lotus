package org.foyue.lotus.assistant

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.foyue.lotus.ask.AgentRegistry
import org.foyue.lotus.data.ChatMessage
import org.foyue.lotus.data.ChatThread
import org.foyue.lotus.data.LotusDatabase
import org.foyue.lotus.data.MessageStatus
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The note for an answer ready while the app is away: shown once, its words kept off a locked screen. */
@RunWith(AndroidJUnit4::class)
class AnswerNoticeTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private lateinit var db: LotusDatabase
    private lateinit var notice: AnswerNotice

    @Before
    fun setUp() = runBlocking {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        AnswerNotice.createChannel(context)
        manager.cancelAll()
        db = Room.inMemoryDatabaseBuilder(context, LotusDatabase::class.java).build()
        notice = AnswerNotice(context, db.chat(), AgentRegistry(), CoroutineScope(SupervisorJob() + Dispatchers.IO))
        db.chat().insertThread(ChatThread("t1", "baolian", "今天有什麼安排", 1, 1))
    }

    @After
    fun tearDown() {
        manager.cancelAll()
        db.close()
    }

    private fun answer(text: String, status: MessageStatus) = runBlocking {
        db.chat().save(ChatMessage(id = "m-$text", threadId = "t1", fromUser = false, text = text, status = status, createdAt = 2))
    }

    /** The answer note, waiting a moment for it. */
    private fun posted(): Notification? {
        repeat(30) {
            manager.activeNotifications.firstOrNull { it.notification.channelId == AnswerNotice.CHANNEL }?.let { return it.notification }
            Thread.sleep(100)
        }
        return null
    }

    @Test
    fun aDoneAnswerWhileAwayIsToldOnceWithItsWordsKeptOffTheLockScreen() {
        answer("**今天**有兩件事[1]。", MessageStatus.Done)
        notice.onHidden()
        notice.settled("t1")
        val n = posted()
        assertNotNull(n)
        assertEquals("蓮寶", n!!.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("今天有兩件事。", n.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertEquals(Notification.VISIBILITY_PRIVATE, n.visibility)
        assertEquals("回答好了", n.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        // Coming back to the app takes it away.
        notice.onShown()
        Thread.sleep(300)
        assertNull(manager.activeNotifications.firstOrNull { it.notification.channelId == AnswerNotice.CHANNEL })
    }

    @Test
    fun nothingIsToldWhileTheAppIsInView() {
        answer("好的。", MessageStatus.Done)
        notice.onShown()
        notice.settled("t1")
        assertNull(posted())
    }

    @Test
    fun aFailedAnswerIsNotTold() {
        answer("", MessageStatus.Failed)
        notice.onHidden()
        notice.settled("t1")
        assertNull(posted())
    }

    @Test
    fun cardsWaitingAreToldAsWaiting() {
        answer("", MessageStatus.Done)
        notice.onHidden()
        notice.settled("t1", waiting = 2)
        assertEquals("有 2 件事等你確認", posted()?.extras?.getCharSequence(Notification.EXTRA_TEXT).toString())
    }
}
