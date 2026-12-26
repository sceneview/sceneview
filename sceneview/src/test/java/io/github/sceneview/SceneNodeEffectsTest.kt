package io.github.sceneview

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Every effect registering a node must detach it when its scene or collision system changes. */
class SceneNodeEffectsTest {
    @Test
    fun `changing managers restarts all scene node registrations`() {
        val source = File("src/main/java/io/github/sceneview/SceneView.kt").readText()
        val effects = Regex("""DisposableEffect\(([^)]*)\)\s*\{\n([\s\S]*?)\n    }""")
            .findAll(source).filter { "nodeManager.addNode(" in it.groupValues[2] }.toList()
        assertTrue("Expected camera, lights and content root", effects.size >= 4)
        for (effect in effects) {
            val keys = effect.groupValues[1].split(',').map { it.trim() }
            assertTrue("Missing nodeManager in $keys", "nodeManager" in keys)
        }
    }
}
