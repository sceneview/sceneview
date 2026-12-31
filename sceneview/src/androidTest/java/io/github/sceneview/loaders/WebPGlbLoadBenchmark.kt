package io.github.sceneview.loaders

import android.graphics.Bitmap
import android.os.Debug
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sceneview.render.RenderTestHarness
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sin

/**
 * Copy this file alone to 378b74bfa0 to compare the same in-memory load across APKs.
 * Select this class explicitly with am instrument -e class io.github.sceneview.loaders.WebPGlbLoadBenchmark
 * and read logcat -s WebPBench. No fixture or device storage required.
 *
 * ready ends at createModel's return. textures includes updateLoad until gltfio has finalized
 * both images. Generation, loader construction and cleanup are outside the timed interval.
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 30)
class WebPGlbLoadBenchmark {
    @Test
    fun loadTwo2048Textures() {
        WebPBench.requireSelection(javaClass)
        val glb = WebPBench.glb(
            WebPBench.texture(2048, Bitmap.CompressFormat.WEBP_LOSSY, 1),
            WebPBench.texture(2048, Bitmap.CompressFormat.WEBP_LOSSLESS, 2),
        )
        val harness = RenderTestHarness()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        try {
            repeat(3) { run ->
                lateinit var loader: ModelLoader
                harness.runOnMain { loader = ModelLoader(harness.engine, context) }
                try {
                    WebPBench.measure("e2e run=$run edge=2048 images=2 bytes=${glb.remaining()}") {
                        val start = SystemClock.elapsedRealtimeNanos()
                        var ready = 0L
                        var queued = false
                        harness.runOnMain {
                            loader.createModel(glb.duplicate().order(ByteOrder.LITTLE_ENDIAN))
                            ready = SystemClock.elapsedRealtimeNanos()
                            queued = loader.isLoading
                        }
                        check(queued) { "No texture queued" }
                        val end = WebPBench.finish(harness) {
                            loader.updateLoad()
                            !loader.isLoading
                        }
                        "ready=${(ready - start) / 1000}us textures=${(end - start) / 1000}us " +
                            "afterReady=${(end - ready) / 1000}us"
                    }
                } finally {
                    harness.runOnMain {
                        loader.destroy()
                        harness.engine.flushAndWait()
                    }
                }
            }
        } finally {
            harness.destroy()
        }
    }
}

/** Helpers shared with the per-step benchmark. Keep this file independent of the transcoder. */
internal object WebPBench {
    fun requireSelection(test: Class<*>) {
        val args = InstrumentationRegistry.getArguments()
        val selected = args.getString("class").orEmpty().split(',').any { it.substringBefore('#') == test.name }
        assumeTrue("select ${test.name} explicitly", selected || args.getString("webpBench") == "true")
    }

    /** Poll from the main thread. A 2 ms sleep bounds the polling error without busy waiting. */
    fun finish(harness: RenderTestHarness, pump: () -> Boolean): Long {
        val deadline = SystemClock.elapsedRealtime() + 60_000
        var done = false
        do {
            harness.runOnMain { done = pump() }
            if (done) return SystemClock.elapsedRealtimeNanos()
            SystemClock.sleep(2)
        } while (SystemClock.elapsedRealtime() < deadline)
        error("Textures did not finish in 60 s")
    }

    /**
     * Sample growth over baseline, in KiB. Native malloc excludes SharedMemory mappings.
     * Process RSS includes resident mapped pages, but can also include unrelated activity.
     * These are sampled peaks, so allocations shorter than the interval can be missed.
     */
    fun measure(label: String, block: () -> String) {
        val running = AtomicBoolean(true)
        val runtime = Runtime.getRuntime()
        fun javaBytes() = runtime.totalMemory() - runtime.freeMemory()
        val page = Os.sysconf(OsConstants._SC_PAGESIZE)
        val stat = runCatching { RandomAccessFile("/proc/self/statm", "r") }.getOrNull()
        fun rssBytes(): Long = runCatching {
            stat?.seek(0)
            stat?.readLine()?.split(' ')?.get(1)?.toLong()?.times(page)
        }.getOrNull() ?: 0L
        System.gc()
        val javaBase = javaBytes()
        val nativeBase = Debug.getNativeHeapAllocatedSize()
        val rssBase = rssBytes()
        var javaPeak = 0L
        var nativePeak = 0L
        var rssPeak = 0L
        val sampler = Thread {
            do {
                javaPeak = maxOf(javaPeak, javaBytes() - javaBase)
                nativePeak = maxOf(nativePeak, Debug.getNativeHeapAllocatedSize() - nativeBase)
                rssPeak = maxOf(rssPeak, rssBytes() - rssBase)
                SystemClock.sleep(5)
            } while (running.get())
        }.apply { start() }
        val times = try {
            block()
        } finally {
            running.set(false)
            sampler.join()
            stat?.close()
        }
        Log.i("WebPBench", "$label $times javaPeak=${javaPeak / 1024}KiB nativePeak=${nativePeak / 1024}KiB " +
            "rssPeak=" + if (rssBase == 0L) "unavailable" else "${rssPeak / 1024}KiB")
    }

    /** Repeatable grain at three scales, warped bands and fine detail, like a wood texture. */
    @RequiresApi(30)
    fun texture(edge: Int, format: Bitmap.CompressFormat, seed: Int): ByteArray {
        val random = Random(seed.toLong())
        val bitmap = Bitmap.createBitmap(edge, edge, Bitmap.Config.ARGB_8888)
        bitmap.setHasAlpha(false)
        try {
            val row = IntArray(edge)
            val grain = IntArray(edge) { random.nextInt(31) - 15 }
            val bands = IntArray(edge * 2) { (30 * sin(it * 0.045) + 10 * sin(it * 0.31)).toInt() }
            for (y in 0 until edge) {
                val warp = (28 * sin(y * 0.008) + 6 * sin(y * 0.037)).toInt() + 40
                for (x in row.indices) {
                    val shade = bands[x + warp] + grain[(x + warp) shr 1] + random.nextInt(41) - 20
                    val red = 150 + shade
                    val green = 110 + shade + random.nextInt(11)
                    val blue = 85 + shade + random.nextInt(17)
                    row[x] = (255 shl 24) or (red shl 16) or (green shl 8) or blue
                }
                bitmap.setPixels(row, 0, edge, 0, y, edge, 1)
            }
            return ByteArrayOutputStream().also { check(bitmap.compress(format, 85, it)) }.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }

    /** One triangle with base color and, optionally, a separate metallic-roughness map. */
    fun glb(vararg images: ByteArray): ByteBuffer {
        require(images.size in 1..2)
        val geometry = floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f)
        fun pad(length: Int) = (4 - length % 4) % 4
        var length = geometry.size * 4
        val views = images.joinToString(",") {
            val offset = length
            length += it.size + pad(it.size)
            """{"buffer":0,"byteOffset":$offset,"byteLength":${it.size}}"""
        }
        val textures = images.indices.joinToString(",") {
            """{"extensions":{"EXT_texture_webp":{"source":$it}}}"""
        }
        val sources = images.indices.joinToString(",") {
            """{"bufferView":${it + 2},"mimeType":"image/webp"}"""
        }
        val metal = if (images.size == 2) ""","metallicRoughnessTexture":{"index":1}""" else ""
        val json = """{
            "asset":{"version":"2.0"},"extensionsUsed":["EXT_texture_webp"],"extensionsRequired":["EXT_texture_webp"],
            "scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],
            "meshes":[{"primitives":[{"attributes":{"POSITION":0,"TEXCOORD_0":1},"material":0}]}],
            "materials":[{"pbrMetallicRoughness":{"baseColorTexture":{"index":0}$metal}}],
            "textures":[$textures],"images":[$sources],
            "accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3","min":[0,0,0],"max":[1,1,0]},
                         {"bufferView":1,"componentType":5126,"count":3,"type":"VEC2"}],
            "bufferViews":[{"buffer":0,"byteLength":36,"target":34962},
                           {"buffer":0,"byteOffset":36,"byteLength":24,"target":34962},$views],
            "buffers":[{"byteLength":$length}]
        }""".toByteArray()
        val total = 28 + json.size + pad(json.size) + length
        return ByteBuffer.allocateDirect(total).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x46546C67).putInt(2).putInt(total)
            putInt(json.size + pad(json.size)).putInt(0x4E4F534A).put(json)
            repeat(pad(json.size)) { put(32) }
            putInt(length).putInt(0x004E4942)
            geometry.forEach { putFloat(it) }
            for (image in images) {
                put(image)
                repeat(pad(image.size)) { put(0) }
            }
            flip()
        }
    }
}
