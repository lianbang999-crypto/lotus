package org.foyue.lotus

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.foyue.lotus.core.TimeSource
import org.foyue.lotus.corpus.CorpusStore
import org.foyue.lotus.data.LotusDatabase
import org.foyue.lotus.data.Settings
import org.foyue.lotus.feature.nianfo.RecitationCounter

/** Manual dependency graph. One instance per process, owned by [LotusApp]. */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val time: TimeSource = TimeSource.System

    /** For work that must finish even if the screen that started it goes away. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val corpus = CorpusStore(appContext)
    val database: LotusDatabase by lazy { LotusDatabase.open(appContext) }
    val settings = Settings(appContext)

    val counter: RecitationCounter by lazy { RecitationCounter(database.recitation(), appScope, time) }
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }
