package io.github.sceneview.demo.ar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class ReplayMainThreadWatchTest {
    private val lines = LinkedBlockingQueue<String>()

    @Test
    fun aBlockedMainThread_isNamedWithItsStack_thenReportedBack() {
        val release = CountDownLatch(1)
        withWatch { run ->
            run { holdTheMainThread(release) }
            val blocked = checkNotNull(lines.poll(10, TimeUnit.SECONDS))
            assertTrue(blocked, blocked.startsWith(ReplayMainThreadWatch.BLOCKED))
            assertTrue(blocked, "${javaClass.name}.holdTheMainThread" in blocked)
            release.countDown()
            val back = generateSequence { lines.poll(10, TimeUnit.SECONDS) }
                .first { !it.startsWith(ReplayMainThreadWatch.BLOCKED) }
            assertTrue(back, back.startsWith(ReplayMainThreadWatch.BACK))
        }
    }

    @Test
    fun aMainThreadThatAnswers_isNeverReported() {
        withWatch(stallMillis = 2_000L) { Thread.sleep(700) }
        assertEquals(emptyList<String>(), lines.toList())
    }

    private fun holdTheMainThread(release: CountDownLatch) {
        release.await(20, TimeUnit.SECONDS)
    }

    private fun withWatch(stallMillis: Long = 100L, body: ((() -> Unit) -> Unit) -> Unit) {
        lateinit var main: Thread
        val executor = Executors.newSingleThreadExecutor { Thread(it).also { thread -> main = thread } }
        try {
            executor.submit {}.get()
            ReplayMainThreadWatch(main, executor::execute, lines::add, stallMillis, repeatMillis = 100L)
                .start().use { body { block -> executor.execute(block) } }
        } finally {
            executor.shutdownNow()
        }
    }
}
