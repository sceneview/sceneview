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
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Transform
import io.github.sceneview.model.Model
import io.github.sceneview.node.ContactShadowCapture
import io.github.sceneview.node.ContactShadowHeightMap
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import io.github.sceneview.node.RenderableNode
import io.github.sceneview.node.ViewNode
import io.github.sceneview.texture.ImageTexture
import io.github.sceneview.texture.setBitmap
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

    /** Duration of the fade into a new silhouette. */
    const val fadeNanos = 220_000_000L

    /** Past this many separate objects, they share one picture. */
    const val maxPatches = 6

    /** How long the content has to stand still before its silhouette is taken. */
    const val stillMillis = 250L
}

/** One footprint in world units. Keep a usable scale even for a vertical wire. */
internal fun stageFootprint(width: Float, depth: Float, height: Float): Float =
    max(max(abs(width), abs(depth)), abs(height) * 1e-3f)

private fun stageGlowScale(height: Float) = 1f - 0.88f * smooth(height / 0.7f)

/**
 * Strength of a moving shadow, in footprints. Contact goes first, then the dark floor's
 * light and the remaining shade fall away together. A picture already baked at [bakedLift]
 * has its own falloff. Only attenuate it further on the way up, never amplify its glow.
 */
internal fun stageShadowWeight(lift: Float, bakedLift: Float = 0f): Float {
    if (lift <= bakedLift) return 1f
    fun strength(height: Float) =
        (1f - 0.65f * smooth(height / StageShadowLook.contactHeight)) * stageGlowScale(height)
    return strength(lift) / strength(bakedLift)
}

/** A turn can change the current box even while the captured footprint stays the same. */
internal fun stageEllipseWeight(gap: Float, half: Float3): Float {
    val unit = stageFootprint(half.x, half.z, half.y) * 2f
    return stageShadowWeight(if (unit > 0f) gap / unit else 0f)
}

/** Only a previous silhouette uses the lift in captured footprints. */
internal fun stagePreviousWeight(
    fade: Float, previousLift: Float?, lift: Float, gap: Float, half: Float3,
): Float {
    if (fade == 1f) return 0f
    val weight = if (previousLift == null) stageEllipseWeight(gap, half)
        else stageShadowWeight(lift, previousLift)
    return (1f - fade) * weight
}

internal fun stageShadowFade(elapsedNanos: Long): Float =
    smooth(elapsedNanos.toFloat() / StageShadowLook.fadeNanos)

/** A patch keeps this signature until its geometry or one of its materials changes. */
internal class StageShadowSignature(
    private val geometry: Int = 0,
    private val materials: Int = 0,
    var changedAt: Long = 0L,
) {
    var failed = false

    fun measured(geometry: Int, materials: Int, now: Long) =
        if (geometry == this.geometry && materials == this.materials) this
        else StageShadowSignature(geometry, materials, now)

    fun still(now: Long) = now - changedAt >= StageShadowLook.stillMillis

    // The old picture still fits after a material swap, but a cutout may change the next one.
    fun carries(captured: StageShadowSignature) = !failed && geometry == captured.geometry
    fun needsCapture(captured: StageShadowSignature?, now: Long) =
        !failed && captured !== this && still(now)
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
    val glowScale = if (dark && minHeight.isFinite()) stageGlowScale(minHeight) else 1f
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
        // The stage material premultiplies after sampling each image.
        isPremultiplied = false
        setPixels(pixels, 0, side, 0, 0, side, side)
    }

/**
 * The ground of a staged scene: under each object, a shadow of its own.
 *
 * A soft ellipse follows the object from its first frame and weakens with height. Once the
 * shape holds still, the stage captures it from below and blends the ellipse into its shadow.
 * Animated or skinned characters and sized splat scans keep the ellipse.
 *
 * Main thread only.
 */
internal class StageGround(
    private val engine: Engine,
    private val materialLoader: MaterialLoader,
    private val textureProgress: (Model) -> Float,
    dark: Boolean,
    private val addNode: (Node) -> Unit,
    private val removeNode: (Node) -> Unit,
    private val requestRender: () -> Unit,
) {
    private val material = materialLoader.createMaterial("materials/stage_ground.filamat")
    private fun ellipse(dark: Boolean) =
        stageBitmap(stageGroundPixels(STAGE_GROUND_PIXELS, dark), STAGE_GROUND_PIXELS)

    private val pool = ImageTexture.Builder().bitmap(ellipse(dark)).build(engine)
    private val patches = LinkedHashMap<Any, Patch>()

    /** The theme changes the shading. Keep the captured heights and the pictures on screen. */
    var dark = dark
        set(value) {
            if (field == value) return
            field = value
            pool.setBitmap(engine, ellipse(value))
            pool.generateMipmaps(engine)
            requestRender()
        }

    init {
        live.add(this)
    }
    private var decoder: Material? = null
    private var destroyed = false

    /** One frame was drawn since [keepSilhouettes] last looked. */
    private val followed = Channel<Unit>(Channel.CONFLATED)

    /** How many times [keepSilhouettes] looked at the objects, for a test of a scene at rest. */
    @Volatile
    internal var looks = 0
        private set

    private val supported = engine.activeFeatureLevel != Engine.FeatureLevel.FEATURE_LEVEL_0 &&
        Texture.isTextureFormatSupported(engine, Texture.InternalFormat.DEPTH16)

    /** The silhouette of a patch as it was taken, and where its object then stood. */
    private data class Shape(
        val signature: StageShadowSignature,
        val heights: FloatArray,
        /** One footprint, in world units. */
        val unit: Float,
        val bounds: Aabb,
        val halfX: Float,
        val halfZ: Float,
        val anchorPosition: Position,
        val anchorQuaternion: Quaternion,
        val anchorScale: Scale,
    ) {
        val centre get() = bounds.center
        val sizeY = abs(bounds.halfExtent.y) * 2f
        var bakedLift = 0f
        var bakedDark = false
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
        val renderables = ArrayList<RenderableNode>()
        val models = ArrayList<ModelNode>()
        var capturable = false
        var signature = StageShadowSignature()
        var shape: Shape? = null
        /** Distance from the shared floor in world units. [lift] is in captured footprints. */
        var gap = 0f
        var lift = 0f
        /** During a fade, null means the previous picture is the live ellipse. */
        var previousLift: Float? = null
        var fade = 1f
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
                val node = StageGroundNode(materialLoader, material, pool)
                node.isTouchable = false
                node.isVisible = false
                addNode(node)
                Patch(node)
            }
            patch.roots = if (whole) content else listOf(key as Node)
            patch.holders.clear()
            patch.anchor = if (whole) null else carrier(key as Node, patch.holders)
            measure(patch, now)
            patch.bounds?.let { all.add(it, IDENTITY) }
        }
        val floor = all.bounds.takeUnless { it.isEmpty }
        for (patch in patches.values) place(patch, floor, now)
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
        var materials = 17
        patch.renderables.clear()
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
            val modelsBefore = patch.models.size
            val capturableBefore = patch.capturable
            // Ignore the pose of the carrier and its holders. Only the parts below it
            // can move relative to one another.
            if (node !== anchor && patch.holders.none { it === node }) signature = mix(signature, node)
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
                if (node is RenderableNode) {
                    // A replacement inside a group can have exactly the same box.
                    signature = signature * 31 + node.entity
                    materials = materials * 31 + node.materialRevision
                    patch.renderables.add(node)
                } else patch.capturable = false
            }
            node.childNodes.forEach { if (visit(it)) casts = true }
            if (!casts) {
                signature = signatureBefore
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
        patch.signature = patch.signature.measured(signature, materials, now)
        patch.bounds = bounds.bounds.takeUnless { it.isEmpty }
    }

    /** The turn about the vertical and the uniform scale that carry [shape] to where its object is. */
    private fun carried(patch: Patch, shape: Shape): Pair<Quaternion, Float>? {
        if (!patch.signature.carries(shape.signature)) return null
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

    private fun place(patch: Patch, floor: Aabb?, now: Long) {
        val bounds = patch.bounds
        if (bounds == null || floor == null) {
            show(patch, false)
            return
        }
        // A hair under the lowest point: a floor the scene brings itself covers this one.
        val y = floor.min.y - floor.diagonal * 0.001f
        patch.gap = bounds.min.y - floor.min.y
        val reach = 2f * StageLook.glowReach
        val shape = patch.shape
        val carried = shape?.takeIf { patch.capturable }?.let { carried(patch, it) }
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
            // A turntable can land while still spinning. Conversely the floor can move
            // under a stationary object. Wait only for their relative height to settle.
            val lift = patch.gap / (shape.unit * ratio)
            if (abs(lift - patch.lift) > 1e-4f) {
                patch.lift = lift
                patch.signature.changedAt = now
            }
            val (halfQuadX, halfQuadZ) = stageQuadHalfExtents(shape.halfX, shape.halfZ, shape.sizeY, shape.unit)
            move(
                patch, Position(centre.x, y, centre.z), turn,
                Scale(2f * halfQuadX * ratio, 1f, 2f * halfQuadZ * ratio),
            )
            patch.node.blend(
                patch.fade * stageShadowWeight(patch.lift, shape.bakedLift),
                stagePreviousWeight(patch.fade, patch.previousLift, patch.lift, patch.gap, bounds.halfExtent),
            )
        } else {
            if (shape != null) {
                patch.fadeJob?.cancel()
                patch.fadeJob = null
                patch.shape = null
                patch.node.useEllipse()
            }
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
            patch.node.blend(stageEllipseWeight(patch.gap, half))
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

    private fun show(patch: Patch, visible: Boolean) {
        if (patch.visible == visible) return
        patch.visible = visible
        patch.node.isVisible = visible
    }

    /**
     * Takes the silhouettes, one object at a time, once its shape and materials have held for
     * [StageShadowLook.stillMillis], whether the object stands or turns about the vertical. Runs
     * until cancelled, and sleeps while the scene rests: nothing changes without a frame, and
     * waking up eight times a second to see it took 5 % of a core of an entry-level phone.
     */
    suspend fun keepSilhouettes() = coroutineScope {
        var waitMillis = 0L
        while (!destroyed) {
            delay(waitMillis)
            // Coalesce frames of a moving scene. A completed capture can immediately hand
            // off to the next ready object, without another fixed wait per shadow.
            waitMillis = 120L
            looks++
            val now = SystemClock.uptimeMillis()
            val patch = patches.values.firstOrNull { wantsSilhouette(it, now) }
            if (patch != null) {
                val signature = patch.signature
                runCatching { takeSilhouette(this, patch) }.onFailure { failure ->
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    if (patch.signature === signature) signature.failed = true
                    android.util.Log.w("SceneStage", "Could not take the shadow's silhouette", failure)
                }
                // With no opaque surface left, place() needs a frame to drop the old outline.
                if (signature.failed && patch.shape != null) requestRender()
                if (patch.fadeJob != null) waitMillis = 0L
                continue
            }
            // Reuse the heights immediately on a theme change. Wait for a bobbing object to rest.
            val changed = patches.values.firstOrNull { p ->
                p.visible && p.fadeJob == null &&
                    p.needsBake(still = p.signature.still(now))
            }
            if (changed != null) {
                changed.shape?.let { bake(this, changed, it) }
                if (changed.fadeJob != null) waitMillis = 0L
                continue
            }
            // Wake at the first settling deadline, even if the render loop has parked.
            // After that, nothing can change (including texture progress) without a frame.
            val remaining = patches.values.minOfOrNull {
                val left = it.signature.changedAt + StageShadowLook.stillMillis - now
                if (it.visible && left > 0) left else Long.MAX_VALUE
            } ?: Long.MAX_VALUE
            if (remaining == Long.MAX_VALUE) followed.receive() else waitMillis = remaining
        }
    }

    private fun Patch.needsBake(still: Boolean = true) = shape?.let {
        !signature.failed && (it.bakedDark != dark || (still && abs(lift - it.bakedLift) > 0.02f))
    } == true

    private fun wantsSilhouette(patch: Patch, now: Long): Boolean {
        if (!patch.visible || !patch.capturable || patch.bounds == null || patch.renderables.isEmpty()) return false
        // A fade still owns both textures until finishFade releases the previous one.
        if (patch.fadeJob != null || !patch.signature.needsCapture(patch.shape?.signature, now)) return false
        // Flattened to nothing along an axis, it has no silhouette to carry: taking one would
        // start again at every check.
        val scale = patch.anchor?.worldScale
        if (scale != null && !(abs(scale.x * scale.y * scale.z) > 0f)) return false
        // Leaves and fences need their textures. Skip just this candidate until a frame
        // pumps its load, so a missing texture can't starve another capture or a rebake.
        return patch.models.none {
            it.isDestroyed || it.isModelDestroyed || textureProgress(it.model) < 1f
        }
    }

    private suspend fun takeSilhouette(scope: CoroutineScope, patch: Patch) {
        val signature = patch.signature
        fun current() = !destroyed && patch.visible && patch.capturable &&
            patch.signature === signature && patches.values.any { it === patch }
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
            val currentBounds = patch.bounds ?: return@awake null
            // An animation may have started while the shaders compiled: the pose of that instant
            // is not the shadow of the model.
            if (!patch.capturable || patch.signature !== signature || patch.renderables.isEmpty() ||
                patch.models.any { it.isDestroyed || it.isModelDestroyed }) return@awake null
            // Both pictures share one quad during the fade. Carry the original capture box
            // with the object, even if it has turned since the first picture.
            val previous = patch.shape
            val bounds = previous?.bounds ?: currentBounds
            val size = bounds.halfExtent * 2f
            val unit = stageFootprint(size.x, size.z, size.y)
            if (!(unit > 0f) || !unit.isFinite()) {
                signature.failed = true
                return@awake null
            }
            val anchor = patch.anchor
            taken = previous ?: Shape(
                signature = signature,
                heights = EMPTY,
                unit = unit,
                bounds = bounds,
                halfX = 0f,
                halfZ = 0f,
                anchorPosition = anchor?.worldPosition ?: Position(),
                anchorQuaternion = anchor?.worldQuaternion ?: Quaternion(),
                anchorScale = anchor?.worldScale ?: Scale(1f),
            )
            var scale = unit
            val frame = if (previous != null && anchor != null) {
                val (turn, ratio) = carried(patch, previous) ?: return@awake null
                scale *= ratio
                Transform(anchor.worldPosition - turn * (previous.anchorPosition * ratio), turn, Scale(scale))
            } else dev.romainguy.kotlin.math.scale(Float3(unit))
            ContactShadowCapture.captureRegion(
                engine, patch.renderables.map { it.entity }, frame, scale,
                bounds.min.x / unit, bounds.max.x / unit, bounds.min.z / unit, bounds.max.z / unit,
                bounds.min.y / unit, bounds.max.y / unit, materialLoader, decoder,
                requireContact = false,
            ).also { if (it == null && current()) signature.failed = true }
        }
        val measured = taken
        if (map == null || measured == null || !current()) return
        val shape = measured.copy(
            signature = signature,
            heights = map.heights,
            halfX = map.width * measured.unit / 2f,
            halfZ = map.depth * measured.unit / 2f,
        )
        bake(scope, patch, shape)
    }

    private suspend fun bake(scope: CoroutineScope, patch: Patch, shape: Shape) {
        // The object or the floor may have moved during readback.
        val ratio = carried(patch, shape)?.second ?: return
        val lift = patch.gap / (shape.unit * ratio)
        val (halfQuadX, halfQuadZ) = stageQuadHalfExtents(shape.halfX, shape.halfZ, shape.sizeY, shape.unit)
        val quadU = 2f * halfQuadX / shape.unit
        val quadV = 2f * halfQuadZ / shape.unit
        val bakedDark = dark
        val bitmap = withContext(Dispatchers.Default) {
            val pixels = stageSilhouettePixels(
                side = STAGE_GROUND_PIXELS, dark = bakedDark, heights = shape.heights,
                mapSide = ContactShadowHeightMap.SIZE,
                boxU = 2f * shape.halfX / shape.unit / quadU,
                boxV = 2f * shape.halfZ / shape.unit / quadV,
                quadU = quadU, quadV = quadV, lift = lift,
                heightRatio = shape.sizeY / shape.unit,
            )
            stageBitmap(pixels, STAGE_GROUND_PIXELS)
        }
        // A theme or lift change can rebake the picture on screen. Only a capture of the
        // current materials may replace it after the blur.
        if (shape !== patch.shape && shape.signature !== patch.signature) return
        if (destroyed || !patch.visible || !patch.capturable || patches.values.none { it === patch } ||
            carried(patch, shape) == null) return

        // A second picture of the same silhouette has exactly the same quad. An ellipse
        // needs to keep the size it had on the last frame, including the minimum width.
        val replacingEllipse = patch.shape == null
        val shortest = max(shape.halfX, shape.halfZ) * 0.25f
        fun oldScale(quad: Float, half: Float) =
            if (replacingEllipse) quad / (StageLook.glowReach * max(half, shortest)) else 1f
        patch.node.startFade(bitmap, oldScale(halfQuadX, shape.halfX), oldScale(halfQuadZ, shape.halfZ))
        patch.previousLift = patch.shape?.bakedLift
        shape.bakedLift = lift
        shape.bakedDark = bakedDark
        patch.shape = shape
        patch.fade = 0f
        requestRender()
        patch.fadeJob = scope.launch {
            val start = withFrameNanos { it }
            while (patch.fade < 1f) {
                val elapsed = withFrameNanos { it } - start
                patch.fade = stageShadowFade(elapsed)
                requestRender()
            }
            patch.previousLift = null
            patch.node.finishFade()
            patch.fadeJob = null
        }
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
        patch.fadeJob?.cancel()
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
            patch.visible && patch.fadeJob == null && !patch.needsBake() &&
                (!patch.capturable || patch.shape?.signature === patch.signature ||
                    (patch.signature.failed && patch.shape == null))
        }

    fun destroy() {
        live.remove(this)
        if (destroyed) return
        destroyed = true
        patches.values.forEach(::release)
        patches.clear()
        materialLoader.destroyMaterial(material)
        EngineDestroyQueue.of(engine).enqueueTexture(pool)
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
