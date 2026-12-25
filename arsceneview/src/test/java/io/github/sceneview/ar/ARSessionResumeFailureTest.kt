package io.github.sceneview.ar

import android.content.Context
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.WindowManager
import com.google.ar.core.AugmentedImageDatabase
import com.google.ar.core.Frame
import com.google.ar.core.RecordingStatus
import com.google.ar.core.Session
import com.google.ar.core.exceptions.CameraNotAvailableException
import com.google.ar.core.exceptions.FatalException
import com.google.ar.core.exceptions.UnsupportedConfigurationException
import io.github.sceneview.ar.arcore.ARSession
import io.github.sceneview.ar.arcore.AddImageResult
import io.github.sceneview.ar.arcore.RuntimeAugmentedImageDatabase
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * A failed `Session.resume()` reaches [ARCore.onArSessionFailed] instead of the host app.
 *
 * ARCore throws from `resume()` when another app holds the camera
 * ([CameraNotAvailableException]), when the permission was revoked ([SecurityException]), or on
 * an internal error ([FatalException], [IllegalStateException]). [ARCore] resumes from the host's
 * `onResume`, from a permission answer and from [ARCore.retrySession]: before the fix the
 * exception escaped all three and crashed the app.
 *
 * Robolectric instruments `com.google.ar.core` and [ResumeFailingSession] replaces the native
 * `Session` methods the path reaches: the native constructor, `resume()` and `update()` (throw
 * [creationFailure], [resumeFailure] and [updateFailure], when set). [ARSession] itself, and
 * every line of [ARCore], run for real.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    instrumentedPackages = ["com.google.ar.core"],
    shadows = [
        ARSessionResumeFailureTest.ResumeFailingSession::class,
        ARSessionResumeFailureTest.ImageDatabase::class,
    ],
)
class ARSessionResumeFailureTest {

    private lateinit var context: Context
    private lateinit var arCore: ARCore
    private lateinit var failures: MutableList<Exception>
    private var created: Session? = null
    private var createdCallbacks = 0
    private var resumedCallbacks = 0
    private val published = mutableListOf<ARCoreAvailability?>()

    @Before
    fun setUp() {
        // A window context: `ARSession` reads the display, which an Application context lacks.
        val app = RuntimeEnvironment.getApplication()
        val display = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        context = app.createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        failures = mutableListOf()
        created = null
        createdCallbacks = 0
        resumedCallbacks = 0
        creationFailure = null
        creationCalls = 0
        resumeFailure = null
        geometryFailure = null
        resumeCalls = 0
        updateCalls = 0
        updateFailure = null
        published.clear()
        ShadowLog.clear()
        arCore = newARCore(onSessionResumed = { resumedCallbacks++ })
    }

    private fun newARCore(
        onSessionResumed: (Session) -> Unit,
        onArSessionFailed: (Exception) -> Unit = { failures += it },
        onCreated: (Session) -> Unit = {},
    ) =
        ARCore(
            onSessionCreated = {
                created = it
                createdCallbacks++
                onCreated(it)
            },
            onSessionResumed = onSessionResumed,
            onSessionPaused = {},
            onArSessionFailed = onArSessionFailed,
            onSessionConfigChanged = { _, _ -> },
        ).apply {
            checkCameraPermission = false
            features = emptySet()
            onARCoreAvailability = { published += it }
        }

    @After
    fun tearDown() {
        arCore.detachHost()
        // The shadow makes close synchronous and native-free; remove the arbiter's client too.
        arCore.session?.close()
        arCore.destroy()
    }

    @Test
    fun `a displaced scene explains its wait until the camera holder pauses or closes`() {
        val second = newARCore(onSessionResumed = {})
        try {
            arCore.resume(context, handler = null)
            assertFalse(arCore.isCameraInUseByAnotherSession)

            second.resume(context, handler = null)
            assertTrue(arCore.isCameraInUseByAnotherSession)
            assertFalse(second.isCameraInUseByAnotherSession)
            assertFalse(arCore.session!!.isResumed)

            second.pause()
            // Hand-back is posted so an activity pausing both sessions cannot reopen the camera.
            assertTrue(arCore.isCameraInUseByAnotherSession)
            ShadowLooper.idleMainLooper()
            assertFalse(arCore.isCameraInUseByAnotherSession)
            assertTrue(arCore.session!!.isResumed)

            second.resume(context, handler = null)
            assertTrue(arCore.isCameraInUseByAnotherSession)
            // Native-free synchronous close, as in tearDown; destroy still performs the hand-back.
            second.session!!.close()
            second.destroy()
            assertFalse(arCore.isCameraInUseByAnotherSession)
            assertTrue(arCore.session!!.isResumed)
            assertTrue(failures.isEmpty())
        } finally {
            second.session?.close()
            second.destroy()
        }
    }

    @Test
    fun `every documented resume failure reaches onArSessionFailed from the host resume`() {
        listOf(
            CameraNotAvailableException("camera held by another app"),
            SecurityException("camera permission revoked"),
            FatalException("ARCore internal error"),
            IllegalStateException("ARCore internal state"),
        ).forEach { failure ->
            setUp()
            resumeFailure = failure

            arCore.resume(context, handler = null)

            assertNotNull("The session is created before it is resumed", created)
            assertEquals(listOf<Exception>(failure), failures)
            assertEquals(listOf<ARCoreAvailability?>(ARCoreAvailability.SessionFailed), published)
            assertFalse(
                "A session ARCore refused to resume must not read as resumed (${failure::class.simpleName})",
                (created as ARSession).isResumed,
            )
        }
    }

    @Test
    fun `retrying a resume failure preserves the live session and reports another failure`() {
        val failure = CameraNotAvailableException("camera held by another app")
        resumeFailure = failure
        arCore.resume(context, handler = null)
        val failed = arCore.session!!

        arCore.retrySession(context)

        assertSame(failed, arCore.session)
        assertFalse(failed.isClosed)
        assertFalse(failed.isResumed)
        assertEquals(1, creationCalls)
        assertEquals(1, createdCallbacks)
        assertEquals(2, resumeCalls)
        assertEquals(listOf<Exception>(failure, failure), failures)
        assertEquals(listOf<ARCoreAvailability?>(ARCoreAvailability.SessionFailed), published)
    }

    @Test
    fun `retrying a running session never calls native resume again`() {
        arCore.resume(context, handler = null)
        val running = arCore.session!!
        resumeFailure = CameraNotAvailableException("a second resume would fail")

        arCore.retrySession(context)

        assertSame(running, arCore.session)
        assertTrue(running.isResumed)
        assertEquals(1, resumeCalls)
        assertEquals(1, resumedCallbacks)
        assertTrue(failures.isEmpty())
        assertTrue(published.isEmpty())
    }

    @Test
    fun `retrying a fatal resume failure recreates the session`() {
        val failure = FatalException("unrecoverable native session")
        resumeFailure = failure
        arCore.resume(context, handler = null)
        val failed = arCore.session!!
        resumeFailure = null

        arCore.retryARCoreAvailability()

        assertNotSame(failed, arCore.session)
        assertTrue(failed.isClosed)
        assertTrue(arCore.session!!.isResumed)
        assertEquals(2, creationCalls)
        assertEquals(2, createdCallbacks)
        assertEquals(2, resumeCalls)
        assertEquals(1, resumedCallbacks)
        assertEquals(listOf<Exception>(failure), failures)
        assertEquals(listOf(ARCoreAvailability.SessionFailed, null), published)
    }

    @Test
    fun `retrying a creation failure creates and resumes a session`() {
        val failure = IllegalStateException("session creation failed")
        creationFailure = failure
        arCore.resume(context, handler = null)
        assertNull(arCore.session)
        assertEquals(0, createdCallbacks)
        assertEquals(0, resumeCalls)
        assertEquals(listOf<Exception>(failure), failures)
        assertEquals(ARCoreAvailability.SessionFailed, arCore.arCoreAvailability)
        creationFailure = null

        arCore.retryARCoreAvailability()

        assertSame(created, arCore.session)
        assertTrue(arCore.session!!.isResumed)
        assertEquals(2, creationCalls)
        assertEquals(1, createdCallbacks)
        assertEquals(1, resumedCallbacks)
        assertEquals(listOf(ARCoreAvailability.SessionFailed, null), published)
    }

    @Test
    fun `a configuration failure closes the unpublished session before retry`() {
        val failure = UnsupportedConfigurationException("configuration rejected")
        var released = false
        arCore = newARCore(
            onSessionResumed = { resumedCallbacks++ },
            onArSessionFailed = {
                // The host can retry directly from this callback.
                assertTrue((created as ARSession).isClosed)
                assertTrue(released)
                failures += it
            },
            onCreated = { session ->
                assertNull(arCore.session)
                if (createdCallbacks == 1) {
                    (session as ARSession).onClosing { released = true }
                    throw failure
                }
            },
        )

        arCore.resume(context, handler = null)

        val rejected = created as ARSession
        assertNull(arCore.session)
        assertEquals(0, resumeCalls)
        assertEquals(listOf(failure), failures)
        assertEquals(ARCoreAvailability.SessionFailed, arCore.arCoreAvailability)

        arCore.retryARCoreAvailability()

        assertEquals(1, Shadow.extract<ResumeFailingSession>(rejected).closeCalls)
        assertNotSame(rejected, arCore.session)
        assertTrue(arCore.session!!.isResumed)
        assertEquals(2, creationCalls)
        assertEquals(1, resumedCallbacks)
        assertEquals(listOf(ARCoreAvailability.SessionFailed, null), published)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun withImageDatabase(test: suspend TestScope.(RuntimeAugmentedImageDatabase) -> Unit) =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                test(RuntimeAugmentedImageDatabase())
            } finally {
                Dispatchers.resetMain()
            }
        }

    @Test
    fun `clearing images after rejected setup skips the closed session`() = withImageDatabase { database ->
        arCore = newARCore(onSessionResumed = {}, onCreated = {
            database.bind(it)
            throw UnsupportedConfigurationException("configuration rejected")
        })
        arCore.resume(context, handler = null)
        assertTrue((created as ARSession).isClosed)
        database.clear()
    }

    @Test
    fun `closing an old session cannot unbind an image database already rebound`() = withImageDatabase { database ->
        val next = ARSession(context, onResumed = {}, onPaused = {}, onConfigChanged = { _, _ -> })
        val liveRead = IllegalStateException("Reached the new session")
        Shadow.extract<ResumeFailingSession>(next).configReadFailure = liveRead
        try {
            arCore = newARCore(onSessionResumed = {}, onCreated = {
                // Rebind after the old session has already copied its list of close listeners.
                (it as ARSession).onClosing { database.bind(next) }
                database.bind(it)
            })
            arCore.resume(context, handler = null)
            arCore.destroy()
            assertSame(liveRead, runCatching { database.clear() }.exceptionOrNull())
        } finally {
            database.unbind()
            next.close()
        }
    }

    @Test
    fun `clear queued on main skips a session closed in the meantime`() = withImageDatabase { database ->
        arCore = newARCore(onSessionResumed = {}, onCreated = database::bind)
        arCore.resume(context, handler = null)
        val clear = async(start = CoroutineStart.UNDISPATCHED) { database.clear() }
        arCore.destroy()
        clear.await()
    }

    @Test
    fun `adding an image across teardown keeps it for the next session`() = withImageDatabase { database ->
        arCore = newARCore(onSessionResumed = {}, onCreated = database::bind)
        arCore.resume(context, handler = null)
        val image = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val add = async(start = CoroutineStart.UNDISPATCHED) { database.addImage("test", image) }
        arCore.destroy()
        assertSame(AddImageResult.Added, add.await())
        assertEquals(listOf("test"), database.imageNames)
    }

    @Test
    fun `retry resumes when the rejected session finishes closing after both timeouts`() {
        val allowClose = CountDownLatch(1)
        arCore = newARCore(
            onSessionResumed = { resumedCallbacks++ },
            onCreated = {
                if (createdCallbacks == 1) {
                    Shadow.extract<ResumeFailingSession>(it).closeGate = allowClose
                    throw UnsupportedConfigurationException("configuration rejected")
                }
            },
        )
        try {
            arCore.resume(context, handler = null)
            arCore.retrySession()
            assertFalse(arCore.session!!.isResumed)
            assertEquals(ARCoreAvailability.SessionFailed, arCore.arCoreAvailability)
        } finally {
            allowClose.countDown()
        }
        assertTrue(sessionTeardown.awaitIdle())
        ShadowLooper.idleMainLooper()
        assertTrue("The camera should return without a second retry", arCore.session!!.isResumed)
        assertEquals(1, resumedCallbacks)
        assertNull(arCore.arCoreAvailability)
    }

    @Test
    fun `retrying a closed session creates another session`() {
        resumeFailure = CameraNotAvailableException("busy")
        arCore.resume(context, handler = null)
        val closed = arCore.session!!
        closed.close()
        resumeFailure = null

        arCore.retrySession(context)

        assertNotSame(closed, arCore.session)
        assertTrue(arCore.session!!.isResumed)
        assertEquals(2, creationCalls)
        assertEquals(2, createdCallbacks)
        assertEquals(2, resumeCalls)
        assertEquals(listOf(ARCoreAvailability.SessionFailed, null), published)
    }

    @Test
    fun `a resume failure from a session started outside a host resume reaches onArSessionFailed`() {
        val failure = CameraNotAvailableException("camera held by another app")
        resumeFailure = failure

        arCore.startSession(context)

        assertEquals(listOf<Exception>(failure), failures)
    }

    @Test
    fun `a resume failure is logged, for a host that set no failure callback`() {
        val failure = CameraNotAvailableException("camera held by another app")
        resumeFailure = failure

        arCore.resume(context, handler = null)

        assertTrue(
            "The failure must leave a trace in the log",
            ShadowLog.getLogsForTag("ARCore").any { it.throwable === failure },
        )
    }

    @Test
    fun `the next resume after a failure resumes the session once`() {
        resumeFailure = CameraNotAvailableException("camera held by another app")
        arCore.resume(context, handler = null)
        arCore.pause()
        resumeFailure = null

        arCore.resume(context, handler = null)

        assertTrue("The camera is free again: the session resumes", (created as ARSession).isResumed)
        assertEquals("onSessionResumed runs for the successful resume only", 1, resumedCallbacks)
        assertEquals(listOf(ARCoreAvailability.SessionFailed, null), published)
    }

    @Test
    fun `an exception thrown by the host's onSessionResumed is not reported as a resume failure`() {
        val hostBug = IllegalStateException("host callback bug")
        arCore = newARCore(onSessionResumed = { throw hostBug })

        val thrown = assertThrows(IllegalStateException::class.java) {
            arCore.resume(context, handler = null)
        }

        assertSame("The host's own exception reaches the host, unchanged", hostBug, thrown)
        assertEquals("ARCore did resume: nothing to report", emptyList<Exception>(), failures)
    }

    @Test
    fun `posted hand back logs host exceptions without reporting a session failure`() {
        val hostBug = IllegalStateException("host resumed callback")
        val reportBug = IllegalStateException("host failure callback")
        var failCallback = false
        arCore = newARCore(
            onSessionResumed = { if (failCallback) throw hostBug },
            onArSessionFailed = { failures += it; throw reportBug },
        )
        val covering = newARCore(onSessionResumed = {})
        try {
            arCore.resume(context, handler = null)
            covering.resume(context, handler = null)
            failCallback = true

            covering.pause()
            ShadowLooper.idleMainLooper()

            assertTrue("A host callback error must not invoke the session failure callback", failures.isEmpty())
            assertTrue(arCore.session!!.isResumed)
            assertTrue("Native resume succeeded: no session failure state", published.isEmpty())
            val logs = ShadowLog.getLogsForTag("ARCore")
            assertTrue(logs.any { it.throwable === hostBug })
            assertFalse(logs.any { it.throwable === reportBug })
        } finally {
            covering.detachHost()
            covering.session?.close()
            covering.destroy()
        }
    }

    @Test
    fun `repeated failures keep the failure state and report every attempt`() {
        resumeFailure = CameraNotAvailableException("busy")
        repeat(2) { arCore.resume(context, handler = null) }
        assertEquals(2, failures.size)
        assertEquals(listOf<ARCoreAvailability?>(ARCoreAvailability.SessionFailed), published)
    }

    @Test
    fun `retry while paused keeps the failure and leaves the session untouched`() {
        resumeFailure = CameraNotAvailableException("busy")
        arCore.resume(context, handler = null)
        val failed = created
        arCore.pause()
        resumeFailure = null

        arCore.retrySession(context)

        assertSame(failed, created)
        assertEquals(1, resumeCalls)
        assertEquals(ARCoreAvailability.SessionFailed, arCore.arCoreAvailability)
        arCore.resume(context, handler = null)
        assertEquals(2, resumeCalls)
        assertEquals(listOf(ARCoreAvailability.SessionFailed, null), published)
    }

    @Test
    fun `a detached host cannot retry even with an explicit context`() {
        resumeFailure = CameraNotAvailableException("busy")
        arCore.resume(context, handler = null)
        val failed = created
        arCore.detachHost()
        arCore.retrySession(context)
        assertSame(failed, created)
        assertEquals(1, resumeCalls)
        assertEquals(ARCoreAvailability.SessionFailed, arCore.arCoreAvailability)
    }

    @Test
    fun `try again keeps a failing camera visible and clears it only on success`() {
        resumeFailure = CameraNotAvailableException("busy")
        arCore.resume(context, handler = null)
        val failed = arCore.session!!
        arCore.retryARCoreAvailability()
        assertSame(failed, arCore.session)
        assertFalse(failed.isClosed)
        assertEquals(2, failures.size)
        assertEquals(listOf<ARCoreAvailability?>(ARCoreAvailability.SessionFailed), published)
        assertTrue(canTickARScene(arCore.session?.isClosed))

        resumeFailure = null
        arCore.retryARCoreAvailability()

        assertEquals(listOf(ARCoreAvailability.SessionFailed, null), published)
        assertSame(failed, arCore.session)
        assertFalse(failed.isClosed)
        assertTrue(failed.isResumed)
        assertEquals(1, creationCalls)
        assertEquals(1, createdCallbacks)
        assertEquals(3, resumeCalls)
        assertEquals(1, resumedCallbacks)
    }

    @Test
    fun `display geometry exceptions propagate without being session failures`() {
        val bug = IllegalArgumentException("display geometry")
        geometryFailure = bug
        assertSame(bug, assertThrows(IllegalArgumentException::class.java) {
            arCore.resume(context, handler = null)
        })
        assertTrue((created as ARSession).isResumed)
        assertTrue(failures.isEmpty())
        assertTrue(published.isEmpty())
    }

    @Test
    fun `a host callback that pauses then throws is still a host exception`() {
        val bug = IllegalStateException("host paused itself")
        arCore = newARCore(onSessionResumed = {
            it.pause()
            throw bug
        })
        assertSame(bug, assertThrows(IllegalStateException::class.java) {
            arCore.resume(context, handler = null)
        })
        assertTrue(failures.isEmpty())
        assertTrue(published.isEmpty())
    }

    @Test
    fun `a fatal update reports once and never retries the failed session`() {
        val failure = FatalException("EGL context creation failed")
        arCore.resume(context, handler = null)
        val failed = arCore.session!!
        updateFailure = failure

        repeat(786) { assertNull(arCore.updateSessionOrNull()) }

        assertEquals(1, updateCalls)
        assertEquals(listOf(failure), failures)
        assertNull(arCore.session)
        assertTrue(failed.isClosed)
        assertFalse(canTickARScene(arCore.session?.isClosed))
        assertFalse(canTickARScene(failed.isClosed))
        assertEquals(ARCoreAvailability.SessionFailed, arCore.arCoreAvailability)
        assertEquals(listOf<ARCoreAvailability?>(ARCoreAvailability.SessionFailed), published)
    }

    @Test
    fun `retry after a fatal update creates a new session`() {
        arCore.resume(context, handler = null)
        val failed = arCore.session!!
        updateFailure = FatalException("EGL context creation failed")
        assertNull(arCore.updateSessionOrNull())

        arCore.retrySession()

        assertNotSame(failed, arCore.session)
        assertTrue(arCore.session!!.isResumed)
        assertNull(arCore.arCoreAvailability)
        assertEquals(2, creationCalls)
        assertEquals(2, resumedCallbacks)
        assertEquals(1, failures.size)
    }

    @Test
    fun `nonfatal update errors propagate to the existing frame error handler`() {
        arCore.resume(context, handler = null)
        val running = arCore.session!!
        val failure = IllegalStateException("temporary update error")
        updateFailure = failure

        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            arCore.updateSessionOrNull()
        })

        assertSame(running, arCore.session)
        assertTrue(running.isResumed)
        assertTrue(failures.isEmpty())
        assertTrue(published.isEmpty())
    }

    @Test
    fun `a throwing failure callback cannot leave the fatal session running`() {
        val callbackFailure = IllegalArgumentException("host callback bug")
        arCore = newARCore(
            onSessionResumed = {},
            onArSessionFailed = { throw callbackFailure },
        )
        arCore.resume(context, handler = null)
        updateFailure = FatalException("EGL context creation failed")

        assertSame(callbackFailure, assertThrows(IllegalArgumentException::class.java) {
            arCore.updateSessionOrNull()
        })
        assertNull(arCore.session)
        assertNull(arCore.updateSessionOrNull())
        assertEquals(1, updateCalls)
        assertEquals(ARCoreAvailability.SessionFailed, arCore.arCoreAvailability)
    }

    @Implements(AugmentedImageDatabase::class)
    @Suppress("FunctionName", "UNUSED_PARAMETER")
    class ImageDatabase {
        @Implementation
        protected fun __constructor__(session: Session) = Unit

        @Implementation
        protected fun addImage(name: String, bitmap: Bitmap): Int = 0
    }

    @Implements(Session::class)
    class ResumeFailingSession {
        @Suppress("FunctionName", "UNUSED_PARAMETER")
        @Implementation
        protected fun __constructor__(context: Context, features: Set<Session.Feature>) {
            creationCalls++
            creationFailure?.let { throw it }
        }

        @Implementation
        protected fun resume() {
            resumeCalls++
            resumeFailure?.let { throw it }
        }

        @Implementation
        protected fun update(): Frame {
            updateCalls++
            throw checkNotNull(updateFailure)
        }

        @Suppress("UNUSED_PARAMETER")
        @Implementation
        protected fun setDisplayGeometry(rotation: Int, width: Int, height: Int) {
            geometryFailure?.let { throw it }
        }

        @Implementation
        protected fun pause() = Unit

        var closeCalls = 0
        var closeGate: CountDownLatch? = null
        var configReadFailure: Throwable = AssertionError("Unexpected configuration read after session teardown")

        @Implementation
        protected fun getConfig(): com.google.ar.core.Config = throw configReadFailure

        @Implementation
        protected fun close() {
            closeCalls++
            closeGate?.await(15, TimeUnit.SECONDS)
        }

        @Implementation
        protected fun getRecordingStatus(): RecordingStatus = RecordingStatus.NONE
    }

    private companion object {
        var creationFailure: Exception? = null
        var creationCalls = 0
        var resumeFailure: Exception? = null
        var geometryFailure: Exception? = null
        var resumeCalls = 0
        var updateCalls = 0
        var updateFailure: Exception? = null
    }
}
