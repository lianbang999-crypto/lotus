package org.foyue.lotus.store

import android.app.Activity
import kotlinx.coroutines.flow.SharedFlow

/*
 * How the packs of credits are paid for in this build (docs/PLAY.md). The APK given out on lotus.foyue.org pays on
 * Waffo's page in the browser, as 商店 always has; Google Play's build pays through Play's own billing, as Play asks of
 * anything sold inside an app it gives out. Either way the credits are added by the service alone, once it has heard
 * from the payment itself, never because the app says so.
 */

/** What came of paying through a store's own billing. */
sealed interface Paid {
    /** The service counted it: [credits] were added. */
    data class Came(val credits: Int) : Paid

    /** Paid in a way that finishes later (cash at a shop, a bank's yes still to come): the credits come once it has. */
    data object Pending : Paid

    /** The user closed the store's sheet: nothing happened. */
    data object Cancelled : Paid

    /** Paid, but the service could not be told yet: it is told again at the next start, so nothing paid is lost. */
    data object Later : Paid

    /** The store could not take a payment (no Play Store, not signed in to it, or it refused): nothing was paid. */
    data object Failed : Paid
}

/** A store's own billing, Google Play's: only Google Play's build has one. */
interface StoreBilling {
    /** What the service is told this build pays through, so that it names the packs the store sells. */
    val store: String

    /** The store's own price for each of [products] it sells now, as it would be paid ("NT$140"), by product id. */
    suspend fun prices(products: List<String>): Map<String, String>

    /**
     * Opens the store's own sheet to pay for [product] from [activity], naming [buyer] (the service's word for whose
     * credits these are) to the store. False when it could not open; what came of it is told on [outcomes].
     */
    suspend fun buy(activity: Activity, product: String, buyer: String?): Boolean

    /** What came of each payment, as it comes. */
    val outcomes: SharedFlow<Paid>

    /** Anything the store holds paid and not yet counted is sent to the service: at every start and every visit to 商店. */
    suspend fun settle()
}
