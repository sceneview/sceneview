package io.github.sceneview.web.splat

import io.github.sceneview.math.Position
import kotlinx.browser.window
import org.khronos.webgl.Uint8Array
import org.khronos.webgl.get
import org.khronos.webgl.set
import kotlin.js.Promise
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SplatOrderWorkerTest {
    private val positions = floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 2f, 0f, 0f)

    @Test
    fun successiveSortsUseTheSameIndexAndTextureStorage() {
        val sort = createDepthSort(positions, 3)
        val order = sort.order
        val pixels = Uint8Array(16)
        for (x in listOf(0f, 2f, 1f)) {
            sort.begin(x, 0f, 0f, pixels)
            while (!sort.step()) { /* drain */ }
            assertSame(order, sort.order)
            val expected = when (x) {
                0f -> intArrayOf(2, 1, 0)
                2f -> intArrayOf(0, 1, 2)
                else -> intArrayOf(0, 2, 1) // equal distances retain cloud order
            }
            assertContentEquals(expected, order)
            assertContentEquals(expected, IntArray(3) { pixels[4 * it].toInt() })
        }
    }

    @Test
    fun blockedWorkerFallsBackAsynchronouslyAndDisposalCancelsTheNextOrder(): Promise<Unit> {
        val originalWorker = window.asDynamic().Worker
        window.asDynamic().Worker = js("(function() { throw new Error('worker blocked'); })")
        try {
            return Promise { resolve, reject ->
                var uploads = 0
                lateinit var worker: SplatOrderWorker
                val timeout = window.setTimeout({
                    worker.dispose()
                    reject(Throwable("Fallback did not complete"))
                }, 3000)
                val pixels = Uint8Array(16)
                worker = SplatOrderWorker(positions, 3, pixels) { result ->
                    try {
                        uploads++
                        assertSame(pixels, result)
                        assertEquals(2, result[0].toInt())
                        worker.request(Position(2f, 0f, 0f))
                        worker.dispose()
                        window.clearTimeout(timeout)
                        window.setTimeout({
                            if (uploads == 1) resolve(Unit) else reject(Throwable("Uploaded after disposal"))
                        }, 0)
                    } catch (error: Throwable) {
                        window.clearTimeout(timeout)
                        worker.dispose()
                        reject(error)
                    }
                }
                worker.request(Position(0f, 0f, 0f))
                assertEquals(0, uploads)
            }
        } finally {
            window.asDynamic().Worker = originalWorker
        }
    }

    @Test
    fun fallbackRunsMultipleStepsPerTurnAndYieldsAtItsDeadline() {
        val browser = window.asDynamic()
        val originalWorker = browser.Worker
        val originalTimer = browser.setTimeout
        val originalClear = browser.clearTimeout
        val descriptors: dynamic = js("Object")
        val clock = window.performance
        val originalNow = descriptors.getOwnPropertyDescriptor(clock, "now")
        val fakeNow: dynamic = js("({configurable: true})")
        var time = 0.0
        fakeNow.value = { -> time++ } // One millisecond for each clock read.
        var nextTurn: (() -> Unit)? = null
        var uploads = 0
        val count = 32768
        val worker = SplatOrderWorker(FloatArray(count * 3), count, Uint8Array(count * 4)) { uploads++ }
        try {
            descriptors.defineProperty(clock, "now", fakeNow)
            browser.Worker = js("(function() { throw new Error('worker blocked'); })")
            browser.setTimeout = { callback: () -> Unit, _: Int ->
                nextTurn = callback
                1
            }
            browser.clearTimeout = { _: Int -> nextTurn = null }
            worker.request(Position(0f, 0f, 0f))
            var turns = 0
            while (uploads == 0 && turns < 10) {
                val advance = checkNotNull(nextTurn)
                nextTurn = null
                advance()
                turns++
            }
            assertEquals(1, uploads, "several 2048-operation steps should fit into each turn")
            assertTrue(turns > 1, "a large fallback sort must yield for other browser work")
        } finally {
            worker.dispose()
            browser.Worker = originalWorker
            browser.setTimeout = originalTimer
            browser.clearTimeout = originalClear
            if (originalNow == undefined) js("Reflect").deleteProperty(clock, "now")
            else descriptors.defineProperty(clock, "now", originalNow)
        }
    }

    @Test
    fun workerUploadsCompletedOrdersWhileCameraRequestsKeepArriving(): Promise<Unit> = Promise { resolve, reject ->
        val pixels = Uint8Array(16)
        lateinit var worker: SplatOrderWorker
        var uploads = 0
        val timeout = window.setTimeout({
            worker.dispose()
            reject(Throwable("Worker did not return the latest order"))
        }, 3000)
        worker = SplatOrderWorker(positions, 3, pixels) { result ->
            try {
                val expected = if (uploads % 2 == 0) intArrayOf(0, 1, 2) else intArrayOf(2, 1, 0)
                assertContentEquals(expected, IntArray(3) { result[it * 4].toInt() })
                if (uploads == 0) result[15] = 77 // padding travels with the transferred backing store
                else assertEquals(77, result[15].toInt())
                uploads++
                if (uploads <= 2) {
                    // The next sort starts as soon as upload returns. Move twice before its reply.
                    val latestX = if (uploads == 1) 2f else 0f
                    Promise.resolve(Unit).then {
                        worker.request(Position(1f, 0f, 0f))
                        worker.request(Position(latestX, 0f, 0f))
                    }
                } else if (uploads == 4) {
                    window.clearTimeout(timeout)
                    worker.dispose()
                    resolve(Unit)
                }
            } catch (error: Throwable) {
                window.clearTimeout(timeout)
                worker.dispose()
                reject(error)
            }
        }
        worker.request(Position(2f, 0f, 0f))
        assertEquals(0, pixels.byteLength, "the worker owns the buffer during the sort")
        worker.request(Position(1f, 0f, 0f))
        worker.request(Position(0f, 0f, 0f))
        assertEquals(9, positions.size, "cloud positions remain on the main thread")
    }
}
