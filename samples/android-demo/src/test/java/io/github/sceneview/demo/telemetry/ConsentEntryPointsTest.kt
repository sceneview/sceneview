package io.github.sceneview.demo.telemetry

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Architectural guard: telemetry consent belongs to About, never to startup or Home. */
class ConsentEntryPointsTest {
    private val source = listOf(File("src/main"), File("samples/android-demo/src/main"))
        .first { it.isDirectory }
    private val app = File(source, "java/io/github/sceneview/demo")

    @Test
    fun `startup and Home mount no consent prompt`() {
        val hosts = listOf(File(app, "MainActivity.kt"), File(app, "ui/RootScreen.kt")) +
            File(app, "ui/home").walkTopDown().filter { it.extension == "kt" }.toList()
        hosts.forEach { file ->
            assertFalse(file.path, Regex("\\b(?:Telemetry)?Consent\\w*\\s*\\(").containsMatchIn(file.readText()))
        }
        assertFalse(File(app, "telemetry/ConsentSheet.kt").exists())
        val telemetry = File(app, "telemetry/Telemetry.kt").readText()
        assertFalse(telemetry.contains("consentPending"))
        assertFalse(telemetry.contains("consentAskedThisSession"))
    }

    @Test
    fun `the only collection choice is the stateful About switch`() {
        val root = File(app, "ui/RootScreen.kt").readText()
        val privacy = root.substringAfter("AboutGroup(title = stringResource(R.string.about_group_privacy))", "")
            .substringBefore("// \"Your team ships SceneView?\"")
        assertTrue(privacy.contains("UsageStatisticsSettingsRow()"))
        assertTrue(privacy.contains("R.string.consent_privacy_policy"))
        assertTrue(privacy.contains("https://sceneview.dev/privacy.html"))
        val callers = app.walkTopDown().filter { it.extension == "kt" }
            .filter { it.name != "TelemetrySettingsRows.kt" }
            .filter { it.readText().contains("UsageStatisticsSettingsRow()") }.toList()
        assertTrue(callers.toString(), callers == listOf(File(app, "ui/RootScreen.kt")))
    }

    @Test
    fun `Firebase has no automatic startup or collection before the runtime gate`() {
        val manifest = File(source, "AndroidManifest.xml").readText()
        val provider = manifest.substringAfter("<provider\n            android:name=\"com.google.firebase.provider.FirebaseInitProvider\"", "")
            .substringBefore("/>")
        assertTrue(provider.contains("tools:node=\"remove\""))
        listOf(
            "firebase_analytics_collection_enabled", "firebase_crashlytics_collection_enabled",
            "google_analytics_default_allow_analytics_storage", "firebase_messaging_auto_init_enabled",
        ).forEach { key ->
            assertTrue(key, manifest.substringAfter("android:name=\"$key\"", "").substringBefore("/>")
                .contains("android:value=\"false\""))
        }
    }

    @Test
    fun `remaining asks share the session gate without waiting for telemetry consent`() {
        val push = File(app, "telemetry/PushPrompt.kt").readText()
        val catalogueReturn = push.substringAfter("if (returned && !catalogueRedirectPending()) {", "")
            .substringBefore("navController.addOnDestinationChangedListener")
        assertTrue(catalogueReturn.contains("policy.onReturnedHome(eligible, SessionAsks.pushPromptAllowed())"))
        assertTrue(catalogueReturn.contains("SessionAsks.onPushPromptShown()"))
        assertFalse(push.contains("consentAllowsPushPrompt"))
        val asks = File(app, "telemetry/SessionAsks.kt").readText()
        assertTrue(asks.contains("!pushPromptShown && !supportShown && !teamCardShown"))
        assertTrue(File(app, "teamcard/TeamCard.kt").readText().contains("SessionAsks.otherThanTeamCard()"))
    }
}
