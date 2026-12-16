package io.github.sceneview.demo.telemetry

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class PushPromptNavigationTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    @After
    fun freshProcess() = TelemetryTestEnvironment.reset(context)

    @Test
    fun `only a return to the existing tab host counts`() {
        context.getSharedPreferences("sceneview_demo_telemetry", Context.MODE_PRIVATE)
            .edit().putInt("push_prompt_home_returns", 1).apply()
        val store = TelemetryPrefs(context)
        lateinit var navController: NavHostController
        var hostAttached by mutableStateOf(true)
        var redirectPending = false
        rule.setContent {
            val controller = rememberNavController()
            navController = controller
            NavHost(controller, startDestination = "list") {
                composable("list") {}
                composable("demo/{id}") {}
            }
            val entry by controller.currentBackStackEntryAsState()
            if (hostAttached) {
                PushPromptHost(controller, entry?.destination?.route == "list") { redirectPending }
            }
        }

        rule.runOnIdle {
            assertEquals(0, store.homeReturns)
            navController.navigate("demo/cosmos")
            assertEquals(setOf("cosmos"), store.openedDemoIds)
            redirectPending = true
            navController.popBackStack("list", inclusive = false)
            redirectPending = false
            assertEquals(0, store.homeReturns)
            navController.navigate("demo/cosmos")
            navController.navigate("list") { popUpTo("list") { inclusive = true } }
            assertEquals(0, store.homeReturns)
            navController.navigate("demo/cosmos")
            navController.popBackStack()
            assertEquals(1, store.homeReturns)
            hostAttached = false
        }
        rule.runOnIdle { hostAttached = true }
        rule.runOnIdle { assertEquals(1, store.homeReturns) }
    }
}
