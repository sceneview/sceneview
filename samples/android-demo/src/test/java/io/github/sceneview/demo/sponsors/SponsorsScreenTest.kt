package io.github.sceneview.demo.sponsors

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import io.github.sceneview.demo.telemetry.AnalyticsEvent
import io.github.sceneview.demo.telemetry.DemoAnalytics
import io.github.sceneview.demo.telemetry.NoOpDemoAnalytics
import io.github.sceneview.demo.telemetry.SCREEN_CLASS_TAB
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SponsorsScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun `Sponsors waits for confirmation and logs one view across refresh and resume`() {
        val feed = MutableStateFlow<SponsorsFeed>(SponsorsFeed.Loading)
        val events = mutableListOf<AnalyticsEvent>()
        val screenView = AnalyticsEvent.ScreenView("sponsors", SCREEN_CLASS_TAB)
        val analytics = object : DemoAnalytics by NoOpDemoAnalytics {
            override fun log(event: AnalyticsEvent) { events.add(event) }
        }
        var backs = 0
        rule.setContent {
            SceneViewDemoTheme {
                SponsorsScreen(feed, onBack = { backs++ }, analytics = analytics)
            }
        }

        val progress = rule.onNode(SemanticsMatcher.expectValue(
            SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate,
        ))
        progress.assertIsDisplayed()
        assertEquals(0, backs)
        assertEquals(listOf(screenView), events)
        rule.runOnIdle { feed.value = SponsorsFeed.Unavailable }
        progress.assertDoesNotExist()
        rule.onNodeWithText("The sponsor list is unavailable right now.").assertIsDisplayed()
        assertEquals(0, backs)

        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.waitUntil { feed.subscriptionCount.value == 0 }
        feed.value = SponsorsFeed.Loaded(listOf(Sponsor("North", SponsorTier.Gold, null, null)))
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.onNodeWithText("North").assertIsDisplayed()
        assertEquals(0, backs)

        rule.runOnIdle { feed.value = SponsorsFeed.Loaded(emptyList()) }
        rule.runOnIdle {
            assertEquals(1, backs)
            assertEquals(listOf(screenView), events)
        }
    }
}
