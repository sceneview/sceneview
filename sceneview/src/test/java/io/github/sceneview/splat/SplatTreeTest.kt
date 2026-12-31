package io.github.sceneview.splat

import io.github.sceneview.core.splat.SplatCloud
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** A cloud drawn with fewer splats must stay whole, with its shape and its colors ([SplatTree]). */
class SplatTreeTest {

    private class Splat(
        val x: Float,
        val y: Float,
        val z: Float = 0f,
        val scale: FloatArray = floatArrayOf(0.7f, 0.7f, 0.05f),
        val rotation: FloatArray = floatArrayOf(0f, 0f, 0f, 1f),
        val color: FloatArray = floatArrayOf(0.5f, 0.5f, 0.5f),
        val opacity: Float = 0.9f,
    )

    private fun cloudOf(splats: List<Splat>) = SplatCloud(
        splats.size,
        splats.flatMap { listOf(it.x, it.y, it.z) }.toFloatArray(),
        splats.flatMap { it.scale.asList() }.toFloatArray(),
        splats.flatMap { it.rotation.asList() }.toFloatArray(),
        splats.flatMap { it.color.asList() }.toFloatArray(),
        FloatArray(splats.size) { splats[it].opacity },
    )

    /** A wall in the XY plane, [side] by [side] units, one flat splat per unit, laid a little unevenly. */
    private fun wall(side: Int, color: (x: Int, y: Int) -> FloatArray = { _, _ -> floatArrayOf(0.5f, 0.5f, 0.5f) }): SplatCloud {
        val random = Random(7)
        return cloudOf(List(side * side) { i ->
            val x = i % side
            val y = i / side
            Splat(x + random.nextFloat() * 0.3f, y + random.nextFloat() * 0.3f, color = color(x, y))
        })
    }

    /** The columns of the rotation of splat [i], times its scales: `Σ = M·Mᵀ`, as in `splat.mat`. */
    private fun axes(cloud: SplatCloud, i: Int): Array<DoubleArray> {
        val x = cloud.rotations[i * 4].toDouble()
        val y = cloud.rotations[i * 4 + 1].toDouble()
        val z = cloud.rotations[i * 4 + 2].toDouble()
        val w = cloud.rotations[i * 4 + 3].toDouble()
        return arrayOf(
            doubleArrayOf(1 - 2 * (y * y + z * z), 2 * (x * y + w * z), 2 * (x * z - w * y)),
            doubleArrayOf(2 * (x * y - w * z), 1 - 2 * (x * x + z * z), 2 * (y * z + w * x)),
            doubleArrayOf(2 * (x * z + w * y), 2 * (y * z - w * x), 1 - 2 * (x * x + y * y)),
        ).also { m -> for (k in 0 until 3) for (r in 0 until 3) m[k][r] *= cloud.scales[i * 3 + k].toDouble() }
    }

    /** How much of what is behind [cloud] is hidden at ([x], [y]), seen along Z. */
    private fun hiddenAt(cloud: SplatCloud, x: Double, y: Double): Double {
        var through = 1.0
        for (i in 0 until cloud.count) {
            val m = axes(cloud, i)
            val a = m.sumOf { it[0] * it[0] }
            val b = m.sumOf { it[0] * it[1] }
            val c = m.sumOf { it[1] * it[1] }
            val dx = x - cloud.positions[i * 3]
            val dy = y - cloud.positions[i * 3 + 1]
            val d2 = (c * dx * dx - 2 * b * dx * dy + a * dy * dy) / (a * c - b * b)
            if (d2 < 9) through *= 1 - cloud.opacities[i] * exp(-0.5 * d2)
        }
        return 1 - through
    }

    /** What shows through the most transparent spot of the middle of a wall of [side] units. */
    private fun worstHole(cloud: SplatCloud, side: Int): Double {
        val random = Random(3)
        return 1 - (0 until 400).minOf {
            hiddenAt(cloud, side * (0.2 + 0.6 * random.nextDouble()), side * (0.2 + 0.6 * random.nextDouble()))
        }
    }

    @Test
    fun `a wall stays closed at half, a quarter and a tenth of its splats`() {
        val side = 40
        val wall = wall(side)
        val whole = worstHole(wall, side)
        assertTrue("The wall itself lets ${whole * 100} % through", whole < 0.2)
        val tree = SplatTree(wall)

        for (percent in listOf(50, 25, 10)) {
            val hole = worstHole(tree.merge(wall.count * percent / 100), side)
            assertTrue("$percent %: ${hole * 100} % shows through", hole < 0.35)
        }
        // What drawing one splat in ten did.
        val thinned = cloudOf(List(wall.count / 10) { Splat(wall.positions[it * 30], wall.positions[it * 30 + 1]) })
        assertTrue(worstHole(thinned, side) > 0.99)
    }

    @Test
    fun `every budget gives exactly that many splats`() {
        val random = Random(1)
        val cloud = cloudOf(List(1_000) { Splat(random.nextFloat(), random.nextFloat(), random.nextFloat()) })
        val tree = SplatTree(cloud)

        for (budget in listOf(1, 2, 3, 99, 500, 999)) assertEquals(budget, tree.merge(budget).count)
        assertEquals("No more than there are", 1_000, tree.merge(5_000).count)
        assertEquals("The same cloud gives the same splats", tree.merge(99).positions.asList(), SplatTree(cloud).merge(99).positions.asList())
        assertThrows(IllegalArgumentException::class.java) { tree.merge(0) }
    }

    @Test
    fun `two groups a long way apart are never drawn as one`() {
        val red = floatArrayOf(1f, 0f, 0f)
        val blue = floatArrayOf(0f, 0f, 1f)
        val near = List(300) { Splat(it % 20 * 0.1f, it / 20 * 0.1f, color = red) }
        val far = List(20) { Splat(100f + it * 0.1f, 0f, color = blue) }

        val merged = SplatTree(cloudOf(near + far)).merge(2)

        val left = if (merged.positions[0] < 50f) 0 else 1
        assertArrayEquals(red, merged.colors.copyOfRange(left * 3, left * 3 + 3), 1e-4f)
        assertArrayEquals(blue, merged.colors.copyOfRange(3 - left * 3, 6 - left * 3), 1e-4f)
        assertEquals(0.95f, merged.positions[left * 3], 1e-3f)
        assertEquals(100.95f, merged.positions[3 - left * 3], 1e-3f)
    }

    @Test
    fun `detail goes where it shows least`() {
        // The left half is one color, the right half a checkerboard.
        val wall = wall(40) { x, y ->
            FloatArray(3) { if (x < 20) 0.5f else if ((x + y) % 2 == 0) 1f else 0f }
        }

        val merged = SplatTree(wall).merge(wall.count / 2)

        val right = (0 until merged.count).count { merged.positions[it * 3] > 20f }
        assertTrue("$right of ${merged.count} splats on the checkerboard", right > merged.count * 0.7)
    }

    @Test
    fun `the color of a merged splat is the light of what it stands for`() {
        val white = Splat(0f, 0f, color = floatArrayOf(1f, 1f, 1f))
        val black = Splat(0.1f, 0f, color = floatArrayOf(0f, 0f, 0f))
        val faint = Splat(0.05f, 0f, color = floatArrayOf(0f, 1f, 0f), opacity = 0f)

        val merged = SplatTree(cloudOf(listOf(white, black, faint))).merge(1)

        // Half of the light is sqrt(1/2) once displayed, and an invisible splat adds nothing.
        for (channel in 0 until 3) assertEquals(sqrt(0.5f), merged.colors[channel], 1e-4f)
        assertEquals(0.05f, merged.positions[0], 1e-4f)
    }

    @Test
    fun `a leaning flat surface merges into flat splats that lean the same way`() {
        val angle = 0.6
        val turned = floatArrayOf(sin(angle / 2).toFloat(), 0f, 0f, cos(angle / 2).toFloat())
        val random = Random(5)
        val leaning = cloudOf(List(2_000) {
            val v = random.nextFloat() * 10
            Splat(
                random.nextFloat() * 10, (v * cos(angle)).toFloat(), (v * sin(angle)).toFloat(),
                scale = floatArrayOf(0.3f, 0.3f, 0.001f), rotation = turned,
            )
        })

        val merged = SplatTree(leaning).merge(50)

        for (i in 0 until merged.count) {
            val scale = merged.scales.copyOfRange(i * 3, i * 3 + 3)
            val thin = scale.indices.minBy { scale[it] }
            assertTrue("splat $i: ${scale.asList()}", scale[thin] < 0.05f * scale.max())
            val normal = axes(merged, i)[thin].let { a -> a.map { it / sqrt(a.sumOf { v -> v * v }) } }
            assertEquals("splat $i leans the wrong way", 1.0, abs(-sin(angle) * normal[1] + cos(angle) * normal[2]), 1e-3)
            val q = merged.rotations.copyOfRange(i * 4, i * 4 + 4)
            assertEquals(1f, q.map { it * it }.sum(), 1e-5f)
        }
    }

    @Test
    fun `a budget is spent on the shown splats only`() {
        val random = Random(2)
        val red = floatArrayOf(1f, 0f, 0f)
        val green = floatArrayOf(0f, 1f, 0f)
        val cloud = cloudOf(List(4_000) {
            Splat(random.nextFloat() * 9, random.nextFloat() * 9, random.nextFloat() * 9, color = if (it % 8 == 0) red else green)
        })
        val tree = SplatTree(cloud)
        val shown = BooleanArray(4_000) { it % 8 == 0 }

        val merged = tree.merge(200, shown)

        // A cut of the whole cloud in 200 would leave some of its ranges empty.
        assertEquals(200, merged.count)
        for (i in 0 until 200) assertArrayEquals("hidden green in splat $i", red, merged.colors.copyOfRange(i * 3, i * 3 + 3), 1e-4f)
        assertEquals("All 500 of them, as they are", 500, tree.merge(3_000, shown).count)
        assertEquals(0, tree.merge(10, BooleanArray(4_000)).count)
        assertEquals(1, tree.merge(10, BooleanArray(4_000) { it == 1_234 }).count)
        assertThrows(IllegalArgumentException::class.java) { tree.merge(10, BooleanArray(3)) }
    }

    @Test
    fun `a merged splat grows no more than its limit`() {
        // A thousand opaque splats on one spot hide a thousand times the light of their face.
        val stacked = cloudOf(List(1_000) { Splat(0f, 0f) })

        val merged = SplatTree(stacked).merge(1)

        assertEquals(1f, merged.opacities[0], 0f)
        assertEquals(0.7f * sqrt(SplatTree.MAX_GROWTH).toFloat(), merged.scales.max(), 1e-3f)
    }

    @Test
    fun `a sparse group stays as faint as it was`() {
        val faint = cloudOf(List(4) { Splat(it % 2 * 10f, it / 2 * 10f, opacity = 0.2f) })

        val merged = SplatTree(faint).merge(1)

        // Four splats of 0.7 x 0.7 at 0.2, spread over a face of 5 x 5: next to nothing in the way.
        val face = merged.scales.sortedDescending().let { it[0] * it[1] }
        assertEquals(25f, face, 1f)
        assertEquals(4 * 0.2f * 0.49f / face, merged.opacities[0], 0.001f)
    }

    @Test
    fun `broken splats do not spoil the ones around them`() {
        val good = List(50) { Splat(it * 0.1f, 0f) }
        val broken = listOf(
            Splat(Float.NaN, 0f), Splat(0f, Float.POSITIVE_INFINITY),
            Splat(1f, 0f, scale = floatArrayOf(Float.NaN, 1f, 1f)), Splat(2f, 0f, opacity = Float.NaN),
        )
        val tree = SplatTree(cloudOf(broken + good))

        for (budget in listOf(1, 2, 10)) {
            val merged = tree.merge(budget)
            assertEquals(budget, merged.count)
            val drawn = (0 until budget).count { i ->
                val p = merged.positions.copyOfRange(i * 3, i * 3 + 3)
                val visible = p.all { it.isFinite() } && merged.opacities[i] > 0.1f
                if (visible) assertTrue(p[0] in 0f..5f && abs(p[1]) < 1e-3f)
                visible
            }
            assertTrue("budget $budget draws $drawn", drawn >= max(1, budget - broken.size))
        }
    }

    @Test
    fun `a cloud of one splat, or of splats all at one place, has a tree`() {
        val one = cloudOf(listOf(Splat(1f, 2f, 3f)))
        assertArrayEquals(one.positions, SplatTree(one).merge(1).positions, 0f)

        val same = SplatTree(cloudOf(List(37) { Splat(4f, 4f, 4f) }))
        for (budget in 1..37) assertEquals(budget, same.merge(budget).count)
    }

    // ── SplatLevels: which splats the textures must hold ────────────────────────────────────────

    private val keys = LongArray(1_600)

    @Test
    fun `a budget that covers the cloud draws its own splats, and keeps them loaded`() {
        val wall = wall(40)
        val levels = SplatLevels(wall, SplatBuffers.textureSize(wall.count))

        val whole = checkNotNull(levels.of(1_600, shown = null, last = null, keys))

        assertTrue(whole.isWhole)
        assertSame(wall, whole.splats)
        assertSame(whole, levels.of(2_000, shown = null, last = whole, keys))
        // A filter that leaves no more than the budget only changes the order.
        assertSame(whole, levels.of(800, BooleanArray(1_600) { it < 800 }, last = whole, keys))
    }

    @Test
    fun `a budget under the cloud merges once, until the budget or the filter changes`() {
        val wall = wall(40)
        val levels = SplatLevels(wall, SplatBuffers.textureSize(wall.count))
        val shown = BooleanArray(1_600) { it % 2 == 0 }

        val few = checkNotNull(levels.of(100, shown = null, last = null, keys))
        assertFalse(few.isWhole)
        assertEquals(100, few.splats.count)
        assertSame("The camera moved: only the order changes", few, levels.of(100, shown = null, last = few, keys))
        val more = checkNotNull(levels.of(200, shown = null, last = few, keys))
        assertEquals(200, more.splats.count)
        val filtered = checkNotNull(levels.of(200, shown, last = more, keys))
        assertNotSame(more, filtered)
        assertNotSame("Another array may hold another filter", filtered, levels.of(200, shown.copyOf(), last = filtered, keys))
        val back = checkNotNull(levels.of(1_600, shown = null, last = filtered, keys))
        assertTrue(back.isWhole)
        assertNotNull("The merged splats took their place in the textures: they go up again", back.takeTexels())
    }

    @Test
    fun `the texels of a level are uploaded once and let go`() {
        val level = checkNotNull(SplatLevels(wall(40), 40).of(100, shown = null, last = null, keys))

        assertEquals("100 splats take three rows of the forty", 3, level.takeTexels()!!.rows)
        assertNull(level.takeTexels())
    }

    @Test
    fun `the heap must fit the tree, filter scratch and packed rows alongside the displayed level`() {
        var available = 20_000L
        val levels = SplatLevels(wall(40), 40) { available }
        assertNull(levels.of(10, null, null, keys))
        assertNull(levels.whole())
        available = 200_000L
        val displayed = checkNotNull(levels.of(700, null, null, keys))
        displayed.takeTexels()
        available = 100_000L // The float arrays alone would fit.
        assertNull(levels.of(950, null, displayed, keys))
        assertSame(displayed, levels.of(700, null, displayed, keys))
        available = 20_000L
        assertNull(levels.of(20, BooleanArray(1600) { it % 2 == 0 }, displayed, keys))
        assertNotNull(levels.of(20, null, displayed, keys))
    }

    @Test
    fun `a filter that keeps few splats needs no room for the whole cloud`() {
        val cloud = wall(40)
        val levels = SplatLevels(cloud, 40) { 20_000L }
        assertNull(levels.whole())
        val kept = listOf(3, 700, 1599)
        val shown = BooleanArray(1600) { it in kept }

        val level = checkNotNull(levels.of(1600, shown, null, keys))

        assertEquals(kept.flatMap { i -> List(3) { cloud.positions[i * 3 + it] } }, level.splats.positions.toList())
        assertEquals(kept.flatMap { i -> List(4) { cloud.rotations[i * 4 + it] } }, level.splats.rotations.toList())
        assertEquals(kept.map { cloud.opacities[it] }, level.splats.opacities.toList())
        assertSame("The same filter keeps its level", level, levels.of(1600, shown, level, keys))
        assertEquals(0, levels.of(1600, BooleanArray(1600), level, keys)?.splats?.count)
    }

    @Test
    fun `a mask the app writes again during the sort never overruns the splats counted`() {
        for (rewritten in listOf(true, false)) {
            val shown = BooleanArray(1600) { it < 10 }
            // Asked after the splats are counted, and before they are gathered.
            val levels = SplatLevels(wall(40), 40) { shown.fill(rewritten); 20_000L }
            assertEquals(if (rewritten) 10 else 0, levels.of(1600, shown, null, keys)?.splats?.count)
        }
    }

    @Test
    fun `a mask the app writes again during a merge never breaks it`() {
        val tree = SplatTree(wall(40), keys)
        val shown = BooleanArray(1600) { true }
        val writing = AtomicBoolean(true)
        // An app that alternates two masks fills this one again while the last sort still reads it.
        val app = thread { while (writing.get()) for (value in listOf(false, true)) shown.fill(value) }
        try {
            repeat(500) { assertTrue(tree.merge(200, shown).count in 0..200) }
        } finally {
            writing.set(false)
            app.join()
        }
    }

    @Test
    fun `the axes of a symmetric matrix are found whatever its shape`() {
        val random = Random(9)
        repeat(200) {
            val matrix = SymmetricMatrix()
            val expected = Array(3) { DoubleArray(3) }
            repeat(min(1 + it % 4, 3)) {
                val v = DoubleArray(3) { random.nextGaussian() }
                matrix.add(0.5, v[0], v[1], v[2])
                for (r in 0 until 3) for (c in 0 until 3) expected[r][c] += 0.5 * v[r] * v[c]
            }
            val axes = DoubleArray(9)
            matrix.toAxes(axes)
            val q = FloatArray(4)
            SplatTree.writeRotation(axes, q, 0)
            val scales = FloatArray(3) { k -> sqrt(max(matrix.values[k], 0.0)).toFloat() }
            val rebuilt = axes(SplatCloud(1, FloatArray(3), scales, q, FloatArray(3), FloatArray(1)), 0)
            for (r in 0 until 3) for (c in 0 until 3) {
                assertEquals("matrix $it", expected[r][c], (0 until 3).sumOf { k -> rebuilt[k][r] * rebuilt[k][c] }, 1e-4)
            }
        }
    }
}
