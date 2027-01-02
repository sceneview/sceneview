package io.github.sceneview.loaders

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import io.github.sceneview.render.RenderTestHarness
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/**
 * Select with -e class io.github.sceneview.loaders.WebPTranscodeBenchmark and read logcat -s WebPBench.
 * Both codecs get the same WebP, decode options, small GLB rewrite and resource handover. Only
 * the PNG writer changes. gltfio starts at asyncBeginLoad (including its synchronous source
 * copy and one triangle's setup) and ends at the update that finalizes the texture. For the
 * historical full GLB rebuild and its memory peak, run WebPGlbLoadBenchmark on the base APK.
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 30)
class WebPTranscodeBenchmark {
    @Test
    fun compareWriters() {
        WebPBench.requireSelection(javaClass)
        val harness = RenderTestHarness()
        try {
            for (edge in listOf(1024, 2048)) {
                for (format in listOf(Bitmap.CompressFormat.WEBP_LOSSY, Bitmap.CompressFormat.WEBP_LOSSLESS)) {
                    val glb = WebPBench.glb(WebPBench.texture(edge, format, 1))
                    repeat(2) { run ->
                        // Swap order so neither writer always gets the colder run.
                        for (old in listOf(run == 0, run != 0)) {
                            val writer = if (old) "old" else "new"
                            WebPBench.measure("steps edge=$edge format=$format run=$run writer=$writer") {
                                measure(harness, glb, edge, old)
                            }
                        }
                    }
                }
            }
        } finally {
            harness.destroy()
        }
    }

    private fun measure(harness: RenderTestHarness, glb: ByteBuffer, edge: Int, old: Boolean): String =
        WebPTextureTranscoder.PlatformTranscoder().use { codec ->
            var decode = 0L
            var write = 0L
            val timed = WebPTextureTranscoder.ImageTranscoder { webP ->
                val start = SystemClock.elapsedRealtimeNanos()
                val bitmap = requireNotNull(codec.decode(webP))
                val decoded = SystemClock.elapsedRealtimeNanos()
                decode = decoded - start
                try {
                    val png = if (old) {
                        val out = ByteArrayOutputStream(webP.size)
                        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
                        ByteBuffer.wrap(out.toByteArray())
                    } else {
                        requireNotNull(codec.encode(bitmap))
                    }
                    write = SystemClock.elapsedRealtimeNanos() - decoded
                    png
                } finally {
                    bitmap.recycle()
                }
            }
            val start = SystemClock.elapsedRealtimeNanos()
            val source = WebPTextureTranscoder.transcodeModel(glb, timed)
            val rewrite = SystemClock.elapsedRealtimeNanos() - start - decode - write
            val (uri, png) = source.embedded.entries.single()
            val bytes = png.remaining()
            if (!old) check(bytes == StoredPng.size(edge, edge)) { "Unexpected compressed fallback" }

            lateinit var materials: UbershaderProvider
            lateinit var assets: AssetLoader
            lateinit var resources: ResourceLoader
            lateinit var asset: FilamentAsset
            var handover = 0L
            var begin = 0L
            var ready = 0L
            var queued = false
            harness.runOnMain {
                materials = UbershaderProvider(harness.engine)
                assets = AssetLoader(harness.engine, materials, harness.engine.entityManager)
                resources = ResourceLoader(harness.engine, true)
                asset = requireNotNull(assets.createAsset(source.buffer))
            }
            try {
                harness.runOnMain {
                    val supply = SystemClock.elapsedRealtimeNanos()
                    resources.addResourceData(uri, png)
                    begin = SystemClock.elapsedRealtimeNanos()
                    handover = begin - supply
                    val accepted = resources.asyncBeginLoad(asset)
                    ready = SystemClock.elapsedRealtimeNanos()
                    queued = accepted && resources.asyncGetLoadProgress() < 1f
                    resources.evictResourceData()
                }
                check(queued) { "Texture never queued" }
                val end = WebPBench.finish(harness) {
                    resources.asyncUpdateLoad()
                    resources.asyncGetLoadProgress() >= 1f
                }
                "decode=${decode / 1000}us pngWrite=${write / 1000}us pngBytes=$bytes " +
                    "rewrite=${rewrite / 1000}us handover=${handover / 1000}us " +
                    "begin=${(ready - begin) / 1000}us gltfio=${(end - begin) / 1000}us"
            } finally {
                harness.runOnMain {
                    resources.asyncCancelLoad()
                    assets.destroyAsset(asset)
                    resources.destroy()
                    assets.destroy()
                    materials.destroyMaterials()
                    materials.destroy()
                    harness.engine.flushAndWait()
                }
            }
        }
}
