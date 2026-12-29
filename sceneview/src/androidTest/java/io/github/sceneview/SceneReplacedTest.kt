package io.github.sceneview

import android.os.SystemClock
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/**
 * A view on a `SurfaceView` arrives on a page that is already shown, in a parent of fixed size,
 * and nothing else moves. It must get its surface without a touch, a scroll or an animation.
 *
 * Nothing here may redraw the window once the view arrives, a Compose test rule included: the
 * first redraw repairs a blank page. And each page starts with a view: the first one that a page
 * ever hosts makes Compose lay the whole window out, which hides the defect.
 *
 * [SceneView] clips its view, and that layer brings a redraw too. The cases on [AppView], without
 * a clip, are those that fail without the check in [SceneRenderer].
 */
@RunWith(AndroidJUnit4::class)
class SceneReplacedTest {

    private var step by mutableIntStateOf(0)

    /** What reached a surface: the frames of a scene, the surfaces of an [AppView]. */
    private val frames = AtomicInteger()

    @Test
    fun aSceneTakesThePlaceOfAnother() = arrives { Page { key(step) { Scene() } } }

    @Test
    fun aSceneComesBackOnAPageLeftWithoutOne() = arrives(steps = 2) { Page { if (step != 1) Scene() } }

    /** A `SurfaceView` of the app, on the public [SceneRenderer]. */
    @Test
    fun aViewOfTheAppTakesThePlaceOfAnother() = arrives { Page { key(step) { AppView() } } }

    /** The window to redraw is the dialog's. A bottom sheet has such a window too. */
    @Test
    fun aViewTakesThePlaceOfAnotherInADialog() = arrives {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) { Page { key(step) { AppView() } } }
    }

    @Composable
    private fun AppView() {
        val engine = rememberEngine()
        val view = rememberView(engine)
        val renderer = rememberRenderer(engine)
        val sceneRenderer = remember {
            SceneRenderer(engine, view, renderer).apply { onSurfaceReady = { frames.incrementAndGet() } }
        }
        DisposableEffect(sceneRenderer) { onDispose { sceneRenderer.destroy() } }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                SurfaceView(context).also {
                    @Suppress("DEPRECATION")
                    val display = context.getSystemService(WindowManager::class.java).defaultDisplay
                    sceneRenderer.attachToSurfaceView(it, isOpaque = true, context, display)
                }
            }
        )
    }

    /** What a `Scaffold` or a `Surface` that fills the screen gives its content. */
    @Composable
    private fun Page(content: @Composable () -> Unit) =
        Box(Modifier.fillMaxSize()) { Box(Modifier.fillMaxSize()) { content() } }

    @Composable
    private fun Scene() = SceneView(
        Modifier.fillMaxSize(), surfaceType = SurfaceType.Surface, onFrame = { frames.incrementAndGet() }
    )

    private fun arrives(steps: Int = 1, content: @Composable () -> Unit) {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContentView(ComposeView(activity).apply { setContent { content() } })
            }
            awaitStill()
            assertTrue("the page starts with a view that draws", frames.get() > 0)
            repeat(steps - 1) {
                scenario.onActivity { step++ }
                awaitStill()
            }
            val before = frames.get()
            scenario.onActivity { step++ }
            val deadline = SystemClock.uptimeMillis() + ARRIVAL_MS
            while (frames.get() == before && SystemClock.uptimeMillis() < deadline) Thread.sleep(50)
            assertTrue("the view that arrived is still blank after $ARRIVAL_MS ms", frames.get() > before)
        }
    }

    /** The page is up, and the scene it starts with, if any, has drawn its last frame. */
    private fun awaitStill() {
        val deadline = SystemClock.uptimeMillis() + 30_000L
        do {
            val before = frames.get()
            Thread.sleep(STILL_MS)
        } while (frames.get() != before && SystemClock.uptimeMillis() < deadline)
    }

    private companion object {
        const val STILL_MS = 3_000L
        const val ARRIVAL_MS = 5_000L
    }
}
