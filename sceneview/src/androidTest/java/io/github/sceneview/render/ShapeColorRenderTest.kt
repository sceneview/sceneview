package io.github.sceneview.render

import android.graphics.Bitmap
import android.graphics.Color.blue
import android.graphics.Color.green
import android.graphics.Color.red
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sceneview.SceneView
import io.github.sceneview.environment.Environment
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraManipulator
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShapeColorRenderTest {
    private val images = GoldenImageComparator()

    @Test
    fun a_parked_sphere_changes_color_then_reveals_and_hides_the_green_triangle() {
        StageScreen(dark = false).use { screen ->
            var tint by mutableStateOf(Color.Red)
            screen.show {
                SceneView(
                    Modifier.fillMaxSize(),
                    autoCenterContent = false,
                    cameraManipulator = rememberCameraManipulator(orbitRadius = 3f),
                ) {
                    // No normals. The triangle's color must be visible even in the sphere's shadow.
                    val triangle = rememberGeometry(
                        listOf(
                            Geometry.Vertex(Position(-2f, -2f, -1f)),
                            Geometry.Vertex(Position(2f, -2f, -1f)),
                            Geometry.Vertex(Position(0f, 2f, -1f)),
                        ),
                        listOf(0, 1, 2)
                    )
                    GeometryNode(triangle, color = Color.Green)
                    SphereNode(radius = 0.6f, color = tint)
                }
            }

            // Wait for the first shader compilation and for the on-demand loop to park.
            val start = screen.captureWhenStill { screen.capture().centerIsRed() }
            images.saveToDisk(start, "shape_red")
            assertTrue(start.centerIsRed())

            tint = Color.Blue
            val solid = screen.captureWhenStill {
                val center = screen.capture().center()
                blue(center) > maxOf(red(center), green(center)) + 30
            }
            images.saveToDisk(solid, "shape_blue")
            val pixel = solid.center()
            assertTrue(blue(pixel) > maxOf(red(pixel), green(pixel)) + 30)

            tint = Color.Blue.copy(alpha = 0.25f)
            val glass = screen.captureWhenStill { green(screen.capture().center()) > green(pixel) + 30 }
            images.saveToDisk(glass, "shape_translucent")
            assertTrue("green shows through", green(glass.center()) > green(pixel) + 30)
            assertTrue("blue is still visible", blue(glass.center()) > red(glass.center()) + 15)

            tint = Color.Red
            val end = screen.captureWhenStill { screen.capture().centerIsRed() }
            images.saveToDisk(end, "shape_opaque_again")
            assertTrue("the sphere hides the triangle again", StageScreen.same(start, end))
        }
    }

    @Test
    fun a_bare_sphere_and_a_mesh_with_normals_pick_up_the_red_light() {
        StageScreen(dark = false).use { screen ->
            var sphere by mutableStateOf(true)
            var normals by mutableStateOf(false)
            screen.show {
                SceneView(
                    Modifier.fillMaxSize(),
                    autoCenterContent = false,
                    cameraManipulator = rememberCameraManipulator(orbitRadius = 3f),
                    environment = remember { Environment() },
                    mainLightNode = null,
                    fillLightNode = null,
                ) {
                    LightNode(color = Color.Red, intensity = 10_000f, direction = Direction(z = -1f))
                    val normal = if (normals) Direction(z = 1f) else null
                    val triangle = rememberGeometry(
                        listOf(
                            Geometry.Vertex(Position(-1f, -1f, 0f), normal),
                            Geometry.Vertex(Position(1f, -1f, 0f), normal),
                            Geometry.Vertex(Position(0f, 1f, 0f), normal),
                        ),
                        listOf(0, 1, 2)
                    )
                    if (sphere) SphereNode() else GeometryNode(triangle)
                }
            }
            val shaded = screen.captureWhenStill { screen.capture().centerIsRed() }
            images.saveToDisk(shaded, "shape_default_sphere")
            assertTrue(shaded.centerIsRed())
            sphere = false
            val flat = screen.captureWhenStill { green(screen.capture().center()) > 100 }
            assertTrue(green(flat.center()) > 100)
            normals = true
            val lit = screen.captureWhenStill { screen.capture().centerIsRed() }
            images.saveToDisk(lit, "shape_lit_normals")
            assertTrue(lit.centerIsRed())
            normals = false
            val again = screen.captureWhenStill { green(screen.capture().center()) > 100 }
            assertTrue(StageScreen.same(flat, again))
        }
    }

    @Test
    fun the_same_finish_draws_the_same_picture_as_an_explicit_material() {
        StageScreen(dark = false).use { screen ->
            val gold = Color(0xFFFFB443)
            fun shoot(explicit: Boolean): Bitmap {
                screen.show {
                    SceneView(Modifier.fillMaxSize()) {
                        if (explicit) {
                            val paint = remember(materialLoader) {
                                materialLoader.createColorInstance(gold, 0.6f, 0.18f)
                            }
                            SphereNode(materialInstance = paint)
                        } else {
                            SphereNode(color = gold, metallic = 0.6f, roughness = 0.18f)
                        }
                    }
                }
                val shot = screen.captureWhenStill {
                    val pixel = screen.capture().center()
                    red(pixel) > blue(pixel) + 20
                }
                images.saveToDisk(shot, if (explicit) "shape_material" else "shape_color")
                assertTrue(red(shot.center()) > blue(shot.center()) + 20)
                return shot
            }
            assertTrue(StageScreen.same(shoot(true), shoot(false)))
        }
    }

    @Test
    fun a_light_that_only_has_a_color_takes_the_place_of_the_main_light() {
        StageScreen(dark = false).use { screen ->
            screen.show {
                SceneView(Modifier.fillMaxSize()) {
                    LightNode(color = Color.Red)
                    SphereNode()
                }
            }
            val shot = screen.captureWhenStill { screen.capture().centerIsRed() }
            images.saveToDisk(shot, "light_bare_red")
            assertTrue(shot.centerIsRed())
            assertTrue("the color is not burnt out", green(shot.center()) > 20)
        }
    }

    private fun Bitmap.center() = getPixel(width / 2, height / 2)

    private fun Bitmap.centerIsRed(): Boolean {
        val pixel = center()
        return red(pixel) > maxOf(green(pixel), blue(pixel)) + 30
    }
}
