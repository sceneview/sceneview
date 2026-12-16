package io.github.sceneview.snapshot

import com.google.android.filament.Fence.FenceStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [awaitFence], the wait [ModelSnapshot] paces every render step on: it suspends instead of
 * blocking, gives the main thread a turn before its first check, and never leaks the fence.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AwaitFenceTest {

    private class FakeFence(val reachedAfterChecks: Int) {
        var checks = 0
        var destroyed = 0
    }

    private suspend fun await(
        fence: FakeFence? = null,
        timeoutMs: Long = 1_000,
        isEngineValid: () -> Boolean = { true },
        createFence: () -> FakeFence? = { fence },
        flush: () -> Unit = {},
        pollFence: () -> FenceStatus = { FenceStatus.CONDITION_SATISFIED },
    ) = awaitFence(
        isEngineValid = isEngineValid,
        createFence = createFence,
        flush = flush,
        pollFence = {
            it.checks++
            if (it.checks < it.reachedAfterChecks) FenceStatus.TIMEOUT_EXPIRED else pollFence()
        },
        destroyFence = { it.destroyed++ },
        pollMs = 16,
        timeoutMs = timeoutMs,
    )

    @Test
    fun fence_failures_report_their_reason_as_a_snapshot_failure() {
        val reasons = mapOf(
            FenceAwaitResult.CREATE_FAILED to "could not create the GPU fence",
            FenceAwaitResult.FLUSH_FAILED to "could not flush the GPU fence",
            FenceAwaitResult.WAIT_FAILED to "waiting for the GPU fence threw an exception",
            FenceAwaitResult.FENCE_ERROR to "the GPU fence reported an error",
            FenceAwaitResult.TIMED_OUT to "the GPU did not catch up with the render in time",
        )

        for ((result, reason) in reasons) {
            val failure: SnapshotResult.Failed? = result.failure
            assertEquals(result.name, reason, failure?.reason)
        }
    }

    @Test
    fun a_fence_reached_after_a_few_polls_is_destroyed_once() = runTest {
        val fence = FakeFence(reachedAfterChecks = 3)

        val result = await(fence)

        assertEquals(FenceAwaitResult.REACHED, result)
        assertNull(result.failure)
        assertEquals(3, fence.checks)
        assertEquals(1, fence.destroyed)
        assertEquals("one poll per check, never a busy wait", 48L, currentTime)
    }

    @Test
    fun the_fence_is_flushed_once_and_the_first_check_yields_the_callers_turn() = runTest {
        val fence = FakeFence(reachedAfterChecks = 1)
        var flushes = 0

        val wait = async { await(fence, flush = { flushes++ }) }
        runCurrent()
        assertEquals(1, flushes)
        assertEquals("not checked inline", 0, fence.checks)
        advanceTimeBy(17)

        assertEquals(FenceAwaitResult.REACHED, wait.await())
        assertEquals(1, fence.checks)
        assertEquals(1, flushes)
    }

    @Test
    fun a_backend_that_never_catches_up_times_out_and_destroys_the_fence() = runTest {
        val fence = FakeFence(reachedAfterChecks = Int.MAX_VALUE)

        assertEquals(FenceAwaitResult.TIMED_OUT, await(fence, timeoutMs = 500))

        assertEquals(1, fence.destroyed)
        assertEquals(500L, currentTime)
    }

    @Test
    fun a_cancelled_wait_still_destroys_the_fence() = runTest {
        val fence = FakeFence(reachedAfterChecks = Int.MAX_VALUE)

        val wait = async { await(fence) }
        advanceTimeBy(100)
        wait.cancel()
        runCurrent()

        assertTrue(wait.isCancelled)
        assertEquals(1, fence.destroyed)
    }

    @Test
    fun cancellation_thrown_by_a_fence_poll_escapes_and_destroys_the_fence() = runTest {
        val fence = FakeFence(reachedAfterChecks = 1)
        val cancellation = CancellationException("cancelled during poll")

        val failure = runCatching { await(fence, pollFence = { throw cancellation }) }.exceptionOrNull()

        assertTrue(failure is CancellationException)
        assertEquals(cancellation.message, failure?.message)
        assertEquals(1, fence.destroyed)
    }

    @Test
    fun a_destroyed_engine_skips_fence_creation_and_returns_immediately() = runTest {
        val result = await(
            isEngineValid = { false },
            createFence = { error("must not create a fence on a destroyed engine") },
        )

        assertEquals(FenceAwaitResult.ENGINE_GONE, result)
        assertNull(result.failure)
        assertEquals(0L, currentTime)
    }

    @Test
    fun an_engine_destroyed_while_suspended_is_neither_polled_nor_used_for_cleanup() = runTest {
        val fence = FakeFence(reachedAfterChecks = 1)
        var engineValid = true
        val wait = async { await(fence, isEngineValid = { engineValid }) }
        runCurrent()
        engineValid = false

        val result = wait.await()

        assertEquals(FenceAwaitResult.ENGINE_GONE, result)
        assertNull(result.failure)
        assertEquals(0, fence.checks)
        assertEquals(0, fence.destroyed)
        assertEquals(16L, currentTime)
    }

    @Test
    fun a_missing_fence_on_a_live_engine_fails_immediately() = runTest {
        assertEquals(FenceAwaitResult.CREATE_FAILED, await())
        assertEquals(0L, currentTime)
    }

    @Test
    fun an_error_from_fence_creation_fails_immediately() = runTest {
        val result = await(createFence = { throw LinkageError("creation failed") })

        assertEquals(FenceAwaitResult.CREATE_FAILED, result)
        assertEquals(0L, currentTime)
    }

    @Test
    fun an_error_from_flush_fails_immediately_and_destroys_the_created_fence() = runTest {
        val fence = FakeFence(reachedAfterChecks = 1)

        val result = await(fence, flush = { throw LinkageError("flush failed") })

        assertEquals(FenceAwaitResult.FLUSH_FAILED, result)
        assertEquals(0, fence.checks)
        assertEquals(1, fence.destroyed)
        assertEquals(0L, currentTime)
    }

    @Test
    fun an_error_from_wait_fails_on_that_poll_and_destroys_the_fence() = runTest {
        val fence = FakeFence(reachedAfterChecks = 1)

        val result = await(fence, pollFence = { throw LinkageError("wait failed") })

        assertEquals(FenceAwaitResult.WAIT_FAILED, result)
        assertEquals(1, fence.checks)
        assertEquals(1, fence.destroyed)
        assertEquals(16L, currentTime)
    }

    @Test
    fun a_fence_error_fails_on_that_poll_and_destroys_the_fence() = runTest {
        val fence = FakeFence(reachedAfterChecks = 1)

        val result = await(fence, pollFence = { FenceStatus.ERROR })

        assertEquals(FenceAwaitResult.FENCE_ERROR, result)
        assertEquals(1, fence.checks)
        assertEquals(1, fence.destroyed)
        assertEquals(16L, currentTime)
    }
}
