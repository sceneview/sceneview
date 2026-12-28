package io.github.sceneview

import io.github.sceneview.math.Position
import io.github.sceneview.math.times
import io.github.sceneview.model.AnimationEnvelope
import io.github.sceneview.model.AnimationEnvelopes
import io.github.sceneview.model.RestPoseBounds
import io.github.sceneview.model.animationEnvelope
import io.github.sceneview.model.animationEnvelopeCovers
import io.github.sceneview.model.composedAnimationEnvelope
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import io.github.sceneview.node.SplatNode
import io.github.sceneview.splat.SplatBuffers

internal const val MAX_AUTO_FIT_CLIPS = 8
private const val AUTO_FIT_SAMPLES = 24

internal fun resolveAutoFitMode(
    qualifyingModels: Int,
    hasStaticContent: Boolean,
    requiresMeasuredPose: Boolean = false,
): FitMode = if (qualifyingModels > 0 && !hasStaticContent && !requiresMeasuredPose) {
    FitMode.Silhouette
} else {
    FitMode.Corners
}

internal fun qualifiesForAnimationEnvelope(renderableVisibility: List<Boolean>): Boolean =
    renderableVisibility.isNotEmpty() && renderableVisibility.all { it }

internal fun autoFitClips(
    playing: Collection<Int>,
    animationCount: Int,
    retainedClip: Int? = null,
    playbackPresent: Boolean = playing.isNotEmpty(),
    max: Int = MAX_AUTO_FIT_CLIPS,
): List<Int> {
    if (animationCount <= 0 || max <= 0) return emptyList()
    val retained = listOfNotNull(retainedClip)
    val source = when {
        // Multi-clip compositions are sampled separately. If only the last active clip
        // survives, it has overwritten all earlier channels.
        retainedClip != null && retainedClip == playing.lastOrNull() -> retained
        playing.isNotEmpty() -> playing
        // A paused entry writes no transforms. Keep the pose Filament actually displays instead
        // of selecting the paused clip merely because it is present in the public map.
        playbackPresent -> retained
        // Filament keeps the last applied transforms after playback stops. Move that clip to
        // the sampling tail so a capped idle fallback cannot discard the on-screen pose.
        else -> (0 until animationCount) - retained.toSet() + retained
    }
    // ModelNode applies clips in map iteration order, so later clips have the final say when
    // several clips target the same joints. Keep that tail when the sampling budget is capped.
    return source.filter { it in 0 until animationCount }.distinct().takeLast(max)
}

internal fun mergeEnvelopes(envelopes: List<AnimationEnvelope>): AnimationEnvelope? {
    if (envelopes.isEmpty()) return null
    val poses = mutableListOf<Aabb>()
    val restPoses = mutableSetOf<Aabb>()
    envelopes.forEach { envelope ->
        envelope.poseBounds.forEachIndexed { index, pose ->
            if (index != 0 || restPoses.add(pose)) poses += pose
        }
    }
    return AnimationEnvelope(poses.map { it.toBox() })
}

private fun Aabb.toBox() = com.google.android.filament.Box(
    center.x, center.y, center.z, halfExtent.x, halfExtent.y, halfExtent.z
)

internal data class AutoFraming(
    val fitMode: FitMode,
    val animationEnvelope: AnimationEnvelope?,
    val includeMeasuredPose: Boolean = false,
    val fitShape: Boolean = false,
    val hasSubject: Boolean = false,
)

internal data class AutoFramingPlayback(
    val modelIdentity: Int,
    val clips: List<Int>,
    val pausedClips: List<Int> = emptyList(),
    val retainedClip: Int? = null,
)

/** Cheap, stable invalidation key; unlike [resolveAutoFraming], this never samples clip poses. */
internal fun autoFramingPlaybackSignature(contentRoots: List<Node>): List<AutoFramingPlayback> =
    playbackSignatureOf(modelBranchesUnder(contentRoots))

/**
 * [autoFramingPlaybackSignature] for a pass that asks on every rendering tick (#5319).
 *
 * The signature is built before the framing gate's latch check, so it runs on every frame of a
 * settled scene too. Walking the whole tree there cost O(nodes × depth): every node's
 * [Node.isVisible] walks its ancestors, and a model's own glTF sub-nodes were visited with the
 * rest. The models under the roots are remembered instead, and found again only when the
 * hierarchy changed — [FrameDispatchEpoch] moves on every [Node.childNodes] write — or when
 * another set of roots is passed. Keep the branching points too, so one hidden parent can
 * prune a group of models. A scene without models does no visibility work.
 *
 * Main thread only, like the nodes it reads.
 */
internal class AutoFramingPlaybackTracker {
    private var roots: List<Node> = emptyList()
    private var epoch = 0
    private var branches: List<ModelBranch>? = null

    /** Includes both the root snapshot and the cached paths, for retention tests. */
    val hasCachedNodes: Boolean get() = roots.isNotEmpty() || !branches.isNullOrEmpty()

    fun clear() {
        roots = emptyList()
        branches = null
    }

    /** How many times the tree was walked; read by tests. */
    var scans = 0
        private set

    fun signature(contentRoots: List<Node>): List<AutoFramingPlayback> {
        // Read before the walk: a hierarchy change made during it is caught on the next call.
        val current = FrameDispatchEpoch.current
        val members = branches?.takeIf { current == epoch && sameRoots(contentRoots) }
            ?: modelBranchesUnder(contentRoots).also {
                branches = it
                roots = contentRoots.toList()
                epoch = current
                scans++
            }
        return playbackSignatureOf(members)
    }

    private fun sameRoots(contentRoots: List<Node>): Boolean =
        contentRoots.size == roots.size && contentRoots.indices.all { contentRoots[it] === roots[it] }
}

private class ModelBranch(val node: Node, val children: List<ModelBranch>)

/**
 * Keep models and forks leading to models, including hidden ones that may become visible
 * without a hierarchy change. Skip single-child paths: [Node.isVisible] checks ancestors.
 */
private fun modelBranchesUnder(contentRoots: List<Node>): List<ModelBranch> {
    fun visit(node: Node): ModelBranch? {
        val children = node.childNodes.mapNotNull(::visit)
        if (node !is ModelNode && children.size <= 1) return children.singleOrNull()
        return ModelBranch(node, children)
    }
    return contentRoots.mapNotNull(::visit)
}

private fun playbackSignatureOf(branches: List<ModelBranch>): List<AutoFramingPlayback> {
    if (branches.isEmpty()) return emptyList()
    // Allocate playback storage only when the first visible model is reached.
    var playback: MutableList<AutoFramingPlayback>? = null

    fun visit(branch: ModelBranch) {
        val node = branch.node
        if (!node.isVisible) return
        if (node is ModelNode) {
            val (active, paused) = node.playingAnimations.entries.partition { it.value.speed != 0f }
            val entries = playback ?: mutableListOf<AutoFramingPlayback>().also { playback = it }
            entries += AutoFramingPlayback(
                System.identityHashCode(node),
                active.map { it.key },
                paused.map { it.key },
                node.lastAppliedAnimationClip,
            )
        }
        for (i in branch.children.indices) visit(branch.children[i])
    }
    for (i in branches.indices) visit(branches[i])
    return playback ?: emptyList()
}

/** Main-thread walk: model metadata, renderable AABBs and world transforms reach Filament JNI. */
internal fun resolveAutoFraming(
    contentRoots: List<Node>,
    computeEnvelope: Boolean = true,
): AutoFraming {
    val qualifying = mutableListOf<ModelNode>()
    var hasStaticContent = false
    var hasSubject = false
    var hasMovingMesh = false

    fun visit(node: Node, skippedRenderables: Set<Node> = emptySet()) {
        if (!node.isVisible) return
        val qualifyingModel = (node as? ModelNode)?.takeIf {
            hasSubject = true
            runCatching {
                val skinned = it.skinCount > 0
                val animated = it.animationCount > 0
                if (skinned || animated) hasMovingMesh = true
                val data = if (animated) AnimationEnvelopes[it.model]?.data else null
                if (data != null && !data.isFullySkinned) hasStaticContent = true
                data != null && qualifiesForAnimationEnvelope(it.renderableNodes.map { node ->
                    node.isVisible
                })
            }.getOrElse {
                hasMovingMesh = true
                false
            }
        }
        // A qualifying model's own renderables are not classified again, but whatever an app
        // parents under them (geometry, another model) still is: it renders too.
        if (qualifyingModel != null) {
            qualifying += qualifyingModel
        } else if (node !in skippedRenderables && node.countedBox() != null) {
            hasStaticContent = true
            if (node is SplatNode) hasSubject = true
        }

        val ownedRenderables = qualifyingModel?.renderableNodes?.toHashSet() ?: skippedRenderables
        node.childNodes.forEach { visit(it, ownedRenderables) }
    }
    contentRoots.forEach { visit(it) }

    data class Selection(val node: ModelNode, val clips: List<Int>, val composed: Boolean)
    val selections = qualifying.map { modelNode ->
        val activeClips = modelNode.playingAnimations
            .filterValues { it.speed != 0f }
            .keys
        val retainedClips = modelNode.retainedAnimationClips
        val composed = retainedClips.size > 1
        val clips = if (composed) retainedClips else autoFitClips(
            activeClips,
            modelNode.animationCount,
            retainedClips.singleOrNull(),
            playbackPresent = modelNode.playingAnimations.isNotEmpty(),
        )
        Selection(modelNode, clips, composed)
    }
    val hasIncompleteCoverage = selections.any { !it.node.model.animationEnvelopeCovers(it.clips) }
    // Without an animated selection there is no envelope to supplement.
    val includeMeasuredPose = selections.isNotEmpty() &&
        (hasStaticContent || hasIncompleteCoverage)
    val mode = resolveAutoFitMode(
        qualifying.size,
        hasStaticContent,
        requiresMeasuredPose = hasIncompleteCoverage,
    )
    if (!computeEnvelope || selections.isEmpty()) {
        return AutoFraming(
            mode, null, includeMeasuredPose,
            fitShape = computeEnvelope && hasSubject && !hasMovingMesh,
            hasSubject = hasSubject,
        )
    }
    val envelopes = selections.mapNotNull { selection ->
        runCatching {
            // ModelNode's entity is `modelInstance.root` (`liveRoot()` in its constructor), the
            // same glTF asset root whose coordinates Model.animationEnvelope returns. Therefore
            // the root node's world transform takes those model-space boxes directly to world.
            val envelope = if (selection.composed) {
                selection.node.model.composedAnimationEnvelope(
                    selection.clips,
                    AUTO_FIT_SAMPLES,
                )
            } else {
                selection.node.model.animationEnvelope(selection.clips, AUTO_FIT_SAMPLES)
            }
            envelope.transformed(selection.node.worldTransform)
        }.getOrNull()
    }
    return AutoFraming(mode, mergeEnvelopes(envelopes), includeMeasuredPose, hasSubject = hasSubject)
}

/** Same visibility and exclusions as computeContentBounds. Never substitute a partial scene. */
internal fun framingPoints(roots: List<Node>): List<Position>? {
    val points = ArrayList<Position>()
    fun visit(node: Node): Boolean {
        if (!node.isVisible) return true
        val box = node.countedBox()
        if (box != null) {
            val world = node.worldTransform
            val shape = when {
                node is ModelNode.RenderableNode && node.hasModelGeometry -> RestPoseBounds.shape(node.model, box)
                node is SplatNode -> node.subjectShape(box)
                else -> null
            }
            if (shape != null) shape.appendTo(points, world)
            else for (corner in box.framingProbes(FitMode.Corners)) points += world * corner
            // Bound the fit too: many instances may share one small mesh.
            if (points.size > 4096) return false
        }
        return node.childNodes.all { visit(it) }
    }
    return points.takeIf { roots.all { visit(it) } && points.isNotEmpty() }
}

/** Use the same sample and outlier cut as the subject box. Small clouds keep their 3σ box. */
private fun SplatNode.subjectShape(box: Aabb): FramingShape? {
    val cloud = splatCloud
    if (cloud.count < SplatBuffers.MIN_TRIMMED_SPLATS) return null
    val samples = minOf(cloud.count, SplatBuffers.SUBJECT_SAMPLES)
    val low = box.min
    val high = box.max
    val shape = FramingShape(box)
    var found = false
    for (i in 0 until samples) {
        val at = (i.toLong() * cloud.count / samples).toInt() * 3
        val x = cloud.positions[at]
        val y = cloud.positions[at + 1]
        val z = cloud.positions[at + 2]
        if (x in low.x..high.x && y in low.y..high.y && z in low.z..high.z) {
            shape.add(x, y, z)
            found = true
        }
    }
    return shape.takeIf { found }
}
