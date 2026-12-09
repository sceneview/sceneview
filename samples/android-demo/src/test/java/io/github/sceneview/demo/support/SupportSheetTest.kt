package io.github.sceneview.demo.support

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.android.billingclient.api.BillingClient.BillingResponseCode
import io.github.sceneview.demo.R
import io.github.sceneview.demo.telemetry.AnalyticsEvent
import io.github.sceneview.demo.telemetry.DemoAnalytics
import io.github.sceneview.demo.telemetry.NoOpDemoAnalytics
import io.github.sceneview.demo.telemetry.SupportPromptSource
import io.github.sceneview.demo.telemetry.SupportResult
import io.github.sceneview.demo.telemetry.Telemetry
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast

/** The sheet and its body: local prices, saved selection, fallback, exits and a persistent thank-you. */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34], qualifiers = "w360dp-h800dp-notnight-xhdpi",
    shadows = [ShadowSupportBillingClient::class, SupportSheetTelemetryShadow::class],
)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SupportSheetTest {
    @get:Rule val rule = createComposeRule()

    @Before
    fun resetSheet() {
        resetSupportBillingForTest()
        SupportSheetTelemetryShadow.results.clear()
    }

    @After
    fun clearBilling() {
        SupportBilling.qaPrices = null
        SupportBilling.qaUnavailable = false
        SupportBilling.sheetVisible = false
        SupportBilling.clearOutcome()
    }

    private val prices = mapOf(
        "support_tiny" to "$0.99", "support_small" to "$2.99",
        "support_medium" to "$9.99", "support_large" to "$24.99",
    )

    @Test fun light() = checkReady(dark = false)

    @Test
    @Config(qualifiers = "w360dp-h800dp-night-xhdpi")
    fun dark() = checkReady(dark = true)

    @Test fun lightWithLargeText() = checkReady(dark = false, fontScale = 1.3f)

    @Test
    @Config(qualifiers = "w360dp-h800dp-night-xhdpi")
    fun darkWithLargeText() = checkReady(dark = true, fontScale = 1.3f)

    private fun checkReady(dark: Boolean, fontScale: Float = 1f) {
        val launches = mutableListOf<SupportTier>()
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                SceneViewDemoTheme(darkTheme = dark) {
                    Surface {
                        SupportSheetContent(
                            mode = SupportSheetMode.Prompt,
                            availability = SupportBilling.Availability.Ready,
                            prices = prices,
                            inFlight = null,
                            outcome = null,
                            onTierClick = launches::add,
                            onExternalDonationClick = {}, onNotNow = {}, onOptOut = {}, onDone = {},
                        )
                    }
                }
            }
        }
        rule.onNodeWithText("Donate $0.99 via Google Play").assertIsDisplayed()
        rule.onNodeWithText("Tiny donation").assertIsSelected()
        assertNoExternalDonationLinks()
        val labels = listOf(
            "Donate $0.99 via Google Play", "Tiny donation", "Small donation", "Medium donation", "Large donation",
            "Don't ask again", "Not now",
        )
        for (text in labels) {
            val layouts = mutableListOf<TextLayoutResult>()
            rule.onNodeWithText(text, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertTrue("$text has a layout", layouts.isNotEmpty())
            assertSupportTextFits(text, layouts.single(), fontScale)
        }
        rule.onNodeWithText("Everything you just tried is open source.").performScrollTo()
        capture("ready-${if (dark) "dark" else "light"}-$fontScale")
        rule.onNodeWithText("Large donation").performClick().assertIsSelected()
        rule.onNodeWithText("Tiny donation").assertIsNotSelected()
        assertTrue("Selecting another tier does not launch Play", launches.isEmpty())
        rule.onNodeWithText("Donate $24.99 via Google Play").performClick()
        assertEquals(listOf(SupportTier.Large), launches)
        rule.onNodeWithText("Tiny donation").performClick()
        rule.onNodeWithText("Donate $0.99 via Google Play").performClick()
        assertEquals(listOf(SupportTier.Large, SupportTier.Tiny), launches)
    }

    @Test
    fun missingTinyUsesSmallAndKeepsTheLocalizedPrice() {
        var launched: SupportTier? = null
        rule.setContent {
            SceneViewDemoTheme {
                Surface {
                    SupportSheetContent(
                        mode = SupportSheetMode.Menu,
                        availability = SupportBilling.Availability.Ready,
                        prices = mapOf("support_small" to "R$ 4,99"),
                        inFlight = null, outcome = null,
                        onTierClick = { launched = it },
                        onExternalDonationClick = {},
                        onNotNow = {}, onOptOut = {}, onDone = {},
                    )
                }
            }
        }
        rule.onNodeWithText("Tiny donation").assertDoesNotExist()
        rule.onNodeWithText("Medium donation").assertDoesNotExist()
        rule.onNodeWithText("Large donation").assertDoesNotExist()
        rule.onNodeWithText("Small donation").assertIsSelected()
        rule.onNodeWithText("Not now").assertDoesNotExist()
        rule.onNodeWithText("Don't ask again").assertDoesNotExist()
        rule.onNodeWithText("Donate R$ 4,99 via Google Play").performClick()
        assertEquals(SupportTier.Small, launched)
        rule.onNodeWithText("Building an app with SceneView? Sponsor as a team →").assertDoesNotExist()
        assertNoExternalDonationLinks()
    }

    @Test
    fun externalLinksAppearOnlyOncePlayIsUnavailable() {
        val availability = mutableStateOf(SupportBilling.Availability.Connecting)
        val links = mutableListOf<DonationChannel>()
        var notNow = 0
        var never = 0
        rule.setContent {
            SceneViewDemoTheme {
                Surface {
                    SupportSheetContent(
                        mode = SupportSheetMode.Prompt,
                        availability = availability.value,
                        prices = prices,
                        inFlight = null,
                        outcome = null,
                        onTierClick = {},
                        onExternalDonationClick = links::add,
                        onNotNow = { notNow++ }, onOptOut = { never++ }, onDone = {},
                    )
                }
            }
        }
        rule.onNodeWithText("Loading Google Play donation amounts…").assertIsDisplayed()
        assertNoExternalDonationLinks()
        rule.runOnIdle { availability.value = SupportBilling.Availability.Unavailable }
        rule.onNodeWithText("Tiny donation").assertDoesNotExist()
        rule.onNodeWithText("Google Play donations are currently unavailable.").assertIsDisplayed()
        rule.onNodeWithText("Donating in the app unlocks nothing. Every feature stays free.").assertIsDisplayed()
        capture("unavailable")
        rule.onNodeWithText("Donate on Open Collective").performScrollTo().assertIsDisplayed().performClick()
        rule.onNodeWithText("Donate on GitHub Sponsors").performScrollTo().assertIsDisplayed().performClick()
        rule.onNodeWithText("Not now").performScrollTo().performClick()
        rule.onNodeWithText("Don't ask again").performScrollTo().performClick()
        assertEquals(listOf(DonationChannel.OpenCollective, DonationChannel.GitHubSponsors), links)
        assertEquals(1, notNow)
        assertEquals(1, never)
        rule.runOnIdle { availability.value = SupportBilling.Availability.Ready }
        rule.onNodeWithText("Donate $0.99 via Google Play").assertExists()
        assertNoExternalDonationLinks()
    }

    @Test
    fun failedPlayDonationNeverOffersAnotherPaymentChannel() {
        showAboutSheet()
        ShadowSupportBillingClient.launchCode = BillingResponseCode.ERROR
        rule.onNodeWithText("Donate $0.99 via Google Play").performClick()
        rule.onNodeWithText("Check your Google Play purchase history", substring = true).assertExists()
        ShadowSupportBillingClient.launchCode = BillingResponseCode.BILLING_UNAVAILABLE
        ShadowSupportBillingClient.ownedCode = BillingResponseCode.SERVICE_DISCONNECTED
        rule.onNodeWithText("Donate $0.99 via Google Play").performClick()
        rule.onNodeWithText("Google Play donations are currently unavailable.").assertExists()
        assertNoExternalDonationLinks()
    }

    @Test
    fun readyWithoutAPriceUsesTheSameFallbackAndPurchaseHistoryAsUnavailablePlay() {
        val marked = mutableStateOf(false)
        val checkout = mutableStateOf<String?>(null)
        val reconciling = mutableStateOf(false)
        rule.setContent {
            SceneViewDemoTheme {
                SupportSheetContent(
                    mode = SupportSheetMode.About,
                    availability = SupportBilling.Availability.Ready,
                    prices = mapOf(SupportTier.Tiny.productId to " "),
                    inFlight = checkout.value, outcome = null, isReconciling = reconciling.value,
                    needsReconciliation = marked.value,
                    onTierClick = {}, onExternalDonationClick = {}, onNotNow = {}, onOptOut = {}, onDone = {},
                )
            }
        }
        rule.onNodeWithText("Google Play donations are currently unavailable.").assertExists()
        rule.onNodeWithText("Donate on Open Collective").assertExists()
        rule.onNodeWithText("Donate on GitHub Sponsors").assertExists()
        rule.runOnIdle { checkout.value = SupportTier.Tiny.productId }
        assertNoExternalDonationLinks()
        rule.runOnIdle {
            checkout.value = null
            reconciling.value = true
        }
        assertNoExternalDonationLinks()
        rule.runOnIdle {
            reconciling.value = false
            marked.value = true
        }
        rule.onNodeWithText("Check your Google Play purchase history", substring = true).assertExists()
        assertNoExternalDonationLinks()
    }

    @Test
    fun disconnectAfterCheckoutClosesLeavesPurchaseHistoryOnReopening() {
        val visible = showAboutSheet()
        rule.onNodeWithText("Donate $0.99 via Google Play").performClick()
        rule.onNode(isDialog()).performTouchInput { click(Offset(1f, 1f)) }
        rule.runOnIdle {
            SupportBilling.onPurchasesUpdated(billingResult(BillingResponseCode.SERVICE_DISCONNECTED), null)
            ShadowSupportBillingClient.connectionCode = BillingResponseCode.BILLING_UNAVAILABLE
            visible.value = true
        }
        rule.onNodeWithText("Google Play donations are currently unavailable.").assertExists()
        rule.onNodeWithText("Check your Google Play purchase history", substring = true).assertExists()
        assertNoExternalDonationLinks()
    }

    @Test
    fun aConsumptionWarningCannotEnableCheckoutWhileAnotherTokenIsPending() {
        showAboutSheet()
        rule.runOnIdle {
            ShadowSupportBillingClient.consumeCode = BillingResponseCode.ERROR
            ShadowSupportBillingClient.owned = listOf(supportPurchase(), supportPurchase(pending = true, token = "pending"))
            SupportBilling.connect(ApplicationProvider.getApplicationContext())
        }
        rule.onNodeWithText("Check your Google Play purchase history", substring = true).assertExists()
        rule.onNodeWithText("Donate $0.99 via Google Play").assertIsNotEnabled()
        rule.onNodeWithText("Tiny donation").assertIsNotEnabled()
        assertNoExternalDonationLinks()
    }

    @Test fun delayedOwnedPurchaseAtLaunchKeepsLinksHidden() = checkDelayedRecovery(atLaunch = true)

    @Test fun delayedOwnedPurchaseInCallbackKeepsLinksHidden() = checkDelayedRecovery(atLaunch = false)

    private fun checkDelayedRecovery(atLaunch: Boolean) {
        showAboutSheet()
        lateinit var finishOwnedQuery: () -> Unit
        lateinit var finishConsumption: () -> Unit
        ShadowSupportBillingClient.detailsCode = BillingResponseCode.ERROR
        ShadowSupportBillingClient.owned = listOf(supportPurchase())
        ShadowSupportBillingClient.deliverOwned = { finishOwnedQuery = it }
        ShadowSupportBillingClient.deliverConsumption = { finishConsumption = it }
        if (atLaunch) ShadowSupportBillingClient.launchCode = BillingResponseCode.ITEM_ALREADY_OWNED
        rule.onNodeWithText("Donate $0.99 via Google Play").performClick()
        if (!atLaunch) rule.runOnIdle {
            SupportBilling.onPurchasesUpdated(billingResult(BillingResponseCode.ITEM_ALREADY_OWNED), null)
        }

        rule.onNodeWithText("Google Play donations are currently unavailable.").assertExists()
        assertNoExternalDonationLinks()
        rule.runOnIdle { finishOwnedQuery() }
        assertNoExternalDonationLinks()
        rule.runOnIdle { finishConsumption() }
        rule.onNodeWithText("Thank you for your donation!").assertIsDisplayed()
        assertNoExternalDonationLinks()
    }

    @Test
    fun reopeningAboutKeepsThePurchaseWarningUntilPlayConfirmsNothingIsOwned() {
        val visible = showAboutSheet()
        ShadowSupportBillingClient.consumeCode = BillingResponseCode.ERROR
        rule.runOnIdle {
            SupportBilling.onPurchasesUpdated(billingResult(BillingResponseCode.OK), mutableListOf(supportPurchase()))
        }
        val warning = rule.onNodeWithText("Check your Google Play purchase history", substring = true)
        warning.assertExists()
        rule.onNode(isDialog()).performTouchInput { click(Offset(1f, 1f)) }
        warning.assertDoesNotExist()

        ShadowSupportBillingClient.detailsCode = BillingResponseCode.ERROR
        ShadowSupportBillingClient.ownedCode = BillingResponseCode.SERVICE_UNAVAILABLE
        rule.runOnIdle { visible.value = true }
        rule.onNodeWithText("Google Play donations are currently unavailable.").assertExists()
        warning.assertExists()
        assertNoExternalDonationLinks()

        ShadowSupportBillingClient.ownedCode = BillingResponseCode.OK
        rule.runOnIdle { SupportBilling.connect(ApplicationProvider.getApplicationContext()) }
        warning.assertDoesNotExist()
        rule.onNodeWithText("Donate on Open Collective").assertExists()
        rule.onNodeWithText("Donate on GitHub Sponsors").assertExists()
    }

    private fun showAboutSheet(): MutableState<Boolean> {
        val visible = mutableStateOf(true)
        rule.setContent {
            SceneViewDemoTheme {
                if (visible.value) SupportSheet(mode = SupportSheetMode.About, onDismiss = { visible.value = false })
            }
        }
        rule.onNodeWithText("Donate $0.99 via Google Play").assertIsDisplayed().assertIsEnabled()
        return visible
    }

    private fun assertNoExternalDonationLinks() {
        rule.onNodeWithText("Donate on Open Collective").assertDoesNotExist()
        rule.onNodeWithText("Donate on GitHub Sponsors").assertDoesNotExist()
    }

    @Test
    fun successfulPurchaseShowsThanksInTheSheetUntilDone() {
        val outcome = mutableStateOf<SupportBilling.Outcome?>(null)
        var done = 0
        rule.setContent {
            SceneViewDemoTheme {
                Surface {
                    SupportSheetContent(
                        mode = SupportSheetMode.Home,
                        availability = SupportBilling.Availability.Ready,
                        prices = prices, inFlight = null, outcome = outcome.value,
                        onTierClick = { outcome.value = SupportBilling.Outcome.Thanks },
                        onExternalDonationClick = {}, onNotNow = {}, onOptOut = {}, onDone = { done++ },
                    )
                }
            }
        }
        rule.onNodeWithText("Donate to SceneView").assertIsDisplayed()
        rule.onNodeWithText("Donate $0.99 via Google Play").performClick()
        rule.onNodeWithText("Thank you for your donation!").assertIsDisplayed()
        assertNoExternalDonationLinks()
        rule.onNodeWithText("Donate $0.99 via Google Play").assertDoesNotExist()
        rule.mainClock.advanceTimeBy(30_000)
        rule.onNodeWithText("Thank you for your donation!").assertIsDisplayed()
        assertEquals(0, done)
        capture("thanks")
        rule.onNodeWithText("Done").performClick()
        assertEquals(1, done)
    }


    @Test
    fun selectedTierSurvivesSavedStateRestoration() {
        val restoration = StateRestorationTester(rule)
        var launched: SupportTier? = null
        restoration.setContent {
            SceneViewDemoTheme {
                SupportSheetContent(
                    mode = SupportSheetMode.Home,
                    availability = SupportBilling.Availability.Ready,
                    prices = prices, inFlight = null, outcome = null,
                    onTierClick = { launched = it },
                    onExternalDonationClick = {}, onNotNow = {}, onOptOut = {}, onDone = {},
                )
            }
        }
        rule.onNodeWithText("Large donation").performClick().assertIsSelected()
        restoration.emulateSavedInstanceStateRestore()
        rule.onNodeWithText("Large donation").assertIsSelected()
        rule.onNodeWithText("Tiny donation").assertIsNotSelected()
        rule.onNodeWithText("Donate $24.99 via Google Play").performClick()
        assertEquals(SupportTier.Large, launched)
    }

    @Test
    fun longLocalPricesFitEqualHeightTilesWithLargeText() {
        val longPrices = mapOf(
            "support_tiny" to "99,00 ₹", "support_small" to "299,00 ₹",
            "support_medium" to "1 099,00 ₹", "support_large" to "2 499,00 ₹",
        )
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.3f)) {
                SceneViewDemoTheme {
                    Surface {
                        SupportSheetContent(
                            mode = SupportSheetMode.Prompt,
                            availability = SupportBilling.Availability.Ready,
                            prices = longPrices, inFlight = null, outcome = null,
                            onTierClick = {}, onExternalDonationClick = {}, onNotNow = {}, onOptOut = {}, onDone = {},
                        )
                    }
                }
            }
        }
        val heights = listOf("Tiny donation", "Small donation", "Medium donation", "Large donation").map {
            val bounds = rule.onNodeWithText(it).assertIsDisplayed().getUnclippedBoundsInRoot()
            bounds.bottom - bounds.top
        }
        assertEquals("All four tiles have the same height", 1, heights.distinct().size)
        longPrices.values.forEach { price ->
            val layouts = mutableListOf<TextLayoutResult>()
            rule.onNodeWithText(price, useUnmergedTree = true).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertEquals("$price stays on one line", 1, layout.lineCount)
            assertFalse("$price fits at fontScale 1.3", layout.hasVisualOverflow)
            assertFalse("$price is not ellipsized", layout.isLineEllipsized(0))
        }
        capture("ready-long-price-light-1.3")
    }

    @Test
    fun fullSheetKeepsThanksUntilDoneAndClearsItOnClose() {
        val dismissed = showThanksSheet()
        rule.mainClock.advanceTimeBy(30_000)
        rule.runOnIdle {
            SupportBilling.onPurchasesUpdated(billingResult(BillingResponseCode.ERROR), null)
        }
        rule.onNodeWithText("Thank you for your donation!").assertIsDisplayed()
        assertEquals(0, dismissed.value)
        rule.onNodeWithText("Done").performClick()
        rule.onNodeWithText("Done").assertDoesNotExist()
        assertEquals(1, dismissed.value)
        assertEquals(SupportBilling.Outcome.Failed, SupportBilling.outcome)
    }

    @Test
    fun fullSheetBackActsAsDone() {
        val dismissed = showThanksSheet()
        rule.runOnUiThread {
            val dialog = requireNotNull(ShadowDialog.getLatestDialog())
            dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
            dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        }
        rule.waitForIdle()
        assertEquals(1, dismissed.value)
        assertEquals(null, SupportBilling.outcome)
        rule.onNodeWithText("Done").assertDoesNotExist()
    }

    @Test
    fun fullSheetScrimActsAsDone() {
        val dismissed = showThanksSheet()
        rule.onNode(isDialog()).performTouchInput { click(Offset(1f, 1f)) }
        rule.waitForIdle()
        assertEquals(1, dismissed.value)
        assertEquals(null, SupportBilling.outcome)
    }

    private fun showThanksSheet(): MutableState<Int> {
        val dismissed = mutableStateOf(0)
        val visible = mutableStateOf(true)
        SupportBilling.qaPrices = prices
        rule.setContent {
            SceneViewDemoTheme {
                if (visible.value) SupportSheet(
                    mode = SupportSheetMode.Home,
                    onDismiss = { dismissed.value++; visible.value = false },
                )
            }
        }
        rule.onNodeWithText("Donate $0.99 via Google Play").assertIsDisplayed()
        rule.runOnIdle { SupportBilling.forceOutcome(SupportBilling.Outcome.Thanks) }
        rule.onNodeWithText("Thank you for your donation!").assertIsDisplayed()
        return dismissed
    }

    @Test
    fun unavailableWithoutBrowserShowsTheUrlAndKeepsTheSheetOpen() {
        SupportBilling.qaUnavailable = true
        var dismissals = 0
        rule.setContent {
            val baseContext = LocalContext.current
            val context = object : ContextWrapper(baseContext) {
                override fun startActivity(intent: Intent) { throw ActivityNotFoundException("No browser") }
            }
            CompositionLocalProvider(LocalContext provides context) {
                SceneViewDemoTheme { SupportSheet(mode = SupportSheetMode.Home, onDismiss = { dismissals++ }) }
            }
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        for (channel in DonationChannel.entries) {
            rule.onNodeWithText(context.getString(channel.label)).performScrollTo().performClick()
            assertEquals(context.getString(R.string.about_no_browser, channel.url), ShadowToast.getTextOfLatestToast())
            assertEquals(0, dismissals)
            assertTrue(SupportSheetTelemetryShadow.results.isEmpty())
        }
    }

    @Test fun openCollectiveOpensBeforeDismissal() =
        checkExternalLaunch("Donate on Open Collective", "https://opencollective.com/sceneview", SupportResult.OpenCollective)

    @Test fun gitHubSponsorsOpensBeforeDismissal() =
        checkExternalLaunch("Donate on GitHub Sponsors", "https://github.com/sponsors/sceneview", SupportResult.GitHubSponsors)

    private fun checkExternalLaunch(label: String, url: String, result: SupportResult) {
        SupportBilling.qaUnavailable = true
        val visible = mutableStateOf(true)
        val actions = mutableListOf<String>()
        rule.setContent {
            val baseContext = LocalContext.current
            val context = object : ContextWrapper(baseContext) {
                override fun startActivity(intent: Intent) {
                    actions += "${intent.action} ${intent.dataString}"
                }
            }
            CompositionLocalProvider(LocalContext provides context) {
                SceneViewDemoTheme {
                    if (visible.value) SupportSheet(mode = SupportSheetMode.Menu, onDismiss = {
                        actions += "dismiss"
                        visible.value = false
                    })
                }
            }
        }
        rule.onNodeWithText(label).performScrollTo().performClick()
        rule.onNodeWithText(label).assertDoesNotExist()
        assertEquals(listOf("${Intent.ACTION_VIEW} $url", "dismiss"), actions)
        assertEquals(
            listOf(AnalyticsEvent.SupportPromptResult(result, SupportPromptSource.Menu)),
            SupportSheetTelemetryShadow.results,
        )
    }

    private fun capture(name: String) {
        val image = rule.onRoot().captureToImage().asAndroidBitmap()
        val file = File("build/support-sheet-renders/$name.png")
        requireNotNull(file.parentFile).mkdirs()
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

/** Observe support results at the telemetry boundary while exercising the real sheet session. */
@Implements(Telemetry::class, isInAndroidSdk = false)
class SupportSheetTelemetryShadow {
    @Implementation fun getAnalytics(): DemoAnalytics = recorder

    companion object {
        val results = mutableListOf<AnalyticsEvent.SupportPromptResult>()
        private val recorder = object : DemoAnalytics by NoOpDemoAnalytics {
            override fun log(event: AnalyticsEvent) {
                if (event is AnalyticsEvent.SupportPromptResult) results += event
            }
        }
    }
}

/** Check glyph widths: a paragraph may keep its parent's width after Text wraps to its content. */
internal fun assertSupportTextFits(text: String, layout: TextLayoutResult, fontScale: Float) {
    assertFalse("$text clipped vertically at $fontScale", layout.didOverflowHeight)
    repeat(layout.lineCount) { line ->
        assertFalse("$text ellipsized at $fontScale", layout.isLineEllipsized(line))
        val lineWidth = layout.getLineRight(line) - layout.getLineLeft(line)
        // Text measures to whole pixels while its glyph positions retain fractional pixels.
        assertTrue("$text clipped horizontally at $fontScale", lineWidth <= layout.size.width + 1f)
    }
    assertEquals("$text is fully laid out", text.length, layout.getLineEnd(layout.lineCount - 1))
}
