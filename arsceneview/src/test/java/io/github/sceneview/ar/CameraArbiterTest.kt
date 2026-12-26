package io.github.sceneview.ar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What `ARCore` does about sharing the one camera: who is paused, who is resumed, and what
 * happens when a resume fails. `ARCore.resume`, `pause` and `destroy` delegate here, with the
 * ARCore `Session` behind [CameraClient].
 */
class CameraArbiterTest {

    private val calls = mutableListOf<String>()
    private val exceptions = mutableListOf<Exception>()
    private val posted = ArrayDeque<() -> Unit>()
    private val arbiter = CameraArbiter { posted.addLast(it) }

    private val a = FakeSession("A")
    private val b = FakeSession("B")

    @Test
    fun `the first resumed view reports waiting while the second holds the camera`() {
        arbiter.resume(a)
        assertTrue(!a.isWaitingForCamera)

        arbiter.resume(b)

        assertTrue(a.isWaitingForCamera)
        assertTrue(!b.isWaitingForCamera)
        assertTrue(b.isRunning && !a.isRunning)
    }

    @Test
    fun `all displaced sessions wait and only the next holder clears its explanation`() {
        val c = FakeSession("C")
        arbiter.resume(a)
        arbiter.resume(b)
        arbiter.resume(c)
        assertTrue(a.isWaitingForCamera && b.isWaitingForCamera)
        assertTrue(!c.isWaitingForCamera)

        arbiter.destroy(c) { onClosed -> c.close(); onClosed() }
        assertTrue(a.isWaitingForCamera)
        assertTrue(b.isRunning && !b.isWaitingForCamera)

        arbiter.destroy(b) { onClosed -> b.close(); onClosed() }
        assertTrue(a.isRunning && !a.isWaitingForCamera)
    }

    @Test
    fun `pausing or disposing a waiting view clears its explanation without stopping the holder`() {
        arbiter.resume(a)
        arbiter.resume(b)
        arbiter.pause(a)
        runPosted()
        assertTrue(!a.isWaitingForCamera && b.isRunning)

        arbiter.resume(a)
        assertTrue(b.isWaitingForCamera)
        arbiter.destroy(b) { onClosed -> b.close(); onClosed() }
        assertTrue(!b.isWaitingForCamera && a.isRunning)
    }

    @Test
    fun `retrying a running session never calls native resume again`() {
        arbiter.resume(a)
        a.failure = IllegalStateException("a second native resume would fail")

        arbiter.resume(a)

        assertEquals(listOf("A start"), calls)
        assertTrue(a.isRunning)
        assertTrue(exceptions.isEmpty())
    }

    @Test
    fun `a session resuming over a running one pauses it first`() {
        arbiter.resume(a)
        arbiter.resume(b)

        assertEquals(listOf("A start", "A stop", "B start"), calls)
        assertTrue(b.isRunning && !a.isRunning)
    }

    @Test
    fun `a session that was never created takes nothing`() {
        // Camera permission still pending: there is no session to resume yet.
        arbiter.resume(a)
        b.canRun = false

        arbiter.resume(b)

        assertEquals(listOf("A start"), calls)
        assertTrue(a.isRunning)
    }

    @Test
    fun `a failed resume is reported to its host and gives the camera back`() {
        // AR screen B opens over AR screen A and ARCore refuses B the camera. The exception
        // must not escape into the lifecycle observer, and A must not stay frozen.
        arbiter.resume(a)
        b.failure = IllegalStateException("camera not available")

        arbiter.resume(b)

        assertEquals(listOf("A start", "A stop", "B start", "B failed", "A start"), calls)
        assertTrue(a.isRunning && !b.isRunning)
        assertTrue(!a.isWaitingForCamera && !b.isWaitingForCamera)

        // B gave up its turn: when A is closed there is nobody to hand the camera to.
        arbiter.destroy(a) { onClosed -> a.close(); onClosed() }
        assertEquals("A close", calls.last())
    }

    @Test
    fun `a failed resume with nobody underneath is only reported`() {
        a.failure = IllegalStateException("camera not available")

        arbiter.resume(a)

        assertEquals(listOf("A start", "A failed"), calls)
        // It left the queue: a later session finds the camera free.
        arbiter.resume(b)
        assertEquals(listOf("A start", "A failed", "B start"), calls)
    }

    @Test
    fun `closing the running session hands the camera back`() {
        // Predictive back from B previews A, then the gesture is cancelled: A is disposed.
        arbiter.resume(b)
        arbiter.resume(a)

        arbiter.destroy(a) { onClosed -> a.close(); onClosed() }

        assertEquals(listOf("B start", "B stop", "A start", "A close", "B start"), calls)
        assertTrue(b.isRunning)
    }

    @Test
    fun `the camera goes back only once the closed session has released it`() {
        // #4771: ARCore releases the camera on a background thread. B must not try to open it
        // while A still holds it.
        arbiter.resume(b)
        arbiter.resume(a)
        var releaseCamera: (() -> Unit)? = null

        arbiter.destroy(a) { onClosed ->
            a.close()
            releaseCamera = onClosed
        }
        assertEquals(listOf("B start", "B stop", "A start", "A close"), calls)
        assertTrue(b.isWaitingForCamera)

        releaseCamera!!.invoke()
        assertEquals(listOf("B start", "B stop", "A start", "A close", "B start"), calls)
        assertTrue(b.isRunning)
        assertTrue(!b.isWaitingForCamera)
    }

    @Test
    fun `a session resumed while another one is closing is not stopped by it`() {
        arbiter.resume(a)
        var releaseCamera: (() -> Unit)? = null
        arbiter.destroy(a) { onClosed ->
            a.close()
            releaseCamera = onClosed
        }

        arbiter.resume(b)
        releaseCamera!!.invoke()

        assertEquals(listOf("A start", "A close", "B start"), calls)
        assertTrue(b.isRunning)
    }

    @Test
    fun `a session that could not wait for the close resumes once the close is done`() {
        // #4771 review: the closing session outlives the resume's wait. The new session must stay
        // entitled to the camera and start when the close reports, not stay black.
        arbiter.resume(a)
        var releaseCamera: (() -> Unit)? = null
        arbiter.destroy(a) { onClosed ->
            a.close()
            releaseCamera = onClosed
        }
        b.waitsForCamera = true

        arbiter.resume(b)
        assertEquals(listOf("A start", "A close", "B waits"), calls)
        assertTrue(!b.isRunning)

        releaseCamera!!.invoke()
        assertEquals(listOf("A start", "A close", "B waits", "B start"), calls)
        assertTrue(b.isRunning)
    }

    @Test
    fun `closing the outgoing screen leaves the incoming one alone`() {
        arbiter.resume(a)
        arbiter.resume(b)
        calls.clear()

        arbiter.destroy(a) { onClosed -> a.close(); onClosed() }

        assertEquals(listOf("A close"), calls)
        assertTrue(b.isRunning)
    }

    @Test
    fun `a hand back that fails goes to that session's host and on to the next one`() {
        val c = FakeSession("C")
        arbiter.resume(a)
        arbiter.resume(b)
        arbiter.resume(c)
        calls.clear()
        b.failure = IllegalStateException("camera not available")

        arbiter.destroy(c) { onClosed -> c.close(); onClosed() }

        assertEquals(listOf("C close", "B start", "B failed", "A start"), calls)
        assertTrue(a.isRunning)
    }

    @Test
    fun `a session closed behind the arbiter's back is skipped on hand back`() {
        arbiter.resume(a)
        arbiter.resume(b)
        calls.clear()
        a.canRun = false

        arbiter.destroy(b) { onClosed -> b.close(); onClosed() }

        assertEquals(listOf("B close"), calls)
    }

    @Test
    fun `an activity pause does not reopen the camera between two sessions`() {
        arbiter.resume(a)
        arbiter.resume(b)
        calls.clear()

        // Lifecycle observers are paused in reverse order of registration, in one dispatch.
        arbiter.pause(b)
        arbiter.pause(a)
        runPosted()

        assertEquals(listOf("B stop"), calls)
        assertTrue(!a.isRunning && !b.isRunning)
        assertTrue(!a.isWaitingForCamera && !b.isWaitingForCamera)
    }

    @Test
    fun `a top screen paused on its own gives the camera back after the dispatch`() {
        // B follows a narrower lifecycle and is paused while the activity, and A, stay resumed.
        arbiter.resume(a)
        arbiter.resume(b)
        calls.clear()

        arbiter.pause(b)
        assertEquals(listOf("B stop"), calls)

        runPosted()
        assertEquals(listOf("B stop", "A start"), calls)
        assertTrue(a.isRunning)
    }

    @Test
    fun `a session resumed before the posted hand back is not resumed twice`() {
        arbiter.resume(a)
        arbiter.resume(b)
        arbiter.pause(b)
        calls.clear()

        arbiter.resume(a)
        runPosted()

        assertEquals(listOf("A start"), calls)
    }

    @Test
    fun `pausing the only session posts nothing`() {
        arbiter.resume(a)

        arbiter.pause(a)

        assertEquals(listOf("A start", "A stop"), calls)
        assertTrue(posted.isEmpty())
    }

    @Test
    fun `a callback exception during direct resume escapes unchanged`() {
        val bug = IllegalStateException("host callback")
        a.afterResumeFailure = bug

        assertSame(bug, assertThrows(IllegalStateException::class.java) { arbiter.resume(a) })
        assertTrue(a.isRunning)
        assertTrue(exceptions.isEmpty())
        assertTrue(calls.none { it == "A failed" })
    }

    @Test
    fun `a callback exception during synchronous hand back reaches the resume caller`() {
        arbiter.resume(a)
        val bug = IllegalStateException("host callback")
        a.afterResumeFailure = bug
        b.failure = IllegalStateException("camera not available")

        assertSame(bug, assertThrows(IllegalStateException::class.java) { arbiter.resume(b) })
        assertTrue(a.isRunning)
        assertTrue(exceptions.isEmpty())
        assertEquals(listOf("A start", "A stop", "B start", "B failed", "A start"), calls)
        assertTrue(!a.isWaitingForCamera)
    }

    @Test
    fun `a callback exception during posted hand back is logged and keeps the running claim`() {
        arbiter.resume(a)
        arbiter.resume(b)
        val bug = IllegalStateException("host callback")
        a.afterResumeFailure = bug
        arbiter.pause(b)

        runPosted()

        assertEquals(listOf(bug), exceptions)
        assertTrue(a.isRunning)
        assertTrue(calls.none { it == "A failed" })

        calls.clear()
        arbiter.resume(b)
        assertEquals(listOf("A stop", "B start"), calls)
    }

    @Test
    fun `a callback exception after asynchronous close is logged`() {
        arbiter.resume(a)
        arbiter.resume(b)
        val bug = IllegalStateException("host callback")
        a.afterResumeFailure = bug

        arbiter.destroy(b) { onClosed ->
            b.close()
            posted.addLast(onClosed)
        }
        assertTrue(exceptions.isEmpty())
        runPosted()

        assertEquals(listOf(bug), exceptions)
        assertTrue(a.isRunning)
        assertTrue(calls.none { it == "A failed" })
    }

    private fun runPosted() {
        while (posted.isNotEmpty()) posted.removeFirst().invoke()
    }

    @Test
    fun `closing a session that never claimed the camera restarts nobody`() {
        val first = FakeSession("first")
        arbiter.resume(first)
        // The app paused it itself: it keeps its claim and is not running.
        first.isRunning = false
        calls.clear()

        arbiter.closeUnclaimed { onClosed -> onClosed() }

        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun `a resume put off by a close that never claimed the camera runs when it is done`() {
        val waiting = FakeSession("waiting").apply { waitsForCamera = true }
        var closed: () -> Unit = {}
        arbiter.closeUnclaimed { onClosed -> closed = onClosed }
        arbiter.resume(waiting)
        arbiter.isResumeDeferred = true

        closed()

        assertEquals(listOf("waiting waits", "waiting start"), calls)
        assertEquals(false, arbiter.isResumeDeferred)
    }

    private inner class FakeSession(private val name: String) : CameraClient {
        override var isRunning = false
        override var canRun = true
        override var isWaitingForCamera = false
        var failure: Exception? = null
        var afterResumeFailure: Exception? = null

        /** Next [start] finds the camera still held by a closing session and returns idle. */
        var waitsForCamera = false

        override fun start(): Exception? {
            if (waitsForCamera) {
                waitsForCamera = false
                calls += "$name waits"
                return null
            }
            calls += "$name start"
            failure?.let { return it }
            isRunning = true
            afterResumeFailure?.let { throw it }
            return null
        }

        override fun stop() {
            calls += "$name stop"
            isRunning = false
        }

        override fun onStartFailed(exception: Exception) {
            calls += "$name failed"
        }

        override fun onException(exception: Exception) {
            exceptions += exception
        }

        fun close() {
            calls += "$name close"
            isRunning = false
            canRun = false
        }
    }
}
