package io.github.sceneview.snapshot

import android.content.Context
import android.opengl.EGL14
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.R
import io.github.sceneview.defaultEnginePool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * A model as an ordinary Compose image, lit and framed on a transparent background.
 *
 * ```kotlin
 * ModelThumbnail("models/chair.glb", contentDescription = "Chair", Modifier.size(120.dp))
 * ```
 *
 * Visible thumbnails share one [ModelSnapshot] on the default [io.github.sceneview.rememberEngine]
 * engine. Leaving composition cancels the request. The renderer and its cache stay for 30 seconds
 * after the last cell, for a rotation or a visit to a detail screen. The process owns the default
 * engine. In Android Studio previews only [loading] is composed.
 *
 * @param fileLocation Model asset path, file, content URI or URL.
 * @param contentDescription Image description for accessibility, or null for a decorative image.
 * @param modifier Sets the display size (96 dp square by default). Renders at the measured aspect
 * ratio, up to 1024 pixels on the longest side.
 * @param options Camera angle, lens and framing.
 * @param snapshot Optional caller-owned renderer, for example [rememberModelSnapshot] with your
 * scene's engine and model loader. This composable never destroys it.
 * @param onState Optional observer for the states of each request, including cache hits.
 * @param loading Centered placeholder while waiting for the image.
 * @param error Centered fallback if rendering failed. See [ModelSnapshot] for failure cases.
 */
@ExperimentalSceneViewApi
@Composable
fun ModelThumbnail(
    fileLocation: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    options: ModelSnapshotOptions = ModelSnapshotOptions(),
    snapshot: ModelSnapshot? = null,
    onState: ((ModelThumbnailState) -> Unit)? = null,
    loading: (@Composable () -> Unit)? = null,
    error: (@Composable () -> Unit)? = null,
) {
    BoxWithConstraints(modifier.size(96.dp), contentAlignment = Alignment.Center) {
        val key = thumbnailKey(fileLocation, constraints.maxWidth, constraints.maxHeight, options)
            ?: return@BoxWithConstraints
        val preview = LocalInspectionMode.current
        val state = if (preview) ModelThumbnailState.Loading else rememberModelThumbnail(snapshot, key)
        if (!preview && onState != null) {
            val observer = rememberUpdatedState(onState)
            LaunchedEffect(snapshot, key, state) { observer.value(state) }
        }
        when (state) {
            ModelThumbnailState.Loading -> if (loading != null) loading() else ThumbnailPlaceholder(false)
            is ModelThumbnailState.Failed -> if (error != null) error() else ThumbnailPlaceholder(true)
            is ModelThumbnailState.Ready -> Image(state.bitmap, contentDescription, Modifier.fillMaxSize())
        }
    }
}

@OptIn(ExperimentalSceneViewApi::class)
internal fun thumbnailKey(file: String, width: Int, height: Int, options: ModelSnapshotOptions): SnapshotKey? {
    if (width <= 0 || height <= 0) return null
    val scale = minOf(1f, 1024f / maxOf(width, height))
    return SnapshotKey(
        file,
        (width * scale).roundToInt().coerceAtLeast(1),
        (height * scale).roundToInt().coerceAtLeast(1),
        options,
    )
}

@OptIn(ExperimentalSceneViewApi::class)
@Composable
internal fun rememberModelThumbnail(snapshot: ModelSnapshot?, key: SnapshotKey): ModelThumbnailState {
    val context = if (snapshot == null) {
        DisposableEffect(Unit) {
            thumbnails.retain()
            onDispose { thumbnails.release() }
        }
        LocalContext.current.applicationContext
    } else null

    // A speculative composition can read the cache, but only an applied, still wanted miss
    // starts Filament. Re-key before the first draw of a reused cell.
    return rememberThumbnailState(
        owner = snapshot ?: thumbnails,
        key = key,
        cached = {
            (snapshot ?: thumbnails.current?.snapshot)?.cached(key)?.let {
                ModelThumbnailState.Ready(it.asImageBitmap())
            }
        },
        load = {
            val renderer = snapshot ?: try {
                thumbnails.getOrCreate { ThumbnailRenderer(checkNotNull(context)) }.snapshot
            } catch (failure: Exception) {
                return@rememberThumbnailState ModelThumbnailState.Failed("Could not start the renderer: $failure")
            }
            renderer.request(key).toThumbnailState()
        },
    )
}

// A static mark instead of an animation clock in every cell of a scrolling grid. Mid gray without
// a background: it reads on a light card and on a dark one, and takes no side in the app's colors.
@Composable
private fun ThumbnailPlaceholder(failed: Boolean) {
    val label = stringResource(
        if (failed) R.string.sceneview_thumbnail_failed else R.string.sceneview_thumbnail_loading
    )
    Canvas(Modifier.size(36.dp).semantics { contentDescription = label }) {
        val unit = size.minDimension / 36f
        val ink = Color(0xFF808080)
        fun line(x1: Int, y1: Int, x2: Int, y2: Int) = drawLine(
            ink, Offset(x1 * unit, y1 * unit), Offset(x2 * unit, y2 * unit), 2f * unit, StrokeCap.Round
        )
        line(18, 6, 29, 12)
        line(29, 12, 29, 24)
        line(29, 24, 18, 30)
        line(18, 30, 7, 24)
        line(7, 24, 7, 12)
        line(7, 12, 18, 6)
        if (failed) {
            line(18, 12, 18, 19)
            drawCircle(ink, 1.5f * unit, Offset(18f * unit, 24f * unit))
        } else {
            line(7, 12, 18, 18)
            line(29, 12, 18, 18)
            line(18, 18, 18, 30)
        }
    }
}

/** Main-thread sharing across independent compositions, including lazy grid subcompositions. */
internal class ThumbnailPool<T : Any>(private val scope: CoroutineScope, private val destroy: (T) -> Unit) {
    @Volatile
    var current: T? = null
        private set
    private var users = 0
    private var pending: Job? = null

    fun retain() {
        pending?.cancel()
        pending = null
        users++
    }

    fun getOrCreate(create: () -> T): T {
        check(users > 0)
        return current ?: create().also { current = it }
    }

    fun release() {
        check(users > 0)
        if (--users != 0) return
        pending = scope.launch {
            // Long enough for a detail screen and back: rebuilding costs the light, the loader and
            // about 150 ms a model.
            delay(30_000)
            val old = current
            current = null
            pending = null
            if (old != null) destroy(old)
        }
    }
}

// Measuring a preview or using a caller's snapshot needs no process-wide coroutine scope.
private val thumbnails by lazy {
    ThumbnailPool(CoroutineScope(Dispatchers.Main.immediate), ThumbnailRenderer::destroy)
}

@OptIn(ExperimentalSceneViewApi::class)
private class ThumbnailRenderer(context: Context) {
    // Acquiring the standard engine makes its EGL context current. Preserve a different
    // scene's share group on this thread, in particular for AR external camera textures.
    private val lease = run {
        val previous = EGL14.eglGetCurrentContext()
        val display = EGL14.eglGetCurrentDisplay()
        val draw = EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW)
        val read = EGL14.eglGetCurrentSurface(EGL14.EGL_READ)
        try {
            defaultEnginePool.acquire()
        } finally {
            if (previous != EGL14.EGL_NO_CONTEXT && previous != EGL14.eglGetCurrentContext()) {
                EGL14.eglMakeCurrent(display, draw, read, previous)
            }
        }
    }

    val snapshot = try {
        ModelSnapshot(lease.engine, context)
    } catch (failure: Throwable) {
        lease.release()
        throw failure
    }

    fun destroy() {
        try {
            snapshot.destroy()
        } finally {
            lease.release()
        }
    }
}
