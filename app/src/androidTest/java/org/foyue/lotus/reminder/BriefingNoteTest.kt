package org.foyue.lotus.reminder

import android.Manifest
import android.app.NotificationManager
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.foyue.lotus.LotusApp
import org.foyue.lotus.core.today
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** 每日一覽 on a real device: a day with something in it gets one quiet note; an empty one gets none. */
@RunWith(AndroidJUnit4::class)
class BriefingNoteTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container = (context.applicationContext as LotusApp).container
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val todo = Record(
        id = UUID.randomUUID().toString(),
        type = RecordType.Todo.id,
        title = "測試買菜",
        date = container.time.today().toString(),
        createdAt = 0,
        updatedAt = 0,
    )

    @Before
    fun allowNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        notifications.cancelAll()
    }

    @After
    fun cleanUp() = runBlocking {
        container.agenda.delete(todo)
        container.settings.setBriefingAt(null)
        notifications.cancelAll()
    }

    private fun note() = notifications.activeNotifications.firstOrNull { it.notification.channelId == Briefing.CHANNEL }

    @Test
    fun aDayWithSomethingInItGetsOneNote() = runBlocking {
        container.settings.setBriefingAt(Briefing.DEFAULT_AT)
        container.agenda.save(todo)
        container.briefing.fire()
        // The system lists a posted notification a moment later.
        var shown = note()
        repeat(50) { if (shown == null) { delay(100); shown = note() } }
        assertNotNull(shown)
        assertEquals("今天的安排", shown!!.notification.extras.getString("android.title"))
        assertEquals(true, shown!!.notification.extras.getCharSequence("android.bigText")?.contains("待辦"))
    }

    @Test
    fun offMeansNothingEvenWithThingsToDo() = runBlocking {
        container.agenda.save(todo)
        container.briefing.fire()
        assertNull(note())
    }
}
