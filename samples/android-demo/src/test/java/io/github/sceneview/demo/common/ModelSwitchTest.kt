package io.github.sceneview.demo.common

import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ModelSwitchTest {
    @Test
    fun `a blocked B leaves A visible and even a late native result cannot displace C`() = runTest {
        val released = mutableListOf<String>()
        val models = ModelSwitch<String, String>(released::add)
        models.select("a") { "A" }
        val a = models.shown
        val blocked = CompletableDeferred<Continuation<String>>()
        val b = launch(start = CoroutineStart.UNDISPATCHED) {
            // Simulate a native callback that returns an allocated model even after cancellation.
            models.select("b") { suspendCoroutine { blocked.complete(it) } }
        }
        val callback = blocked.await()
        assertSame(a, models.shown)
        assertTrue(released.isEmpty())

        b.cancel()
        val c = launch(start = CoroutineStart.UNDISPATCHED) {
            models.select("c") {
                assertEquals(listOf("B"), released)
                "C"
            }
        }
        assertSame(a, models.shown)
        callback.resume("B")
        c.join()
        assertEquals("C", models.shown?.instance)
        models.applied(a) // An older Scaffold measurement finished after C arrived.
        assertEquals(listOf("B"), released)
        models.applied(models.shown)
        assertEquals(listOf("B", "A"), released)
        models.clear()
        assertEquals(listOf("B", "A", "C"), released)
    }

    @Test
    fun `C cannot allocate until the scene has replaced A with B`() = runTest {
        val released = mutableListOf<String>()
        val models = ModelSwitch<String, String>(released::add)
        models.select("a") { "A" }
        models.select("b") { "B" }
        var started = false
        val c = launch(start = CoroutineStart.UNDISPATCHED) {
            models.select("c") {
                started = true
                assertEquals(listOf("A"), released)
                "C"
            }
        }
        assertFalse(started)
        assertTrue(released.isEmpty())
        models.applied(models.shown)
        Snapshot.sendApplyNotifications()
        c.join()
        assertTrue(started)
        assertEquals("C", models.shown?.instance)
        models.clear()
        assertEquals(listOf("A", "B", "C"), released.sorted())
    }

    @Test
    fun `failure keeps the current model and a retry replaces it only once`() = runTest {
        val released = mutableListOf<String>()
        val models = ModelSwitch<String, String>(released::add)
        assertFalse(models.select("a") { null })
        assertNull(models.shown)
        models.select("a") { "A" }
        assertFalse(models.select("b") { null })
        assertEquals("A", models.shown?.instance)
        assertTrue(released.isEmpty())
        assertTrue(models.select("b") { "B" })
        assertTrue(models.select("b") { error("already on stage") })
        models.clear()
        models.clear()
        assertEquals(listOf("A", "B"), released.sorted())
    }
}
