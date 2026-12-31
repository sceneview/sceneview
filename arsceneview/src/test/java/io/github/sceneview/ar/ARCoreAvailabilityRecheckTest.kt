package io.github.sceneview.ar

import android.content.Context
import com.google.ar.core.ArCoreApk
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * ARCore answers `UNKNOWN_CHECKING` while it asks Google Play whether the phone is supported,
 * which is what a phone without Google Play Services for AR gets on a first resume. Nobody
 * asked again until the next resume: no install prompt, no "not supported", no session.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class ARCoreAvailabilityRecheckTest {

    private class FakeHandler : ARPermissionHandler {
        var availability = ArCoreApk.Availability.UNKNOWN_CHECKING
        var checks = 0
        var installRequests = 0

        override fun hasCameraPermission(): Boolean = true
        override fun requestCameraPermission(onResult: (granted: Boolean) -> Unit) = onResult(true)
        override fun shouldShowPermissionRationale(): Boolean = false
        override fun openAppSettings() = Unit
        override fun checkARCoreAvailability(): ArCoreApk.Availability {
            checks++
            return availability
        }

        override fun requestARCoreInstall(userRequestedInstall: Boolean): Boolean {
            installRequests++
            return true
        }
    }

    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var handler: FakeHandler
    private lateinit var arCore: ARCore
    private lateinit var delayed: MutableList<Pair<Long, () -> Unit>>
    private lateinit var published: MutableList<ARCoreAvailability?>
    private var sessionsStarted = 0

    @Before
    fun setUp() {
        handler = FakeHandler()
        delayed = mutableListOf()
        published = mutableListOf()
        sessionsStarted = 0
        arCore = ARCore(
            onSessionCreated = {},
            onSessionResumed = {},
            onSessionPaused = {},
            onArSessionFailed = {},
            onSessionConfigChanged = { _, _ -> },
        ).apply {
            permissionHandler = handler
            startSession = { sessionsStarted++ }
            postDelayed = { delayMs, block -> delayed += delayMs to block }
            onARCoreAvailability = { published += it }
        }
    }

    private fun runDelayed() = delayed.removeAt(0).second()

    @Test
    fun `an unsupported phone is told so without another resume`() {
        arCore.resume(context, handler)
        assertEquals(1, delayed.size)
        assertEquals(AVAILABILITY_RECHECK_MS, delayed[0].first)
        assertEquals(emptyList<ARCoreAvailability?>(), published)

        runDelayed()
        assertEquals("still checking: one more recheck, not two", 1, delayed.size)

        handler.availability = ArCoreApk.Availability.UNSUPPORTED_DEVICE_NOT_CAPABLE
        runDelayed()
        assertEquals(listOf<ARCoreAvailability?>(ARCoreAvailability.Unsupported), published)
        assertEquals(0, delayed.size)
        assertEquals(0, sessionsStarted)
        assertEquals(3, handler.checks)
    }

    @Test
    fun `a phone found supported gets its install prompt without another resume`() {
        arCore.resume(context, handler)
        handler.availability = ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED
        runDelayed()
        assertEquals(listOf<ARCoreAvailability?>(ARCoreAvailability.NotInstalled), published)
        assertEquals(1, handler.installRequests)
    }

    @Test
    fun `a phone found ready starts its session without another resume`() {
        arCore.resume(context, handler)
        assertEquals(0, sessionsStarted)
        handler.availability = ArCoreApk.Availability.SUPPORTED_INSTALLED
        runDelayed()
        assertEquals(1, sessionsStarted)
        assertEquals(0, delayed.size)
    }

    @Test
    fun `a paused host is not rechecked, and its next resume asks again`() {
        arCore.resume(context, handler)
        arCore.pause()
        runDelayed()
        assertEquals(1, handler.checks)
        assertEquals(0, delayed.size)

        arCore.resume(context, handler)
        assertEquals(2, handler.checks)
        assertEquals(1, delayed.size)
    }

    @Test
    fun `the rechecks stop if ARCore never answers`() {
        arCore.resume(context, handler)
        var runs = 0
        while (delayed.isNotEmpty()) {
            runDelayed()
            runs++
        }
        assertEquals(AVAILABILITY_RECHECK_LIMIT, runs)
        assertEquals(AVAILABILITY_RECHECK_LIMIT + 1, handler.checks)
    }
}
