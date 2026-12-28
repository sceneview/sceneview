package io.github.sceneview.sample

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pins the source of [rememberMaterialInstance] and [rememberUnlitMaterialInstance].
 *
 * What must not regress is *which keys* the helpers pass to `remember`. With the color in the key, a
 * theme switch destroys the Filament `MaterialInstance` while the nodes still draw with it; with
 * `metallic`, `roughness` or `reflectance`, every slider tick does. `MaterialLoader` is a final class
 * over a native engine and this module has no Compose test runtime, so the keys are read from the
 * source.
 */
class RememberMaterialInstanceTest {

    // Gradle runs unit tests with the module root as working directory.
    private val source =
        File("src/main/java/io/github/sceneview/sample/RememberMaterialInstance.kt").readText()

    private val helpers = listOf("rememberMaterialInstance", "rememberUnlitMaterialInstance")

    private fun bodyOf(helper: String): String =
        source.substringAfter("\nfun $helper(").substringBefore("\n}\n")

    @Test
    fun `an instance outlives a change of color`() {
        for (helper in helpers) {
            val keys = bodyOf(helper).substringAfter("val instance = remember(").substringBefore(") {")
            assertEquals(helper, listOf("materialLoader", "color.alpha == 1f"), keys.split(',').map { it.trim() })
        }
    }

    @Test
    fun `a new color is written to the instance the nodes draw with`() {
        for (helper in helpers) {
            val effect = bodyOf(helper).substringAfter("DisposableEffect(instance, color", "").substringBefore("onDispose")
            assertTrue(helper, effect.contains("instance.setColor(color)"))
        }
    }

    @Test
    fun `PBR params are still applied via a DisposableEffect`() {
        val body = bodyOf("rememberMaterialInstance")
        assertTrue(body.contains("DisposableEffect(instance, color, metallic, roughness, reflectance)"))
        for (setter in listOf("setMetallic", "setRoughness", "setReflectance")) {
            assertTrue("instance.$setter(...) is not called", body.contains("instance.$setter("))
        }
    }

    @Test
    fun `every helper destroys its instance on dispose`() {
        for (helper in helpers) {
            assertTrue(
                helper,
                bodyOf(helper).contains("onDispose { materialLoader.destroyMaterialInstance(instance) }"),
            )
        }
    }
}
