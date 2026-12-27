package io.github.sceneview.render

import android.graphics.Bitmap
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
 * out of that frame; asked for one metre, it fills it from the floor line to the top line.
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
                lookAt(0.0, 0.5, DISTANCE, 0.0, 0.5, 0.0, 0.0, 1.0, 0.0)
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
        val own = totemRows(capture("splat-own-size"))
        assertTrue("at its own size and place the totem is out of the frame, but it fills $own", own.isEmpty())

        val fitted = totemRows(capture("splat-scale-to-units", scaleToUnits = 1f, centerOrigin = Position(0f, -1f, 0f)))
        assertEquals("top of the totem", rowOf(height = 1f).toFloat(), fitted.first().toFloat(), TOLERANCE)
        assertEquals("foot of the totem", rowOf(height = 0f).toFloat(), fitted.last().toFloat(), TOLERANCE)
    }

    private fun capture(name: String, scaleToUnits: Float? = null, centerOrigin: Position? = null): Bitmap {
        harness.runOnMain {
            removeNode()
            node = SplatNode(materials, totem(), scaleToUnits = scaleToUnits, centerOrigin = centerOrigin).also {
                it.adaptiveDetail = false // no frame loop here to judge the GPU by
                nodes.addNode(it)
            }
            harness.renderFrames(3)
        }
        return harness.capturePixels().also { GoldenImageComparator().saveToDisk(it, name) }
    }

    private fun removeNode() {
        node?.let { nodes.removeNode(it); it.destroy() }
        node = null
    }

    /** Rows of the image where the totem shows, from its top to its foot. */
    private fun totemRows(image: Bitmap): List<Int> = (0 until image.height).filter { y ->
        (0 until image.width).count { x -> isTotem(image.getPixel(x, y)) } > 4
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
    private fun totem(): SplatCloud {
        val positions = ArrayList<Float>()
        val colors = ArrayList<Float>()
        fun splat(x: Float, y: Float, z: Float, color: FloatArray) {
            positions += listOf(x, y, z)
            colors += color.asList()
        }
        for (row in 0 until ROWS) {
            val (half, color) = when {
                row < ROWS * 2 / 5 -> 0.5f to floatArrayOf(1f, 0.35f, 0.05f)
                row < ROWS * 7 / 10 -> 0.2f to floatArrayOf(0.1f, 0.8f, 0.2f)
                else -> 0.35f to floatArrayOf(0.1f, 0.3f, 1f)
            }
            for (column in 0 until COLUMNS) {
                for (depth in 0 until 4) {
                    splat(
                        x = 3f + half * (2f * column / (COLUMNS - 1) - 1f),
                        y = 2f * row / (ROWS - 1),
                        z = 0.05f * depth,
                        color = color,
                    )
                }
            }
        }
        val dark = floatArrayOf(0.08f, 0.08f, 0.08f)
        repeat(positions.size / 3 * 4 / 1000) { splat(x = 2.5f + it % 10 / 10f, y = -1f - it % 7, z = 0f, color = dark) }
        val count = positions.size / 3
        return SplatCloud(
            count = count,
            positions = positions.toFloatArray(),
            scales = FloatArray(count * 3) { 0.008f },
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
