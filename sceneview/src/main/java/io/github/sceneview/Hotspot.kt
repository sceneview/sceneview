package io.github.sceneview

import androidx.annotation.RestrictTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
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

private val LocalHotspots = compositionLocalOf<HotspotLayer> {
    error("Declare Hotspot inside a ModelNode in SceneView or ARSceneView")
}

/** The DSL and the surface share one layout origin, camera and presentation clock, also in AR. */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
@Composable
fun SceneRenderer.ProvideHotspots(content: @Composable () -> Unit) {
    val host = LocalViewNodeHost.current
    val layer = remember(this, host.camera) { HotspotLayer(host.camera, host.trackedSession) }
    DisposableEffect(this, layer) {
        hotspots = layer
        onDispose { hotspots = null }
    }
    CompositionLocalProvider(LocalHotspots provides layer, content = content)
}

@Composable
internal fun ModelHotspot(
    parent: Node,
    position: Position,
    text: String,
    number: Int,
    part: String?,
    onClick: () -> Unit,
) {
    require(parent is ModelNode) { "Declare Hotspot directly inside ModelNode { … }" }
    val layer = LocalHotspots.current
    val size = with(LocalDensity.current) { 48.dp.roundToPx() }
    val anchor = remember(layer, parent, part, position.x, position.y, position.z, size) {
        val target = if (part == null) parent else parent.nodes.singleOrNull { it.name == part }
        target?.let { HotspotAnchor(parent, it, position.copy(), HotspotState(layer.selection, size)) }
    } ?: return
    LaunchedEffect(layer, anchor) {
        if (parent.isModelDestroyed || parent.isDestroyed) return@LaunchedEffect
        // No guessed box hit while the GLB is being read. The job belongs to the model and
        // can also be serving a part tap or another button. Only cancel our own wait.
        val geometry = PickGeometries.await(parent.model) ?: return@LaunchedEffect
        if (geometry.byteCount == 0L) return@LaunchedEffect
        layer.add(anchor)
        try {
            awaitCancellation()
        } finally {
            layer.remove(anchor)
        }
    }
    HotspotButton(anchor.state, text, number, onClick)
}

/** A read-only observer of presented frames. Opening or moving a button invalidates Compose only. */
internal class HotspotLayer(private val camera: CameraNode, private val trackedSession: (() -> Any?)?) {
    private val anchors = mutableListOf<HotspotAnchor>()
    private var shown: View? = null
    val selection = mutableStateOf<HotspotState?>(null)

    fun add(anchor: HotspotAnchor) {
        anchors.add(anchor)
        // The last frame may already be the last one for minutes.
        shown?.let { anchor.update(frame(it)) }
    }

    fun remove(anchor: HotspotAnchor) {
        anchors.remove(anchor)
        anchor.state.hide()
    }

    fun clear() {
        shown = null
        anchors.forEach { it.state.hide() }
    }

    fun presented(view: View) {
        shown = view
        if (anchors.isEmpty()) return
        val frame = frame(view)
        anchors.forEach { it.update(frame) }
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

internal class HotspotAnchor(
    private val model: ModelNode,
    private val target: Node,
    private val position: Position,
    val state: HotspotState,
) {
    fun update(frame: HotspotFrame?) {
        if (frame == null || model.isDestroyed || model.isModelDestroyed || target.isDestroyed ||
            model.attachedScene == null || !model.isVisible || !target.isVisible
        ) return state.hide()

        // getWorldPosition reads the live glTF transform, including the pose written by the
        // animator this frame, ancestor transforms and any change of pivot from centerOrigin.
        val point = target.getWorldPosition(position)
        val pixel = frame.project(point, length(model.worldSize), model::occludes) ?: return state.hide()
        state.show(pixel, frame.bounds)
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

    inline fun project(point: Position, modelSize: Float, blocked: (PickRay, Double) -> Boolean): IntOffset? {
        val p = clipFromWorld * Float4(point, 1f)
        if (!p.w.isFinite() || p.w <= 0f || p.x !in -p.w..p.w || p.y !in -p.w..p.w ||
            p.z !in -p.w..p.w || viewport.width <= 0 || viewport.height <= 0
        ) return null
        val x = p.x / p.w
        val y = p.y / p.w
        val pixel = IntOffset(
            viewport.left + ((1f + x) * viewport.width * 0.5f).roundToInt(),
            viewport.top + ((1f - y) * viewport.height * 0.5f).roundToInt(),
        )
        if (!bounds.contains(pixel)) return null

        // Stop just short of the anchor to avoid self-occlusion on the quantized pick mesh.
        // PickRay measures fractions of its direction, here the near-plane-to-point segment.
        val near = worldFromClip * Float4(x, y, -1f, 1f)
        val start = near.xyz / near.w
        val delta = point - start
        val distance = length(delta)
        if (!distance.isFinite() || distance <= 0f || !modelSize.isFinite() || modelSize <= 0f) return null
        val ray = PickRay(
            start.x.toDouble(), start.y.toDouble(), start.z.toDouble(),
            delta.x.toDouble(), delta.y.toDouble(), delta.z.toDouble(),
        )
        val bias = maxOf(1e-6, 5e-5 * modelSize / distance)
        return pixel.takeUnless { blocked(ray, (1.0 - bias).coerceAtLeast(0.0)) }
    }
}
