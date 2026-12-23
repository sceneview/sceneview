package io.github.sceneview.render

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Camera
import com.google.android.filament.LightManager
import com.google.android.filament.Skybox
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.math.colorOf
import io.github.sceneview.node.LightNode
import io.github.sceneview.node.Node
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
                nodes += SphereNode(
                    harness.engine, radius = 0.2f,
                    materialInstance = materials.createColorInstance(colorOf(1f, 1f, 1f))
                ).apply { position = Position(1f, 0.4f, 0f) }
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

            fun darkening(x: Int) = Color.green(bare.getPixel(x, SIZE / 2)) -
                Color.green(shaded.getPixel(x, SIZE / 2))
            // Where the table would shade the floor, at the origin.
            assertEquals("the upper ground shades the lower one", 0f, darkening(SIZE / 2).toFloat(), 4f)
            // The ball's shadow, 1.4 m along X, seen just past the ball.
            assertTrue(
                "the ball casts no shadow: darkened by ${darkening(BALL_SHADOW_X)}",
                darkening(BALL_SHADOW_X) > 20
            )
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
