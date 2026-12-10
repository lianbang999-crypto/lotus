package org.foyue.lotus

import org.foyue.lotus.assistant.AnswerNotice
import android.app.Application
import android.content.Context
import android.widget.Toast
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.foyue.lotus.data.Backups
import org.foyue.lotus.data.DefaultCategories
import org.foyue.lotus.core.AppLocale
import org.foyue.lotus.reminder.Briefing
import org.foyue.lotus.reminder.Reminders

class LotusApp : Application() {
    lateinit var container: AppContainer
        private set

    /** Everything in the process reads the chosen language (設定 › 顯示 › 語言), from the first string on. */
    override fun attachBaseContext(base: Context) {
        AppLocale.applyDefault(base)
        super.attachBaseContext(AppLocale.wrap(base))
    }

    override fun onCreate() {
        super.onCreate()
        // A restore the user confirmed goes into place before anything opens the database.
        if (!Backups.applyStaged(this)) Toast.makeText(this, R.string.backup_restore_failed, Toast.LENGTH_LONG).show()
        container = AppContainer(this)
        // What the first page waits for, begun at once and off the main thread: 蓮寶's pictures, which the launch screen
        // stays for, and the database, which the journal's widget and the answer notice would otherwise build there.
        container.appScope.launch { runCatching { org.foyue.lotus.ui.lotus.LotusArt.load(this@LotusApp) } }
        container.appScope.launch { runCatching { container.database } }
        container.crashes.install(BuildConfig.VERSION_NAME, "Android ${android.os.Build.VERSION.RELEASE}")
        // An answer finished while the app is away is told once.
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            private var syncing: Job? = null

            override fun onStart(owner: LifecycleOwner) {
                container.answerNotice.onShown()
                // Whether the site has a newer version: a quiet look, at most every few hours.
                container.appScope.launch { container.updates.check() }
                // Sync, if on: now, and every few minutes while the app is in sight, for what other devices wrote.
                syncing = container.appScope.launch {
                    while (true) {
                        container.sync.request(0)
                        delay(SYNC_EVERY_MS)
                    }
                }
            }
            override fun onStop(owner: LifecycleOwner) {
                container.answerNotice.onHidden()
                syncing?.cancel()
                // What was just written goes before the app is put away.
                container.sync.request(0)
            }
        })
        // The account kept from last time, if any, so credits are spent as it; then sync, if it is on. In Google Play's
        // build, anything paid through Play and not yet counted is told then, once the account is known, so its credits
        // go to whoever paid (docs/PLAY.md).
        container.appScope.launch {
            runCatching { container.accounts.restore() }
            container.sync.request(0)
            container.billing?.settle()
        }
        // A change waiting to be sent goes a moment after it is written, a burst of them together.
        container.appScope.launch {
            container.database.sync().waiting().collect { n -> if (n > 0) container.sync.request() }
        }
        // Back on a network after sync could not reach the service.
        runCatching {
            getSystemService(android.net.ConnectivityManager::class.java).registerDefaultNetworkCallback(
                object : android.net.ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: android.net.Network) {
                        if (container.sync.status.value.problem == org.foyue.lotus.sync.SyncProblem.Offline) container.sync.request(1_000)
                    }
                },
            )
        }
        // Expand the scripture database in the background so the shelf opens instantly.
        container.appScope.launch { runCatching { container.corpus.prepare() } }
        // Before anything can change the counter's choice: the lotus stays with whoever chose it while it was free.
        container.appScope.launch { runCatching { container.settings.keepLotusGivenFree() } }

        // Keys of the user's own were taken out (2026-12-08): any still lying on a phone from an older
        // version is deleted here, 蓮寶's model's and 文鈔's alike, so the app keeps no key of anyone's.
        // Nothing else is asked of the user: both go through the project's service now, which signs
        // this install itself, so an upgrade needs no clearing of data, reinstall or signing in again.
        container.appScope.launch { runCatching { org.foyue.lotus.core.forgetOwnKeys(container.secrets) } }
        // Exchanged on another phone of the same account, or before a reinstall: the service's word brings it back.
        container.appScope.launch {
            container.service.quota.collect { q ->
                if (q?.unlocks?.contains("lotus") == true) runCatching { container.settings.setLotusOwned(true) }
                val pond = q?.unlocks.orEmpty().filter { it in org.foyue.lotus.feature.pond.PondGoods.ALL }
                if (pond.isNotEmpty()) runCatching { container.settings.addPondOwned(pond) }
            }
        }
        Reminders.createChannel(this)
        Briefing.createChannel(this)
        AnswerNotice.createChannel(this)
        // Cheap, and repairs alarms the system dropped (e.g. after a force stop).
        container.appScope.launch { runCatching { container.reminders.rescheduleAll() } }
        container.appScope.launch { runCatching { container.briefing.reschedule() } }
        // 今天 on the home screen, if there is one: drawn afresh at every start, then kept with the journal while the app runs.
        org.foyue.lotus.widget.TodayWidget.watch(container, this, container.appScope)
        container.appScope.launch { runCatching { org.foyue.lotus.widget.TodayWidget.refresh(this@LotusApp, container) } }
        // The scripture agents the last book list named, before anyone asks for them.
        container.appScope.launch { runCatching { container.books.loadAgents() } }
        // Today's snapshot of the user's data, kept on the phone.
        container.appScope.launch { runCatching { container.backups.snapshotIfDue() } }
        // At the start, not later: the photos of a page deleted before this start go, never one a ↶ could still bring back.
        container.photos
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

    private companion object {
        /** How often sync looks for other devices' changes while the app is in sight. */
        const val SYNC_EVERY_MS = 3 * 60_000L
    }
}
