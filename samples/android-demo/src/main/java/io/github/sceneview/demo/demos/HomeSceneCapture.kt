package io.github.sceneview.demo.demos

import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
            if (field != value) {
                captureNextUpdate = value != null
                readFailed = false
            }
            field = value
        }
    private var captureNextUpdate = false
    var hasPresentedFrame by mutableStateOf(false)
        private set
    var readFailed by mutableStateOf(false)
        private set
    private var texture: TextureView? = null
    private var originalListener: TextureView.SurfaceTextureListener? = null
    private var captureListener: TextureView.SurfaceTextureListener? = null

    /** Returns true if the theme switch needs another frame before the scene can idle. */
    fun onFrame(dark: Boolean): Boolean {
        // Resolve once the AndroidView has been attached, after its first presented frame.
        if (texture?.isAttachedToWindow != true) {
            findTexture(root)?.takeIf { it !== texture }?.let(::observeTexture)
        }
        return state.studioTheme.onFrame(dark)
    }

    private fun observeTexture(source: TextureView) {
        restoreListener()
        hasPresentedFrame = false
        state.studioTheme.clear()
        texture = source
        val delegate = source.surfaceTextureListener
        originalListener = delegate
        captureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                captureNextUpdate = true
                delegate?.onSurfaceTextureAvailable(surface, width, height)
            }
            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                delegate?.onSurfaceTextureSizeChanged(surface, width, height)
            }
            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
                delegate?.onSurfaceTextureUpdated(surface)
                state.studioTheme.onTextureUpdated()
                if (captureNextUpdate) {
                    // A backend fence can complete before TextureView acquires its buffer.
                    // Keep the cover until an update actually supplies usable scene pixels.
                    if (capture { readFailed = true }) {
                        readFailed = false
                        captureNextUpdate = false
                        hasPresentedFrame = true
                    }
                }
                // Keep following live frames during model swaps, when no poster can be saved.
                if (hasPresentedFrame) state.studioTheme.onPresented()
            }
            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                // AndroidView can detach before Compose dispatches effect disposal. Read the
                // final buffer here, before Filament's original listener releases its surface.
                capture()
                hasPresentedFrame = false
                state.studioTheme.clear()
                captureNextUpdate = true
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

    // Pause, teardown and gesture snapshots are best effort. Only a live texture
    // update can report or clear a read failure for the current selection.
    fun capture(): Boolean = capture(onReadFailure = {})

    private fun capture(onReadFailure: () -> Unit): Boolean {
        val capturedKey = key ?: return false
        // The poster key can change while the texture still contains the previous palette.
        if (capturedKey.dark != state.studioTheme.bufferDark) return false
        val source = texture?.takeIf { it.isAvailable && it.width > 0 && it.height > 0 } ?: return false
        // At most 960 * 960 * 4 bytes, with the original viewport aspect ratio. TextureView's
        // synchronous read-back also works during disposal, before the surface is detached.
        val scale = minOf(1f, 960f / maxOf(source.width, source.height))
        val bitmap = runCatching {
            source.getBitmap((source.width * scale).roundToInt().coerceAtLeast(1),
                (source.height * scale).roundToInt().coerceAtLeast(1))
        }.getOrNull()
        if (bitmap == null) {
            onReadFailure()
            return false
        }
        // isAvailable can remain true after Filament releases the swap chain. A successful
        // getBitmap then returns transparent or cleared pixels, overwriting the gesture cover.
        if (!bitmap.isUsableHomeSceneFrame()) {
            bitmap.recycle()
            return false
        }
        // Do not recycle the previous cover: Compose may still be drawing it in this frame.
        state.lastFrame = HomeSceneFrame(capturedKey, bitmap)
        return true
    }

    fun onGestureEnd() {
        capture()
        // The last touch may still have a frame queued behind the buffer currently displayed.
        captureNextUpdate = true
    }

    fun dispose() {
        capture()
        state.studioTheme.clear()
        restoreListener()
    }
}

/** The home showroom fills an opaque viewport; a transparent or solid buffer is not its image. */
internal fun Bitmap.isUsableHomeSceneFrame(): Boolean {
    val pixels = IntArray(width * height)
    getPixels(pixels, 0, width, 0, 0, width, height)
    val first = pixels.first()
    var varied = false
    for (pixel in pixels) {
        if (pixel ushr 24 != 255) return false
        if (pixel != first) varied = true
    }
    return varied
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
