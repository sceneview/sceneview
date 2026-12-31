package io.github.sceneview.ar

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * `SceneRenderer.attachToSurfaceView` is what gives a view its surface on a page where nothing
 * else moves (`SurfaceOnStillPageTest` and `SceneReplacedTest` in sceneview). `ARSceneView` gets
 * that only if its view goes through it. Composing it here needs Filament JNI and ARCore.
 */
class ARSurfaceAttachContractTest {
    private val source = File("src/main/java/io/github/sceneview/ar/ARSceneView.kt").readText()

    @Test
    fun `every SurfaceView of ARSceneView is attached by the shared renderer`() {
        val created = Regex("""\bSurfaceView\(ctx\)""").findAll(source).count()
        val attached = Regex("""\bSurfaceView\(ctx\)\.also \{ sv ->\s+sceneRenderer\.attachToSurfaceView\(sv,""")
            .findAll(source).count()
        assertEquals(1, created)
        assertEquals(created, attached)
    }
}
