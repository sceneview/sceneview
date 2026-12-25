package io.github.sceneview.ar

import android.hardware.display.DisplayManager
import android.view.Display
import android.view.WindowManager
import io.github.sceneview.ar.arcore.ARSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow

/** What closing a session runs at once, what it leaves for the native half, and in which order. */
@RunWith(RobolectricTestRunner::class)
@Config(
    instrumentedPackages = ["com.google.ar.core"],
    shadows = [DeferredCameraPauseTest.NativeSession::class],
)
class SessionCloseTest {
    private var pauses = 0
    private var onPaused: (ARSession) -> Unit = {}
    private lateinit var session: ARSession
    private lateinit var native: DeferredCameraPauseTest.NativeSession

    @Before
    fun setUp() {
        val app = RuntimeEnvironment.getApplication()
        val display = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        session = ARSession(
            context = app.createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null),
            onResumed = {},
            onPaused = { pauses++; onPaused(it as ARSession) },
            onConfigChanged = { _, _ -> },
        )
        native = Shadow.extract(session)
    }

    @Test
    fun `a running session reports its pause while still open, then counts as closed`() {
        session.resume()
        var closedWhenPaused: Boolean? = null
        onPaused = { closedWhenPaused = it.isClosed }

        val closeNative = session.beginClose()!!

        assertEquals(false, closedWhenPaused)
        assertTrue(session.isClosed)
        assertFalse(session.isResumed)
        assertTrue("ARCore is called by the returned block only", native.calls.isEmpty())
        closeNative()
        assertEquals(listOf("pause", "close"), native.calls)
    }

    @Test
    fun `a paused session is only closed, without an onPaused`() {
        session.beginClose()!!.invoke()
        assertEquals(0, pauses)
        assertEquals(listOf("close"), native.calls)
    }

    @Test
    fun `a throwing onPaused still closes the session`() {
        session.resume()
        onPaused = { throw IllegalStateException("host bug") }
        session.beginClose()!!.invoke()
        assertTrue(session.isClosed)
        assertEquals(listOf("pause", "close"), native.calls)
    }

    @Test
    fun `a failing native pause still closes the session`() {
        session.resume()
        native.pauseFailure = IllegalStateException("camera already closed")
        session.beginClose()!!.invoke()
        assertEquals(listOf("pause", "close"), native.calls)
    }

    @Test
    fun `a session already closed has nothing left to close`() {
        session.close()
        assertNull(session.beginClose())
        assertEquals(listOf("close"), native.calls)
    }

    @Test
    fun `a session closed by its own onPaused is not closed twice`() {
        session.resume()
        onPaused = { it.close() }
        assertNull(session.beginClose())
        assertEquals(listOf("close"), native.calls)
    }
}
