package io.github.sceneview

import android.util.Log
import androidx.annotation.RestrictTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import com.google.android.filament.Renderer
import com.google.android.filament.View
import dev.romainguy.kotlin.math.Float4
import dev.romainguy.kotlin.math.inverse
import dev.romainguy.kotlin.math.length
import io.github.sceneview.collision.PickRay
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import io.github.sceneview.model.PickGeometries
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import io.github.sceneview.utils.renderedCullingProjectionTransform
import io.github.sceneview.utils.viewTransform
import kotlinx.coroutines.awaitCancellation
import kotlin.math.roundToInt

private val LocalHotspots = compositionLocalOf<Lazy<HotspotLayer>> {
    error("Declare Hotspot inside a ModelNode in SceneView or ARSceneView")
}

/** The DSL and the surface share one layout origin, camera and presentation clock, also in AR. */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
@Composable
fun SceneRenderer.ProvideHotspots(content: @Composable () -> Unit) {
    val host = LocalViewNodeHost.current
    val layer = remember(this, host.camera) {
        lazy(LazyThreadSafetyMode.NONE) { HotspotLayer(this, host.camera, host.trackedSession) }
    }
    CompositionLocalProvider(LocalHotspots provides layer, content = content)
}

@Composable
internal fun ModelHotspot(
    parent: ModelNode,
    position: Position,
    text: String,
    number: Int?,
    part: String?,
    onOpenChange: (Boolean) -> Unit,
    onClick: (() -> Unit)?,
) {
    val layer = LocalHotspots.current.value
    val size = with(LocalDensity.current) { 48.dp.roundToPx() }
    val anchor = remember(layer, parent, part, position.x, position.y, position.z, size) {
        val target = if (part == null) parent else parent.nodes.singleOrNull { it.name == part }
        target?.let { HotspotAnchor(parent, it, position.copy(), HotspotState(layer.selection, size, parent)) }
    }
    if (anchor == null) {
        LaunchedEffect(parent, part) {
            Log.w("Hotspot", "\"$text\" is not shown: the model has no node named \"$part\", or more than one.")
        }
        return
    }
    LaunchedEffect(layer, anchor) {
        if (parent.isModelDestroyed || parent.isDestroyed) return@LaunchedEffect
        // The job belongs to the model and can also be serving a part tap or another button.
        // Only cancel our own wait.
        val geometry = PickGeometries.await(parent.model)
        if (parent.isModelDestroyed || parent.isDestroyed) return@LaunchedEffect
        if (geometry == null || geometry.byteCount == 0L) {
            Log.w("Hotspot", "\"$text\" stays in front of the model, even from behind: its triangles cannot be read. See onPartTap.")
        }
        try {
            layer.add(anchor)
            awaitCancellation()
        } finally {
            layer.remove(anchor)
        }
    }
    HotspotOpenEffect(anchor.state, onOpenChange)
    HotspotButton(anchor.state, text, number, onClick)
}

/** Closed by a tap, another note or leaving the screen. */
@Composable
internal fun HotspotOpenEffect(state: HotspotState, onOpenChange: (Boolean) -> Unit) = key(state) {
    // The old effect must still see its own model's callback when a new one takes this slot.
    val currentOnOpenChange by rememberUpdatedState(onOpenChange)
    val open = state.expanded
    DisposableEffect(open) {
        if (open) currentOnOpenChange(true)
        onDispose { if (open) currentOnOpenChange(false) }
    }
}

/** Capture the pose while rendering it. A later surface notification must never sample live nodes. */
internal class HotspotLayer(
    private val scene: SceneRenderer,
    private val camera: CameraNode,
    private val trackedSession: (() -> Any?)?,
) {
    private class Projection(val time: Long, val image: Long, val bounds: IntRect) {
        val points = mutableMapOf<HotspotAnchor, HotspotPoint?>()
    }

    private val anchors = mutableListOf<HotspotAnchor>()
    private val pending = ArrayDeque<Projection>()
    val waiting get() = pending.isNotEmpty()
    val selection = mutableStateOf<HotspotState?>(null)

    /** A button never comes before its model: the first image with the model must have reached the screen. */
    private val HotspotAnchor.canShow get() = scene.modelArrivals[model] == ON_SCREEN

    fun add(anchor: HotspotAnchor) {
        if (anchors.isEmpty()) scene.hotspots = this
        anchors.add(anchor)
        // Another button already followed this model, for example before its position changed.
        // Otherwise nothing tells whether the model is on screen yet. Draw it again to know.
        if (!anchor.canShow) return scene.requestRender()
        val frame = frame(scene.submittedView ?: return)
        val last = pending.lastOrNull()
        val point = anchor.project(frame)
        if (last != null) last.points[anchor] = point
        else anchor.state.present(point, frame?.bounds ?: IntRect.Zero)
    }

    fun remove(anchor: HotspotAnchor) {
        anchors.remove(anchor)
        pending.forEach { it.points.remove(anchor) }
        if (anchors.isEmpty() && scene.hotspots === this) scene.hotspots = null
        anchor.state.close()
    }

    fun discardPending() {
        pending.clear()
    }

    fun clear() {
        discardPending()
        anchors.forEach { it.state.hide() }
    }

    /**
     * A TextureView reports its buffer timestamp after draw. A SurfaceView reports nothing, so its
     * buttons take the pose just submitted. The app draws them on the same GPU, normally behind
     * that image, so both arrive together even while an older image is in progress. Filmed on a
     * Galaxy A05s with 115 ms per image, the pose before it trailed by a whole image.
     *
     * A new model can still be compiling its materials, long after the app drew the buttons.
     * [surfaceRenderer] tells which image is finished: in Filament 1.77.3, beginFrame(N) waits for
     * N-2, then hasGpuFallenBehind checks N-1 after endFrame(N).
     */
    fun submitted(time: Long, surfaceRenderer: Renderer?) {
        val image = scene.presentedFrameCount
        anchors.forEach {
            if (it.isDrawn) scene.modelArrivals.putIfAbsent(it.model, image) else scene.modelArrivals.remove(it.model)
        }
        val frame = frame(scene.view)
        val projection = Projection(time, image, frame?.bounds ?: IntRect.Zero)
        anchors.forEach { projection.points[it] = it.project(frame) }
        if (surfaceRenderer == null) {
            // A TextureView can skip buffers or stop consuming them while offscreen.
            if (pending.size == 4) pending.removeFirst()
            pending.addLast(projection)
        } else {
            reached(image - if (surfaceRenderer.hasGpuFallenBehind()) 2 else 1)
            show(projection)
            // Only a later image can tell that this one is finished. Do not park before it.
            if (anchors.any { it.isDrawn && !it.canShow }) scene.requestRender()
        }
    }

    /**
     * TextureView can signal a frame before layout but identifies it only after draw. Preview
     * the oldest pending pose. An unrelated invalidate() can put us one pose ahead until its
     * buffer arrives. If Android skips to a newer buffer, we trail for that draw and [shown]
     * catches up. Keep the queue entry until then so repeated hints cannot skip a pose and
     * a late timestamp cannot move the buttons back. A new model waits for [shown]: the signal
     * can come from an image without it.
     */
    fun preview() {
        val next = pending.firstOrNull() ?: return
        show(next)
        // Confirmation only needs to place the other anchors, and those added since this preview.
        next.points.keys.removeAll { it.canShow }
    }

    fun shown(time: Long) {
        // A producer without EGL_ANDROID_presentation_time stamps the buffer at queue time.
        val index = pending.indexOfLast { it.time <= time }
        if (index < 0) return
        repeat(index) { pending.removeFirst() }
        val projection = pending.removeFirst()
        reached(projection.image)
        show(projection)
    }

    private fun reached(image: Long) {
        scene.modelArrivals.entries.forEach { if (it.value <= image) it.setValue(ON_SCREEN) }
    }

    private fun show(projection: Projection) = projection.points.forEach { (anchor, point) ->
        // A model that left the scene takes its button away at once.
        if (point == null || anchor.canShow) anchor.state.present(point, projection.bounds)
    }

    private fun frame(view: View): HotspotFrame? {
        if (camera.isDestroyed || (trackedSession != null && trackedSession.invoke() == null)) return null
        val lens = view.camera ?: return null
        val viewport = ClippedViewports.get(view) ?: view.viewport.let {
            ViewportCoordinates(it.width, it.height, 0, 0, it.width, it.height)
        }
        return HotspotFrame(lens.renderedCullingProjectionTransform * lens.viewTransform, viewport, camera.contentPadding)
    }
}

internal class HotspotPoint(val pixel: IntOffset, val modelCenter: IntOffset)

/** In [SceneRenderer.modelArrivals], a model whose first image reached the screen. */
private const val ON_SCREEN = 0L

private fun HotspotState.present(point: HotspotPoint?, bounds: IntRect) {
    if (point == null) hide() else show(point.pixel, bounds, point.modelCenter)
}

internal class HotspotAnchor(
    val model: ModelNode,
    private val target: Node,
    private val position: Position,
    val state: HotspotState,
) {
    // The rest pose is fixed. Read it once, after the lifetime checks below.
    private val center by lazy(LazyThreadSafetyMode.NONE) { Float4(model.center, 1f) }

    val isDrawn get() = !model.isDestroyed && !model.isModelDestroyed && model.attachedScene != null && model.isVisible

    fun project(frame: HotspotFrame?): HotspotPoint? {
        if (frame == null || !isDrawn || target.isDestroyed || !target.isVisible) return null

        // getWorldPosition reads the live glTF transform, including the pose written by the
        // animator this frame, ancestor transforms and any change of pivot from centerOrigin.
        val point = target.getWorldPosition(position)
        val pixel = frame.project(point, length(model.worldSize), model::occludes) ?: return null
        // worldSize already populated the model's world transform cache. A named part can
        // have a different transform, and the model's pivot need not be its center.
        return HotspotPoint(pixel, frame.modelCenter(model.worldTransform * center))
    }
}

/** One camera read and inverse for all the buttons, including an off-axis or orthographic lens. */
internal class HotspotFrame(
    private val clipFromWorld: Transform,
    private val viewport: ViewportCoordinates,
    padding: ViewportPadding,
) {
    private val worldFromClip = inverse(clipFromWorld)
    val bounds = clippedViewport(viewport.surfaceWidth, viewport.surfaceHeight, padding).let {
        IntRect(it.left, it.top, it.left + it.width, it.top + it.height)
    }

    private fun pixel(x: Float, y: Float) = IntOffset(
        viewport.left + ((1f + x) * viewport.width * 0.5f).roundToInt(),
        viewport.top + ((1f - y) * viewport.height * 0.5f).roundToInt(),
    )

    /** An offscreen center still gives a direction. It never needs a visibility ray. */
    fun modelCenter(world: Float4): IntOffset {
        val p = clipFromWorld * world
        if (p.w <= 0f || !p.w.isFinite() || !p.x.isFinite() || !p.y.isFinite()) return bounds.center
        return pixel((p.x / p.w).coerceIn(-1f, 1f), (p.y / p.w).coerceIn(-1f, 1f))
    }

    inline fun project(point: Position, modelSize: Float, blocked: (PickRay, Double) -> Boolean): IntOffset? {
        val p = clipFromWorld * Float4(point, 1f)
        if (!p.w.isFinite() || p.w <= 0f || p.x !in -p.w..p.w || p.y !in -p.w..p.w ||
            p.z !in -p.w..p.w || viewport.width <= 0 || viewport.height <= 0
        ) return null
        val x = p.x / p.w
        val y = p.y / p.w
        val pixel = pixel(x, y)
        if (!bounds.contains(pixel)) return null

        // Stop short of the anchor, by 0.2 % of the model: a position typed with two decimals lies
        // slightly under the surface. PickRay measures fractions of its direction, here the near-plane-to-point segment.
        val near = worldFromClip * Float4(x, y, -1f, 1f)
        val start = near.xyz / near.w
        val delta = point - start
        val distance = length(delta)
        if (!distance.isFinite() || distance <= 0f || !modelSize.isFinite() || modelSize <= 0f) return null
        val ray = PickRay(
            start.x.toDouble(), start.y.toDouble(), start.z.toDouble(),
            delta.x.toDouble(), delta.y.toDouble(), delta.z.toDouble(),
        )
        val bias = maxOf(1e-6, 2e-3 * modelSize / distance)
        return pixel.takeUnless { blocked(ray, (1.0 - bias).coerceAtLeast(0.0)) }
    }
}
