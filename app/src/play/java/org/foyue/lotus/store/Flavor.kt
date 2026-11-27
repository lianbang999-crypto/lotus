package org.foyue.lotus.store

import android.content.Context
import org.foyue.lotus.AppContainer
import java.io.File

/** Google Play's build: Play updates it, and packs are paid through Play's billing (docs/PLAY.md). */
internal object Flavor {
    /** Play alone updates what it gives out: this build never looks for a new version or installs one. */
    const val UPDATES_ITSELF = false

    /** Never called, as [UPDATES_ITSELF] keeps the updater off; there is no installer in this build. */
    @Suppress("UNUSED_PARAMETER")
    fun install(context: Context, file: File): Unit = throw UnsupportedOperationException("Google Play updates this build")

    fun billing(c: AppContainer): StoreBilling = PlayBilling(c.appContext, c.service, c.appScope)
}
