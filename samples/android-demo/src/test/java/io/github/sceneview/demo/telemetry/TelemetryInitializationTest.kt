package io.github.sceneview.demo.telemetry

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.ar.core.ArCoreApk
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.util.TimeZone

/** A configured build, without real Firebase, network traffic or a device. */
internal object TelemetryTestEnvironment {
    fun reset(context: Context) {
        // The production singleton lives for a process; each test needs a fresh process state.
        mapOf(
            "prefs" to null, "push" to null, "delegate" to NoOpDemoAnalytics,
            "firebaseStarted" to false, "forceConsentZone" to false,
        ).forEach { (name, value) ->
            Telemetry::class.java.getDeclaredField(name).apply { isAccessible = true }.set(null, value)
        }
        context.getSharedPreferences("sceneview_demo_telemetry", Context.MODE_PRIVATE).edit().clear().commit()
        FirebaseStartupShadow.attempts = 0
    }
}

/** Availability is unrelated to consent; do not bind the real Play Store service in JVM tests. */
@Implements(ArCoreApk::class)
class TelemetryArCoreShadow {
    companion object {
        @JvmStatic
        @Implementation
        fun getInstance(): ArCoreApk = object : ArCoreApk() {
            override fun checkAvailability(context: Context): Availability = Availability.UNSUPPORTED_DEVICE_NOT_CAPABLE
        }
    }
}

// Robolectric matches shadows by signature: the parameters must stay, even unread.
@Suppress("UnusedParameter")
@Implements(FirebaseOptions::class)
class ConfiguredFirebaseShadow {
    companion object {
        @JvmStatic
        @Implementation
        fun fromResource(context: Context): FirebaseOptions = FirebaseOptions.Builder()
            .setApplicationId("1:123:android:consent-test")
            .setApiKey("test-only")
            .build()
    }
}

// Robolectric matches shadows by signature: the parameters must stay, even unread.
@Suppress("UnusedParameter")
@Implements(FirebaseApp::class)
class FirebaseStartupShadow {
    companion object {
        var attempts = 0

        @JvmStatic
        @Implementation
        fun getApps(context: Context): List<FirebaseApp> = emptyList()

        @JvmStatic
        @Implementation
        fun initializeApp(context: Context): FirebaseApp? {
            attempts++
            // Stop at the SDK boundary: a permitted attempt is observable, without starting Google SDKs.
            return null
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34], qualifiers = "fr-rFR",
    shadows = [ConfiguredFirebaseShadow::class, FirebaseStartupShadow::class, TelemetryArCoreShadow::class],
)
class TelemetryInitializationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    @After
    fun freshProcess() = TelemetryTestEnvironment.reset(context)

    @Test
    fun `unanswered consent in the zone starts neither collection nor Firebase in a configured build`() {
        Telemetry.ensureInit(context)
        assertTrue(Telemetry.firebaseAvailable)
        assertEquals(ConsentState.Unknown, TelemetryPrefs(context).consentState)
        assertFalse(Telemetry.analyticsEnabled)
        assertFalse(Telemetry.firebaseStarted)
        assertEquals(0, FirebaseStartupShadow.attempts)
        // Repeated callers (Activity, messaging service, resume) cannot bypass the gate.
        repeat(3) { Telemetry.ensureInit(context) }
        assertEquals(0, FirebaseStartupShadow.attempts)
    }

    @Test
    fun `only an explicit opt-in permits a statistics startup and withdrawing it cuts collection`() {
        Telemetry.ensureInit(context)
        Telemetry.setAnalyticsEnabled(context, true)
        assertTrue(Telemetry.analyticsEnabled)
        assertEquals(ConsentState.Granted, TelemetryPrefs(context).consentState)
        assertEquals(1, FirebaseStartupShadow.attempts)
        Telemetry.setAnalyticsEnabled(context, false)
        assertFalse(Telemetry.analyticsEnabled)
        assertEquals(ConsentState.Denied, TelemetryPrefs(context).consentState)
        assertEquals(1, FirebaseStartupShadow.attempts)
    }

    @Test
    fun `user requested push may start Firebase while statistics and crash collection stay off`() {
        TelemetryPrefs(context).notificationsEnabled = true
        Telemetry.ensureInit(context)
        assertTrue(Telemetry.notificationsEnabled)
        assertFalse(Telemetry.analyticsEnabled)
        assertEquals(1, FirebaseStartupShadow.attempts)
    }

    @Test
    @Config(qualifiers = "en-rUS")
    fun `cold debug ask forgets the timestamp and requires consent even outside the zone`() {
        withUSDevice {
            val store = TelemetryPrefs(context)
            TelemetryConsent.record(store, granted = true, now = 42L)
            Telemetry.applyDebugConsent(context, "ask")
            assertEquals(ConsentState.Unknown, store.consentState)
            assertEquals(0L, store.consentAt)
            assertFalse(Telemetry.analyticsEnabled)
            assertEquals(0, FirebaseStartupShadow.attempts)
        }
    }

    @Test
    @Config(qualifiers = "en-rUS")
    fun `outside the zone unanswered consent still permits collection and Firebase startup`() {
        withUSDevice {
            Telemetry.ensureInit(context)
            assertEquals(ConsentState.Unknown, TelemetryPrefs(context).consentState)
            assertTrue(Telemetry.analyticsEnabled)
            assertEquals(1, FirebaseStartupShadow.attempts)
        }
    }

    @Test
    fun `warm debug granted denied and ask still update collection without a prompt`() {
        Telemetry.applyDebugConsent(context, "granted")
        assertTrue(Telemetry.analyticsEnabled)
        Telemetry.applyDebugConsent(context, "denied")
        assertFalse(Telemetry.analyticsEnabled)
        Telemetry.applyDebugConsent(context, "ask")
        assertEquals(ConsentState.Unknown, TelemetryPrefs(context).consentState)
        assertEquals(0L, TelemetryPrefs(context).consentAt)
        assertFalse(Telemetry.analyticsEnabled)
        assertEquals(1, FirebaseStartupShadow.attempts)
    }

    private fun withUSDevice(block: () -> Unit) {
        val previous = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            assertFalse(ConsentRegion.requiresConsent(ConsentSignals.read(context)))
            block()
        } finally {
            TimeZone.setDefault(previous)
        }
    }

}
