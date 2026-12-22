package io.github.sceneview.demo.demos

import io.github.sceneview.demo.demos.internal.RerunSessionSource
import io.github.sceneview.demo.demos.internal.RerunStoredSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RerunLandingOpensTest {
    private val scan = RerunStoredSession("1", "Room", 1L, RerunSessionSource.Scan, 1f, 1f, 1, 0, 0)

    @Test
    fun `an import failure during capture is reported without opening replay`() = runTest {
        var screen = RerunScreen.Live
        val opens = RerunLandingOpens(this) { screen }
        val failure = IllegalStateException("Test import failure")
        val failures = mutableListOf<Throwable>()
        var reads = 0
        var refreshes = 0

        opens.importFile(
            read = { Result.failure(failure) },
            done = { reads++ },
            refresh = { refreshes++ },
            onFailure = { failures += it },
            onOpened = { screen = RerunScreen.Replay },
        ).join()

        assertEquals(listOf(failure), failures)
        assertEquals(RerunScreen.Live, screen)
        assertEquals(1, reads)
        assertEquals(1, refreshes)
        assertFalse(opens.openingFile)
    }

    @Test
    fun `a late import refreshes the list without replacing a live capture`() = runTest {
        var screen = RerunScreen.Landing
        val opens = RerunLandingOpens(this) { screen }
        val file = CompletableDeferred<Result<RerunStoredSession>>()
        var reads = 0
        var refreshes = 0
        val job = opens.importFile(
            read = { file.await() },
            done = { reads++ },
            refresh = { refreshes++ },
            onFailure = { throw it },
            onOpened = { screen = RerunScreen.Replay },
        )
        yield()
        assertTrue(opens.openingFile)
        screen = RerunScreen.Live
        file.complete(Result.success(scan))
        job.join()

        assertEquals(RerunScreen.Live, screen)
        assertEquals(1, reads)
        assertEquals(1, refreshes)
        assertFalse(opens.openingFile)
    }

    @Test
    fun `recording before a landing import fails keeps the error for the landing`() = runTest {
        var screen = RerunScreen.Landing
        val opens = RerunLandingOpens(this) { screen }
        val file = CompletableDeferred<Result<RerunStoredSession>>()
        val failure = IllegalArgumentException("Invalid scan")
        val failures = mutableListOf<Throwable>()
        var reads = 0
        var refreshes = 0
        val job = opens.importFile(
            read = { file.await() },
            done = { reads++ },
            refresh = { refreshes++ },
            onFailure = { failures += it },
            onOpened = { screen = RerunScreen.Replay },
        )
        yield()
        assertTrue(opens.openingFile)
        opens.cancel()
        screen = RerunScreen.Choose
        file.complete(Result.failure(failure))
        job.join()

        assertEquals(listOf(failure), failures)
        assertEquals(RerunScreen.Choose, screen)
        assertEquals(1, reads)
        assertEquals(1, refreshes)
        assertFalse(opens.openingFile)
    }

    @Test
    fun `a model lookup that finishes after Start scanning cannot open the replay`() = runTest {
        var screen = RerunScreen.Landing
        val opens = RerunLandingOpens(this) { screen }
        val lookup = CompletableDeferred<Unit>()
        val job = opens.openStored(readModel = {
            lookup.await()
            null
        }) {
            screen = RerunScreen.Replay
        }
        yield()
        screen = RerunScreen.Choose
        lookup.complete(Unit)
        job.join()
        assertEquals(RerunScreen.Choose, screen)
    }

    @Test
    fun `only the latest file can open even after returning to the landing`() = runTest {
        var screen = RerunScreen.Landing
        val opens = RerunLandingOpens(this) { screen }
        val shown = mutableListOf<String>()
        fun openFile(id: String, wait: CompletableDeferred<Unit>? = null) = opens.importFile(
            read = {
                wait?.await()
                Result.success(scan.copy(id = id))
            },
            done = {},
            refresh = {},
            onFailure = { throw it },
            onOpened = { shown += it.id },
        )
        val release = CompletableDeferred<Unit>()
        val stale = openFile("stale", release)
        opens.cancel()
        screen = RerunScreen.Choose
        val shared = openFile("shared during capture setup", release)
        screen = RerunScreen.Landing
        release.complete(Unit)
        shared.join()
        stale.join()
        assertTrue(shown.isEmpty())

        val slow = CompletableDeferred<Unit>()
        val first = openFile("first", slow)
        openFile("second").join()
        slow.complete(Unit)
        first.join()
        assertEquals(listOf("second"), shown)
    }
}
