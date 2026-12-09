package io.github.sceneview.demo.support

import android.app.Activity
import android.content.Context
import android.os.Looper
import androidx.compose.runtime.MutableState
import androidx.test.core.app.ApplicationProvider
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.ConsumeResponseListener
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.ProductDetailsResponseListener
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesResponseListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryProductDetailsResult
import com.android.billingclient.api.QueryPurchasesParams
import io.github.sceneview.demo.telemetry.AnalyticsEvent
import io.github.sceneview.demo.telemetry.SupportPromptSource
import io.github.sceneview.demo.telemetry.SupportResult
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowToast
import org.robolectric.util.ReflectionHelpers

/** Real billing callbacks and consumption, with only the Play service replaced. */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34], shadows = [ShadowSupportBillingClient::class],
)
class SupportBillingTest {
    @Before
    fun connect() {
        resetSupportBillingForTest()
        SupportBilling.sheetVisible = true
        SupportBilling.connect(ApplicationProvider.getApplicationContext())
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(SupportBilling.Availability.Ready, SupportBilling.availability)
    }

    @After
    fun clear() {
        SupportBilling.sheetVisible = false
        SupportBilling.clearOutcome()
    }

    @Test fun alreadyOwnedAtLaunchShowsThanks() = recoverOwned(atLaunch = true, pending = false)

    @Test fun alreadyOwnedInCallbackShowsThanks() = recoverOwned(atLaunch = false, pending = false)

    @Test fun alreadyOwnedAtLaunchShowsPending() = recoverOwned(atLaunch = true, pending = true)

    @Test fun alreadyOwnedInCallbackShowsPending() = recoverOwned(atLaunch = false, pending = true)

    private fun recoverOwned(atLaunch: Boolean, pending: Boolean) {
        ShadowSupportBillingClient.owned = listOf(supportPurchase(pending))
        ShadowSupportBillingClient.launchCode = if (atLaunch) BillingResponseCode.ITEM_ALREADY_OWNED else BillingResponseCode.OK
        val events = mutableListOf<AnalyticsEvent>()
        val session = SupportPromptAnalyticsSession(SupportPromptSource.Home, events::add)
        session.shown()
        val activity = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            SupportBilling.buy(activity.get(), SupportTier.Tiny, session)
            if (!atLaunch) SupportBilling.onPurchasesUpdated(billingResult(BillingResponseCode.ITEM_ALREADY_OWNED), null)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(
                if (pending) SupportBilling.Outcome.Pending else SupportBilling.Outcome.Thanks,
                SupportBilling.outcome,
            )
            assertEquals(null, SupportBilling.inFlight)
            assertEquals(if (pending) 0 else 1, ShadowSupportBillingClient.consumptions)
            session.close()
            // The sheet opened only when Play answered OK at launch; either way, nothing about the
            // payment reaches analytics.
            assertEquals(
                AnalyticsEvent.SupportPromptResult(
                    if (atLaunch) SupportResult.Dismissed else SupportResult.Store,
                    SupportPromptSource.Home,
                ),
                events.last(),
            )
        } finally {
            activity.pause().stop().destroy()
        }
    }

    @Test
    fun consumeFailureReportsFailedAndTheOwnedPurchaseCanBeRecovered() {
        ShadowSupportBillingClient.consumeCode = BillingResponseCode.ERROR
        val paid = supportPurchase()
        SupportBilling.onPurchasesUpdated(billingResult(BillingResponseCode.OK), mutableListOf(paid))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(SupportBilling.Outcome.Failed, SupportBilling.outcome)
        assertTrue(SupportBilling.needsReconciliation)
        assertEquals(1, ShadowSupportBillingClient.consumptions)

        ShadowSupportBillingClient.consumeCode = BillingResponseCode.OK
        ShadowSupportBillingClient.owned = listOf(paid)
        SupportBilling.onPurchasesUpdated(billingResult(BillingResponseCode.ITEM_ALREADY_OWNED), null)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(SupportBilling.Outcome.Thanks, SupportBilling.outcome)
        SupportBilling.clearOutcome()
        assertEquals(null, SupportBilling.outcome)
        assertFalse(SupportBilling.needsReconciliation)
    }

    @Test
    fun thanksWinsOverLaterCallbacksUntilCleared() {
        SupportBilling.onPurchasesUpdated(billingResult(BillingResponseCode.OK), mutableListOf(supportPurchase()))
        shadowOf(Looper.getMainLooper()).idle()
        update(supportPurchase(pending = true, token = "second"))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(SupportBilling.Outcome.Thanks, SupportBilling.outcome)
        SupportBilling.clearOutcome()
        assertEquals(SupportBilling.Outcome.Pending, SupportBilling.outcome)
    }

    @Test
    fun donationConfirmedAfterClosingTheSheetShowsAThankYouToast() {
        SupportBilling.sheetVisible = false
        SupportBilling.onPurchasesUpdated(billingResult(BillingResponseCode.OK), mutableListOf(supportPurchase()))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("Thank you for your donation!", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun checkoutIsMarkedBeforePlayOpensAndAnEmptyInventoryDuringCheckoutCannotClearIt() {
        ShadowSupportBillingClient.onLaunch = { assertTrue(storedMarker()) }
        buy()
        reconnect()
        assertEquals(SupportTier.Tiny.productId, SupportBilling.inFlight)
        assertTrue(storedMarker())
        restartOffline()
        assertTrue(SupportBilling.needsReconciliation)
    }

    @Test fun pendingPaymentSurvivesProcessDeath() = checkRestartRecovery(pending = true)

    @Test fun failedConsumptionSurvivesProcessDeath() = checkRestartRecovery(pending = false)

    private fun checkRestartRecovery(pending: Boolean) {
        ShadowSupportBillingClient.consumeCode = BillingResponseCode.ERROR
        update(supportPurchase(pending))
        assertTrue(storedMarker())
        restartOffline()
        assertTrue(SupportBilling.needsReconciliation)
        assertTrue(SupportBilling.checkoutBlocked)

        ShadowSupportBillingClient.connectionCode = BillingResponseCode.OK
        ShadowSupportBillingClient.ownedCode = BillingResponseCode.SERVICE_DISCONNECTED
        reconnect()
        assertEquals(SupportBilling.Availability.Ready, SupportBilling.availability)
        assertTrue(storedMarker())
        assertTrue(SupportBilling.checkoutBlocked)

        ShadowSupportBillingClient.ownedCode = BillingResponseCode.OK
        reconnect()
        assertFalse(storedMarker())
        assertFalse(SupportBilling.checkoutBlocked)
        assertNull(SupportBilling.outcome)
    }

    @Test
    fun ambiguousCheckoutCallbackWhileClosedSurvivesDismissalAndUnrelatedConsumption() {
        for (code in listOf(BillingResponseCode.SERVICE_DISCONNECTED, BillingResponseCode.ERROR, BillingResponseCode.BILLING_UNAVAILABLE)) {
            buy()
            SupportBilling.sheetVisible = false
            SupportBilling.clearOutcome()
            SupportBilling.onPurchasesUpdated(billingResult(code), null)
            shadowOf(Looper.getMainLooper()).idle()
            assertNull(SupportBilling.inFlight)
            update(supportPurchase(token = "other-$code", product = SupportTier.Large))
            assertTrue(storedMarker())
            assertEquals(SupportBilling.Outcome.Failed, SupportBilling.outcome)
            reconnect()
            assertFalse(storedMarker())
        }
    }

    @Test
    fun cancellationKeepsMarkerUntilInventorySucceeds() {
        buy()
        ShadowSupportBillingClient.ownedCode = BillingResponseCode.ERROR
        SupportBilling.onPurchasesUpdated(billingResult(BillingResponseCode.USER_CANCELED), null)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(storedMarker())
        ShadowSupportBillingClient.ownedCode = BillingResponseCode.OK
        reconnect()
        assertFalse(storedMarker())
    }

    @Test
    fun emptyPurchaseUpdateCannotConfirmAnEmptyInventory() {
        buy()
        update()
        SupportBilling.clearOutcome()
        assertNull(SupportBilling.inFlight)
        assertEquals(SupportBilling.Outcome.Failed, SupportBilling.outcome)
        assertTrue(storedMarker())
        reconnect()
        assertFalse(storedMarker())
    }

    @Test
    fun duplicateCallbackFromAnOlderDonationCannotFinishTheNextCheckout() {
        val old = supportPurchase()
        ShadowSupportBillingClient.owned = listOf(old)
        reconnect()
        buy()
        update(old)
        assertEquals(SupportTier.Tiny.productId, SupportBilling.inFlight)
        assertTrue(storedMarker())
        assertEquals(1, ShadowSupportBillingClient.consumptions)
        update(supportPurchase(token = "new"))
        assertNull(SupportBilling.inFlight)
        assertFalse(storedMarker())
        assertEquals(2, ShadowSupportBillingClient.consumptions)
    }

    @Test fun inventoryThenCallbackConsumesAndThanksOnlyOnce() = checkOverlappingReports(inventoryFirst = true)

    @Test fun callbackThenInventoryConsumesAndThanksOnlyOnce() = checkOverlappingReports(inventoryFirst = false)

    private fun checkOverlappingReports(inventoryFirst: Boolean) {
        buy()
        val purchase = supportPurchase()
        ShadowSupportBillingClient.owned = listOf(purchase)
        lateinit var finishConsumption: () -> Unit
        ShadowSupportBillingClient.deliverConsumption = { finishConsumption = it }
        if (inventoryFirst) {
            reconnect()
            update(purchase)
        } else {
            update(purchase)
            reconnect()
        }
        assertTrue(SupportBilling.isReconciling)
        assertTrue(storedMarker())
        finishConsumption()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(SupportBilling.isReconciling)
        assertEquals(SupportBilling.Outcome.Thanks, SupportBilling.outcome)
        SupportBilling.clearOutcome()
        update(purchase, supportPurchase(pending = true))
        assertEquals(1, ShadowSupportBillingClient.consumptions)
        assertNull(SupportBilling.outcome)
        assertFalse(storedMarker())
    }

    @Test fun notOwnedWithAbsentTokenRetiresIt() = checkNotOwned(stillOwned = false)

    @Test fun notOwnedWithConfirmedOwnershipRetainsWarning() = checkNotOwned(stillOwned = true)

    @Test fun notOwnedWithFailedOwnershipCheckRetainsWarning() = checkNotOwned(stillOwned = false, queryFails = true)

    private fun checkNotOwned(stillOwned: Boolean, queryFails: Boolean = false) {
        val purchase = supportPurchase()
        ShadowSupportBillingClient.consumeCode = BillingResponseCode.ITEM_NOT_OWNED
        ShadowSupportBillingClient.owned = if (stillOwned) listOf(purchase) else emptyList()
        if (queryFails) ShadowSupportBillingClient.ownedCode = BillingResponseCode.SERVICE_DISCONNECTED
        lateinit var finishQuery: () -> Unit
        ShadowSupportBillingClient.deliverOwned = { finishQuery = it }
        update(purchase)
        assertTrue(storedMarker())
        assertNull(SupportBilling.outcome)
        finishQuery()
        shadowOf(Looper.getMainLooper()).idle()
        val unresolved = stillOwned || queryFails
        assertEquals(unresolved, storedMarker())
        assertEquals(if (unresolved) SupportBilling.Outcome.Failed else null, SupportBilling.outcome)
        if (!unresolved) update(purchase)
        assertEquals(1, ShadowSupportBillingClient.consumptions)
    }

    @Test
    fun absentDisputedTokenDoesNotClearAnotherPendingDonation() {
        ShadowSupportBillingClient.consumeCode = BillingResponseCode.ITEM_NOT_OWNED
        ShadowSupportBillingClient.owned = listOf(supportPurchase(pending = true, token = "other"))
        update(supportPurchase())
        assertEquals(SupportBilling.Outcome.Pending, SupportBilling.outcome)
        assertTrue(storedMarker())
        assertTrue(SupportBilling.checkoutBlocked)
    }

    @Test
    fun pendingPurchaseBlocksCheckoutEvenWhenAnotherTokenFailsOrIsConsumed() {
        val pending = supportPurchase(pending = true, token = "pending")
        val purchased = supportPurchase()
        ShadowSupportBillingClient.owned = listOf(pending, purchased)
        ShadowSupportBillingClient.consumeCode = BillingResponseCode.ERROR
        reconnect()
        assertEquals(SupportBilling.Outcome.Failed, SupportBilling.outcome)
        buy()
        assertEquals(0, ShadowSupportBillingClient.launches)
        ShadowSupportBillingClient.consumeCode = BillingResponseCode.OK
        update(purchased)
        assertEquals(SupportBilling.Outcome.Thanks, SupportBilling.outcome)
        assertTrue(storedMarker())
        buy()
        assertEquals(0, ShadowSupportBillingClient.launches)
        SupportBilling.clearOutcome()
        update(supportPurchase(token = "pending"))
        assertFalse(storedMarker())
    }

    private fun buy() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            SupportBilling.buy(activity.get(), SupportTier.Tiny, SupportPromptAnalyticsSession(SupportPromptSource.Home) {})
        } finally {
            activity.pause().stop().destroy()
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun update(vararg purchases: Purchase) {
        SupportBilling.onPurchasesUpdated(billingResult(BillingResponseCode.OK), purchases.toMutableList())
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun reconnect() {
        SupportBilling.connect(ApplicationProvider.getApplicationContext())
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun restartOffline() {
        resetSupportBillingForTest(preserveMarker = true)
        ShadowSupportBillingClient.connectionCode = BillingResponseCode.BILLING_UNAVAILABLE
        reconnect()
        assertEquals(SupportBilling.Availability.Unavailable, SupportBilling.availability)
    }

    private fun storedMarker() = billingPreferences().getBoolean("donation_needs_reconciliation", false)
}

internal fun supportPurchase(pending: Boolean = false, token: String = "test-token", product: SupportTier = SupportTier.Tiny) = Purchase(
    """{"productId":"${product.productId}","purchaseToken":"$token","purchaseState":${if (pending) 4 else 0}}""",
    "test-signature",
)

internal fun billingResult(code: Int): BillingResult = BillingResult.newBuilder().setResponseCode(code).build()

private fun billingPreferences() = ApplicationProvider.getApplicationContext<Context>()
    .getSharedPreferences("support_billing", Context.MODE_PRIVATE)

internal fun resetSupportBillingForTest(preserveMarker: Boolean = false) {
    if (!preserveMarker) billingPreferences().edit().clear().commit()
    ShadowSupportBillingClient.owned = emptyList()
    ShadowSupportBillingClient.connectionCode = BillingResponseCode.OK
    ShadowSupportBillingClient.launchCode = BillingResponseCode.OK
    ShadowSupportBillingClient.detailsCode = BillingResponseCode.OK
    ShadowSupportBillingClient.ownedCode = BillingResponseCode.OK
    ShadowSupportBillingClient.consumeCode = BillingResponseCode.OK
    ShadowSupportBillingClient.consumptions = 0
    ShadowSupportBillingClient.launches = 0
    ShadowSupportBillingClient.onLaunch = {}
    ShadowSupportBillingClient.deliverOwned = { it() }
    ShadowSupportBillingClient.deliverConsumption = { it() }
    ReflectionHelpers.setField(
        SupportBilling, "client", Shadow.newInstanceOf(Class.forName("com.android.billingclient.api.BillingClientImpl")),
    )
    ReflectionHelpers.getField<kotlinx.coroutines.Job?>(SupportBilling, "connectJob")?.cancel()
    ReflectionHelpers.setField(SupportBilling, "connectJob", null)
    ReflectionHelpers.setField(SupportBilling, "preferences", null)
    ReflectionHelpers.setField(SupportBilling, "playConfirmed", false)
    ReflectionHelpers.getField<MutableState<Boolean>>(SupportBilling, "needsReconciliation\$delegate").value = false
    ReflectionHelpers.getField<MutableState<String?>>(SupportBilling, "inFlight\$delegate").value = null
    ReflectionHelpers.getField<MutableState<Set<String?>>>(SupportBilling, "unverifiedProducts\$delegate").value = emptySet()
    ReflectionHelpers.getField<MutableMap<String, SupportBilling.Outcome>>(SupportBilling, "unresolvedPurchases").clear()
    ReflectionHelpers.getField<MutableSet<String>>(SupportBilling, "processedTokens").clear()
    ReflectionHelpers.getField<MutableSet<String>>(SupportBilling, "silentlyConsumedTokens").clear()
    SupportBilling.qaPrices = null
    SupportBilling.qaUnavailable = false
    SupportBilling.sheetVisible = false
    SupportBilling.clearOutcome()
    SupportPrompt.resetForTest(ApplicationProvider.getApplicationContext())
}

/** Play's boundary only: the production recovery and outcome code still runs in tests. */
// Shadow methods retain Play's signatures; unused inputs and readiness are intentional.
@Suppress("UnusedParameter", "FunctionOnlyReturningConstant")
@Implements(className = "com.android.billingclient.api.BillingClientImpl", isInAndroidSdk = false)
class ShadowSupportBillingClient {
    @Implementation fun isReady() = connectionCode == BillingResponseCode.OK

    @Implementation
    fun startConnection(listener: BillingClientStateListener) {
        listener.onBillingSetupFinished(billingResult(connectionCode))
    }

    @Implementation
    fun launchBillingFlow(activity: Activity, params: BillingFlowParams): BillingResult {
        launches++
        onLaunch()
        return billingResult(launchCode)
    }

    @Implementation
    fun queryProductDetailsAsync(params: QueryProductDetailsParams, listener: ProductDetailsResponseListener) {
        val product = ProductDetails::class.java.getDeclaredConstructor(String::class.java).apply { isAccessible = true }
            .newInstance(
                """{"productId":"support_tiny","type":"inapp","title":"Tiny donation","name":"Tiny donation",
                    "description":"A one-time donation to SceneView","oneTimePurchaseOfferDetails":{
                    "formattedPrice":"$0.99","priceAmountMicros":990000,"priceCurrencyCode":"USD"}}""",
            )
        val products = if (detailsCode == BillingResponseCode.OK) listOf(product) else emptyList()
        listener.onProductDetailsResponse(
            billingResult(detailsCode),
            QueryProductDetailsResult.create(products, emptyList()),
        )
    }

    @Implementation
    fun queryPurchasesAsync(params: QueryPurchasesParams, listener: PurchasesResponseListener) {
        deliverOwned { listener.onQueryPurchasesResponse(billingResult(ownedCode), owned) }
    }

    @Implementation
    fun consumeAsync(params: ConsumeParams, listener: ConsumeResponseListener) {
        consumptions++
        deliverConsumption { listener.onConsumeResponse(billingResult(consumeCode), params.purchaseToken) }
    }

    companion object {
        var owned: List<Purchase> = emptyList()
        var connectionCode = BillingResponseCode.OK
        var launches = 0
        var onLaunch: () -> Unit = {}
        var launchCode = BillingResponseCode.OK
        var detailsCode = BillingResponseCode.OK
        var ownedCode = BillingResponseCode.OK
        var consumeCode = BillingResponseCode.OK
        var consumptions = 0
        var deliverOwned: (() -> Unit) -> Unit = { it() }
        var deliverConsumption: (() -> Unit) -> Unit = { it() }
    }
}
