package io.github.sceneview.node

import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.ComposeView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper

/**
 * The composition of a `ViewNode(content = …)` ends when its node is destroyed.
 *
 * The view was built with `DisposeOnViewTreeLifecycleDestroyed` and nothing else ended it, so it
 * lived as long as the activity: in a single-activity app, a card left behind on each visit of the
 * screen, with its effects still running. `ViewNode.destroy()` now calls
 * [releaseOwnedComposeView]. A real `ViewNode` needs Filament, so this drives the two functions it
 * uses, on a real activity.
 */
@RunWith(RobolectricTestRunner::class)
class ViewNodeCompositionEndsTest {

    @Test
    fun `a pause cancels a resume already posted to the owner`() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val owner = activity.window.decorView
        val manager = ViewNode.WindowManager(activity)
        try {
            manager.resume(owner)
            manager.pause()
            ShadowLooper.idleMainLooper()
            assertFalse(manager.layout.isAttachedToWindow)

            manager.resume(owner)
            ShadowLooper.idleMainLooper()
            assertTrue(manager.layout.isAttachedToWindow)
        } finally {
            manager.destroy()
        }
    }

    @Test
    fun `removing the view leaves the composition running and releasing it ends it`() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val host = FrameLayout(activity).also(activity::setContentView)
        var entered = 0
        var left = 0
        val view = ownedComposeView(activity) {
            DisposableEffect(Unit) {
                entered++
                onDispose { left++ }
            }
        }
        host.addView(view)
        ShadowLooper.idleMainLooper()
        assertEquals(1, entered)

        // What `ViewNode.destroy()` did, and all it did.
        host.removeView(view)
        ShadowLooper.idleMainLooper()
        assertEquals("the strategy waits for the activity", 0, left)

        assertTrue(releaseOwnedComposeView(view))
        assertEquals(1, left)
        assertFalse("released once", releaseOwnedComposeView(view))
    }

    @Test
    fun `a view the caller supplied is left alone`() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val host = FrameLayout(activity).also(activity::setContentView)
        var left = 0
        val callersView = ComposeView(activity).apply {
            setContent { DisposableEffect(Unit) { onDispose { left++ } } }
        }
        host.addView(callersView)
        ShadowLooper.idleMainLooper()

        assertFalse(releaseOwnedComposeView(callersView))
        assertEquals(0, left)
    }
}
