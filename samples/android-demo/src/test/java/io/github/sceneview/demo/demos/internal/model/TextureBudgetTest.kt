package io.github.sceneview.demo.demos.internal.model

import io.github.sceneview.demo.demos.internal.BakePhoto
import io.github.sceneview.demo.demos.internal.RerunSyntheticRoom
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The texture's budget on the ray-cast room, its walk's photos mixed as a recording keeps them —
 * a few sharp ones three times as wide among the small ones: within [TextureBudget.BASE] (a
 * 192 MB heap) and [TextureBudget.LARGE] (256 MB and more, a Pixel 4a's). Readability is read where the
 * room has detail finer than its voxels — the print's 5 cm checks, the floor's 8 mm plank seams —
 * as the correlation between the luma the model shows and the room's true paint, densely sampled
 * across each face: blur lowers it, exposure does not.
 */
class TextureBudgetTest {
    @Test
    fun `the heap picks the budget, a 192 MB heap keeping the small one`() {
        assertEquals(TextureBudget.BASE, TextureBudget.forHeap(192L * MB, GPU_4096))
        assertEquals(TextureBudget.BASE, TextureBudget.forHeap(255L * MB, GPU_4096))
        assertEquals(TextureBudget.LARGE, TextureBudget.forHeap(256L * MB, GPU_4096))
        assertEquals(TextureBudget.LARGE, TextureBudget.forHeap(512L * MB, GPU_4096))
        assertEquals(PhotoTexturing.MAX_PHOTO_PIXELS, TextureBudget.BASE.photoPixels)
    }

    @Test
    fun `the atlas stays within the GPU's largest texture, unknown counting as the least`() {
        val gpu2048 = TextureBudget.forHeap(512L * MB, maxTextureSize = TextureBudget.BASE.atlasSize)
        assertEquals(TextureBudget.BASE.atlasSize, gpu2048.atlasSize)
        assertEquals("the photos still kept whole", TextureBudget.LARGE.photoPixels, gpu2048.photoPixels)
        assertEquals(gpu2048, TextureBudget.forHeap(512L * MB, maxTextureSize = 0))
        assertEquals(TextureBudget.LARGE, TextureBudget.forHeap(512L * MB, maxTextureSize = 16384))
    }

    /**
     * The sharp photos burnt out (each channel ×[BURN], clipped): a large photo's resolution must
     * not outweigh the penalty of its clipped views, or the large budget paints the walls white
     * where the small one keeps the small photos' colours.
     */
    @Test
    fun `a large burnt-out photo does not beat a small exposed one`() {
        val photos = mixedPhotos { if (it.width > TexturedSyntheticRoom.PHOTO_WIDTH) burn(it) else it }
        val base = measure(photos, TextureBudget.BASE)
        val large = measure(photos, TextureBudget.LARGE)
        println("texture budget, sharp photos burnt out:")
        println("  base:  $base")
        println("  large: $large")
        assertTrue("print ${base.print} -> ${large.print}", large.print >= base.print - CORRELATION_SLACK)
        assertTrue("planks ${base.planks} -> ${large.planks}", large.planks >= base.planks - CORRELATION_SLACK)
    }

    @Test
    fun `writing out of memory within the large budget falls back to the small one`() {
        var thrown = false
        val encoder = AtlasEncoder { argb, width, height ->
            if (!thrown) {
                thrown = true
                throw OutOfMemoryError("synthetic")
            }
            JvmAtlasEncoder.jpeg(argb, width, height)
        }
        val result = CleanModel.build(SyntheticModel.raw, mixedPhotos(), encoder, budget = TextureBudget.LARGE)
        assertTrue(thrown)
        assertFalse(result.stats.rawKept)
        assertTrue(result.stats.textureBudgetFellBack)
        assertEquals(TextureBudget.BASE, result.stats.textureBudget)
        assertNotNull("still textured", result.stats.texture)
        assertTrue(result.stats.atlasWidth <= TextureBudget.BASE.atlasSize)
        assertTrue(ModelGlb.isTextured(result.glb))
    }

    /**
     * Out of memory in the size guard, not the first write: the first atlas is padded over the
     * `.glb`'s cap, so the guard writes again, and that second encoding runs out.
     */
    @Test
    fun `out of memory in the size guard within the large budget falls back to the small one`() {
        var calls = 0
        val encoder = AtlasEncoder { argb, width, height ->
            calls++
            when (calls) {
                1 -> JvmAtlasEncoder.jpeg(argb, width, height)?.plus(ByteArray(CleanModel.MAX_GLB_BYTES))
                2 -> throw OutOfMemoryError("synthetic")
                else -> JvmAtlasEncoder.jpeg(argb, width, height)
            }
        }
        val result = CleanModel.build(SyntheticModel.raw, mixedPhotos(), encoder, budget = TextureBudget.LARGE)
        assertTrue("the guard wrote again: $calls encodings", calls >= 3)
        assertFalse(result.stats.rawKept)
        assertTrue(result.stats.textureBudgetFellBack)
        assertEquals(TextureBudget.BASE, result.stats.textureBudget)
        assertNotNull("still textured", result.stats.texture)
        assertTrue(result.glb.size <= CleanModel.MAX_GLB_BYTES)
        assertTrue(ModelGlb.isTextured(result.glb))
    }

    private fun burn(shot: BakePhoto): BakePhoto {
        val argb = IntArray(shot.argb.size) { i ->
            val c = shot.argb[i]
            val r = minOf(BYTE, (c shr 16 and BYTE) * BURN)
            val g = minOf(BYTE, (c shr 8 and BYTE) * BURN)
            val b = minOf(BYTE, (c and BYTE) * BURN)
            (c and OPAQUE) or (r shl 16) or (g shl 8) or b
        }
        return BakePhoto(shot.pose, shot.width, shot.height, argb)
    }

    @Test
    fun `the large budget's photos stay within its total, however many are large`() {
        val budget = TextureBudget.LARGE
        val count = PhotoTexturing.MAX_PHOTOS
        var used = 0L
        var whole = 0
        for (i in 0 until count) {
            val cap = budget.photoCap(used, count - i - 1)
            val kept = PhotoTexturing.downscaled(BakePhoto(ORIGIN, SHARP_W, SHARP_H, IntArray(SHARP_W * SHARP_H)), cap)
            if (kept.width == SHARP_W) whole++
            used += kept.width.toLong() * kept.height
        }
        assertTrue("$used photo pixels", used <= budget.totalPhotoPixels)
        // The recorder keeps at most 15 sharp photos: all of them whole.
        assertTrue("$whole whole", whole >= SHARP_PHOTOS_RECORDED)
    }

    @Test
    fun `the large budget makes the room's detail readable, within the file's cap`() {
        // All the photos kept: a recording of at most MAX_PHOTOS of them.
        val photos = mixedPhotos()
        assertTrue(photos.photos.size <= PhotoTexturing.MAX_PHOTOS)
        val base = measure(photos, TextureBudget.BASE)
        val large = measure(photos, TextureBudget.LARGE)
        println("texture budget, synthetic room (${photos.photos.size} photos, $sharpCount at ${SHARP_W}x$SHARP_H):")
        println("  base:  $base")
        println("  large: $large")

        assertTrue("texels/m ${base.texelsPerMetre} -> ${large.texelsPerMetre}", large.texelsPerMetre > base.texelsPerMetre * MIN_TEXEL_GAIN)
        assertTrue("print ${base.print} -> ${large.print}", large.print > base.print)
        assertTrue("planks ${base.planks} -> ${large.planks}", large.planks >= base.planks - CORRELATION_SLACK)
        assertTrue("glb ${large.glbBytes}", large.glbBytes <= CleanModel.MAX_GLB_BYTES)
        assertEquals("no halving needed", 0, large.halvings)
        assertTrue("seams ${base.seamFinal} -> ${large.seamFinal}", large.seamFinal <= base.seamFinal + SEAM_SLACK)
    }

    @Test
    fun `small photos only, the large budget changes nothing but the atlas's room`() {
        val photos = SyntheticModel.photos(TexturedSyntheticRoom.photos())
        val base = measure(photos, TextureBudget.BASE)
        val large = measure(photos, TextureBudget.LARGE)
        println("texture budget, synthetic room, small photos only:\n  base:  $base\n  large: $large")
        assertEquals(base.texelsPerMetre, large.texelsPerMetre, base.texelsPerMetre * 0.01f)
    }

    @Test
    fun `texturing out of memory within the large budget falls back to the small one`() {
        val shots = TexturedSyntheticRoom.photos()
        var thrown = false
        val photos = ModelPhotos(
            TexturedSyntheticRoom.PHOTO_LENS,
            shots.map { shot ->
                ModelPhoto(shot.pose) {
                    if (!thrown) {
                        thrown = true
                        throw OutOfMemoryError("synthetic")
                    }
                    shot
                }
            },
        )
        val result = CleanModel.build(SyntheticModel.raw, photos, JvmAtlasEncoder, budget = TextureBudget.LARGE)
        assertTrue(thrown)
        assertFalse(result.stats.rawKept)
        assertTrue(result.stats.textureBudgetFellBack)
        assertEquals(TextureBudget.BASE, result.stats.textureBudget)
        assertNotNull("still textured", result.stats.texture)
        assertTrue(ModelGlb.isTextured(result.glb))
    }

    @Test
    fun `texturing out of memory within the small budget still keeps the raw surface`() {
        val shots = TexturedSyntheticRoom.photos()
        val photos = ModelPhotos(
            TexturedSyntheticRoom.PHOTO_LENS,
            shots.map { shot -> ModelPhoto(shot.pose) { throw OutOfMemoryError("synthetic") } },
        )
        val result = CleanModel.build(SyntheticModel.raw, photos, JvmAtlasEncoder, budget = TextureBudget.BASE)
        assertTrue(result.stats.rawKept)
        assertEquals(CleanModel.Stage.Texture, result.stats.outOfMemoryIn)
        assertFalse(result.stats.textureBudgetFellBack)
    }

    private class Measure(
        val texelsPerMetre: Float,
        val print: Double,
        val planks: Double,
        val seamRaw: Float,
        val seamFinal: Float,
        val atlas: String,
        val glbBytes: Int,
        val halvings: Int,
        val textureMs: Long,
        val totalMs: Long,
        val photosUsed: Int,
    ) {
        override fun toString() =
            "texels/m %.0f, print r %.3f, planks r %.3f, seams %.1f -> %.1f, atlas %s, glb %d KB, halvings %d, texture %d ms, finish %d ms, %d photos used"
                .format(texelsPerMetre, print, planks, seamRaw, seamFinal, atlas, glbBytes / KB, halvings, textureMs, totalMs, photosUsed)
    }

    private fun measure(photos: ModelPhotos, budget: TextureBudget): Measure {
        val result = CleanModel.build(SyntheticModel.raw, photos, JvmAtlasEncoder, budget = budget)
        val stats = result.stats
        val texture = checkNotNull(stats.texture) { "the room's photos should texture it" }
        val model = checkNotNull(result.model)
        val atlas = checkNotNull(model.texture)
        val image = BakePhoto(ORIGIN, atlas.width, atlas.height, atlas.atlas)
        val uv = checkNotNull(model.uv)
        val indices = model.texturedIndices
        val p = model.positions
        val print = Correlation()
        val planks = Correlation()
        val faces = FaceGeometry(p, indices)
        for (f in 0 until faces.count) {
            val cx = faces.centroids[f * 3]
            val cy = faces.centroids[f * 3 + 1]
            val cz = faces.centroids[f * 3 + 2]
            val onPrint = cz < RerunSyntheticRoom.MIN.z + SHELL_M && TexturedSyntheticRoom.onPoster(cx, cy)
            val onPlanks = cy < SHELL_M && !(cx in RUG_X0..RUG_X1 && cz in RUG_Z0..RUG_Z1)
            if (!onPrint && !onPlanks) continue
            for (i in 0..GRID) for (j in 0..GRID - i) {
                val w = floatArrayOf(i.toFloat() / GRID, j.toFloat() / GRID, (GRID - i - j).toFloat() / GRID)
                var x = 0f
                var y = 0f
                var z = 0f
                var u = 0f
                var v = 0f
                for (k in 0 until 3) {
                    val vi = indices[f * 3 + k]
                    x += p[vi * 3] * w[k]
                    y += p[vi * 3 + 1] * w[k]
                    z += p[vi * 3 + 2] * w[k]
                    u += uv[vi * 2] * w[k]
                    v += uv[vi * 2 + 1] * w[k]
                }
                val truth = SyntheticModel.truth(x, y, z, faces.normals, f) ?: continue
                val shown = PhotoTexturing.sample(image, u * image.width - HALF, v * image.height - HALF)
                (if (onPrint) print else planks).add(luma(shown), luma(truth))
            }
        }
        return Measure(
            texture.texelsPerMetre, print.r(), planks.r(), texture.seamRaw, texture.seamFinal,
            "${stats.atlasWidth}x${stats.atlasHeight}", stats.glbBytes, stats.atlasHalvings,
            stats.textureMs, stats.totalMs, texture.photosUsed,
        )
    }

    private class Correlation {
        private var n = 0
        private var sa = 0.0
        private var sb = 0.0
        private var saa = 0.0
        private var sbb = 0.0
        private var sab = 0.0

        fun add(a: Double, b: Double) {
            n++
            sa += a
            sb += b
            saa += a * a
            sbb += b * b
            sab += a * b
        }

        fun r(): Double {
            if (n < 2) return 0.0
            val cov = sab / n - sa / n * sb / n
            val va = saa / n - sa / n * sa / n
            val vb = sbb / n - sb / n * sb / n
            return if (va <= 0.0 || vb <= 0.0) 0.0 else cov / sqrt(va * vb)
        }
    }

    private var sharpCount = 0

    /**
     * The walk's photos, about [SHARP_PHOTOS_RECORDED] of them sharp and three times as wide: a
     * recording's mix, each as [shown] makes it.
     */
    private fun mixedPhotos(shown: (BakePhoto) -> BakePhoto = { it }): ModelPhotos {
        val count = (RerunSyntheticRoom.poses().size + PHOTO_EVERY_KEPT - 1) / PHOTO_EVERY_KEPT
        val every = maxOf(1, count / SHARP_PHOTOS_RECORDED)
        val shots = TexturedSyntheticRoom.photos(every = PHOTO_EVERY_KEPT, sharpEvery = every, sharpScale = SHARP_SCALE)
        sharpCount = shots.count { it.width > TexturedSyntheticRoom.PHOTO_WIDTH }
        return SyntheticModel.photos(shots.map(shown))
    }

    private fun luma(c: Int): Double =
        0.299 * (c shr 16 and 0xFF) + 0.587 * (c shr 8 and 0xFF) + 0.114 * (c and 0xFF)

    private companion object {
        val ORIGIN = io.github.sceneview.demo.demos.internal.DebugPose(0f, 0f, 0f)
        const val MB = 1024L * 1024
        const val GPU_4096 = 4096
        const val BURN = 4
        const val BYTE = 0xFF
        const val OPAQUE = 0xFF000000.toInt()
        const val KB = 1024
        const val SHARP_SCALE = 3
        const val PHOTO_EVERY_KEPT = 5
        const val SHARP_W = TexturedSyntheticRoom.PHOTO_WIDTH * SHARP_SCALE
        const val SHARP_H = TexturedSyntheticRoom.PHOTO_HEIGHT * SHARP_SCALE
        const val SHARP_PHOTOS_RECORDED = 15
        const val GRID = 8
        const val SHELL_M = 0.03f
        const val HALF = 0.5f
        const val MIN_TEXEL_GAIN = 1.5f
        const val CORRELATION_SLACK = 0.02
        const val SEAM_SLACK = 1f

        // The shared room's rug (RerunSyntheticRoom.floor), where the planks have no seams.
        const val RUG_X0 = -1.2f
        const val RUG_X1 = 0.9f
        const val RUG_Z0 = -0.9f
        const val RUG_Z1 = 1.1f
    }
}
