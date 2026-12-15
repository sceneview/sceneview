package io.github.sceneview.demo

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.work.Configuration
import androidx.work.WorkManager
import io.github.sceneview.demo.demos.initialCosmosStop
import io.github.sceneview.demo.demos.internal.CosmosScene
import io.github.sceneview.demo.demos.internal.CosmosStop
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = DemoApplication::class, sdk = [34], qualifiers = "en-rUS-w393dp-h851dp-port-notnight-440dpi")
class MainActivityDeepLinkTest {
    @get:Rule val rule = createEmptyComposeRule()

    @Test
    fun backFromStarlightThenRecreate_staysOnHome() {
        val app = ApplicationProvider.getApplicationContext<DemoApplication>()
        if (runCatching { WorkManager.getInstance(app) }.isFailure) {
            WorkManager.initialize(app, Configuration.Builder().build())
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("sceneview://demo/cosmos?tab=starlight"))
            .setClass(app, MainActivity::class.java)
            .putExtra("telemetry_consent", "denied")

        // Keep the app's NavHost, but use the inspection placeholders before either
        // activity's first composition so the JVM never loads Filament JNI.
        val monitor = ActivityLifecycleMonitorRegistry.getInstance()
        val callback = ActivityLifecycleCallback { activity, stage ->
            if (activity is MainActivity && stage == Stage.CREATED) {
                activity.setContent {
                    CompositionLocalProvider(LocalInspectionMode provides true) {
                        SceneViewDemoTheme(dynamicColor = false) { SceneViewDemoApp(activity) }
                    }
                }
            }
        }
        monitor.addLifecycleCallback(callback)
        try {
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                val preview = app.getString(R.string.ui_preview_placeholder)
                rule.onNodeWithText(app.getString(R.string.demo_cosmos_title)).assertIsDisplayed()
                rule.onNodeWithText(preview).assertIsDisplayed()
                scenario.onActivity {
                    // The preview skips the scene's one-shot tab read.
                    assertEquals(CosmosStop(CosmosScene.Star), initialCosmosStop())
                    it.onBackPressedDispatcher.onBackPressed()
                }
                rule.onNodeWithTag("root-tab-Home").assertIsSelected()

                scenario.recreate()

                rule.onNodeWithTag("root-tab-Home").assertIsSelected()
                rule.onNodeWithText(preview).assertDoesNotExist()
                assertNull(DemoSettings.initialTab)
            }
        } finally {
            monitor.removeLifecycleCallback(callback)
            DemoSettings.initialTab = null
        }
    }
}
