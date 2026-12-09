package io.github.sceneview.demo.support

import android.app.Activity
import android.content.Context
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import io.github.sceneview.demo.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume

/** Contribution amounts in ascending order; an unlisted Play product is optional. */
enum class SupportTier(val productId: String, val labelRes: Int) {
    Tiny("support_tiny", R.string.support_tier_tiny),
    Small("support_small", R.string.support_tier_small),
    Medium("support_medium", R.string.support_tier_medium),
    Large("support_large", R.string.support_tier_large),
}

/**
 * Google Play Billing for the "Support SceneView" contributions.
 *
 * Every product is a **consumable** one-time product, consumed as soon as Play reports it
 * `PURCHASED`: a contribution is a gift, not an entitlement, so nothing is ever restored and
 * nothing in the app depends on it. A purchase left unconsumed (the app died mid-flow, a
 * pending payment confirmed later) is picked up and consumed on the next [connect].
 *
 * State is Compose state, written on the main thread only ([scope]), so the sheet redraws
 * itself: [availability] gates the amount tiles, [prices] carries Play's localized prices,
 * [outcome] swaps the sheet for its thank-you — only while the sheet is on screen; a result
 * that lands with the sheet closed thanks with a toast instead.
 */
object SupportBilling : PurchasesUpdatedListener {

    enum class Availability { Connecting, Ready, Unavailable }

    enum class Outcome { Thanks, Pending, Failed }

    var availability: Availability by mutableStateOf(Availability.Connecting)
        private set

    /** Localized product details by product id; empty until Play answers. */
    var prices: Map<String, ProductDetails> by mutableStateOf(emptyMap())
        private set

    /** The product whose Play sheet is up, so its tile can show progress. */
    var inFlight: String? by mutableStateOf(null)
        private set

    // A reconnect and a purchase callback can overlap. Keep queued work in flight too.
    private val purchaseMutex = Mutex()
    private var reconciliationCount by mutableIntStateOf(0)
    internal val isReconciling: Boolean get() = reconciliationCount > 0

    private val unresolvedPurchases = mutableStateMapOf<String, Outcome>()
    // An already-owned response has no token. A callback without an active checkout
    // also has no product ID, so only a later owned query can identify that purchase.
    private var unverifiedProducts by mutableStateOf(emptySet<String?>())
    private var sheetOutcome: Outcome? by mutableStateOf(null)
    val outcome: Outcome?
        get() = sheetOutcome ?: when {
            unverifiedProducts.isNotEmpty() || Outcome.Failed in unresolvedPurchases.values -> Outcome.Failed
            Outcome.Pending in unresolvedPurchases.values -> Outcome.Pending
            else -> null
        }

    /** Set by [SupportSheet] while it is composed: where a purchase result can be shown. */
    internal var sheetVisible: Boolean = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var client: BillingClient? = null
    private var appContext: Context? = null
    private var connectJob: Job? = null

    /**
     * Called each time the sheet or the interstitial opens. A client that is not connected —
     * the first attempt failed, Play was updating, the service dropped — is connected again,
     * with a short bounded backoff; a connected one only refreshes prices and purchases.
     */
    fun connect(context: Context) {
        appContext = context.applicationContext
        val billing = client ?: BillingClient.newBuilder(context.applicationContext)
            .setListener(this)
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection()
            .build()
            .also { client = it }
        if (connectJob?.isActive == true) return
        connectJob = scope.launch {
            if (!billing.isReady) {
                availability = Availability.Connecting
                if (!connectWithBackoff(billing)) {
                    availability = Availability.Unavailable
                    return@launch
                }
            }
            reconcile { refresh(billing) }
        }
    }

    private suspend fun connectWithBackoff(billing: BillingClient): Boolean {
        var wait = FIRST_RETRY_MILLIS
        repeat(CONNECT_ATTEMPTS) { attempt ->
            val result = billing.awaitConnection()
            if (result.responseCode == BillingResponseCode.OK) return true
            if (supportBillingUnavailable(result.responseCode)) return false
            Log.i(TAG, "Billing connection ${attempt + 1}/$CONNECT_ATTEMPTS: ${result.responseCode} ${result.debugMessage}")
            if (attempt < CONNECT_ATTEMPTS - 1) {
                delay(wait)
                wait *= 2
            }
        }
        return false
    }

    private suspend fun reconcile(work: suspend () -> Unit) {
        reconciliationCount++
        try {
            purchaseMutex.withLock { work() }
        } finally {
            reconciliationCount--
        }
    }

    private suspend fun refresh(billing: BillingClient, silent: Boolean = true, productId: String? = null) {
        val products = SupportTier.entries.map {
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(it.productId)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        }
        val details = billing.queryProductDetails(QueryProductDetailsParams.newBuilder().setProductList(products).build())
        val found = details.productDetailsList.orEmpty()
            .filter { it.oneTimePurchaseOfferDetails != null }
            .associateBy { it.productId }
        prices = found
        availability = if (details.billingResult.responseCode == BillingResponseCode.OK && found.isNotEmpty()) {
            Availability.Ready
        } else {
            Log.i(TAG, "Support products unavailable: ${details.billingResult.responseCode}, ${found.size} found")
            Availability.Unavailable
        }
        val owned = billing.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(),
        )
        if (owned.billingResult.responseCode == BillingResponseCode.OK) {
            handle(owned.purchasesList, silent = silent, fromOwnedQuery = true)
        } else if (!silent) {
            unverifiedProducts += productId
        }
    }

    /** The primary tip button opens Google's purchase sheet for the selected amount. */
    internal fun buy(activity: Activity, tier: SupportTier, analytics: SupportPromptAnalyticsSession) {
        val billing = client ?: return
        val details = prices[tier.productId] ?: return
        inFlight = tier.productId
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).build()),
            )
            .build()
        val result = billing.launchBillingFlow(activity, params)
        if (result.responseCode == BillingResponseCode.OK) {
            analytics.storeOpened()
        } else {
            Log.w(TAG, "launchBillingFlow: ${result.responseCode} ${result.debugMessage}")
            inFlight = null
            if (supportBillingUnavailable(result.responseCode)) {
                availability = Availability.Unavailable
            } else if (result.responseCode == BillingResponseCode.ITEM_ALREADY_OWNED) {
                scope.launch { reconcile { refresh(billing, silent = false, productId = tier.productId) } }
            } else if (result.responseCode != BillingResponseCode.USER_CANCELED) {
                report(Outcome.Failed)
            }
        }
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        val list = purchases.orEmpty().toList()
        scope.launch {
            val productId = inFlight
            inFlight = null
            reconcile {
                when (result.responseCode) {
                    BillingResponseCode.OK -> handle(list, silent = false)
                    BillingResponseCode.BILLING_UNAVAILABLE, BillingResponseCode.FEATURE_NOT_SUPPORTED -> {
                        availability = Availability.Unavailable
                    }
                    BillingResponseCode.ITEM_ALREADY_OWNED -> client?.let { refresh(it, silent = false, productId = productId) }
                    BillingResponseCode.USER_CANCELED -> Unit
                    else -> report(Outcome.Failed)
                }
            }
        }
    }

    private suspend fun handle(purchases: List<Purchase>, silent: Boolean, fromOwnedQuery: Boolean = false) {
        val ours = purchases.filter { p -> p.products.any { id -> SupportTier.entries.any { it.productId == id } } }
        if (fromOwnedQuery) {
            // A purchase callback only includes updates. Only the inventory can retire missing tokens.
            unresolvedPurchases.keys.retainAll(ours.map { it.purchaseToken }.toSet())
            unverifiedProducts = emptySet()
        }
        if ((fromOwnedQuery || ours.isNotEmpty()) && sheetOutcome == Outcome.Failed) clearOutcome()
        for (purchase in ours) {
            when (purchase.purchaseState) {
                Purchase.PurchaseState.PURCHASED -> consume(purchase, silent)
                Purchase.PurchaseState.PENDING -> unresolvedPurchases[purchase.purchaseToken] = Outcome.Pending
                else -> unresolvedPurchases[purchase.purchaseToken] = Outcome.Failed
            }
        }
    }

    private suspend fun consume(purchase: Purchase, silent: Boolean) {
        val billing = client ?: return
        val result = billing.consumePurchase(ConsumeParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build())
        if (result.billingResult.responseCode == BillingResponseCode.OK) {
            unresolvedPurchases.remove(purchase.purchaseToken)
            unverifiedProducts -= purchase.products.toSet()
            SupportPrompt.onSupported()
            // A purchase found at start-up (a pending payment Play confirmed while the
            // app was closed) is consumed quietly: no sheet pops up on its own to thank.
            if (!silent) report(Outcome.Thanks)
        } else {
            unresolvedPurchases[purchase.purchaseToken] = Outcome.Failed
            Log.w(TAG, "consume: ${result.billingResult.responseCode} ${result.billingResult.debugMessage}")
        }
    }

    /**
     * A result reaches the sheet only while it is on screen, so the next opening from About
     * never starts on a stale thank-you; a confirmation that lands with the sheet closed (a
     * pending payment going through) thanks with a toast.
     */
    private fun report(value: Outcome) {
        if (sheetVisible) {
            if (sheetOutcome != Outcome.Thanks) sheetOutcome = value
        } else if (value == Outcome.Thanks) {
            appContext?.let { Toast.makeText(it, R.string.support_thanks_toast, Toast.LENGTH_LONG).show() }
        }
    }

    /** Dismiss the presentation while retaining purchases that Play still needs to reconcile. */
    fun clearOutcome() {
        sheetOutcome = null
    }

    /** Debug QA (`--es support_qa thanks`): the thank-you state, without a purchase. */
    internal fun forceOutcome(value: Outcome) {
        sheetOutcome = value
    }

    /**
     * Debug QA (`--es support_qa ready`): sample prices shown as if Play had answered, so the
     * purchase layout can be captured on a build Play has no products for. A tap still goes
     * through [buy], which finds no product and does nothing.
     */
    internal var qaPrices: Map<String, String>? = null

    /** Debug QA (`--es support_qa unavailable`), independent of Play's connection. */
    internal var qaUnavailable: Boolean = false

    private const val CONNECT_ATTEMPTS = 3
    private const val FIRST_RETRY_MILLIS = 1_000L
    private const val TAG = "SupportBilling"
}

internal fun supportBillingUnavailable(responseCode: Int): Boolean =
    responseCode == BillingResponseCode.BILLING_UNAVAILABLE || responseCode == BillingResponseCode.FEATURE_NOT_SUPPORTED

/** [BillingClient.startConnection] as one suspend call: the setup result, or a disconnect. */
private suspend fun BillingClient.awaitConnection(): BillingResult = suspendCancellableCoroutine { cont ->
    startConnection(object : BillingClientStateListener {
        override fun onBillingSetupFinished(result: BillingResult) {
            // Auto-reconnection may call back again later; only the first answer resumes.
            if (cont.isActive) cont.resume(result)
        }

        override fun onBillingServiceDisconnected() {
            if (cont.isActive) {
                cont.resume(BillingResult.newBuilder().setResponseCode(BillingResponseCode.SERVICE_DISCONNECTED).build())
            }
        }
    })
}
