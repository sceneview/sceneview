package io.github.sceneview

import android.os.SystemClock
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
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
 * A scene on a `SurfaceView` arrives on a page that is already shown, in a parent of fixed size,
 * and nothing else moves. It must draw without a touch, a scroll or an animation.
 *
 * A blank page is silent: the scene composes, its render loop waits for a surface, and the first
 * redraw of the window repairs it. So nothing here may redraw the window once the scene arrives,
 * a Compose test rule included.
 */
@RunWith(AndroidJUnit4::class)
class SceneReplacedTest {

    private var step by mutableIntStateOf(0)
    private val frames = AtomicInteger()

    @Test
    fun aSceneTakesThePlaceOfAnother() = arrives { Page { key(step) { Scene() } } }

    @Test
    fun aSceneArrivesOnAPageWithoutOne() = arrives { Page { if (step > 0) Scene() } }

    @Test
    fun aSceneMovesToAnotherParent() = arrives {
        val scene = remember { movableContentOf { Scene() } }
        Page { if (step == 0) scene() else Box(Modifier.fillMaxSize()) { scene() } }
    }

    /** The window of a bottom sheet is one of these too. */
    @Test
    fun aSceneArrivesInADialog() = arrives {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) { Page { if (step > 0) Scene() } }
    }

    /** A `SurfaceView` of the app, on the public [SceneRenderer]. */
    @Test
    fun aViewOfTheAppArrives() = arrives { Page { if (step > 0) AppScene() } }

    @Composable
    private fun AppScene() {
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
        Box(Modifier.fillMaxSize()) { Box(Modifier.fillMaxSize().padding(8.dp)) { content() } }

    @Composable
    private fun Scene() = SceneView(
        Modifier.fillMaxSize(), surfaceType = SurfaceType.Surface, onFrame = { frames.incrementAndGet() }
    )

    private fun arrives(content: @Composable () -> Unit) {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContentView(ComposeView(activity).apply { setContent { content() } })
            }
            awaitStill()
            val before = frames.get()
            scenario.onActivity { step++ }
            val deadline = SystemClock.uptimeMillis() + ARRIVAL_MS
            while (frames.get() == before && SystemClock.uptimeMillis() < deadline) Thread.sleep(50)
            assertTrue("the scene that arrived drew nothing in $ARRIVAL_MS ms", frames.get() > before)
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
