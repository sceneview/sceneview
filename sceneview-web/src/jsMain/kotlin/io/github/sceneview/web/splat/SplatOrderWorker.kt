package io.github.sceneview.web.splat

import io.github.sceneview.math.Position
import kotlinx.browser.window
import org.khronos.webgl.Uint8Array
import org.w3c.dom.Worker
import org.w3c.dom.url.URL
import org.w3c.files.Blob

private const val WORKER_SOURCE = """
var createSort = $DEPTH_SORT_FACTORY;
var sort;
self.onmessage = function(event) {
    var m = event.data;
    if (m.positions) {
        sort = createSort(m.positions, m.count);
        return;
    }
    sort.begin(m.x, m.y, m.z, m.pixels);
    while (!sort.step()) {}
    self.postMessage(m.pixels, [m.pixels.buffer]);
};
"""

/** One active sort and one latest camera position per node. The same RGBA storage
 * travels to the worker and back. Only the initial message copies cloud positions. */
internal class SplatOrderWorker(
    private val positions: FloatArray,
    private val count: Int,
    initialPixels: Uint8Array,
    private val upload: (Uint8Array) -> Unit,
) {
    private val byteLength = initialPixels.length
    private var pixels: Uint8Array? = initialPixels
    private var wanted: Position? = null
    private var sorting: Position? = null
    private var disposed = false
    private var worker: Worker? = null
    private var localSort: SplatDepthSort? = null
    private var timer: Int? = null

    fun request(camera: Position) {
        if (disposed) return
        wanted = camera
        if (sorting == null) start(camera)
    }

    private fun start(camera: Position) {
        sorting = camera
        val output = checkNotNull(pixels)
        if (localSort == null) {
            try {
                val target = worker ?: openWorker()
                val message: dynamic = js("({})")
                message.x = camera.x
                message.y = camera.y
                message.z = camera.z
                message.pixels = output
                target.asDynamic().postMessage(message, arrayOf(output.buffer))
                pixels = null // ownership transferred until onmessage
                return
            } catch (_: Throwable) {
                useLocalSort()
            }
        }
        val sort = checkNotNull(localSort)
        sort.begin(camera.x, camera.y, camera.z, output)
        fun advance() {
            if (sort.step()) {
                timer = null
                completed(output)
            } else {
                timer = window.setTimeout(::advance, 0)
            }
        }
        timer = window.setTimeout(::advance, 0)
    }

    private fun openWorker(): Worker {
        val url = URL.createObjectURL(Blob(arrayOf(WORKER_SOURCE), js("({type: 'text/javascript'})")))
        val target = try { Worker(url) } finally { URL.revokeObjectURL(url) }
        worker = target
        target.onmessage = { event ->
            if (worker === target) completed(event.data.unsafeCast<Uint8Array>())
        }
        target.onerror = { event ->
            event.preventDefault()
            if (!disposed && worker === target) {
                useLocalSort()
                // An asynchronous worker failure may have taken ownership of the buffer.
                if (pixels == null) pixels = Uint8Array(byteLength)
                wanted?.let { start(it) }
            }
        }
        val init: dynamic = js("({})")
        init.positions = positions
        init.count = count
        target.postMessage(init)
        return target
    }

    private fun useLocalSort() {
        worker?.terminate()
        worker = null
        localSort = createDepthSort(positions, count)
    }

    private fun completed(output: Uint8Array) {
        if (disposed) return
        pixels = output
        val finished = sorting
        sorting = null
        val latest = wanted ?: return
        if (finished == latest) upload(output) else start(latest)
    }

    fun dispose() {
        disposed = true
        worker?.terminate()
        worker = null
        timer?.let { window.clearTimeout(it) }
        timer = null
        pixels = null
        localSort = null
    }
}
