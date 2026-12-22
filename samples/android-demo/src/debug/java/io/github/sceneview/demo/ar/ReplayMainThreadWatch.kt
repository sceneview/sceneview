package io.github.sceneview.demo.ar

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Says where the main thread is stuck, while it is stuck.
 *
 * Android ends an instrumented process at its first input timeout (5 s) without writing an ANR
 * trace, so nothing in the CI artifact named the blocked call. This logs the main thread's stack
 * from [stallMillis] on, every [repeatMillis], before that happens. `ar-replay-stall.py` reads
 * these lines from the streamed logcat: their wording is a contract with it.
 */
internal class ReplayMainThreadWatch(
    private val main: Thread,
    private val post: (Runnable) -> Unit,
    private val log: (String) -> Unit,
    private val stallMillis: Long = 2_500L,
    private val repeatMillis: Long = 1_000L,
) : AutoCloseable {
    private val watcher = Thread(::watch, "AR replay main-thread watch").apply {
        isDaemon = true
        // The guest is short of CPU exactly when this has to run.
        priority = Thread.MAX_PRIORITY
    }

    fun start() = apply { watcher.start() }

    override fun close() = watcher.interrupt()

    private fun watch() {
        try {
            while (true) {
                val answered = CountDownLatch(1)
                val asked = System.nanoTime()
                post(Runnable { answered.countDown() })
                var wait = stallMillis
                var stalled = false
                while (!answered.await(wait, TimeUnit.MILLISECONDS)) {
                    val stack = main.stackTrace.take(MAX_FRAMES)
                        .joinToString(" < ") { "${it.className}.${it.methodName}" }
                    log("$BLOCKED ${elapsed(asked)} ms at $stack")
                    stalled = true
                    wait = repeatMillis
                }
                if (stalled) log("$BACK ${elapsed(asked)} ms")
                Thread.sleep(POLL_MILLIS)
            }
        } catch (_: InterruptedException) {
            // Closed.
        }
    }

    private fun elapsed(since: Long) = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - since)

    companion object {
        const val TAG = "ARReplayStall"
        const val BLOCKED = "main thread blocked"
        const val BACK = "main thread back after"
        private const val MAX_FRAMES = 14
        private const val POLL_MILLIS = 250L
    }
}
