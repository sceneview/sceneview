package io.github.sceneview.ar

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The full AR render loop needs ARCore and Filament. Check how it reads the lighting inputs
 * and how the view releases them. ReflectionProbeRegistryTest and ReflectionProbeNodeCompositionTest
 * exercise the shared probe registry in sceneview.
 */
class ARSceneEnvironmentContractTest {
    private val source = File("src/main/java/io/github/sceneview/ar/ARSceneView.kt").readText()

    @Test
    fun `AR lighting never bypasses the shared probe registry`() {
        assertFalse(
            "Direct IBL writes bypass active probes, including during teardown",
            Regex("""(?m)^\s*scene\.indirectLight\s*=""").containsMatchIn(source),
        )
    }

    @Test
    fun `the running frame loop reads the current lighting and its matching baselines`() {
        val frame = source.substringAfter("val presented = sceneRenderer.renderFrame(")
            .substringAfter("onARFrame(").substringBefore("builtIndirectLightRef =")
        val inputs = listOf(
            "environment", "mainLightNode", "baselineMainLightColorRef", "baselineMainLightIntensityRef",
        )
        for (input in inputs) {
            val current = Regex("""val (\w+) by rememberUpdatedState\($input\)""")
                .find(source)?.groupValues?.get(1)
            assertTrue(
                "onARFrame must follow changes to $input",
                current != null && "$input = $current," in frame,
            )
        }
    }

    @Test
    fun `a retained main light leaves the shared scene when the AR view is disposed`() {
        val effect = source.substringAfter("DisposableEffect(nodeManager, mainLightNode) {", "")
            .substringBefore("\n    }")
        assertTrue("attach the light", "nodeManager.addNode(" in effect.substringBefore("onDispose"))
        val dispose = effect.substringAfter("onDispose {", "")
        assertTrue("detach the light", "nodeManager.removeNode(" in dispose)
        assertTrue("wake the remaining views", "SceneRenderInvalidators.requestRender(scene)" in dispose)
    }
}
