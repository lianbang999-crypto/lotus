package org.foyue.lotus

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.ask.CitationResolver
import org.foyue.lotus.ask.FoyueAskClient
import org.foyue.lotus.ask.WenchaoAskClient
import org.foyue.lotus.core.ChineseScript
import org.foyue.lotus.core.SecretStore
import org.foyue.lotus.core.TimeSource
import org.foyue.lotus.corpus.CorpusStore
import org.foyue.lotus.data.LotusDatabase
import org.foyue.lotus.data.Settings
import org.foyue.lotus.feature.chat.ChatEngine
import org.foyue.lotus.feature.journal.Agenda
import org.foyue.lotus.feature.nianfo.RecitationCounter
import org.foyue.lotus.reminder.Reminders
import java.util.concurrent.TimeUnit

/** Manual dependency graph. One instance per process, owned by [LotusApp]. */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val time: TimeSource = TimeSource.System

    /** For work that must finish even if the screen that started it goes away. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val corpus = CorpusStore(appContext)
    val database: LotusDatabase by lazy { LotusDatabase.open(appContext) }
    val settings = Settings(appContext)
    val secrets = SecretStore(appContext)

    val counter: RecitationCounter by lazy { RecitationCounter(database.recitation(), appScope, time) }

    /** Simplified/traditional tables for display and search; loaded on first use. */
    val script = ChineseScript(open = { appContext.assets.open(it) })

    val reminders: Reminders by lazy { Reminders(appContext, database.records(), time) }
    val agenda: Agenda by lazy { Agenda(database, corpus, reminders, time, appScope) }

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            // Answers stream; a quiet minute means the service has stalled.
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    val chat: ChatEngine by lazy {
        ChatEngine(
            dao = database.chat(),
            clients = mapOf(
                Agent.Wenchao to WenchaoAskClient(http, key = { secrets.get(SecretStore.WENCHAO_KEY) }),
                Agent.Daan to FoyueAskClient(http),
            ),
            resolver = CitationResolver(corpus),
            scope = appScope,
            time = time,
        )
    }
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }
