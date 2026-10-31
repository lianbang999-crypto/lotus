package org.foyue.lotus

import org.foyue.lotus.assistant.AnswerNotice
import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.foyue.lotus.data.Backups
import org.foyue.lotus.data.DefaultCategories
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
        // App 鎖 counts the time away from when the last screen of the app goes.
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                container.appLock.onShown()
                container.answerNotice.onShown()
            }
            override fun onStop(owner: LifecycleOwner) {
                container.appLock.onHidden()
                container.answerNotice.onHidden()
            }
        })
        // The account kept from last time, if any, so credits are spent as it.
        container.appScope.launch { runCatching { container.accounts.restore() } }
        // Expand the scripture database in the background so the shelf opens instantly.
        container.appScope.launch { runCatching { container.corpus.prepare() } }
        Reminders.createChannel(this)
        Briefing.createChannel(this)
        AnswerNotice.createChannel(this)
        // Cheap, and repairs alarms the system dropped (e.g. after a force stop).
        container.appScope.launch { runCatching { container.reminders.rescheduleAll() } }
        container.appScope.launch { runCatching { container.briefing.reschedule() } }
        // The scripture agents the last book list named, before anyone asks for them.
        container.appScope.launch { runCatching { container.books.loadAgents() } }
        // Today's snapshot of the user's data, kept on the phone.
        container.appScope.launch { runCatching { container.backups.snapshotIfDue() } }
        // Once: the journal's categories become 修行 and 生活, an earlier default kept if anything is filed under it.
        container.appScope.launch {
            runCatching {
                if (!container.settings.categoriesTidied.first()) {
                    DefaultCategories.tidy(container.database.categories())
                    container.settings.setCategoriesTidied()
                }
            }
        }
    }
}
