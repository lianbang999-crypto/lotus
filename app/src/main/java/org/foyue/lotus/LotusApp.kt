package org.foyue.lotus

import android.app.Application
import kotlinx.coroutines.launch

class LotusApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Expand the scripture database in the background so the shelf opens instantly.
        container.appScope.launch { runCatching { container.corpus.prepare() } }
    }
}
