package org.foyue.lotus.store

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.consumePurchase
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.foyue.lotus.ask.AskFailure
import org.foyue.lotus.assistant.LotusService
import org.foyue.lotus.assistant.PlayVerdict
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/**
 * Google Play's billing, for the packs of credits (docs/PLAY.md). Play shows its own sheet and takes the money; the
 * phone then tells the service, which asks Google itself whether it was paid and by whom, adds the credits once (by
 * Play's order), and tells Play the pack is used up so it can be bought again. The phone adds nothing.
 *
 * Nothing paid is lost: whatever Play holds paid and not yet used up is told again at every start and every visit to
 * 商店 ([settle]), so a run killed between paying and telling, a network gone or the service out of reach is made good
 * the next time. A payment still pending (cash at a shop) adds nothing until Play says it is paid.
 */
class PlayBilling(
    private val context: Context,
    private val service: LotusService,
    private val scope: CoroutineScope,
) : StoreBilling, PurchasesUpdatedListener {
    override val store: String = "play"

    private val _outcomes = MutableSharedFlow<Paid>(extraBufferCapacity = 8)
    override val outcomes: SharedFlow<Paid> = _outcomes.asSharedFlow()

    private val client: BillingClient by lazy {
        BillingClient.newBuilder(context)
            .setListener(this)
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            // Once connected, a call after Play's service has gone away connects again by itself.
            .enableAutoServiceReconnection()
            .build()
    }

    private val connecting = Mutex()

    /** What Play said of each product when its price was read, for the sheet that pays for it. */
    private val details = ConcurrentHashMap<String, ProductDetails>()

    /** One payment told at a time, so that Play's word as it is paid and a [settle] never tell one twice at once. */
    private val telling = Mutex()

    /** Whether Play's billing can be reached now: connects the first time, and quietly false where there is no Play. */
    private suspend fun ready(): Boolean = connecting.withLock {
        if (client.isReady) return@withLock true
        withTimeoutOrNull(CONNECT_MS) {
            suspendCancellableCoroutine { going ->
                client.startConnection(object : BillingClientStateListener {
                    override fun onBillingSetupFinished(result: BillingResult) {
                        if (going.isActive) going.resume(result.responseCode == BillingResponseCode.OK)
                    }

                    override fun onBillingServiceDisconnected() {
                        if (going.isActive) going.resume(false)
                    }
                })
            }
        } ?: false
    }

    override suspend fun prices(products: List<String>): Map<String, String> {
        if (products.isEmpty() || !ready()) return emptyMap()
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                products.distinct().map {
                    QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(BillingClient.ProductType.INAPP).build()
                },
            )
            .build()
        val found = quietly { client.queryProductDetails(params) } ?: return emptyMap()
        if (found.billingResult.responseCode != BillingResponseCode.OK) return emptyMap()
        return found.productDetailsList.orEmpty().mapNotNull { d ->
            val offer = offerOf(d) ?: return@mapNotNull null
            details[d.productId] = d
            d.productId to offer.formattedPrice
        }.toMap()
    }

    override suspend fun buy(activity: Activity, product: String, buyer: String?): Boolean {
        if (!ready()) return false
        val d = details[product] ?: run { prices(listOf(product)); details[product] } ?: return false
        val item = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(d)
            .apply { offerOf(d)?.offerToken?.takeIf { it.isNotEmpty() }?.let { setOfferToken(it) } }
            .build()
        val flow = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(item))
            // Whose credits these are, in the service's own opaque word: Google gives it back to the service, which
            // adds the credits only where it is theirs. Never a name, an email or the install's own id.
            .apply { buyer?.let { setObfuscatedAccountId(it) } }
            .build()
        val result = withContext(Dispatchers.Main) { client.launchBillingFlow(activity, flow) }
        return when (result.responseCode) {
            BillingResponseCode.OK -> true
            // An earlier pack of the same size paid and not yet told: told now, after which it can be bought again.
            BillingResponseCode.ITEM_ALREADY_OWNED -> { scope.launch { settle() }; false }
            else -> false
        }
    }

    /** Play's word as a payment is made, on the main thread. */
    override fun onPurchasesUpdated(result: BillingResult, purchases: List<Purchase>?) {
        when (result.responseCode) {
            BillingResponseCode.OK -> scope.launch { purchases.orEmpty().forEach { tell(it, waiting = true) } }
            BillingResponseCode.USER_CANCELED -> _outcomes.tryEmit(Paid.Cancelled)
            BillingResponseCode.ITEM_ALREADY_OWNED -> scope.launch { settle() }
            // Whatever went wrong, anything that was in fact paid is found by the next settle and counted then.
            else -> _outcomes.tryEmit(Paid.Failed)
        }
    }

    override suspend fun settle() {
        if (!ready()) return
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        val held = quietly { client.queryPurchasesAsync(params) } ?: return
        if (held.billingResult.responseCode != BillingResponseCode.OK) return
        held.purchasesList.forEach { tell(it, waiting = false) }
    }

    /**
     * Tells the service of one payment and does what its answer asks. [waiting]: the user has just paid and waits for
     * a word; a settle that finds something says only what came, so a pending payment is not repeated at every start.
     */
    private suspend fun tell(p: Purchase, waiting: Boolean): Unit = telling.withLock {
        when (p.purchaseState) {
            Purchase.PurchaseState.PURCHASED -> Unit
            Purchase.PurchaseState.PENDING -> { if (waiting) _outcomes.emit(Paid.Pending); return@withLock }
            else -> return@withLock
        }
        val product = p.products.firstOrNull() ?: return@withLock
        val verdict = try {
            service.playPurchase(product, p.purchaseToken)
        } catch (e: AskFailure) {
            // Paid, and Play keeps it until it is used up: the next start or visit to 商店 tells it again.
            if (waiting) _outcomes.emit(Paid.Later)
            return@withLock
        }
        when (verdict) {
            is PlayVerdict.Counted -> {
                // The service tells Play it is used up; where it could not, the phone does, as it is counted already.
                if (!verdict.consumed) quietly { client.consumePurchase(ConsumeParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) }
                if (verdict.credits > 0) _outcomes.emit(Paid.Came(verdict.credits))
            }
            PlayVerdict.Pending -> if (waiting) _outcomes.emit(Paid.Pending)
            // Not to be counted here; left alone, Play gives the money back by itself after three days unused.
            is PlayVerdict.Refused -> if (waiting) _outcomes.emit(Paid.Failed)
        }
        Unit
    }

    private companion object {
        /** How long Play's billing service is waited for before the shop goes on without it. */
        const val CONNECT_MS = 15_000L

        /** The way a pack is bought: Play's one purchase option for it (a product with several lists them, first the base one). */
        fun offerOf(d: ProductDetails): ProductDetails.OneTimePurchaseOfferDetails? =
            d.oneTimePurchaseOfferDetailsList?.firstOrNull() ?: d.oneTimePurchaseOfferDetails

        /** Play's answer, or null where asking it failed; a cancelled caller is still cancelled. */
        suspend fun <T> quietly(ask: suspend () -> T): T? = try {
            ask()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
}
