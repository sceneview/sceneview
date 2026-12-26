package io.github.sceneview.render

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.LightManager
import io.github.sceneview.DefaultCameraNode
import io.github.sceneview.environment.Environment
import io.github.sceneview.environment.PanoramaLight
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Size
import io.github.sceneview.math.colorOf
import io.github.sceneview.node.LightNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ShadowGroundNode
import io.github.sceneview.node.SphereNode
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * TEMPORARY, not for merge: the same scene lit by an HDR panorama and by its ordinary JPEG, with
 * the light main estimated (written down from a run of main's code) and the light of this branch.
 */
@RunWith(AndroidJUnit4::class)
class PanoramaAgainstHdrJudgeTest {
    /** [scale] is how many times brighter the JPEG is than the HDR in the midtones. */
    private class Case(val name: String, val scale: Float, val before: PanoramaLight?)

    private fun light(elevation: Double, azimuth: Double, lux: Float, r: Float, g: Float, b: Float): PanoramaLight {
        val el = Math.toRadians(elevation)
        val az = Math.toRadians(azimuth)
        return PanoramaLight(
            Direction((-sin(az) * cos(el)).toFloat(), -sin(el).toFloat(), (cos(az) * cos(el)).toFloat()),
            colorOf(r, g, b), lux
        )
    }

    @Test
    fun judge() {
        RenderTestCapabilities.assumeGpuReadbackAvailable()
        val cases = listOf(
            Case("wide_street_01", 1.162f, light(52.5, 35.7, 9550f, 0.86f, 0.93f, 1f)),
            Case("rooitou_park", 1.677f, null),
            Case("small_empty_room_1", 0.697f, light(15.0, 30.4, 9377f, 1f, 0.98f, 0.92f)),
        )
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val harness = RenderTestHarness(640, 480)
        val report = StringBuilder()
        lateinit var loader: EnvironmentLoader
        lateinit var materials: MaterialLoader
        lateinit var models: ModelLoader
        lateinit var camera: DefaultCameraNode
        lateinit var fox: ModelNode
        lateinit var matte: SphereNode
        lateinit var chrome: SphereNode
        lateinit var ground: ShadowGroundNode
        try {
            harness.runOnMain {
                loader = EnvironmentLoader(harness.engine, instrumentation.context)
                materials = MaterialLoader(harness.engine, instrumentation.targetContext)
                models = ModelLoader(harness.engine, instrumentation.context)
                camera = DefaultCameraNode(harness.engine)
                camera.setView(harness.view)
                harness.view.camera = camera.camera
                fox = ModelNode(
                    models.createModelInstance("khronos_fox.glb"), autoAnimate = false,
                    scaleToUnits = 1f, centerOrigin = Position(0f, -1f, 0f)
                )
                matte = SphereNode(harness.engine, radius = 0.28f,
                    materialInstance = materials.createColorInstance(colorOf(0.8f, 0.8f, 0.8f), 0f, 0.9f))
                chrome = SphereNode(harness.engine, radius = 0.28f,
                    materialInstance = materials.createColorInstance(colorOf(0.95f, 0.95f, 0.95f), 1f, 0.08f))
                ground = ShadowGroundNode(harness.engine, materials, Size(20f, 0f, 20f))
                harness.scene.addEntity(matte.entity)
                harness.scene.addEntity(chrome.entity)
                harness.scene.addEntity(ground.entity)
            }
            for (case in cases) {
                val photo = checkNotNull(runBlocking { loader.loadEnvironment("judge/${case.name}.jpg") })
                // The HDR at the brightness of the JPEG: its sky through the exposure, its light at
                // the same share of the sky as a panorama's.
                val hdr = checkNotNull(runBlocking {
                    loader.loadHDREnvironment("judge/${case.name}.hdr", indirectLightApply = { intensity(10_547f) })
                })
                val after = photo.panoramaLight
                report.append("${case.name}: before=${case.before} after=$after\n")
                val towardsSun = (after ?: case.before)?.direction ?: Direction(0f, -1f, 1f)
                // The camera on the side of the sun, 50 degrees round: lit faces and the shadow show.
                val view = atan2(-towardsSun.x.toDouble(), towardsSun.z.toDouble()) + Math.toRadians(50.0)
                val right = Position(cos(view).toFloat(), 0f, sin(view).toFloat())
                // [iso] 100 is the default exposure (f/16, 1/125 s).
                fun shoot(
                    suffix: String, environment: Environment, sun: PanoramaLight?, soft: Boolean, iso: Float,
                    turn: Double = 0.0
                ) {
                    // The HDR loader and the photo loader may not face the same way: [turn] moves the
                    // camera and the subjects together around the vertical axis.
                    val view = view + turn
                    val right = Position(cos(view).toFloat(), 0f, sin(view).toFloat())
                    var node: LightNode? = null
                    harness.runOnMain {
                        harness.scene.indirectLight = environment.indirectLight
                        harness.scene.skybox = environment.skybox
                        camera.camera.setExposure(16f, 1f / 125f, iso)
                        camera.camera.lookAt(sin(view) * 3.6, 1.25, -cos(view) * 3.6, 0.0, 0.4, 0.0, 0.0, 1.0, 0.0)
                        fox.rotation = Rotation(y = (180.0 - Math.toDegrees(view) + 40.0).toFloat())
                        matte.position = Position(right.x * 0.95f, 0.28f, right.z * 0.95f)
                        chrome.position = Position(-right.x * 0.95f, 0.28f, -right.z * 0.95f)
                        if (sun != null || soft) {
                            node = LightNode(harness.engine, type = LightManager.Type.DIRECTIONAL) {
                                val d = sun?.direction ?: Direction(0f, -1f, 0f)
                                direction(d.x, d.y, d.z)
                                sun?.color?.let { color(it.r, it.g, it.b) } ?: color(1f, 1f, 1f)
                                intensity(sun?.intensity ?: 1_500f)
                                castShadows(true)
                            }.also { harness.scene.addEntity(it.entity) }
                        }
                        harness.renderFrames(8)
                    }
                    val bitmap = harness.capturePixels()
                    File(GoldenImageComparator.outputDir(), "judge-${case.name}-$suffix.png").outputStream().use {
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                    harness.runOnMain {
                        node?.let {
                            harness.scene.remove(it.entity)
                            it.destroy()
                        }
                    }
                }
                for (quarter in 0..3) for (gain in listOf(1, 3)) {
                    shoot("1-hdr-turn${quarter * 90}-x$gain", hdr, null, soft = false,
                        iso = 128f * case.scale * gain, turn = Math.toRadians(quarter * 90.0))
                }
                shoot("2-jpg-before", photo, case.before, soft = true, iso = 100f)
                shoot("3-jpg-after", photo, after, soft = true, iso = 100f)
                harness.runOnMain {
                    harness.scene.indirectLight = null
                    harness.scene.skybox = null
                    loader.destroyEnvironment(photo)
                    loader.destroyEnvironment(hdr)
                }
            }
            File(GoldenImageComparator.outputDir(), "judge-lights.txt").writeText(report.toString())
        } finally {
            harness.runOnMain {
                harness.scene.indirectLight = null
                harness.scene.skybox = null
                fox.destroy()
                listOf(matte, chrome, ground).forEach {
                    harness.scene.remove(it.entity)
                    it.destroy()
                }
                camera.destroy()
                loader.destroy()
                models.destroy()
                materials.destroy()
            }
            harness.destroy()
        }
    }
}
