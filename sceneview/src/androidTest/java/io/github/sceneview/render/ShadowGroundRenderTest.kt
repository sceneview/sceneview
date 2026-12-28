package io.github.sceneview.render

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Camera
import com.google.android.filament.LightManager
import com.google.android.filament.Skybox
import io.github.sceneview.SceneFrameDispatch
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.math.colorOf
import io.github.sceneview.node.LightNode
import io.github.sceneview.node.Node
import io.github.sceneview.node.PlaneNode
import io.github.sceneview.node.ShadowGroundNode
import io.github.sceneview.node.SphereNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Two invisible grounds at different heights, as a table over a floor. Filament's soft shadow
 * filter makes every receiver a caster, so the upper one used to lay a dark slab on the lower
 * one (#6001).
 */
@RunWith(AndroidJUnit4::class)
class ShadowGroundRenderTest {

    @Test
    fun aGroundReceivesTheShadowOfAnObjectButNotOfAnotherGround() {
        RenderTestCapabilities.assumeGpuReadbackAvailable()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val harness = RenderTestHarness(width = SIZE, height = SIZE)
        var loader: MaterialLoader? = null
        val nodes = mutableListOf<Node>()
        lateinit var ball: SphereNode
        lateinit var grounds: List<ShadowGroundNode>
        var camera = 0

        fun capture(): Bitmap {
            harness.runOnMain { harness.renderFrames(6) }
            return harness.capturePixels()
        }
        try {
            harness.runOnMain {
                val materials = MaterialLoader(harness.engine, context).also { loader = it }
                // From straight above: 1 m on the floor is 34.6 px, the origin is the center.
                camera = harness.engine.entityManager.create()
                harness.view.camera = harness.engine.createCamera(camera).apply {
                    setProjection(60.0, 1.0, 0.1, 20.0, Camera.Fov.VERTICAL)
                    lookAt(0.0, 5.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, -1.0)
                }
                harness.scene.skybox = Skybox.Builder().color(0.6f, 0.6f, 0.6f, 1f).build(harness.engine)
                // 45 degrees towards +X: what stands 1 m high shades 1 m further on.
                nodes += LightNode(harness.engine, LightManager.Type.DIRECTIONAL) {
                    direction(1f, -1f, 0f)
                    intensity(60_000f)
                    castShadows(true)
                }
                ball = SphereNode(
                    harness.engine, radius = 0.2f,
                    materialInstance = materials.createColorInstance(colorOf(1f, 1f, 1f))
                ).apply { position = Position(1f, 0.4f, 0f) }
                nodes += ball
                nodes.forEach { harness.scene.addEntity(it.entity) }
                val floor = ShadowGroundNode(harness.engine, materials, Size(4f, 0f, 4f))
                val table = ShadowGroundNode(harness.engine, materials, Size(1f, 0f, 1f)).apply {
                    position = Position(-1f, 1f, 0f)
                }
                grounds = listOf(floor, table)
                nodes += grounds
            }
            val bare = capture()
            harness.runOnMain {
                grounds.forEach { harness.scene.addEntity(it.entity) }
            }
            val shaded = capture()

            fun darkening(x: Int, picture: Bitmap = shaded) = Color.green(bare.getPixel(x, SIZE / 2)) -
                Color.green(picture.getPixel(x, SIZE / 2))
            // Where the table would shade the floor, at the origin.
            assertEquals("the upper ground shades the lower one", 0f, darkening(SIZE / 2).toFloat(), 4f)
            // The ball's shadow, 1.4 m along X, seen just past the ball.
            assertTrue(
                "the ball casts no shadow: darkened by ${darkening(BALL_SHADOW_X)}",
                darkening(BALL_SHADOW_X) > 20
            )

            // Keep the same light, caster and pixel. Slide the edge over the shadow.
            fun atOffset(offset: Float): Int {
                harness.runOnMain { grounds.first().position = Position(x = offset) }
                return darkening(BALL_SHADOW_X, capture())
            }
            val middle = atOffset(-0.24f)
            val edge = atOffset(-0.46f)
            assertTrue("missing fade: middle=$middle edge=$edge", middle > edge + 4 &&
                middle < darkening(BALL_SHADOW_X) - 4 && edge < 6)

            // The ball as an app writes it: no word about shadows, and it still gives one.
            val dispatch = SceneFrameDispatch()
            lateinit var automatic: ShadowGroundNode
            lateinit var roots: List<Node>
            harness.runOnMain {
                grounds.forEach { harness.scene.remove(it.entity) }
                automatic = ShadowGroundNode(harness.engine, checkNotNull(loader), null)
                nodes += automatic
                harness.scene.addEntity(automatic.entity)
                roots = listOf(automatic, ball)
                dispatch.dispatch(roots, 1L)
                assertEquals(1f, automatic.position.x, 0.001f)
                assertEquals(0.2f, automatic.position.y, 0.001f)
                automatic.place(Position(0f))
                dispatch.dispatch(roots, 2L)
            }
            assertTrue("auto-sized floor missed the ball", darkening(BALL_SHADOW_X, capture()) > 20)

            // A visible floor of the app at the height of the ground, here a hair above it. It takes
            // no shadow of its own, so the picture is dark only if the ground still wins.
            lateinit var tiles: PlaneNode
            harness.runOnMain {
                tiles = PlaneNode(
                    harness.engine, size = Size(6f, 0f, 6f),
                    materialInstance = checkNotNull(loader).createColorInstance(colorOf(1f, 1f, 1f)),
                    builderApply = { castShadows(false); receiveShadows(false) }
                ).apply { position = Position(y = 0.002f) }
                nodes += tiles
                harness.scene.addEntity(tiles.entity)
            }
            val onTiles = capture()
            val besideTheShadow = Color.green(onTiles.getPixel(SIZE / 2, SIZE / 2 + 30))
            val inTheShadow = Color.green(onTiles.getPixel(BALL_SHADOW_X, SIZE / 2))
            assertTrue("the floor hides the shadow: $besideTheShadow and $inTheShadow",
                besideTheShadow - inTheShadow > 20)
            harness.runOnMain { harness.scene.remove(tiles.entity) }
            harness.runOnMain {
                automatic.place(null)
                ball.position = Position(-1f, 0.8f, 0f)
                dispatch.dispatch(roots, 3L)
                assertEquals(-1f, automatic.position.x, 0.001f)
                assertEquals(0.6f, automatic.position.y, 0.001f)
                ball.isShadowCaster = false
                dispatch.dispatch(roots, 4L)
                // It still receives shadows, so under soft shadows it still gives one.
                assertTrue("a soft shadow lost its ground", automatic.isVisible)
                ball.isShadowReceiver = false
                dispatch.dispatch(roots, 5L)
                assertTrue("no visible casters remain", !automatic.isVisible)
                dispatch.clear()
            }
        } finally {
            harness.runOnMain {
                nodes.forEach {
                    harness.scene.remove(it.entity)
                    it.destroy()
                }
                loader?.destroy()
                if (camera != 0) {
                    harness.engine.destroyCameraComponent(camera)
                    harness.engine.entityManager.destroy(camera)
                }
            }
            harness.destroy()
        }
    }

    private companion object {
        const val SIZE = 200
        const val BALL_SHADOW_X = 152
    }
}
