package io.github.sceneview.demo.support

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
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
    // Apply a confirmation after queued callbacks and inventory snapshots have both finished.
    private var playConfirmed = false
    internal val isReconciling: Boolean get() = reconciliationCount > 0

    private val unresolvedPurchases = mutableStateMapOf<String, Outcome>()
    private val hasPendingPurchase: Boolean get() = Outcome.Pending in unresolvedPurchases.values
    private val processedTokens = mutableSetOf<String>()
    private val silentlyConsumedTokens = mutableSetOf<String>()
    // An already-owned response has no token. A callback without an active checkout
    // also has no product ID, so only a later owned query can identify that purchase.
    private var unverifiedProducts by mutableStateOf(emptySet<String?>())
    // A marker restored without its token may also represent a pending payment.
    internal val checkoutBlocked: Boolean get() = hasPendingPurchase || null in unverifiedProducts
    private var sheetOutcome: Outcome? by mutableStateOf(null)
    val outcome: Outcome?
        get() = sheetOutcome ?: when {
            unverifiedProducts.isNotEmpty() || Outcome.Failed in unresolvedPurchases.values -> Outcome.Failed
            hasPendingPurchase -> Outcome.Pending
            else -> null
        }

    /** Set by [SupportSheet] while it is composed: where a purchase result can be shown. */
    internal var sheetVisible: Boolean = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var client: BillingClient? = null
    private var appContext: Context? = null
    private var connectJob: Job? = null
    private var preferences: SharedPreferences? = null
    internal var needsReconciliation by mutableStateOf(false)
        private set

    /**
     * Called each time the sheet or the interstitial opens. A client that is not connected —
     * the first attempt failed, Play was updating, the service dropped — is connected again,
     * with a short bounded backoff; a connected one only refreshes prices and purchases.
     */
    fun connect(context: Context) {
        appContext = context.applicationContext
        if (preferences == null) {
            val prefs = context.getSharedPreferences("support_billing", Context.MODE_PRIVATE)
            preferences = prefs
            needsReconciliation = prefs.getBoolean(RECONCILIATION_KEY, false)
            // After a restart only Play can identify which purchase set the marker.
            if (needsReconciliation) unverifiedProducts += null
        }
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
            if (!isReconciling && playConfirmed && inFlight == null &&
                unresolvedPurchases.isEmpty() && unverifiedProducts.isEmpty()
            ) setReconciliationMarker(false)
        }
    }

    private suspend fun refresh(billing: BillingClient, silent: Boolean = true) {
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
        reconcileOwned(billing, silent)
    }

    private suspend fun reconcileOwned(billing: BillingClient, silent: Boolean) {
        val owned = billing.ownedDonations() ?: return
        handle(billing, owned, silent, fromOwnedQuery = true)
    }

    // Commit the marker before handing control to Play. A killed process may never get a callback.
    private fun setReconciliationMarker(required: Boolean, beforeCheckout: Boolean = false): Boolean {
        val prefs = preferences ?: return false
        playConfirmed = false
        if (required == needsReconciliation && !beforeCheckout) return true
        val saved = prefs.edit().putBoolean(RECONCILIATION_KEY, required).commit()
        if (required || saved) needsReconciliation = required
        return saved
    }

    /** The primary tip button opens Google's purchase sheet for the selected amount. */
    internal fun buy(activity: Activity, tier: SupportTier, analytics: SupportPromptAnalyticsSession) {
        if (availability != Availability.Ready || inFlight != null || isReconciling || checkoutBlocked) return
        val billing = client ?: return
        val details = prices[tier.productId] ?: return
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).build()),
            )
            .build()
        if (!setReconciliationMarker(true, beforeCheckout = true)) {
            report(Outcome.Failed)
            return
        }
        // A delayed callback from an older, completed donation cannot finish this checkout.
        silentlyConsumedTokens.clear()
        inFlight = tier.productId
        val result = billing.launchBillingFlow(activity, params)
        if (result.responseCode == BillingResponseCode.OK) {
            analytics.storeOpened()
        } else {
            Log.w(TAG, "launchBillingFlow: ${result.responseCode} ${result.debugMessage}")
            scope.launch {
                reconcile {
                    inFlight = null
                    handleCheckoutError(billing, result.responseCode, tier.productId, checkoutOpened = false)
                }
            }
        }
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        val list = purchases.orEmpty().toList()
        scope.launch {
            val billing = client ?: return@launch
            val donations = list.filter { it.isDonation() }
            val code = result.responseCode
            val missingPurchase = code == BillingResponseCode.OK && list.isEmpty()
            if (missingPurchase || donations.any { it.purchaseToken !in processedTokens } ||
                (code != BillingResponseCode.OK && code != BillingResponseCode.USER_CANCELED)
            ) {
                setReconciliationMarker(true)
            }
            reconcile {
                val productId = inFlight
                if (code == BillingResponseCode.OK) {
                    if (missingPurchase) {
                        unverifiedProducts += productId
                        inFlight = null
                    } else if (productId != null) {
                        val matchesCheckout = donations.any {
                            productId in it.products &&
                                (it.purchaseToken !in processedTokens || it.purchaseToken in silentlyConsumedTokens)
                        }
                        if (matchesCheckout) inFlight = null
                    }
                    handle(billing, donations, silent = false)
                } else {
                    inFlight = null
                    handleCheckoutError(billing, code, productId, checkoutOpened = true)
                }
            }
        }
    }

    private suspend fun handleCheckoutError(billing: BillingClient, code: Int, productId: String?, checkoutOpened: Boolean) {
        if (needsReconciliation) playConfirmed = false
        if (supportBillingUnavailable(code) || code == BillingResponseCode.SERVICE_DISCONNECTED) {
            availability = Availability.Unavailable
        }
        if (code == BillingResponseCode.USER_CANCELED || (!checkoutOpened && supportBillingUnavailable(code))) {
            if (needsReconciliation) reconcileOwned(billing, silent = true)
            return
        }
        unverifiedProducts += productId
        if (code == BillingResponseCode.ITEM_ALREADY_OWNED) refresh(billing, silent = false)
    }

    private suspend fun handle(
        billing: BillingClient, purchases: List<Purchase>, silent: Boolean, fromOwnedQuery: Boolean = false,
    ) {
        var donations = purchases
        var inventory = fromOwnedQuery
        val notOwned = mutableSetOf<String>()
        while (true) {
            if (inventory) {
                val ownedTokens = donations.map { it.purchaseToken }.toSet()
                // Only an inventory snapshot can retire a missing token, including a disputed consume.
                processedTokens += notOwned - ownedTokens
                unresolvedPurchases.keys.retainAll(ownedTokens)
                unverifiedProducts = emptySet()
                if (donations.isEmpty() && inFlight == null) playConfirmed = true
            }
            if ((inventory || donations.isNotEmpty()) && sheetOutcome == Outcome.Failed) clearOutcome()
            if (donations.any { it.purchaseToken !in processedTokens }) setReconciliationMarker(true)
            val previouslyDisputed = notOwned.toSet()
            for (purchase in donations.distinctBy { it.purchaseToken }) {
                handlePurchase(billing, purchase, silent, notOwned)
            }
            val needsOwnershipCheck = notOwned - previouslyDisputed
            if (needsOwnershipCheck.isEmpty()) return
            donations = billing.ownedDonations() ?: run {
                for (token in needsOwnershipCheck) unresolvedPurchases[token] = Outcome.Failed
                return
            }
            inventory = true
        }
    }

    private suspend fun handlePurchase(
        billing: BillingClient, purchase: Purchase, silent: Boolean, notOwned: MutableSet<String>,
    ) {
        val token = purchase.purchaseToken
        if (token in processedTokens) {
            if (!silent && purchase.purchaseState == Purchase.PurchaseState.PURCHASED && silentlyConsumedTokens.remove(token)) {
                report(Outcome.Thanks)
            }
            return
        }
        when {
            purchase.purchaseState == Purchase.PurchaseState.PENDING -> unresolvedPurchases[token] = Outcome.Pending
            purchase.purchaseState != Purchase.PurchaseState.PURCHASED || token in notOwned ->
                unresolvedPurchases[token] = Outcome.Failed
            else -> consume(billing, purchase, silent, notOwned)
        }
    }

    private suspend fun consume(billing: BillingClient, purchase: Purchase, silent: Boolean, notOwned: MutableSet<String>) {
        val token = purchase.purchaseToken
        val params = ConsumeParams.newBuilder().setPurchaseToken(token).build()
        val result = billing.consumePurchase(params).billingResult
        when (result.responseCode) {
            BillingResponseCode.OK -> {
                playConfirmed = true
                processedTokens += token
                unresolvedPurchases.remove(token)
                unverifiedProducts -= purchase.products.toSet()
                SupportPrompt.onSupported()
                if (silent) silentlyConsumedTokens += token else report(Outcome.Thanks)
            }
            BillingResponseCode.ITEM_NOT_OWNED -> notOwned += token
            else -> {
                unresolvedPurchases[token] = Outcome.Failed
                Log.w(TAG, "consume: ${result.responseCode} ${result.debugMessage}")
            }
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
    private const val RECONCILIATION_KEY = "donation_needs_reconciliation"
}

private fun Purchase.isDonation(): Boolean = products.any { id -> SupportTier.entries.any { it.productId == id } }

/** Null means Play did not confirm ownership. An empty list means no donation is owned. */
private suspend fun BillingClient.ownedDonations(): List<Purchase>? {
    val result = queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build())
    return if (result.billingResult.responseCode == BillingResponseCode.OK) result.purchasesList.filter { it.isDonation() } else null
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
