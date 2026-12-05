package io.github.sceneview.demo.demos

import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import kotlin.math.roundToInt

/** Reads only the home texture, never the window (which also contains tabs and floating chrome). */
internal class HomeSceneCapture(private val state: HomeModelViewerState, private val root: View) {
    var bounds: Rect? = null
    var key: HomeScenePosterKey? = null
        set(value) {
            if (field != value) captureNextUpdate = value != null
            field = value
        }
    private var captureNextUpdate = false
    private var texture: TextureView? = null
    private var originalListener: TextureView.SurfaceTextureListener? = null
    private var captureListener: TextureView.SurfaceTextureListener? = null

    fun onFrame() {
        // Resolve once the AndroidView has been attached, after its first presented frame.
        if (texture?.isAttachedToWindow != true) {
            findTexture(root)?.takeIf { it !== texture }?.let(::observeTexture)
        }
    }

    private fun observeTexture(source: TextureView) {
        restoreListener()
        texture = source
        val delegate = source.surfaceTextureListener
        originalListener = delegate
        captureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                delegate?.onSurfaceTextureAvailable(surface, width, height)
            }
            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                delegate?.onSurfaceTextureSizeChanged(surface, width, height)
            }
            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
                delegate?.onSurfaceTextureUpdated(surface)
                if (captureNextUpdate) {
                    captureNextUpdate = false
                    capture()
                }
            }
            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                // AndroidView can detach before Compose dispatches effect disposal. Read the
                // final buffer here, before Filament's original listener releases its surface.
                capture()
                return delegate?.onSurfaceTextureDestroyed(surface) ?: true
            }
        }.also { source.surfaceTextureListener = it }
    }

    private fun restoreListener() {
        texture?.let { source ->
            if (source.surfaceTextureListener === captureListener) source.surfaceTextureListener = originalListener
        }
    }

    private fun findTexture(view: View): TextureView? {
        if (view is TextureView) {
            val location = IntArray(2)
            view.getLocationInWindow(location)
            if (bounds == Rect(location[0], location[1], location[0] + view.width, location[1] + view.height)) {
                return view
            }
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) findTexture(view.getChildAt(index))?.let { return it }
        }
        return null
    }

    fun capture() {
        val capturedKey = key ?: return
        val source = texture?.takeIf { it.isAvailable && it.width > 0 && it.height > 0 } ?: return
        // At most 960 * 960 * 4 bytes, with the original viewport aspect ratio. TextureView's
        // synchronous read-back also works during disposal, before the surface is detached.
        val scale = minOf(1f, 960f / maxOf(source.width, source.height))
        val bitmap = runCatching {
            source.getBitmap((source.width * scale).roundToInt().coerceAtLeast(1),
                (source.height * scale).roundToInt().coerceAtLeast(1))
        }.getOrNull() ?: return
        // Do not recycle the previous cover: Compose may still be drawing it in this frame.
        state.lastFrame = HomeSceneFrame(capturedKey, bitmap)
    }

    fun onGestureEnd() {
        capture()
        // The last touch may still have a frame queued behind the buffer currently displayed.
        captureNextUpdate = true
    }

    fun dispose() {
        capture()
        restoreListener()
    }
}

@Composable
internal fun rememberHomeSceneCapture(state: HomeModelViewerState?): HomeSceneCapture? {
    val root = LocalView.current
    return remember(state, root) { state?.let { HomeSceneCapture(it, root) } }
}

/** Placed after SceneView: effects dispose in reverse order, before its texture is detached. */
@Composable
internal fun HomeSceneCaptureEffect(capture: HomeSceneCapture?, lifecycle: Lifecycle) {
    DisposableEffect(capture, lifecycle) {
        val observer = object : DefaultLifecycleObserver {
            override fun onPause(owner: LifecycleOwner) { capture?.capture() }
        }
        lifecycle.addObserver(observer)
        onDispose {
            capture?.dispose()
            lifecycle.removeObserver(observer)
        }
    }
}
