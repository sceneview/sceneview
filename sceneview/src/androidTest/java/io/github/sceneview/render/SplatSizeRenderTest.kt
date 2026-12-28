package io.github.sceneview.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Camera
import com.google.android.filament.Skybox
import io.github.sceneview.SceneNodeManager
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.node.SplatNode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt
import kotlin.math.tan

/**
 * What `scaleToUnits` and `centerOrigin` draw for a scan as a phone hands it over: a totem 2 m high
 * that stands 3 m away from the origin of its file, and a few dark splats lost under its floor.
 *
 * The camera frames one metre standing on the origin, with a margin. At its own size the totem is
 * out of that frame; asked for one metre, it fills it from the floor line to the top line. Centered
 * on its node, it turns on the spot.
 */
@RunWith(AndroidJUnit4::class)
class SplatSizeRenderTest {

    private lateinit var harness: RenderTestHarness
    private lateinit var materials: MaterialLoader
    private lateinit var nodes: SceneNodeManager
    private var camera = 0
    private var node: SplatNode? = null

    @Before
    fun setup() {
        RenderTestCapabilities.assumeGpuReadbackAvailable()
        harness = RenderTestHarness(SIZE, SIZE)
        harness.runOnMain {
            materials = MaterialLoader(harness.engine, InstrumentationRegistry.getInstrumentation().targetContext)
            camera = harness.engine.entityManager.create()
            harness.view.camera = harness.engine.createCamera(camera).apply {
                setProjection(FIELD_OF_VIEW, 1.0, 0.1, 50.0, Camera.Fov.VERTICAL)
            }
            nodes = SceneNodeManager(harness.scene, CollisionSystem(harness.view))
            harness.scene.skybox = Skybox.Builder().color(0.2f, 0.2f, 0.25f, 1f).build(harness.engine)
        }
    }

    @After
    fun teardown() {
        if (!::harness.isInitialized) return
        harness.runOnMain {
            removeNode()
            materials.destroy()
            harness.engine.destroyCameraComponent(camera)
            harness.engine.entityManager.destroy(camera)
        }
        harness.destroy()
    }

    @Test
    fun aScanOfAnySizeStandsOneMetreHighOnTheOrigin() {
        lookAt(height = 0.5)
        show(totem())
        val own = totemRows(capture("splat-own-size"))
        assertTrue("at its own size and place the totem is out of the frame, but it fills $own", own.isEmpty())

        show(totem(), scaleToUnits = 1f, centerOrigin = Position(0f, -1f, 0f))
        val fitted = totemRows(capture("splat-scale-to-units"))
        assertEquals("top of the totem", rowOf(height = 1f).toFloat(), fitted.first().toFloat(), TOLERANCE)
        assertEquals("foot of the totem", rowOf(height = 0f).toFloat(), fitted.last().toFloat(), TOLERANCE)
    }

    /** By the node's own `rotation`, as a two-finger twist turns it. */
    @Test
    fun aScanCentredOnItsNodeTurnsOnTheSpot() {
        lookAt(height = 0.0)
        show(totem(), scaleToUnits = 1f, centerOrigin = Position(0f, 0f, 0f))
        val angles = listOf(0f, 90f, 180f, 270f)
        val strip = Bitmap.createBitmap(SIZE * angles.size, SIZE, Bitmap.Config.ARGB_8888)
        val drawn = angles.mapIndexed { index, angle ->
            harness.runOnMain { node!!.rotation = Rotation(z = angle) }
            capture().also { Canvas(strip).drawBitmap(it, (index * SIZE).toFloat(), 0f, null) }
        }
        GoldenImageComparator().saveToDisk(strip, "splat-origin")

        drawn.forEachIndexed { index, image ->
            val rows = totemRows(image)
            val columns = totemColumns(image)
            assertTrue("at ${angles[index]} degrees the totem is out of the frame", rows.isNotEmpty() && columns.isNotEmpty())
            val middle = SIZE / 2f
            assertEquals("middle at ${angles[index]} degrees, x", middle, (columns.first() + columns.last()) / 2f, TOLERANCE)
            assertEquals("middle at ${angles[index]} degrees, y", middle, (rows.first() + rows.last()) / 2f, TOLERANCE)
        }
    }

    /**
     * The splats are sorted in the space of the file, where this one is 10 m behind the camera:
     * sorted for a camera told without the move of `centerOrigin`, the far layer would cover the
     * near one.
     */
    @Test
    fun theNearLayerStaysInFrontOnceTheScanIsMovedInsideItsNode() {
        lookAt(height = 0.0)
        val near = floatArrayOf(1f, 0.1f, 0.05f)
        val far = floatArrayOf(0.05f, 0.1f, 1f)
        show(
            cloud(scale = 0.012f) { splat ->
                for (row in 0 until 60) for (column in 0 until 60) {
                    // The near one first: the order of the file alone would draw it behind.
                    splat(column / 60f, row / 60f, 10.5f, near)
                    splat(column / 60f, row / 60f, 9.5f, far)
                }
            },
            centerOrigin = Position(0f, 0f, 0f),
        )
        // The sorted order lands a few frames later, once the GPU has let go of the first one. Until
        // then, and with a wrong sort, the far layer covers the top of the near one.
        val deadline = System.nanoTime() + 10_000_000_000
        var isNearInFront = false
        while (!isNearInFront && System.nanoTime() < deadline) {
            harness.runOnMain { node!!.onOwnFrame(System.nanoTime()) }
            val pixel = capture("splat-origin-sort").getPixel(SIZE / 2, SIZE / 3)
            isNearInFront = Color.red(pixel) > Color.blue(pixel) + 60
        }
        assertTrue("the far layer covers the near one", isNearInFront)
    }

    private fun lookAt(height: Double) = harness.runOnMain {
        harness.view.camera!!.lookAt(0.0, height, DISTANCE, 0.0, height, 0.0, 0.0, 1.0, 0.0)
    }

    private fun show(cloud: SplatCloud, scaleToUnits: Float? = null, centerOrigin: Position? = null) = harness.runOnMain {
        removeNode()
        node = SplatNode(materials, cloud, scaleToUnits = scaleToUnits, centerOrigin = centerOrigin).also {
            it.adaptiveDetail = false // no frame loop here to judge the GPU by
            nodes.addNode(it)
        }
    }

    private fun capture(name: String? = null): Bitmap {
        harness.runOnMain { harness.renderFrames(3) }
        return harness.capturePixels().also { shot -> name?.let { GoldenImageComparator().saveToDisk(shot, it) } }
    }

    private fun removeNode() {
        node?.let { nodes.removeNode(it); it.destroy() }
        node = null
    }

    /** Rows of the image where the totem shows, from its top to its foot. */
    private fun totemRows(image: Bitmap): List<Int> = (0 until image.height).filter { y ->
        (0 until image.width).count { x -> isTotem(image.getPixel(x, y)) } > 4
    }

    /** Columns where it shows, from left to right. */
    private fun totemColumns(image: Bitmap): List<Int> = (0 until image.width).filter { x ->
        (0 until image.height).count { y -> isTotem(image.getPixel(x, y)) } > 4
    }

    /** Its colors are vivid; the sky and the lost splats are gray. */
    private fun isTotem(pixel: Int): Boolean {
        val channels = listOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
        return channels.max() - channels.min() > 60
    }

    /** The row where the camera sees a [height] above the origin. */
    private fun rowOf(height: Float): Int {
        val halfFrame = DISTANCE * tan(Math.toRadians(FIELD_OF_VIEW / 2))
        return (SIZE / 2 * (1 - (height - 0.5) / halfFrame)).roundToInt()
    }

    /** Three blocks piled up, orange, green then blue, and four splats in a thousand under the floor. */
    private fun totem() = cloud(scale = 0.008f) { splat ->
        for (row in 0 until ROWS) {
            val (half, color) = when {
                row < ROWS * 2 / 5 -> 0.5f to floatArrayOf(1f, 0.35f, 0.05f)
                row < ROWS * 7 / 10 -> 0.2f to floatArrayOf(0.1f, 0.8f, 0.2f)
                else -> 0.35f to floatArrayOf(0.1f, 0.3f, 1f)
            }
            for (column in 0 until COLUMNS) {
                for (depth in 0 until 4) {
                    splat(3f + half * (2f * column / (COLUMNS - 1) - 1f), 2f * row / (ROWS - 1), 0.05f * depth, color)
                }
            }
        }
        val dark = floatArrayOf(0.08f, 0.08f, 0.08f)
        repeat(ROWS * COLUMNS * 4 * 4 / 1000) { splat(2.5f + it % 10 / 10f, -1f - it % 7, 0f, dark) }
    }

    /** The round splats that [fill] lays, each at `x, y, z` with its color. */
    private fun cloud(scale: Float, fill: (splat: (Float, Float, Float, FloatArray) -> Unit) -> Unit): SplatCloud {
        val positions = ArrayList<Float>()
        val colors = ArrayList<Float>()
        fill { x, y, z, color ->
            positions += listOf(x, y, z)
            colors += color.asList()
        }
        val count = positions.size / 3
        return SplatCloud(
            count = count,
            positions = positions.toFloatArray(),
            scales = FloatArray(count * 3) { scale },
            rotations = FloatArray(count * 4) { if (it % 4 == 3) 1f else 0f },
            colors = colors.toFloatArray(),
            opacities = FloatArray(count) { 0.95f },
        )
    }

    private companion object {
        const val SIZE = 480
        const val ROWS = 150
        const val COLUMNS = 60
        const val DISTANCE = 3.0
        const val FIELD_OF_VIEW = 28.0

        /** Pixels: the last splats spread past the box, and the nearest ones are seen a little larger. */
        const val TOLERANCE = 12f
    }
}
