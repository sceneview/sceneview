package io.github.sceneview.ar

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The surface's touch listener is built once, in the `AndroidView` factory, and lives as long as
 * the surface. Whatever it reads from the composition, it must read at the time of the touch:
 * an app that passes a new `onTouchEvent` lambda or a new `collisionSystem` at a recomposition
 * otherwise keeps the ones of the first composition, for good.
 *
 * `SceneView` has the same listener, and `SceneComposeParentInterceptionTest` runs it.
 */
class ARTouchDispatcherContractTest {
    // Composing ARSceneView itself needs Filament JNI and an ARCore session.
    private val dispatcher = File("src/main/java/io/github/sceneview/ar/ARSceneView.kt").readText()
        .substringAfter("val touchDispatcher: (MotionEvent) -> Unit = { event ->")
        .substringBefore("// ── SceneRenderer")

    @Test
    fun `a touch is tested against the collision system of the last composition`() {
        assertTrue(dispatcher, "currentCollisionSystem.value.hitTest(event)" in dispatcher)
        assertFalse(
            "the listener must not capture the collision system of its first composition",
            Regex("""(?<![\w.])collisionSystem\b""").containsMatchIn(dispatcher),
        )
    }

    @Test
    fun `a touch reaches the onTouchEvent of the last composition`() {
        assertTrue(dispatcher, "currentOnTouchEvent.value?.invoke(event, hitResult)" in dispatcher)
        assertFalse(
            "the listener must not capture the onTouchEvent of its first composition",
            Regex("""(?<![\w.])onTouchEvent\?""").containsMatchIn(dispatcher),
        )
    }
}
