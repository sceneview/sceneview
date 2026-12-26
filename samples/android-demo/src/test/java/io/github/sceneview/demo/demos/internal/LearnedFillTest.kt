package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.demos.internal.model.ModelPhoto
import io.github.sceneview.demo.demos.internal.model.ModelPhotos
import io.github.sceneview.demo.demos.internal.model.TexturedSyntheticRoom
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin

/**
 * A scan's surfels completed from its photos ([LearnedFill]), where the truth is known: the ray-cast
 * room, a stretch of one wall never measured, and a depth per photo with a scale and a shift of its
 * own, as a network gives.
 */
class LearnedFillTest {
    private val lens = TexturedSyntheticRoom.PHOTO_LENS

    @Test
    fun `a stretch of wall depth missed comes back from the photos, where the wall is`() {
        val holed = whole.without(::missing)
        assertTrue("the hole is real", (0 until whole.count).count { missing(whole, it) } > 500)
        val reads = ArrayList<Int>()
        val filled = checkNotNull(complete(holed, scan, relative(), progress = { read, _ -> reads += read }))

        val added = holed.count until filled.count
        val back = added.filter { missing(filled, it) }
        assertTrue("${back.size} points in the hole", back.size > 200)
        val off = back.map { abs(filled.positions[it * 3 + 2] - WALL_Z) }.sorted()
        assertTrue("median ${off[off.size / 2]} m off the wall", off[off.size / 2] < 0.03f)
        assertTrue("facing the room", back.count { checkNotNull(filled.normals)[it * 3 + 2] > 0.8f } > back.size * 0.9)
        assertEquals("every photo announced once, then the end", reads.sorted(), reads)
        // What was measured is untouched, and nothing is laid over it.
        assertArrayEquals(holed.positions, filled.positions.copyOf(holed.count * 3), 0f)
        assertArrayEquals(checkNotNull(holed.normals), checkNotNull(filled.normals).copyOf(holed.count * 3), 0f)
        assertTrue("nothing over a measured point", added.none { near(holed, filled, it) })
    }

    @Test
    fun `what one photo puts in the air and the others see past is not added`() {
        val holed = whole.without(::missing)
        // The photos see a little more of the room than its depth frames do: that is no scrap.
        val truth = checkNotNull(complete(whole, scan, relative()))
        val honest = relative()
        var n = 0
        // One photo in five sees something half way to a patch of the room.
        val lying = PhotoDepth { photo ->
            val inverse = checkNotNull(honest.inverseDepth(photo))
            if (n++ % 5 == 0) {
                for (y in 60 until 110) for (x in 40 until 80) inverse[y * LearnedFill.GRID_W + x] *= 2f
            }
            inverse
        }
        val filled = checkNotNull(complete(holed, scan, lying))
        val added = holed.count until filled.count
        val inTheAir = added.count { i -> !near(truth, filled, i, 0.12f) }
        assertTrue("$inTheAir of ${added.count()} in the air", inTheAir < added.count() * 0.1)
        assertTrue("the hole still comes back", added.count { missing(filled, it) } > 200)
    }

    @Test
    fun `photos that do not agree with the scan add nothing`() {
        val noise = PhotoDepth { FloatArray(LearnedFill.GRID_W * LearnedFill.GRID_H) { i -> 1f + sin(i * 12.9898f) } }
        assertNull(complete(whole.without(::missing), scan, noise))
    }

    @Test
    fun `nothing to read, or told to stop at once, adds nothing`() {
        assertNull(complete(whole, ModelPhotos(lens, listOf(ModelPhoto(scan.photos[0].pose) { null })), relative()))
        assertNull(complete(whole, scan, relative(), goOn = { false }))
        val bare = DenseCloud(whole.positions, whole.colors)
        assertNull("no normals to mesh", complete(bare, scan, relative()))
    }

    @Test
    fun `photos are read in even runs, the first few spread over the whole scan`() {
        for (count in listOf(0, 1, 2, 7, 100, 101, 300)) {
            val runs = LearnedFill.runs(count)
            assertEquals("$count", minOf(count, LearnedFill.MAX_PHOTOS), runs.size)
            assertEquals("$count: each photo once", (0 until count).toList(), runs.flatten().sorted())
        }
        val first = LearnedFill.runs(300).take(8).map { it.first }.sorted()
        assertTrue("$first", first.first() < 40 && first.last() > 200 && first.zipWithNext { a, b -> b - a }.max() < 80)
    }

    @Test
    fun `a relative inverse depth is fitted through a third of wrong anchors`() {
        val metres = FloatArray(900) { 1f + it % 30 * 0.1f }
        val inverse = FloatArray(900) { (1f / metres[it] - 0.05f) / 0.4f }
        val anchors = FloatArray(900) { if (it % 3 == 0) metres[it] * 0.5f else metres[it] }
        val fit = checkNotNull(InverseDepthFit.of(inverse, anchors))
        for (i in inverse.indices) assertEquals(metres[i], fit.metres(inverse[i]), metres[i] * 0.01f)
        assertEquals(metres.max(), fit.furthest, 0.01f)
        assertNull("too few anchors", InverseDepthFit.of(inverse, FloatArray(900) { if (it < 20) metres[it] else 0f }))
    }

    @Test
    fun `an upright photo goes whole into a network's wide input, and its map comes back on the photo`() {
        val box = Letterbox(540, 960, 686, 518)
        assertEquals(518, box.height)
        assertEquals(291, box.width)
        val photo = BakePhoto(DebugPose(0f, 0f, 0f), 540, 960, IntArray(540 * 960) { if (it % 540 < 270) RED else BLUE })
        val rgb = box.rgb(photo)
        fun at(x: Int) = (0 until 3).map { rgb[(259 * 686 + x) * 3 + it].toInt() and 0xFF }
        assertEquals(listOf(124, 116, 104), at(10))
        assertEquals(listOf(255, 0, 0), at(box.left + 20))
        assertEquals(listOf(0, 0, 255), at(box.left + box.width - 20))
        // A map that says where across the input it was read.
        val across = FloatArray(686 * 518) { (it % 686).toFloat() }
        val cells = box.cells(across, 686, 518, LearnedFill.GRID_W, LearnedFill.GRID_H)
        assertEquals(box.left.toFloat(), cells.first(), 2f)
        assertEquals((box.left + box.width).toFloat(), cells.last(), 2f)
    }

    /** [cloud] with what [depth] adds to it from [photos], as the app makes it: read, then joined. */
    private fun complete(
        cloud: DenseCloud,
        photos: ModelPhotos,
        depth: PhotoDepth,
        goOn: () -> Boolean = { true },
        progress: (read: Int, of: Int) -> Unit = { _, _ -> },
    ): DenseCloud? = LearnedFill.fused(cloud, photos, depth, goOn, progress)?.let { LearnedFill.added(cloud, it) {} }

    /** Each photo's true depth, as a network says it: inverse, with a scale and a shift of its own. */
    private fun relative(): PhotoDepth {
        var n = 0
        return PhotoDepth { photo ->
            val frame = RerunSyntheticRoom.scene.render(
                photo.pose, LearnedFill.GRID_W, LearnedFill.GRID_H,
                LearnedFill.GRID_W / (2 * lens.halfWidthPerDepth), LearnedFill.GRID_H / (2 * lens.halfHeightPerDepth),
                LearnedFill.GRID_W / 2f - 0.5f, LearnedFill.GRID_H / 2f - 0.5f,
            )
            val scale = 0.3f + 0.1f * (n % 4)
            val shift = 0.02f * (n % 3)
            n++
            FloatArray(frame.depthMm.size) { i ->
                val z = (frame.depthMm[i].toInt() and 0xFFFF) / 1000f
                if (z > 0f) (1f / z - shift) / scale else 0f
            }
        }
    }

    private fun missing(cloud: DenseCloud, i: Int): Boolean = missing(cloud.positions[i * 3], cloud.positions[i * 3 + 1], cloud.positions[i * 3 + 2])

    /** A 1.2 m × 1 m stretch of the wall at the least z. */
    private fun missing(x: Float, y: Float, z: Float) =
        abs(z - WALL_Z) < 0.15f && abs(x - MIDDLE_X) < 0.6f && y in RerunSyntheticRoom.MIN.y + 1f..RerunSyntheticRoom.MIN.y + 2f

    private fun near(measured: DenseCloud, filled: DenseCloud, i: Int, within: Float = 0.05f): Boolean = (0 until measured.count).any { m ->
        abs(measured.positions[m * 3] - filled.positions[i * 3]) < within &&
            abs(measured.positions[m * 3 + 1] - filled.positions[i * 3 + 1]) < within &&
            abs(measured.positions[m * 3 + 2] - filled.positions[i * 3 + 2]) < within
    }

    private fun DenseCloud.without(hidden: (Float, Float, Float) -> Boolean): DenseCloud {
        val kept = (0 until count).filter { !hidden(positions[it * 3], positions[it * 3 + 1], positions[it * 3 + 2]) }
        fun floats(from: FloatArray) = FloatArray(kept.size * 3) { from[kept[it / 3] * 3 + it % 3] }
        return DenseCloud(floats(positions), IntArray(kept.size) { colors[kept[it]] }, normals?.let(::floats))
    }

    private companion object {
        /** The room as its depth frames fuse it, and its photos: made once, the tests only read them. */
        val whole by lazy {
            DenseFusion().apply {
                RerunSyntheticRoom.poses().forEach { add(DepthBackProjection.project(RerunSyntheticRoom.scene.render(it))) }
            }.cloud()
        }
        val scan by lazy {
            val photos = TexturedSyntheticRoom.photos().map { photo -> ModelPhoto(photo.pose) { photo } }
            ModelPhotos(TexturedSyntheticRoom.PHOTO_LENS, photos)
        }
        val WALL_Z = RerunSyntheticRoom.MIN.z
        val MIDDLE_X = (RerunSyntheticRoom.MIN.x + RerunSyntheticRoom.MAX.x) / 2
        const val RED = 0xFFFF0000.toInt()
        const val BLUE = 0xFF0000FF.toInt()
    }
}
