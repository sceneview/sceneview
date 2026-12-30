package io.github.sceneview.demo.support

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.os.Looper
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
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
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
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import io.github.sceneview.demo.DemoApplication
import io.github.sceneview.demo.R
import io.github.sceneview.demo.telemetry.AnalyticsEvent
import io.github.sceneview.demo.telemetry.DemoAnalytics
import io.github.sceneview.demo.telemetry.NoOpDemoAnalytics
import io.github.sceneview.demo.telemetry.SessionAsks
import io.github.sceneview.demo.telemetry.SupportPromptSource
import io.github.sceneview.demo.telemetry.SupportResult
import io.github.sceneview.demo.telemetry.Telemetry
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import org.robolectric.util.ReflectionHelpers

/** The sheet and its body: install sources, local prices, saved selection, exits and a persistent thank-you. */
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
                            onNotNow = {}, onOptOut = {}, onDone = {},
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
    fun playInstallKeepsExternalLinksHiddenWhenBillingBecomesUnavailable() {
        setInstaller("com.android.vending")
        var notNow = 0
        var never = 0
        rule.setContent {
            SceneViewDemoTheme {
                SupportSheet(mode = SupportSheetMode.Prompt, onDismiss = { notNow++ }, onOptOut = { never++ })
            }
        }
        assertNoExternalDonationLinks()
        ShadowSupportBillingClient.launchCode = BillingResponseCode.BILLING_UNAVAILABLE
        rule.onNodeWithText("Donate $0.99 via Google Play").performClick()
        rule.onNodeWithText("Donations through Google Play are unavailable right now.").assertIsDisplayed()
        rule.onNodeWithText("Tiny donation").assertDoesNotExist()
        assertNoExternalDonationLinks()
        capture("unavailable", rule.onNode(isDialog()))
        rule.onNodeWithText("Not now").performScrollTo().performClick()
        rule.onNodeWithText("Don't ask again").performScrollTo().performClick()
        assertEquals(1, notNow)
        assertEquals(1, never)
    }

    @Test
    fun automaticPlayPromptCountsAsASessionAskOnlyAfterAnOfferArrives() {
        setInstaller("com.android.vending")
        val app = ApplicationProvider.getApplicationContext<DemoApplication>()
        repeat(SupportPrompt.MIN_SESSIONS) { SupportPrompt.onSessionStart() }
        SupportPrompt.onArPlacement()
        ShadowSupportBillingClient.hasProducts = false
        rule.runOnUiThread { SupportBilling.connect(app) }
        rule.setContent { SceneViewDemoTheme { AutomaticSupportPrompt(canShow = true) } }
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNode(isDialog()).assertDoesNotExist()
        assertFalse(SessionAsks.supportShown)
        assertTrue(SupportPrompt.valueMoment)

        rule.runOnIdle {
            ShadowSupportBillingClient.hasProducts = true
            SupportBilling.connect(app)
        }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("Donate $0.99 via Google Play").assertIsDisplayed()
        assertTrue(SessionAsks.supportShown)
    }

    @Test
    fun aboutShowsUnavailableWhenPlayReturnsNoProducts() {
        setInstaller("com.android.vending")
        ShadowSupportBillingClient.hasProducts = false
        rule.setContent {
            SceneViewDemoTheme { SupportSheet(mode = SupportSheetMode.About, onDismiss = {}) }
        }
        rule.onNodeWithText("Donations through Google Play are unavailable right now.").assertIsDisplayed()
        assertNoExternalDonationLinks()
    }

    @Test fun sideloadCanPreviewEveryPlayState() = checkPlayPreviews("com.google.android.packageinstaller")

    @Test fun playPreviewsIgnoreLiveBilling() = checkPlayPreviews("com.android.vending")

    private fun checkPlayPreviews(installer: String) {
        setInstaller(installer)
        val app = ApplicationProvider.getApplicationContext<DemoApplication>()
        // Seed a real product in the test client so a misrouted tap could launch a purchase.
        rule.runOnUiThread { SupportBilling.connect(app) }
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(SupportBilling.prices.containsKey("support_tiny"))
        val queries = ShadowSupportBillingClient.productQueries
        val qa = mutableStateOf("ready")
        rule.setContent {
            CompositionLocalProvider(LocalSupportPreview provides supportPreview(qa.value)) {
                SceneViewDemoTheme { SupportSheet(mode = SupportSheetMode.Prompt, onDismiss = {}) }
            }
        }

        val labels = mapOf(
            "ready" to "Donate $0.99 via Google Play",
            "unavailable" to "Donations through Google Play are unavailable right now.",
            "thanks" to "Thank you for your donation!",
            "pending" to "Donation pending",
        )
        for ((value, label) in labels) {
            rule.runOnIdle { qa.value = value }
            rule.onNodeWithText(label).assertIsDisplayed()
            (labels.values - label).forEach { rule.onNodeWithText(it).assertDoesNotExist() }
            assertNoExternalDonationLinks()
            if (value == "ready") rule.onNodeWithText(label).performClick()
            assertNull(app.donationMode.liveBilling(supportPreview(value)))
        }
        assertEquals(queries, ShadowSupportBillingClient.productQueries)
        assertEquals(0, ShadowSupportBillingClient.launches)
    }

    @Test
    @Config(sdk = [28])
    fun legacyPlayInstallerIsReadOncePerProcess() {
        val app = ApplicationProvider.getApplicationContext<DemoApplication>()
        app.packageManager.setInstallerPackageName(app.packageName, "com.android.vending")
        assertEquals(DonationMode.Play, app.donationMode)
        app.packageManager.setInstallerPackageName(app.packageName, null)
        assertEquals(DonationMode.Play, app.donationMode)
    }

    private fun setInstaller(installer: String?) {
        val app = ApplicationProvider.getApplicationContext<DemoApplication>()
        shadowOf(app.packageManager).setInstallSourceInfo(app.packageName, null, null, null, installer, null, 0)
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
                        onNotNow = {}, onOptOut = {}, onDone = { done++ },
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
    @Config(sdk = [35]) // Avoid API 34's lazy Parcel race in StateRestorationTester.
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
                    onNotNow = {}, onOptOut = {}, onDone = {},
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
                            onTierClick = {}, onNotNow = {}, onOptOut = {}, onDone = {},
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
        assertNull(SupportBilling.outcome)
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
        setInstaller("com.android.vending")
        val dismissed = mutableStateOf(0)
        val visible = mutableStateOf(true)
        rule.setContent {
            SceneViewDemoTheme {
                if (visible.value) SupportSheet(
                    mode = SupportSheetMode.Home,
                    onDismiss = { dismissed.value++; visible.value = false },
                )
            }
        }
        rule.onNodeWithText("Donate $0.99 via Google Play").assertIsDisplayed()
        rule.runOnIdle {
            SupportBilling.onPurchasesUpdated(billingResult(BillingResponseCode.OK), mutableListOf(supportPurchase()))
        }
        rule.onNodeWithText("Thank you for your donation!").assertIsDisplayed()
        return dismissed
    }

    @Test
    fun externalInstallWithoutBrowserShowsTheUrlAndKeepsTheSheetOpen() {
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

    @Test fun gitHubInstallShowsBothLinksAndOpensOpenCollective() =
        checkExternalLaunch(
            "com.github.android", "Donate on Open Collective", "https://opencollective.com/sceneview", SupportResult.OpenCollective,
        )

    @Test fun unknownInstallerShowsBothLinksAndOpensGitHubSponsors() =
        checkExternalLaunch(
            null, "Donate on GitHub Sponsors", "https://github.com/sponsors/sceneview", SupportResult.GitHubSponsors,
        )

    private fun checkExternalLaunch(installer: String?, label: String, url: String, result: SupportResult) {
        setInstaller(installer)
        ReflectionHelpers.setField(SupportBilling, "client", null)
        val visible = mutableStateOf(true)
        rule.setContent {
            SceneViewDemoTheme {
                if (visible.value) SupportSheet(mode = SupportSheetMode.Menu, onDismiss = { visible.value = false })
            }
        }
        rule.onNodeWithText("Donate on Open Collective").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Donate on GitHub Sponsors").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Google Play", substring = true).assertDoesNotExist()
        assertNull(ReflectionHelpers.getField<BillingClient?>(SupportBilling, "client"))
        rule.onNodeWithText(label).performScrollTo().performClick()
        rule.onNodeWithText(label).assertDoesNotExist()
        val intent = shadowOf(ApplicationProvider.getApplicationContext<DemoApplication>()).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(url, intent.dataString)
        assertEquals(
            listOf(AnalyticsEvent.SupportPromptResult(result, SupportPromptSource.Menu)),
            SupportSheetTelemetryShadow.results,
        )
    }

    private fun capture(name: String, node: SemanticsNodeInteraction = rule.onRoot()) {
        val image = node.captureToImage().asAndroidBitmap()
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
