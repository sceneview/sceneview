package io.github.sceneview

import android.view.View
import androidx.annotation.RestrictTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import io.github.sceneview.math.Position
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.ViewNode
import io.github.sceneview.node.ViewNode.WindowManager

/** The same window and camera reach root nodes, children and AR anchors. */
internal class ViewNodeHost(
    val window: ViewNodeWindow,
    val camera: CameraNode,
    /** The AR session while it tracks the camera, null while it does not. No callback in 3D. */
    val trackedSession: (() -> Any?)?,
) {
    val cameraPosition: () -> Position = { camera.worldPosition }
    // Only AR supplies the callback. Panel size stays the same while tracking is paused.
    val dpPerMeter = if (trackedSession == null) 250f else 600f
}

internal val LocalViewNodeHost = compositionLocalOf<ViewNodeHost> {
    error("Declare ViewNode inside SceneView or ARSceneView")
}

/**
 * Shared by the two Android scene composables. The owner is the Compose view in the activity
 * window, so attachment does not have to wait for the renderer's surface or its first frame.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
@Composable
fun ProvideViewNodeHost(
    windowManager: WindowManager?,
    lifecycle: Lifecycle,
    cameraNode: CameraNode,
    trackedSession: (() -> Any?)? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val owner = LocalView.current
    val manager = remember(context, windowManager) {
        lazy(LazyThreadSafetyMode.NONE) { windowManager ?: createViewNodeManager(context) }
    }
    DisposableEffect(manager) {
        onDispose {
            if (windowManager == null && manager.isInitialized()) manager.value.destroy()
        }
    }
    val window = remember(manager, lifecycle, owner) {
        ViewNodeWindow(manager, lifecycle, owner, supplied = windowManager != null)
    }
    DisposableEffect(window) {
        onDispose { window.dispose() }
    }
    // A caller can also attach imperative nodes to an explicitly supplied scene manager.
    if (windowManager != null) window.Attach()
    val host = remember(window, cameraNode, trackedSession) {
        ViewNodeHost(window, cameraNode, trackedSession)
    }
    CompositionLocalProvider(LocalViewNodeHost provides host) {
        content()
    }
}

/**
 * Sample the camera after its AR update and before the panel turns to face it on the same frame.
 * A new session has a new world origin, so the panel is placed again. Losing tracking keeps it.
 */
@Composable
internal fun PlaceRootViewNode(node: ViewNode, host: ViewNodeHost, isVisible: Boolean) {
    val currentHost = rememberUpdatedState(host)
    val visible = rememberUpdatedState(isVisible)
    DisposableEffect(node) {
        node.isVisible = false
        var placedIn: Any? = null
        node.updateRootPlacement = {
            val scene = currentHost.value
            val session = if (visible.value) scene.trackedSession?.invoke() else null
            if (session != null && session !== placedIn) {
                node.position = scene.camera.getWorldPosition(Position(z = -1f))
                placedIn = session
            }
            node.isVisible = session != null
        }
        onDispose { node.updateRootPlacement = null }
    }
}

/** No system window or lifecycle observer until the first panel. Never destroy a borrowed manager. */
internal class ViewNodeWindow(
    private val manager: Lazy<WindowManager>,
    private val lifecycle: Lifecycle,
    private val view: View,
    private val supplied: Boolean,
) : DefaultLifecycleObserver {
    private var users = 0

    @Composable
    fun manager(): WindowManager {
        if (!supplied) Attach()
        return manager.value
    }

    @Composable
    fun Attach() {
        DisposableEffect(this) {
            // The outgoing panel leaves before its replacement enters. Keep the window and
            // observer across that gap. Lifecycle ignores a second add of the same observer.
            if (users++ == 0) lifecycle.addObserver(this@ViewNodeWindow)
            onDispose { users-- }
        }
    }

    fun dispose() {
        lifecycle.removeObserver(this)
        if (manager.isInitialized()) manager.value.pause(owner = this)
    }

    override fun onResume(owner: LifecycleOwner) {
        // After a pause, an empty scene can wait for its next panel.
        if (users == 0) lifecycle.removeObserver(this) else manager.value.resume(owner = this, view)
    }

    override fun onPause(owner: LifecycleOwner) = manager.value.pause(owner = this)
}
