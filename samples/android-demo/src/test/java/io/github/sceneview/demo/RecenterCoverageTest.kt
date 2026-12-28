package io.github.sceneview.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** One `rememberSceneCameraState()`, on the Recenter control and on the `SceneView` both. */
private val CAMERA_STATE = Regex(
    """val (\w+) = rememberSceneCameraState\(\)[\s\S]*recenterDockItem\(\1::recenter\)[\s\S]*cameraState = \1,""",
)

/**
 * Every 3D screen whose camera the user can drag, pinch or pan away from its subject offers the
 * way back (29/11 QA: "on peut se perdre, et rien pour revenir").
 *
 * The screens are named here rather than discovered: whether a camera is user-orbitable is not
 * something the source spells in one place (a scripted path, a turntable with gestures off, an
 * AR camera). What this pins is that each screen on the list wires its Recenter both ways — a
 * control in its chrome, and a camera that actually answers it — so a refactor that drops either
 * half fails here instead of on the next QA video.
 *
 * `rememberSceneCameraState()` is the shared path, [CameraRecenter] the one of the screens whose
 * camera is rebuilt; the Model Viewer, Geometry and Camera & Gestures keep
 * their own, older Recenter and are pinned by their own tests.
 */
class RecenterCoverageTest {

    private val sourceRoot = listOf(File("src/main/java"), File("samples/android-demo/src/main/java"))
        .first { it.isDirectory }

    private fun source(name: String): String =
        sourceRoot.walkTopDown().single { it.isFile && it.name == name }.readText()

    /** Screen file → how Recenter reaches its camera. */
    private val shared: Map<String, Regex> = mapOf(
        "SplatPreviewDemo.kt" to CAMERA_STATE,
        "RollingBallsDemo.kt" to Regex("""remember\(recenter\.generation\)\s*\{\s*TrayCameraManipulator"""),
        "GalleryModelViewerScreen.kt" to Regex(Regex.escape("onClick = { viewerCamera[0]?.invoke() }")),
        "PickingAndCollisionDemo.kt" to CAMERA_STATE,
        "LightingDemo.kt" to Regex("""recenterGeneration = recenter\.generation"""),
        "LinesPathsDemo.kt" to Regex("""key = recenter\.generation"""),
        "CustomGeometryDemo.kt" to CAMERA_STATE,
        "SpatialAudioDemo.kt" to CAMERA_STATE,
        "TwoDInThreeDDemo.kt" to Regex("""key\(recenter\.generation\)"""),
        "DoublePendulumDemo.kt" to CAMERA_STATE,
        "DebugOverlayDemo.kt" to CAMERA_STATE,
        "FingerDrawingDemo.kt" to CAMERA_STATE,
        "AnimationPhysicsDemo.kt" to
            Regex("""LaunchedEffect\(recenter\.generation\) \{[^}]*resumeScriptedSource\(\)"""),
    )

    @Test
    fun `every listed screen shows a Recenter control and wires its camera to it`() {
        shared.forEach { (file, keyed) ->
            val text = source(file)
            assertTrue("$file: no Recenter control", text.contains("recenterDockItem(") ||
                text.contains("R.string.demo_recenter"))
            assertTrue("$file: Recenter does not reach the camera ($keyed)", keyed.containsMatchIn(text))
        }
    }

    @Test
    fun `a continuity-wrapped camera asks for the frame that starts the ease home`() {
        // The hero orbit stays one instance across a rebuild: SceneView cannot see the change,
        // and a parked on-demand scene would wait for the next touch.
        shared.filterValues { it.pattern.startsWith("recenterGeneration") }.keys.forEach { file ->
            assertTrue("$file: no requestRender for Recenter", source(file).contains("requestRender = renderInvalidator::requestRender"))
        }
    }

    @Test
    fun `Explore recenter callback drives the controller and wakes rendering synchronously`() {
        val text = source("GalleryModelViewerScreen.kt")
        assertTrue(text.contains("onCamera { roundTripCamera.recenter(); renderInvalidator.requestRender() }"))
        assertTrue(text.contains("onClick = { viewerCamera[0]?.invoke() }"))
        assertTrue(text.contains("viewerCamera[0] = it"))
    }

    @Test
    fun `Contact Shadow recenters the camera without resetting the demo`() {
        val text = source("ContactShadowPreviewDemo.kt")
        assertTrue(text.contains("recenterDockItem(demoState::recenter)"))
    }

    @Test
    fun `Recenter wears one glyph - pills that restart something else use another`() {
        // Reset / Release beside Recenter must use Undo instead of circular RestartAlt / Refresh.
        listOf(
            "RollingBallsDemo.kt",
            "TwoDInThreeDDemo.kt",
            "DebugOverlayDemo.kt",
            "DoublePendulumDemo.kt",
        ).forEach { file ->
            val src = source(file)
            assertEquals("$file still uses RestartAlt", false, src.contains("Icons.Outlined.RestartAlt"))
            assertEquals("$file still uses Refresh", false, src.contains(".Refresh"))
        }
    }

    @Test
    fun `a recenter generation of zero is the opening camera`() {
        val recenter = CameraRecenter()
        assertEquals(0, recenter.generation)
        recenter.recenter()
        recenter.recenter()
        assertEquals(2, recenter.generation)
    }
}
