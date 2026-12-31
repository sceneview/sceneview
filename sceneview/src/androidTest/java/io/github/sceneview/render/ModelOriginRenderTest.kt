package io.github.sceneview.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Camera
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Skybox
import io.github.sceneview.SceneNodeManager
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.node.LightNode
import io.github.sceneview.node.ModelNode
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * A model given `centerOrigin` turns on the spot, as drawn.
 *
 * Each test turns one model to four angles in front of a camera aimed at the node, and leaves the
 * four pictures side by side in the test output, a cross on the node's origin.
 */
@RunWith(AndroidJUnit4::class)
class ModelOriginRenderTest {

    private lateinit var harness: RenderTestHarness
    private lateinit var models: ModelLoader
    private lateinit var nodes: SceneNodeManager
    private lateinit var light: LightNode
    private var model: ModelNode? = null
    private var ambient: IndirectLight? = null
    private var camera = 0

    @Before
    fun setup() {
        RenderTestCapabilities.assumeGpuReadbackAvailable()
        harness = RenderTestHarness(SIDE, SIDE)
        harness.runOnMain {
            val engine = harness.engine
            models = ModelLoader(engine, InstrumentationRegistry.getInstrumentation().context)
            camera = engine.entityManager.create()
            // No perspective: a point keeps its place on screen whatever its distance.
            harness.view.camera = engine.createCamera(camera).apply {
                setProjection(Camera.Projection.ORTHO, -1.0, 1.0, -1.0, 1.0, 0.1, 20.0)
            }
            harness.scene.skybox = Skybox.Builder().color(0.25f, 0.27f, 0.3f, 1f).build(engine)
            ambient = IndirectLight.Builder().irradiance(1, floatArrayOf(1f, 1f, 1f)).intensity(35_000f).build(engine)
            harness.scene.indirectLight = ambient
            light = LightNode(engine, LightManager.Type.DIRECTIONAL) {
                direction(-0.4f, -0.7f, -1f)
                intensity(60_000f)
            }
            nodes = SceneNodeManager(harness.scene, CollisionSystem(harness.view)).apply { addNode(light) }
        }
    }

    @After
    fun teardown() {
        if (!::harness.isInitialized) return
        harness.runOnMain {
            model?.let { nodes.removeNode(it); it.destroy() }
            nodes.removeNode(light)
            light.destroy()
            models.destroy()
            harness.scene.indirectLight = null
            ambient?.let(harness.engine::destroyIndirectLight)
            harness.engine.destroyCameraComponent(camera)
            harness.engine.entityManager.destroy(camera)
        }
        harness.destroy()
    }

    /** A cube that stands on its pivot, seen from the front and tipped about its centre. */
    @Test
    fun aCubeCentredOnItsNodeTipsOnTheSpot() {
        val centres = turn(
            name = "model-origin-cube",
            file = "unit_cube_1m.glb",
            eye = Position(0f, 0f, 5f),
            up = Position(0f, 1f, 0f),
            rotations = ANGLES.map { Rotation(z = it) },
        )
        assertTurnsAboutTheMiddle("cube", centres)
        val (x, y) = centres[0]
        assertTrue("The cube is drawn around ($x, $y), not the middle", abs(x - MIDDLE) <= 3f && abs(y - MIDDLE) <= 3f)
    }

    /** The turntable everybody writes, seen from above: a fox whose pivot is between its feet. */
    @Test
    fun aFoxCentredOnItsNodeTurnsOnTheSpot() {
        val centres = turn(
            name = "model-origin-fox",
            file = "khronos_fox.glb",
            eye = Position(0f, 5f, 0f),
            up = Position(0f, 0f, -1f),
            rotations = ANGLES.map { Rotation(y = it) },
        )
        assertTurnsAboutTheMiddle("fox", centres)
    }

    /**
     * Each outline is the first one turned about the middle of the picture, where the node is.
     * A model that turns about another point drifts away from it instead.
     */
    private fun assertTurnsAboutTheMiddle(what: String, centres: List<Pair<Float, Float>>) {
        val (x0, y0) = centres[0].let { it.first - MIDDLE to it.second - MIDDLE }
        centres.forEachIndexed { index, (x, y) ->
            val radians = Math.toRadians(ANGLES[index].toDouble())
            val expectedX = MIDDLE + (x0 * cos(radians) + y0 * sin(radians)).toFloat()
            val expectedY = MIDDLE + (-x0 * sin(radians) + y0 * cos(radians)).toFloat()
            assertTrue(
                "At ${ANGLES[index]} degrees the $what is drawn around ($x, $y), " +
                    "not ($expectedX, $expectedY): it does not turn about its node",
                abs(x - expectedX) <= 3f && abs(y - expectedY) <= 3f,
            )
        }
    }

    /** Draws [file] at each of [rotations], and tells where the middle of its outline is on each. */
    private fun turn(
        name: String, file: String, eye: Position, up: Position, rotations: List<Rotation>,
    ): List<Pair<Float, Float>> {
        val strip = Bitmap.createBitmap(SIDE * rotations.size, SIDE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(strip)
        val cross = Paint().apply { color = android.graphics.Color.WHITE }
        val centres = ArrayList<Pair<Float, Float>>()
        rotations.forEachIndexed { index, rotation ->
            lateinit var shot: Bitmap
            harness.runOnMain {
                if (model == null) {
                    harness.view.camera!!.lookAt(
                        eye.x.toDouble(), eye.y.toDouble(), eye.z.toDouble(), 0.0, 0.0, 0.0,
                        up.x.toDouble(), up.y.toDouble(), up.z.toDouble(),
                    )
                    model = ModelNode(
                        models.createModelInstance(file),
                        autoAnimate = false,
                        scaleToUnits = 1f,
                        centerOrigin = Position(0f, 0f, 0f),
                    ).also { nodes.addNode(it) }
                }
                model!!.rotation = rotation
                harness.renderFrames(4)
                shot = harness.capturePixels()
            }
            centres += outlineCentre(shot)
            canvas.drawBitmap(shot, (index * SIDE).toFloat(), 0f, null)
            val x = index * SIDE + SIDE / 2f
            canvas.drawRect(x - 8f, SIDE / 2f, x + 9f, SIDE / 2f + 1f, cross)
            canvas.drawRect(x, SIDE / 2f - 8f, x + 1f, SIDE / 2f + 9f, cross)
        }
        GoldenImageComparator().saveToDisk(strip, name)
        return centres
    }

    /** The middle of the box around every pixel that is not the background. */
    private fun outlineCentre(shot: Bitmap): Pair<Float, Float> {
        val background = shot.getPixel(2, 2)
        var left = shot.width
        var right = -1
        var top = shot.height
        var bottom = -1
        for (y in 0 until shot.height) for (x in 0 until shot.width) {
            if (RenderTestHarness.colorsMatch(shot.getPixel(x, y), background, tolerance = 12)) continue
            if (x < left) left = x
            if (x > right) right = x
            if (y < top) top = y
            if (y > bottom) bottom = y
        }
        assertTrue("Nothing is drawn", right >= left && bottom >= top)
        return (left + right + 1) / 2f to (top + bottom + 1) / 2f
    }

    private companion object {
        const val SIDE = 320
        const val MIDDLE = SIDE / 2f
        val ANGLES = listOf(0f, 90f, 180f, 270f)
    }
}
