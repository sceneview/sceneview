package io.github.sceneview.ar

import io.github.sceneview.ar.node.ARCameraNode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The full AR render loop needs ARCore and Filament. Check how it reads the lighting inputs
 * while ARSceneLightingTest checks their lifetime. The reflection probe tests
 * exercise the shared probe registry in sceneview.
 */
class ARSceneEnvironmentContractTest {
    private val source = File("src/main/java/io/github/sceneview/ar/ARSceneView.kt").readText()

    @Test
    fun `the old absolute exposure keeps its own JVM signature and Filament setter`() {
        val scenes = Class.forName("io.github.sceneview.ar.ARSceneKt", false, javaClass.classLoader)
            .declaredMethods.filter { it.name == "ARSceneView" }
        val current = scenes.single { !it.isSynthetic && java.lang.Float.TYPE in it.parameterTypes }
        val beforeTap = scenes.single { it.isSynthetic && java.lang.Float.TYPE in it.parameterTypes }
        // Two callbacks before content, and one more Compose changed mask past sixty arguments.
        val expected = beforeTap.parameterTypes.toMutableList()
        expected.addAll(expected.indexOf(java.lang.Float.TYPE) + 1,
            listOf(Function1::class.java, Function2::class.java))
        expected.add(Integer.TYPE)
        assertTrue(expected == current.parameterTypes.toList())
        val old = beforeTap.parameterTypes.filterNot { it == java.lang.Float.TYPE }.toMutableList()
        old.add(old.indexOf(ARCameraNode::class.java) + 1, Float::class.javaObjectType)
        assertTrue(scenes.any { !it.isSynthetic && it.parameterTypes.toList() == old })
        assertTrue("cameraNode.setExposure(cameraExposure)" in source)
        assertTrue("ARObjectExposure(cameraNode, objectExposure)" in source)
    }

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
            "cameraNode", "environment", "mainLightNode", "baselineMainLightColorRef", "baselineMainLightIntensityRef",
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
}
