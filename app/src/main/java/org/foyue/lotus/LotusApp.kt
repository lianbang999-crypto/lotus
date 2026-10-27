package org.foyue.lotus

import android.app.Application
import kotlinx.coroutines.launch
import org.foyue.lotus.data.Backups
import org.foyue.lotus.reminder.Briefing
import org.foyue.lotus.reminder.Reminders

class LotusApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // A restore the user confirmed goes into place before anything opens the database.
        Backups.applyStaged(this)
        container = AppContainer(this)
        // Expand the scripture database in the background so the shelf opens instantly.
        container.appScope.launch { runCatching { container.corpus.prepare() } }
        Reminders.createChannel(this)
        Briefing.createChannel(this)
        // Cheap, and repairs alarms the system dropped (e.g. after a force stop).
        container.appScope.launch { runCatching { container.reminders.rescheduleAll() } }
        container.appScope.launch { runCatching { container.briefing.reschedule() } }
        // The scripture agents the last book list named, before anyone asks for them.
        container.appScope.launch { runCatching { container.books.loadAgents() } }
        // Today's snapshot of the user's data, kept on the phone.
        container.appScope.launch { runCatching { container.backups.snapshotIfDue() } }
    }
}
