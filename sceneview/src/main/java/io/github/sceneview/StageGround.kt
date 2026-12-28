package io.github.sceneview

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.runtime.withFrameNanos
import com.google.android.filament.Engine
import com.google.android.filament.Material
import com.google.android.filament.Texture
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Quaternion
import dev.romainguy.kotlin.math.inverse
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.node.ContactShadowCapture
import io.github.sceneview.node.ContactShadowHeightMap
import io.github.sceneview.node.ImageNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import io.github.sceneview.node.RenderableNode
import io.github.sceneview.node.ViewNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** One picture of the stage's ground. Never content: it casts no shadow of its own. */
internal class StageGroundNode(materialLoader: MaterialLoader, bitmap: Bitmap) : ImageNode(
    materialLoader = materialLoader,
    bitmap = bitmap,
    size = Size(1f, 0f, 1f),
    builderApply = {
        castShadows(false)
        receiveShadows(false)
    },
)

/**
 * How the silhouette of the content, seen from below, becomes its shadow. Lengths are in
 * footprints: 1 is the longer horizontal side of what casts the shadow.
 */
internal object StageShadowLook {
    /** Darkest point, under a surface that touches the ground. */
    const val peakOnLight = 0.53f
    const val peakOnDark = 0.90f

    /** Tight contact crease right where an object meets the floor. */
    const val contactShare = 0.50f
    const val contactBlur = 0.023f
    const val contactHeight = 0.06f
    const val contactPower = 0.52f

    /** Medium studio penumbra anchoring the object's mass. */
    const val midShare = 0.36f
    const val midBlur = 0.135f
    const val midFadeHeight = 0.85f
    const val midHigh = 0.48f
    const val midPower = 0.85f

    /** Broad ambient veil for overhanging bodies, tall silhouettes and raised objects. */
    const val veilShare = 0.28f
    const val veilBlur = 0.27f
    const val veilFadeHeight = 2.4f
    const val veilHigh = 0.62f

    /** Minimum clear pad around the footprint box, in mass-scaled footprints. */
    const val quadPad = 0.54f

    /** Duration of the crossfade when the silhouette replaces the initial ellipse. */
    const val fadeNanos = 220_000_000L

    /** Past this many separate objects, they share one picture. */
    const val maxPatches = 6

    /** How long the content has to stand still before its silhouette is taken. */
    const val stillMillis = 250L
}

internal fun stageMassScale(heightRatio: Float): Float =
    (0.55f + 0.35f * abs(heightRatio)).coerceIn(1.0f, 2.2f)

internal fun stageQuadHalfExtents(
    halfX: Float, halfZ: Float, sizeY: Float, unit: Float,
): Pair<Float, Float> {
    val massScale = stageMassScale(sizeY / unit)
    val pad = StageShadowLook.quadPad * massScale * unit
    return max(halfX * StageLook.glowReach, halfX + pad) to
        max(halfZ * StageLook.glowReach, halfZ + pad)
}

/**
 * The picture of a shadow shaped like its object, as straight ARGB of [side] pixels a side.
 *
 * [heights] is a square map of [mapSide] cells: for each, how far above the ground the lowest
 * surface is, in footprints, or infinity where there is none. It covers the middle [boxU] by
 * [boxV] of the picture, whose whole width and depth are [quadU] and [quadV] footprints. [lift]
 * raises every height: an object held above the ground casts a paler, contactless shadow.
 * [heightRatio] (`sizeY / unit`) gently scales the studio penumbra for tall objects without
 * widening the contact crease. Row 0 of the picture is its far (-Z) edge and column 0 its -X
 * edge; the map's rows run the other way.
 */
internal fun stageSilhouettePixels(
    side: Int, dark: Boolean, heights: FloatArray, mapSide: Int,
    boxU: Float, boxV: Float, quadU: Float, quadV: Float, lift: Float,
    heightRatio: Float = 1f,
): IntArray {
    val look = StageShadowLook
    val massScale = stageMassScale(heightRatio)
    val contact = FloatArray(side * side)
    val mid = FloatArray(side * side)
    val veil = FloatArray(side * side)
    var minHeight = Float.POSITIVE_INFINITY

    fun accumulate(index: Int, raw: Float) {
        val height = max(raw + lift, 0f)
        if (height < minHeight) minHeight = height
        val cVal = 1f - smooth(height / look.contactHeight)
        val mVal = 1f - (1f - look.midHigh) * smooth(height / (look.midFadeHeight * massScale))
        val vVal = 1f - (1f - look.veilHigh) * smooth(height / (look.veilFadeHeight * massScale))
        if (cVal > contact[index]) contact[index] = cVal
        if (mVal > mid[index]) mid[index] = mVal
        if (vVal > veil[index]) veil[index] = vVal
    }

    // Every cell of the map is written to the pixel it falls in, the nearest surface winning: a
    // wire one cell wide is never skipped. The map has more cells across than the picture has
    // pixels under it (128 for at most 101), so no pixel under the object is left empty.
    for (gz in 0 until mapSide) {
        val v = (gz + 0.5f) / mapSide
        val row = ((0.5f - (v - 0.5f) * boxV) * side).toInt()
        if (row < 0 || row >= side) continue
        for (gx in 0 until mapSide) {
            val raw = heights[gz * mapSide + gx]
            if (!raw.isFinite()) continue
            val u = (gx + 0.5f) / mapSide
            val col = (((u - 0.5f) * boxU + 0.5f) * side).toInt()
            if (col < 0 || col >= side) continue
            accumulate(row * side + col, raw)
        }
    }

    val contactSoft = dilate1px(contact, side)
    val scratch = FloatArray(side * side)
    fun soften(values: FloatArray, footprints: Float) {
        val radiusU = max(1, (footprints / quadU * side).roundToInt())
        val radiusV = max(1, (footprints / quadV * side).roundToInt())
        repeat(3) {
            boxBlur(values, scratch, side, radiusU, horizontal = true)
            boxBlur(scratch, values, side, radiusV, horizontal = false)
        }
    }
    soften(contactSoft, look.contactBlur)
    soften(mid, look.midBlur * massScale)
    soften(veil, look.veilBlur * massScale)

    val peak = if (dark) look.peakOnDark else look.peakOnLight
    val glowScale = if (dark && minHeight.isFinite()) 1f - 0.88f * smooth(minHeight / 0.7f) else 1f
    val pixels = IntArray(side * side)
    val centre = (side - 1) / 2f
    for (row in 0 until side) {
        for (column in 0 until side) {
            val index = row * side + column
            val c = if (contactSoft[index] > 0f) contactSoft[index].pow(look.contactPower) else 0f
            val m = if (mid[index] > 0f) mid[index].pow(look.midPower) else 0f
            val v = veil[index]
            val combined = (look.contactShare * c + look.midShare * m + look.veilShare * v).coerceIn(0f, 1f)
            val dx = (column - centre) / centre
            val dy = (row - centre) / centre
            // The picture's border stays clear whatever the map holds next to it.
            val border = 1f - smooth((max(abs(dx), abs(dy)) - 0.85f) / 0.15f)
            pixels[index] = stageGroundPixel(
                peak * combined * border, sqrt(dx * dx + dy * dy), dark, glowScale
            )
        }
    }
    return pixels
}

/** One pixel of ground: [shadow] over the light a dark app gets, [radius] 0 at the centre, 1 at the edge. */
internal fun stageGroundPixel(shadow: Float, radius: Float, dark: Boolean, glowScale: Float = 1f): Int {
    val glow = if (dark) StageLook.glowOnDark * glowScale else 0f
    val light = glow * stageDarkGlow(radius)
    // What the shadow leaves of the light.
    val lightLeft = light * (1f - shadow)
    val alpha = shadow + lightLeft
    // The light is written as it is, with no curve to undo a tone mapper: whatever colour pipeline
    // the app sets, it can only come out fainter than meant, never as a bright ring.
    val grey = if (alpha > 0f) lightLeft / alpha else 0f
    val a = (alpha * 255f + 0.5f).toInt().coerceIn(0, 255)
    val g = (grey * 255f + 0.5f).toInt().coerceIn(0, 255)
    return (a shl 24) or (g shl 16) or (g shl 8) or g
}

private fun dilate1px(input: FloatArray, side: Int): FloatArray {
    val output = input.copyOf()
    for (row in 0 until side) {
        for (col in 0 until side) {
            var m = input[row * side + col]
            if (row > 0) m = max(m, input[(row - 1) * side + col])
            if (row + 1 < side) m = max(m, input[(row + 1) * side + col])
            if (col > 0) m = max(m, input[row * side + col - 1])
            if (col + 1 < side) m = max(m, input[row * side + col + 1])
            output[row * side + col] = m
        }
    }
    return output
}

private fun smooth(value: Float): Float {
    val t = value.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** A box blur of [radius] pixels along one axis, edges counted as empty. */
private fun boxBlur(input: FloatArray, output: FloatArray, side: Int, radius: Int, horizontal: Boolean) {
    val stride = if (horizontal) 1 else side
    val lineStride = if (horizontal) side else 1
    val window = 2 * radius + 1
    for (line in 0 until side) {
        val start = line * lineStride
        var sum = 0f
        for (i in 0..minOf(radius, side - 1)) sum += input[start + i * stride]
        for (i in 0 until side) {
            output[start + i * stride] = sum / window
            val entering = i + radius + 1
            val leaving = i - radius
            if (entering < side) sum += input[start + entering * stride]
            if (leaving >= 0) sum -= input[start + leaving * stride]
        }
    }
}

internal fun stageBitmap(pixels: IntArray, side: Int): Bitmap =
    Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).apply {
        // The image material premultiplies: it is handed straight alpha.
        isPremultiplied = false
        setPixels(pixels, 0, side, 0, 0, side, side)
    }

/**
 * The ground of a staged scene: under each object, a shadow of its own.
 *
 * An object that stands still gets the shadow of its silhouette, taken once from below and
 * softened. The shadow then follows it for free while it is dragged, turned about the vertical
 * or scaled as a whole. Until the silhouette is there, while the object changes shape, for a
 * character that is animated or skinned and for a splat scan, the shadow is a soft ellipse under
 * its box.
 *
 * Main thread only.
 */
internal class StageGround(
    private val engine: Engine,
    private val materialLoader: MaterialLoader,
    private val modelLoader: ModelLoader,
    private val dark: Boolean,
    private val addNode: (Node) -> Unit,
    private val removeNode: (Node) -> Unit,
    private val requestRender: () -> Unit,
) {
    private val pool = stageBitmap(stageGroundPixels(STAGE_GROUND_PIXELS, dark), STAGE_GROUND_PIXELS)
    private val patches = LinkedHashMap<Any, Patch>()

    init {
        live.add(this)
    }
    private var decoder: Material? = null
    private var destroyed = false
    private var floorY = 0f

    /** One frame was drawn since [keepSilhouettes] last looked. */
    private val followed = Channel<Unit>(Channel.CONFLATED)

    /** How many times [keepSilhouettes] looked at the objects, for a test of a scene at rest. */
    @Volatile
    internal var looks = 0
        private set

    private val supported = engine.activeFeatureLevel != Engine.FeatureLevel.FEATURE_LEVEL_0 &&
        Texture.isTextureFormatSupported(engine, Texture.InternalFormat.DEPTH16)

    /** The silhouette of a patch as it was taken, and where its object then stood. */
    private class Shape(
        val signature: Int,
        val heights: FloatArray,
        /** One footprint, in world units. */
        val unit: Float,
        val centre: Position,
        val minY: Float,
        val halfX: Float,
        val halfZ: Float,
        val sizeY: Float,
        val anchorPosition: Position,
        val anchorQuaternion: Quaternion,
        val anchorScale: Scale,
    ) {
        var pixels: IntArray? = null
        var bitmap: Bitmap? = null
        var bakedLift = 0f
    }

    private class Patch(val node: StageGroundNode) {
        /**
         * The node the silhouette is carried by: the object itself, under the nodes that only
         * hold it. Null for the one picture of a crowded scene.
         */
        var anchor: Node? = null
        /** The nodes that only hold the object, from the content down to [anchor] excluded. */
        val holders = ArrayList<Node>()
        var roots: List<Node> = emptyList()
        var bounds: Aabb? = null
        val entities = ArrayList<Int>()
        val models = ArrayList<ModelNode>()
        var capturable = false
        var signature = 0
        var pose = 0
        var changedAt = 0L
        /** When the object last changed shape: a turn about the vertical does not count. */
        var shapeChangedAt = 0L
        var failed: Int? = null
        var shape: Shape? = null
        var lift = 0f
        var shown: Bitmap? = null
        var fadeBitmap: Bitmap? = null
        var fadeJob: Job? = null
        var position: Position? = null
        var scale: Scale? = null
        var quaternion: Quaternion? = null
        var visible = false
    }

    /** Puts every shadow where its object is on this frame. */
    fun follow(contentRoots: Collection<Node>) {
        if (destroyed) return
        // What casts a shadow: a light, a camera or an empty node in the content is not an object.
        val content = contentRoots.filter { it !is StageGroundNode && casts(it) }
        val whole = content.size > StageShadowLook.maxPatches
        val keys: List<Any> = if (whole) listOf(this) else content
        patches.keys.filter { it !in keys }.forEach { release(patches.remove(it)) }
        val now = SystemClock.uptimeMillis()
        val all = BoundsAccumulator()
        for (key in keys) {
            val patch = patches.getOrPut(key) {
                val node = StageGroundNode(materialLoader, pool)
                node.isTouchable = false
                node.isVisible = false
                addNode(node)
                Patch(node).also { it.shown = pool }
            }
            patch.roots = if (whole) content else listOf(key as Node)
            patch.holders.clear()
            patch.anchor = if (whole) null else carrier(key as Node, patch.holders)
            measure(patch, now)
            patch.bounds?.let { all.add(it, IDENTITY) }
        }
        val floor = all.bounds.takeUnless { it.isEmpty }
        floor?.let { floorY = it.min.y }
        for (patch in patches.values) place(patch, floor)
        followed.trySend(Unit)
    }

    /** Whether [node] or something under it has a box to cast a shadow from. */
    private fun casts(node: Node): Boolean {
        if (!node.isVisible || node is StageGroundNode || node is ViewNode) return false
        if (node.countedBox() != null) return true
        return node.childNodes.any { casts(it) }
    }

    /**
     * The object under [root]: a node that only holds one thing is passed through and listed in
     * [holders], so that an object moved inside its group is an object that moves, not a group
     * that changes shape. A node with a box of its own, a model with its parts, or a group of
     * several things is one object.
     */
    private fun carrier(root: Node, holders: MutableList<Node>): Node {
        var node = root
        while (node !is ModelNode && node.countedBox() == null) {
            var only: Node? = null
            var count = 0
            for (child in node.childNodes) if (casts(child)) {
                only = child
                if (++count > 1) break
            }
            // A turn inside a stretched holder changes the footprint: the holder is the object.
            val scale = node.scale
            if (count != 1 || abs(scale.x - scale.y) > 1e-4f * abs(scale.x) ||
                abs(scale.x - scale.z) > 1e-4f * abs(scale.x)) break
            holders.add(node)
            node = only!!
        }
        return node
    }

    fun hide() {
        for (patch in patches.values) show(patch, false)
    }

    private fun measure(patch: Patch, now: Long) {
        val bounds = BoundsAccumulator()
        var signature = 17
        var pose = 17
        patch.entities.clear()
        patch.models.clear()
        patch.capturable = supported
        fun mix(hash: Int, value: Float) = hash * 31 + value.toRawBits()
        fun mix(hash: Int, node: Node): Int {
            // A glTF animation invalidates every part on every frame. Track edits without
            // fetching and decomposing thousands of local matrices just to hash them.
            if (node is ModelNode.ChildNode) {
                return (hash * 31 + node.entity) * 31 + node.localTransformRevision
            }
            var h = hash
            val p = node.position
            val q = node.quaternion
            val s = node.scale
            h = mix(mix(mix(h, p.x), p.y), p.z)
            h = mix(mix(mix(mix(h, q.x), q.y), q.z), q.w)
            return mix(mix(mix(h, s.x), s.y), s.z)
        }
        val anchor = patch.anchor
        // Another node carrying the object is another shape to take.
        if (anchor != null) signature = signature * 31 + System.identityHashCode(anchor)
        /** Whether [node] or something under it has a box: only then does it count. */
        fun visit(node: Node): Boolean {
            if (!node.isVisible || node is StageGroundNode || node is ViewNode) return false
            // A node that carries nothing to see, a marker or a light animated beside the
            // object, is not part of its shape: what it mixed in is taken back.
            val signatureBefore = signature
            val poseBefore = pose
            val modelsBefore = patch.models.size
            val capturableBefore = patch.capturable
            // Where the object is, said by itself and by the nodes that hold it, is its pose;
            // everything under it is its shape.
            if (node === anchor || patch.holders.any { it === node }) pose = mix(pose, node)
            else signature = mix(signature, node)
            // `centerOrigin` moves the content inside the node, which stays where it is.
            node.originShift?.let { signature = mix(mix(mix(signature, it.x), it.y), it.z) }
            if (node is ModelNode) {
                patch.models.add(node)
                if (node.skinCount > 0 || node.playingAnimations.isNotEmpty()) patch.capturable = false
            }
            var casts = false
            node.countedBox()?.let { box ->
                casts = true
                bounds.add(box, node.worldTransform)
                val c = box.center
                val h = box.halfExtent
                signature = mix(mix(mix(mix(mix(mix(signature, c.x), c.y), c.z), h.x), h.y), h.z)
                // Splats are transparent and draw no depth to take a silhouette from.
                if (node is RenderableNode) patch.entities.add(node.entity) else patch.capturable = false
            }
            node.childNodes.forEach { if (visit(it)) casts = true }
            if (!casts) {
                signature = signatureBefore
                pose = poseBefore
                while (patch.models.size > modelsBefore) patch.models.removeAt(patch.models.size - 1)
                patch.capturable = capturableBefore
            }
            return casts
        }
        patch.roots.forEach { visit(it) }
        if (anchor != null) {
            // What a turn about the vertical, a move or a uniform scale leave as it was: which way
            // is up for the object, and its proportions. Rounded, so that a turning object's
            // arithmetic does not read as a lean.
            val up = inverse(anchor.worldQuaternion) * Float3(0f, 1f, 0f)
            val scale = anchor.worldScale
            for (value in floatArrayOf(up.x, up.y, up.z, scale.y / scale.x, scale.z / scale.x)) {
                signature = signature * 31 + if (value.isNaN()) 0 else (value * 1000f).roundToInt()
            }
        }
        if (signature != patch.signature) {
            patch.signature = signature
            patch.shapeChangedAt = now
            patch.changedAt = now
        }
        if (pose != patch.pose) {
            patch.pose = pose
            patch.changedAt = now
        }
        patch.bounds = bounds.bounds.takeUnless { it.isEmpty }
    }

    /** The turn about the vertical and the uniform scale that carry [shape] to where its object is. */
    private fun carried(patch: Patch, shape: Shape): Pair<Quaternion, Float>? {
        if (shape.signature != patch.signature) return null
        val anchor = patch.anchor ?: return Quaternion() to 1f
        val scale = anchor.worldScale
        val ratio = scale.x / shape.anchorScale.x
        if (!(ratio > 0f) || !ratio.isFinite()) return null
        val tolerance = 1e-3f * ratio
        if (abs(scale.y / shape.anchorScale.y - ratio) > tolerance ||
            abs(scale.z / shape.anchorScale.z - ratio) > tolerance) return null
        val turn = normalize(anchor.worldQuaternion * inverse(shape.anchorQuaternion))
        if (abs(turn.x) > 1e-3f || abs(turn.z) > 1e-3f) return null
        return turn to ratio
    }

    private fun place(patch: Patch, floor: Aabb?) {
        val bounds = patch.bounds
        if (bounds == null || floor == null) {
            show(patch, false)
            return
        }
        // A hair under the lowest point: a floor the scene brings itself covers this one.
        val y = floor.min.y - floor.diagonal * 0.001f
        val reach = 2f * StageLook.glowReach
        val shape = patch.shape
        val carried = shape?.takeIf { it.bitmap != null }?.let { carried(patch, it) }
        if (shape != null && carried != null) {
            val (turn, ratio) = carried
            val anchor = patch.anchor
            val centre = if (anchor == null) shape.centre else {
                val offset = turn * Float3(
                    (shape.centre.x - shape.anchorPosition.x) * ratio, 0f,
                    (shape.centre.z - shape.anchorPosition.z) * ratio,
                )
                anchor.worldPosition + offset
            }
            val minY = if (anchor == null) shape.minY
            else anchor.worldPosition.y + (shape.minY - shape.anchorPosition.y) * ratio
            patch.lift = (minY - floor.min.y) / (shape.unit * ratio)
            val (halfQuadX, halfQuadZ) = stageQuadHalfExtents(shape.halfX, shape.halfZ, shape.sizeY, shape.unit)
            move(
                patch, Position(centre.x, y, centre.z), turn,
                Scale(2f * halfQuadX * ratio, 1f, 2f * halfQuadZ * ratio),
            )
            picture(patch, patch.fadeBitmap ?: shape.bitmap ?: pool)
        } else {
            cancelFade(patch)
            // The footprint, never thinner than a quarter of its length: a phone standing on its
            // edge still gets a shadow one can see.
            val half = bounds.halfExtent
            val longest = max(abs(half.x), abs(half.z))
            move(
                patch, Position(bounds.center.x, y, bounds.center.z), Quaternion(),
                Scale(
                    reach * max(abs(half.x), longest * 0.25f), 1f,
                    reach * max(abs(half.z), longest * 0.25f),
                ),
            )
            picture(patch, pool)
        }
        show(patch, true)
    }

    private fun move(patch: Patch, position: Position, quaternion: Quaternion, scale: Scale) {
        // Writing a pose asks for a frame: only what moved is written, or a still scene never rests.
        val tolerance = max(scale.x, scale.z) * 1e-4f
        fun near(a: Float3, b: Float3?) = b != null && abs(a.x - b.x) <= tolerance &&
            abs(a.y - b.y) <= tolerance && abs(a.z - b.z) <= tolerance
        if (!near(position, patch.position)) {
            patch.position = position
            patch.node.position = position
        }
        if (!near(scale, patch.scale)) {
            patch.scale = scale
            patch.node.scale = scale
        }
        val last = patch.quaternion
        if (last == null || abs(last.x - quaternion.x) + abs(last.y - quaternion.y) +
            abs(last.z - quaternion.z) + abs(last.w - quaternion.w) > 1e-5f) {
            patch.quaternion = quaternion
            patch.node.quaternion = quaternion
        }
    }

    private fun picture(patch: Patch, bitmap: Bitmap) {
        if (patch.shown === bitmap) return
        patch.shown = bitmap
        patch.node.bitmap = bitmap
    }

    private fun show(patch: Patch, visible: Boolean) {
        if (patch.visible == visible) return
        patch.visible = visible
        patch.node.isVisible = visible
    }

    /**
     * Takes the silhouettes, one object at a time, each once its shape has held for
     * [StageShadowLook.stillMillis], whether the object stands or turns about the vertical. Runs
     * until cancelled, and sleeps while the scene rests: nothing changes without a frame, and
     * waking up eight times a second to see it took 5 % of a core of an entry-level phone.
     */
    suspend fun keepSilhouettes() = coroutineScope {
        while (!destroyed) {
            delay(120)
            looks++
            val now = SystemClock.uptimeMillis()
            val patch = patches.values.firstOrNull { wantsSilhouette(it, now) }
            if (patch != null) {
                runCatching { takeSilhouette(this, patch) }.onFailure { failure ->
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    patch.failed = patch.signature
                    android.util.Log.w("SceneStage", "Could not take the shadow's silhouette", failure)
                }
                continue
            }
            // An object raised or lowered keeps its silhouette: only the picture is drawn again.
            val moved = patches.values.firstOrNull { p ->
                // Once it rests: an object that bobs up and down is not drawn again on every beat.
                now - p.changedAt >= StageShadowLook.stillMillis &&
                    p.visible && p.shape?.bitmap != null && p.fadeBitmap == null &&
                    p.shown === p.shape?.bitmap &&
                    abs(p.lift - (p.shape?.bakedLift ?: 0f)) > 0.02f
            }
            if (moved != null) {
                moved.shape?.let { bake(this, moved, it) }
                continue
            }
            // No object is still settling, and none has anything to come.
            if (patches.values.all { now - it.changedAt >= StageShadowLook.stillMillis }) followed.receive()
        }
    }

    private fun wantsSilhouette(patch: Patch, now: Long): Boolean {
        if (!patch.capturable || patch.bounds == null || patch.entities.isEmpty()) return false
        // Hidden: its content is gone, or another takes its place and is not framed yet.
        if (!patch.visible) return false
        // Its shape has to hold still, not the object: one that turns on a plate, slides or grows
        // as a whole keeps the silhouette it has in its own frame.
        if (now - patch.shapeChangedAt < StageShadowLook.stillMillis) return false
        if (patch.failed == patch.signature) return false
        // Flattened to nothing along an axis, it has no silhouette to carry: taking one would
        // start again at every check.
        val scale = patch.anchor?.worldScale
        if (scale != null && !(abs(scale.x * scale.y * scale.z) > 0f)) return false
        val shape = patch.shape ?: return true
        return carried(patch, shape) == null
    }

    private suspend fun takeSilhouette(scope: CoroutineScope, patch: Patch) {
        val signature = patch.signature
        fun current() = !destroyed && patch.signature == signature && patches.values.any { it === patch }
        // Leaves and fences are cut out of their texture: the silhouette waits for it.
        if (patch.models.any { it.isDestroyed || it.isModelDestroyed || modelLoader.textureProgress(it.model) < 1f }) return
        val decoder = decoder
            ?: materialLoader.createMaterial(ContactShadowCapture.MATERIAL).also { decoder = it }
        var taken: Shape? = null
        val map: ContactShadowHeightMap? = awake {
            for (model in patch.models.toList()) {
                // Each compilation suspends: a model may be gone by the time the one before is done.
                if (!current() || model.isDestroyed || model.isModelDestroyed) return@awake null
                ContactShadowCapture.compileShaders(model, decoder)
            }
            if (!current()) return@awake null
            // The object may be turning: it is measured again here, and the capture below draws it
            // before it suspends, so the box, the pose and the picture are of one instant.
            measure(patch, SystemClock.uptimeMillis())
            val bounds = patch.bounds
            // An animation may have started while the shaders compiled: the pose of that instant
            // is not the shadow of the model.
            if (!patch.capturable || patch.signature != signature || bounds == null || patch.entities.isEmpty() ||
                patch.models.any { it.isDestroyed || it.isModelDestroyed }) return@awake null
            val size = bounds.halfExtent * 2f
            val unit = max(max(abs(size.x), abs(size.z)), abs(size.y) * 1e-3f)
            if (!(unit > 0f) || !unit.isFinite()) {
                patch.failed = signature
                return@awake null
            }
            val anchor = patch.anchor
            val shape = Shape(
                signature = signature,
                heights = EMPTY,
                unit = unit,
                centre = bounds.center,
                minY = bounds.min.y,
                halfX = 0f,
                halfZ = 0f,
                sizeY = abs(size.y),
                anchorPosition = anchor?.worldPosition ?: Position(),
                anchorQuaternion = anchor?.worldQuaternion ?: Quaternion(),
                anchorScale = anchor?.worldScale ?: Scale(1f),
            )
            taken = shape
            ContactShadowCapture.captureRegion(
                engine, patch.entities.toList(), dev.romainguy.kotlin.math.scale(Float3(unit)), unit,
                bounds.min.x / unit, bounds.max.x / unit, bounds.min.z / unit, bounds.max.z / unit,
                bounds.min.y / unit, bounds.max.y / unit, materialLoader, decoder,
                requireContact = false,
            ).also { if (it == null && current()) patch.failed = signature }
        }
        val measured = taken
        if (map == null || measured == null || !current()) return
        val shape = Shape(
            signature = signature,
            heights = map.heights,
            unit = measured.unit,
            centre = measured.centre,
            minY = measured.minY,
            halfX = map.width * measured.unit / 2f,
            halfZ = map.depth * measured.unit / 2f,
            sizeY = measured.sizeY,
            anchorPosition = measured.anchorPosition,
            anchorQuaternion = measured.anchorQuaternion,
            anchorScale = measured.anchorScale,
        )
        bake(scope, patch, shape)
    }

    private suspend fun bake(scope: CoroutineScope, patch: Patch, shape: Shape) {
        // Not placed yet: it stands where it was measured.
        val lift = if (patch.shape === shape) patch.lift else (shape.minY - floorY) / shape.unit
        val (halfQuadX, halfQuadZ) = stageQuadHalfExtents(shape.halfX, shape.halfZ, shape.sizeY, shape.unit)
        val quadU = 2f * halfQuadX / shape.unit
        val quadV = 2f * halfQuadZ / shape.unit
        val replacingPool = patch.shown === pool || patch.shape == null
        val fromPixelsSnapshot = if (replacingPool) null else patch.shape?.pixels
        val (pixels, bitmap, startPixels) = withContext(Dispatchers.Default) {
            val targetPixels = stageSilhouettePixels(
                side = STAGE_GROUND_PIXELS, dark = dark, heights = shape.heights,
                mapSide = ContactShadowHeightMap.SIZE,
                boxU = 2f * shape.halfX / shape.unit / quadU,
                boxV = 2f * shape.halfZ / shape.unit / quadV,
                quadU = quadU, quadV = quadV, lift = lift,
                heightRatio = shape.sizeY / shape.unit,
            )
            val fromPixels = if (replacingPool) {
                ellipsePixelsInShapeQuad(
                    STAGE_GROUND_PIXELS, dark, shape.halfX, shape.halfZ, shape.sizeY, shape.unit
                )
            } else {
                fromPixelsSnapshot
            }
            Triple(targetPixels, stageBitmap(targetPixels, STAGE_GROUND_PIXELS), fromPixels)
        }
        if (destroyed || patches.values.none { it === patch }) return
        cancelFade(patch)
        shape.pixels = pixels
        shape.bitmap = bitmap
        shape.bakedLift = lift
        patch.shape = shape
        if (startPixels != null) {
            startFade(scope, patch, shape, startPixels, pixels, bitmap)
        } else {
            requestRender()
        }
    }

    private fun startFade(
        scope: CoroutineScope, patch: Patch, shape: Shape,
        fromPixels: IntArray, toPixels: IntArray, targetBitmap: Bitmap,
    ) {
        val side = STAGE_GROUND_PIXELS
        val workPixels = fromPixels.copyOf()
        val fadeBitmap = stageBitmap(workPixels, side)
        patch.fadeBitmap = fadeBitmap
        requestRender()
        patch.fadeJob = scope.launch {
            val startNanos = withFrameNanos { it }
            var done = false
            while (!done && !destroyed && patches.values.any { it === patch } && patch.shape === shape) {
                val now = withFrameNanos { it }
                val rawT = ((now - startNanos).toFloat() / StageShadowLook.fadeNanos).coerceIn(0f, 1f)
                done = rawT >= 1f
                if (done) break
                val t = smooth(rawT)
                for (i in workPixels.indices) {
                    workPixels[i] = lerpStraightArgb(fromPixels[i], toPixels[i], t)
                }
                fadeBitmap.setPixels(workPixels, 0, side, 0, 0, side, side)
                patch.shown = fadeBitmap
                patch.node.bitmap = fadeBitmap
                requestRender()
            }
            if (!destroyed && patches.values.any { it === patch } && patch.shape === shape) {
                patch.fadeBitmap = null
                patch.fadeJob = null
                picture(patch, targetBitmap)
                requestRender()
            }
        }
    }

    private fun cancelFade(patch: Patch) {
        patch.fadeJob?.cancel()
        patch.fadeJob = null
        patch.fadeBitmap = null
    }

    private fun ellipsePixelsInShapeQuad(
        side: Int, dark: Boolean,
        halfX: Float, halfZ: Float, sizeY: Float, unit: Float,
    ): IntArray {
        val longest = max(halfX, halfZ)
        val poolHalfX = StageLook.glowReach * max(halfX, longest * 0.25f)
        val poolHalfZ = StageLook.glowReach * max(halfZ, longest * 0.25f)
        val (shapeHalfX, shapeHalfZ) = stageQuadHalfExtents(halfX, halfZ, sizeY, unit)
        val scaleX = shapeHalfX / poolHalfX
        val scaleZ = shapeHalfZ / poolHalfZ
        val pixels = IntArray(side * side)
        val centre = (side - 1) / 2f
        for (row in 0 until side) {
            for (column in 0 until side) {
                val dx = (column - centre) / centre * scaleX
                val dy = (row - centre) / centre * scaleZ
                val r = sqrt(dx * dx + dy * dy)
                pixels[row * side + column] = if (r >= 1f) 0 else stageEllipsePixel(r, dark)
            }
        }
        return pixels
    }

    private fun lerpStraightArgb(p0: Int, p1: Int, t: Float): Int {
        val a0 = (p0 ushr 24) / 255f
        val g0 = (p0 and 0xFF) / 255f
        val a1 = (p1 ushr 24) / 255f
        val g1 = (p1 and 0xFF) / 255f
        val premul0 = a0 * g0
        val premul1 = a1 * g1
        val a = a0 + (a1 - a0) * t
        val premul = premul0 + (premul1 - premul0) * t
        val g = if (a > 1e-4f) (premul / a).coerceIn(0f, 1f) else 0f
        val ai = (a * 255f + 0.5f).toInt().coerceIn(0, 255)
        val gi = (g * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (ai shl 24) or (gi shl 16) or (gi shl 8) or gi
    }

    /** Keeps an on-demand render loop drawing during [block], whose answer needs frames to arrive. */
    private suspend fun <T> awake(block: suspend () -> T): T = coroutineScope {
        val wake = launch {
            while (isActive) {
                requestRender()
                withFrameNanos { }
            }
        }
        try {
            block()
        } finally {
            wake.cancel()
        }
    }

    private fun release(patch: Patch?) {
        patch ?: return
        cancelFade(patch)
        removeNode(patch.node)
        patch.node.destroy()
    }

    /**
     * Whether there is a shadow and none has anything more to come: each object shows the
     * silhouette it can have, with no fade under way, or is one that keeps the ellipse. What a
     * test waits for before it compares pictures; nothing in the library reads it.
     */
    internal val settled: Boolean
        get() = !destroyed && patches.isNotEmpty() && patches.values.all { patch ->
            val shape = patch.shape
            patch.visible && patch.fadeBitmap == null && patch.fadeJob == null && (
                !patch.capturable || patch.bounds == null || patch.entities.isEmpty() ||
                    patch.failed == patch.signature ||
                    (shape?.bitmap != null && patch.shown === shape.bitmap && carried(patch, shape) != null)
                )
        }

    fun destroy() {
        live.remove(this)
        if (destroyed) return
        destroyed = true
        patches.values.forEach(::release)
        patches.clear()
        decoder?.let(materialLoader::destroyMaterial)
        decoder = null
    }

    internal companion object {
        private val IDENTITY = dev.romainguy.kotlin.math.Mat4()
        private val EMPTY = FloatArray(0)

        /** The grounds alive, for a test to wait on [settled]. Main thread only. */
        internal val live = ArrayList<StageGround>()
    }
}
