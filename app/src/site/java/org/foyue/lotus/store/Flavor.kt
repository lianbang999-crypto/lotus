package org.foyue.lotus.store

import android.content.Context
import org.foyue.lotus.AppContainer
import org.foyue.lotus.update.installApk
import java.io.File

/** The APK given out on lotus.foyue.org: it updates itself from the site, and packs are paid on Waffo's page. */
internal object Flavor {
    /** Whether this build looks for its own new versions and installs them; Google Play's never does. */
    const val UPDATES_ITSELF = true

    fun install(context: Context, file: File) = installApk(context, file)

    /** None: 商店 opens the payment page in the browser. */
    @Suppress("UNUSED_PARAMETER")
    fun billing(c: AppContainer): StoreBilling? = null
}
