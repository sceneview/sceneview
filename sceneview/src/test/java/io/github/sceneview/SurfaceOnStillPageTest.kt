package io.github.sceneview

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Looper
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import com.google.android.filament.Renderer
import io.github.sceneview.node.FilamentWithoutJni
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * When a laid out `SurfaceView` asks its window for one more draw, and when it must not.
 * `SceneReplacedTest` shows on a device that this draw brings the scene. `ARSceneView` attaches
 * its view through the same [SceneRenderer].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], instrumentedPackages = ["com.google.android.filament"])
class SurfaceOnStillPageTest {

    @Test
    fun `a view left without a surface asks for one draw, and only one`() = onPage { root, view ->
        view.layout(0, 0, 300, 300)
        assertEquals("not during the draw in progress", 0, root.draws)
        idle()
        assertEquals(1, root.draws)
        idle()
        assertEquals("a draw must not ask for the next", 1, root.draws)
    }

    @Test
    fun `a view that gets its surface in the same pass costs no draw`() = onPage { root, view ->
        view.layout(0, 0, 300, 300)
        view.current = surface()
        idle()
        assertEquals(0, root.draws)
    }

    @Test
    fun `a scene that is up is laid out again without a draw`() = onPage { root, view ->
        view.current = surface()
        view.layout(0, 0, 300, 300)
        idle()
        view.layout(0, 0, 200, 300)
        idle()
        assertEquals(0, root.draws)
    }

    @Test
    fun `a view that is hidden, empty or gone asks for nothing`() {
        onPage { root, view ->
            view.visibility = View.INVISIBLE
            root.draws = 0
            view.layout(0, 0, 300, 300)
            idle()
            assertEquals("hidden", 0, root.draws)
        }
        onPage { root, view ->
            view.window = View.GONE
            view.layout(0, 0, 300, 300)
            idle()
            assertEquals("in a stopped app", 0, root.draws)
        }
        onPage { root, view ->
            view.layout(0, 0, 300, 0)
            idle()
            assertEquals("empty", 0, root.draws)
        }
        onPage { root, view ->
            view.layout(0, 0, 300, 300)
            root.removeView(view)
            root.draws = 0
            idle()
            assertEquals("gone", 0, root.draws)
        }
    }

    @Test
    fun `a view that comes back at the same size asks for a draw`() = onPage { root, view ->
        view.current = surface()
        view.layout(0, 0, 300, 300)
        root.removeView(view)
        view.current = null
        root.addView(view)
        root.draws = 0
        idle()
        assertEquals(1, root.draws)
    }

    private fun onPage(check: (Root, PageSurfaceView) -> Unit) {
        val context = RuntimeEnvironment.getApplication()
        val windows = context.getSystemService(WindowManager::class.java)
        val root = Root(context)
        windows.addView(root, WindowManager.LayoutParams(400, 400))
        idle()
        val engine = FilamentWithoutJni.engine()
        val filamentView = com.google.android.filament.View::class.java
            .getDeclaredConstructor(Long::class.javaPrimitiveType)
            .apply { isAccessible = true }.newInstance(1L)
        val filamentRenderer = Renderer::class.java.getDeclaredConstructor(
            Long::class.javaPrimitiveType, com.google.android.filament.Engine::class.java
        ).apply { isAccessible = true }.newInstance(1L, engine)
        val renderer = SceneRenderer(engine, filamentView, filamentRenderer)
        val view = PageSurfaceView(context)
        @Suppress("DEPRECATION")
        renderer.attachToSurfaceView(view, true, context, windows.defaultDisplay)
        root.addView(view)
        idle()
        root.draws = 0
        try {
            check(root, view)
        } finally {
            renderer.destroy()
            windows.removeView(root)
        }
    }

    /** Long enough for a frame: until its traversal, a view tree holds back what is posted. */
    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))

    private fun surface() = Surface(SurfaceTexture(1))

    /** The root of the window. It lays nothing out by itself: each test does. */
    private class Root(context: Context) : FrameLayout(context) {
        var draws = 0

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) = Unit

        override fun invalidate() {
            draws++
            super.invalidate()
        }
    }

    /** A `SurfaceView` whose surface comes when the test says so. */
    private class PageSurfaceView(context: Context) : SurfaceView(context) {
        var current: Surface? = null
        var window = VISIBLE

        // Robolectric leaves a window without an activity at GONE.
        override fun getWindowVisibility() = window

        override fun getHolder(): SurfaceHolder {
            val holder = super.getHolder()
            return object : SurfaceHolder by holder {
                override fun getSurface(): Surface? = current
            }
        }
    }
}
