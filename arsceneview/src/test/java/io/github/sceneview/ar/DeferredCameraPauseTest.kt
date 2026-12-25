package io.github.sceneview.ar

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Looper
import android.view.Display
import android.view.WindowManager
import com.google.ar.core.RecordingStatus
import com.google.ar.core.Session
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.LooperMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowLog
import java.time.Duration
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/** Real ARCore lifecycle and arbitration with a virtual main clock and no native camera or GPU. */
@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(
    instrumentedPackages = ["com.google.ar.core"],
    shadows = [DeferredCameraPauseTest.NativeSession::class],
)
class DeferredCameraPauseTest {
    private lateinit var arCore: ARCore
    private lateinit var context: Context
    private var resumes = 0
    private var pauses = 0

    @Before
    fun setUp() {
        val app = RuntimeEnvironment.getApplication()
        val display = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        context = app.createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        arCore = ARCore({}, { resumes++ }, { pauses++ }, { throw it }, { _, _ -> })
        arCore.create(context, null, emptySet())
    }

    @After
    fun tearDown() {
        arCore.detachHost()
        arCore.session?.close()
        arCore.destroy()
    }

    private class FakeDrain : CameraDrawDrain {
        var complete = false
        var polls = 0
        var releases = 0
        var fail = false

        override fun poll(): Boolean? {
            polls++
            check(!fail) { "Backend failure" }
            return if (complete) true else null
        }

        override fun release() {
            releases++
        }
    }

    private fun advanceMain(ms: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    }

    @Test
    fun `host pause returns before polling and releases the camera once after the drain`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val drain = FakeDrain()
        arCore.pauseForHost(drain)
        assertEquals(0, drain.polls)
        advanceMain(500)
        assertTrue(drain.polls > 0)
        assertTrue(session.isResumed)
        assertEquals(0, pauses)

        drain.complete = true
        advanceMain(32)
        assertFalse(session.isResumed)
        assertNull(session.pendingHostPause)
        advanceMain(2_000)
        assertEquals(1, pauses)
        assertEquals(1, drain.releases)
        assertTrue(ShadowLog.getLogs().any { it.msg.contains("AR camera before pause drained=true waitMs=") })
    }

    @Test
    fun `a running camera without a submitted image pauses on the next main turn`() {
        arCore.resume(context, null)
        arCore.pauseForHost(drain = null)
        assertEquals(0, pauses)
        advanceMain(1)
        assertEquals(1, pauses)
    }

    @Test
    fun `a camera hand-back during a pending pause waits for host resume`() {
        arCore.resume(context, null)
        arCore.pauseForHost(FakeDrain())
        val other = ARCore({}, {}, {}, { throw it }, { _, _ -> })
        try {
            other.create(context, null, emptySet())
            other.resume(context, null)
            assertEquals(1, pauses)
            other.pause()
            advanceMain(32)
            assertFalse(arCore.session!!.isResumed)
            arCore.resume(context, null)
            advanceMain(2_000)
            assertTrue(arCore.session!!.isResumed)
            assertEquals(2, resumes)
            assertEquals(1, pauses)
        } finally {
            other.destroy()
        }
    }

    @Test
    fun `a stalled drain releases the camera at the two second ceiling`() {
        arCore.resume(context, null)
        val drain = FakeDrain()
        arCore.pauseForHost(drain)
        advanceMain(1_999)
        assertEquals(0, pauses)
        advanceMain(1)
        assertEquals(1, pauses)
        assertEquals(1, drain.releases)
        assertTrue(ShadowLog.getLogs().any { it.msg.contains("AR camera before pause drained=false waitMs=2000") })
    }

    @Test
    fun `resume cancels without a native restart and a stale poll cannot finish a later pause`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val drain = FakeDrain()
        arCore.pauseForHost(drain)
        val stale = session.pendingHostPause!!
        advanceMain(100)
        arCore.resume(context, null)
        assertTrue(session.isResumed)
        assertEquals(1, resumes)
        assertEquals(1, drain.releases)
        assertNull(session.pendingHostPause)
        assertTrue(ShadowLog.getLogs().any { it.msg.contains("AR deferred pause cancelled by resume") })

        val next = FakeDrain()
        arCore.pauseForHost(next)
        drain.complete = true
        stale.run()
        advanceMain(1_950)
        assertEquals(0, pauses)
        assertEquals(1, drain.releases)
        arCore.resume(context, null)
        advanceMain(2_000)
        assertEquals(0, pauses)
        assertEquals(1, next.releases)
    }

    @Test
    fun `stop forces a synchronous pause even before the first poll and teardown cannot repeat it`() {
        arCore.resume(context, null)
        val drain = FakeDrain()
        arCore.pauseForHost(drain)
        val pending = arCore.session!!.pendingHostPause!!
        pending.force("stop")
        assertEquals(1, pauses)
        assertTrue(ShadowLog.getLogs().any { it.msg.contains("AR deferred pause forced by stop") })
        pending.force("destroy")
        arCore.destroy()
        advanceMain(2_000)
        assertEquals(0, drain.polls)
        assertEquals(1, drain.releases)
        assertEquals(1, pauses)
    }

    @Test
    fun `destroy forces the pending pause before detaching the session`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val drain = FakeDrain()
        arCore.pauseForHost(drain)
        advanceMain(32)
        arCore.destroy()
        assertNull(session.pendingHostPause)
        assertTrue(session.isClosed)
        assertEquals(1, drain.releases)
        assertEquals(1, pauses)
        arCore.resume(context, null)
        advanceMain(2_000)
        assertTrue(arCore.session!!.isResumed)
        assertEquals(1, pauses)
    }

    @Test
    fun `direct close also forces a pending pause before the native session is gone`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val drain = FakeDrain()
        arCore.pauseForHost(drain)
        session.close()
        assertTrue(session.isClosed)
        assertNull(session.pendingHostPause)
        assertEquals(1, pauses)
        advanceMain(2_000)
        assertEquals(1, drain.releases)
        assertEquals(1, pauses)
    }

    @Test
    fun `a backend failure cannot skip camera release`() {
        arCore.resume(context, null)
        val drain = FakeDrain().apply { fail = true }
        arCore.pauseForHost(drain)
        advanceMain(32)
        assertEquals(1, pauses)
        assertEquals(1, drain.releases)
    }

    @Test
    fun `worker close finishes the native pause inline and leaves fence cleanup on main`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val native = Shadow.extract<NativeSession>(session)
        val drain = FakeDrain()
        arCore.pauseForHost(drain)
        advanceMain(32)
        val close = FutureTask<Unit> { session.close() }
        Thread(close).start()
        close.get(5, TimeUnit.SECONDS)
        assertEquals(listOf("pause", "close"), native.calls)
        assertEquals(0, drain.releases)
        advanceMain(32)
        assertEquals(1, drain.releases)
        assertNull(session.pendingHostPause)
        assertEquals(listOf("pause", "close"), native.calls)
    }

    @Test
    fun `a recording session closes inline, so its file is final when destroy returns`() {
        arCore.resume(context, null)
        val native = Shadow.extract<NativeSession>(arCore.session!!)
        native.nativeRecordingStatus = RecordingStatus.OK
        arCore.destroy()
        assertEquals(listOf("pause", "close"), native.calls)
        assertSame(Thread.currentThread(), native.closedOn)
    }

    @Test
    fun `any other session pauses and closes on the teardown thread`() {
        arCore.resume(context, null)
        val native = Shadow.extract<NativeSession>(arCore.session!!)
        arCore.destroy()
        assertTrue(sessionTeardown.awaitIdle())
        assertEquals(listOf("pause", "close"), native.calls)
        assertNotSame(Thread.currentThread(), native.closedOn)
    }

    @Implements(Session::class)
    class NativeSession {
        val calls = mutableListOf<String>()
        var pauseFailure: RuntimeException? = null
        var nativeRecordingStatus = RecordingStatus.NONE
        var closedOn: Thread? = null

        @Suppress("FunctionName", "UNUSED_PARAMETER")
        @Implementation
        protected fun __constructor__(context: Context, features: Set<Session.Feature>) = Unit

        @Suppress("UNUSED_PARAMETER")
        @Implementation
        protected fun setDisplayGeometry(rotation: Int, width: Int, height: Int) = Unit

        @Implementation protected fun resume() = Unit
        @Implementation protected fun pause() {
            calls += "pause"
            pauseFailure?.let { throw it }
        }
        @Implementation protected fun close() {
            calls += "close"
            closedOn = Thread.currentThread()
        }
        @Implementation protected fun getRecordingStatus(): RecordingStatus = nativeRecordingStatus
    }
}
