package io.github.sceneview.demo.telemetry

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import io.github.sceneview.demo.R
import io.github.sceneview.demo.sponsors.SponsorsFeed
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.ui.AboutTabContent
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** About is the sole consent entry point. Exercise its real switch and render both states/themes. */
@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34], qualifiers = "fr-rFR-w411dp-h891dp-notnight-xhdpi",
    shadows = [ConfiguredFirebaseShadow::class, FirebaseStartupShadow::class, TelemetryArCoreShadow::class],
)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrivacySettingsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun freshInstall() {
        TelemetryTestEnvironment.reset(context)
        if (runCatching { WorkManager.getInstance(context) }.isFailure) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        Telemetry.ensureInit(context)
    }

    @Test fun light() = checkPrivacy(dark = false)

    @Test
    @Config(qualifiers = "fr-rFR-w411dp-h891dp-night-xhdpi")
    fun dark() = checkPrivacy(dark = true)

    private fun checkPrivacy(dark: Boolean) {
        rule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                SceneViewDemoTheme(darkTheme = dark, dynamicColor = false) {
                    Surface {
                        AboutTabContent(
                            sponsorsFeed = SponsorsFeed.Loaded(emptyList()),
                            onSupportClick = {},
                            onSponsorsClick = {},
                            onWhatsNewClick = {},
                        )
                    }
                }
            }
        }
        val choice = rule.onNodeWithText(context.getString(R.string.settings_usage_statistics_title))
        choice.performScrollTo().assertIsDisplayed().assertIsOff()
        rule.onNodeWithText(context.getString(R.string.settings_usage_statistics_supporting))
            .assertIsDisplayed()
        assertEquals(0, FirebaseStartupShadow.attempts)
        capture(dark, "off")
        choice.performClick().assertIsOn()
        rule.onNodeWithText(
            context.getString(R.string.settings_usage_statistics_supporting_on),
        ).assertIsDisplayed()
        assertEquals(ConsentState.Granted, TelemetryPrefs(context).consentState)
        capture(dark, "on")
        choice.performClick().assertIsOff()
        assertEquals(ConsentState.Denied, TelemetryPrefs(context).consentState)
        rule.onNodeWithText(context.getString(R.string.consent_privacy_policy)).performScrollTo().assertIsDisplayed().performClick()
        assertEquals("https://sceneview.dev/privacy.html", shadowOf(rule.activity).nextStartedActivity.dataString)
    }

    private fun capture(dark: Boolean, state: String) {
        rule.onNodeWithText(context.getString(R.string.consent_privacy_policy)).performScrollTo()
        rule.onNodeWithText(context.getString(R.string.about_group_privacy)).assertIsDisplayed()
        val image = rule.onRoot().captureToImage().asAndroidBitmap()
        val output = File("/tmp/sceneview-consent-1a/about-privacy-${if (dark) "dark" else "light"}-$state.png")
        output.parentFile.mkdirs()
        output.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
