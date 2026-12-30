package io.github.sceneview

import androidx.annotation.RestrictTo
import io.github.sceneview.node.GroundFit
import io.github.sceneview.node.GeometryNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import io.github.sceneview.node.ShadowGroundNode
import io.github.sceneview.node.SplatNode
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Hands a frame to the nodes of one scene that have something to do with it, without walking the
 * scene's tree on every frame (#4451).
 *
 * The render loop used to call `roots.forEach { it.onFrame(frameTimeNanos) }`, and [Node.onFrame]
 * recurses into every child: one virtual call, one time-step computation and one child iteration
 * per node and per rendered frame, for a tree where most nodes have no per-frame work at all.
 *
 * ### A plan, replayed until the tree changes
 *
 * That walk is still done — once, by [dispatch], and its outcome is kept as a **plan**: the steps
 * the recursive walk would have run, in the order it would have run them, with every node that
 * has nothing to do left out. The plan is replayed on the following frames for as long as it is
 * known to be current, and rebuilt by a new walk when it is not.
 *
 * "Known to be current" is one number, [FrameDispatchEpoch]: every write that can change what a
 * walk would find — a `childNodes` field, an `onFrame` or `internalOnFrame` slot set or cleared, a
 * node type's own work declared or withdrawn (`Node.hasOwnFrameWork`), a smooth transform started
 * or finished — bumps it. A plan remembers the epoch it was built under
 * and is thrown away on any other value. Nothing here records which node belongs to which scene,
 * so there is no bookkeeping to get wrong: a change anywhere invalidates every plan, which costs
 * the walk the loop used to do on every frame, and never a missed tick.
 *
 * ### The three kinds of step, and why the order is the walk's own
 *
 * [Node.onFrame] does, for a node `n`: its smooth transform, then its children, then its
 * `internalOnFrame` hook, its `onFrame` callback and its type's own work (`Node.onOwnFrame`). So a child reads a parent that has already
 * glided, and a parent's callback reads children that have already ticked. The plan keeps exactly
 * that: [FRAME_STEP_SMOOTH] for `n` where the walk enters it, [FRAME_STEP_CALLBACKS] for `n`
 * where the walk leaves it, and its children's steps in between, in `childNodes` order.
 *
 * ### Classes that override `onFrame`
 *
 * `Node.onFrame` is public and `open`. A class that overrides it — a node type of an app — may
 * do anything there, and reaches its own children through `super.onFrame`. Nothing can be assumed about it, so such a node is a single
 * [FRAME_STEP_OVERRIDE] step: its `onFrame` is called on every frame, in full, and the plan
 * does not look underneath it. The whole subtree below it is ticked by the unchanged recursive
 * [Node.onFrame], exactly as before. Whether a class overrides the method is read once per class,
 * by reflection ([overridesOnFrame]); any doubt answers "it does".
 *
 * No node type of the library is one of those any more. `ModelNode` and `SplatNode` were: they
 * now declare their per-frame work with `Node.hasOwnFrameWork`, which the plan reads like a
 * callback, so a model at rest has no step at all and the nodes of its glTF are planned one by
 * one like any other. Both keep an `onFrame` override that only calls `super` — removing a
 * public method is a change of the binary API — and [overridesOnFrame] knows the two by name.
 *
 * ### A change made while a frame is being handed out
 *
 * A callback may attach, detach or destroy nodes, or set another node's callback. The steps left
 * in the plan then belong to a tree that has moved on. They are still run, so that no node which
 * was due a tick loses it, except for a node that has since been taken out of its parent (which
 * is also what destroying it does). That is a difference from the recursive walk for one case:
 * the walk iterated the list of children it had read on entering the parent, so a *sibling*
 * detached or destroyed by an earlier sibling's callback was still ticked on that frame, one last
 * time; it no longer is. A node that *gained* per-frame work during the frame — a
 * callback set on it, a glide started, or the node itself attached — gets its first tick on the
 * next one, when the plan is rebuilt. The recursive walk gave that first tick on the same frame
 * when the node happened to come later in the walk, and on the next one otherwise.
 *
 * Plumbing shared with `arsceneview`, not API: do not call it from an app. Main thread only, as
 * `Node.onFrame` is.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
class SceneFrameDispatch {
    private var planRoots: List<Node>? = null
    private var planEpoch = 0
    private val grounds = mutableListOf<GroundFit>()
    private val splats = mutableListOf<SplatNode>()

    /** The plan: one `kind to node` pair per step. Replaced as a whole, never edited. */
    private var steps: List<Pair<Byte, Node>> = emptyList()

    /** Set while [dispatch] runs, so a re-entrant call falls back to the plain walk. */
    private var dispatching = false
    private val roundShapes = RoundShapeDetail()

    /**
     * Same effect as `roots.forEach { it.onFrame(frameTimeNanos) }`, at the cost of the nodes
     * that have per-frame work instead of the cost of the tree.
     *
     * [roots] is compared **by identity** with the list the plan was built from: the caller must
     * hand a new list instance whenever the set of roots changes, as both scene loops do (they
     * publish a fresh `toList()` snapshot per change). A list mutated in place is not noticed: a
     * root added to it gets no tick until some other write bumps [FrameDispatchEpoch]. Comparing
     * the contents on every frame would be the per-node cost this class exists to remove.
     */
    fun dispatch(roots: List<Node>, frameTimeNanos: Long) {
        if (dispatching) {
            // A callback that pumps the scene from inside a frame: nothing to optimise, and the
            // plan being replayed must not be rebuilt under its own iteration.
            roots.forEach { it.onFrame(frameTimeNanos) }
            return
        }
        val epoch = FrameDispatchEpoch.current
        if (planRoots !== roots || planEpoch != epoch) build(roots, epoch)
        dispatching = true
        try {
            replay(roots, epoch, frameTimeNanos)
            roundShapes.update()
            // Measure after every caster has moved, even when ShadowGround() was declared first.
            for (index in grounds.indices) {
                val fit = grounds[index]
                if (fit.ground.isDestroyed) continue
                if (FrameDispatchEpoch.current == epoch || isStillInTree(fit.ground, roots)) fit.update()
            }
        } finally {
            dispatching = false
        }
    }

    /** Recheck only the clouds after framing or orbit places the camera for this frame. */
    internal fun onCameraPlaced() {
        for (index in splats.indices) splats[index].fitReach()
    }

    /** Lets go of every node. A node kept alive by its owner must not be kept by its old scene. */
    fun clear() {
        planRoots = null
        steps = emptyList()
        grounds.clear()
        splats.clear()
        roundShapes.clear()
    }

    /** Number of steps a frame costs right now. Exposed for the cost tests. */
    internal val stepCount: Int get() = steps.size

    /** Only asked during adaptive gestures. A scan already has a step for its camera and sort. */
    internal fun hasAdaptiveScan(): Boolean {
        for (index in steps.indices) {
            val node = steps[index].second
            if (node is SplatNode && node.adaptsDetail && node.splatCount > 0 && node.isVisible) return true
        }
        return false
    }

    /** The current plan. Exposed so tests can check the order. */
    internal fun steps(): List<Pair<Byte, Node>> = steps

    /** How many times the tree was walked. Exposed so tests can check an idle tree is not. */
    internal var buildCount = 0
        private set

    /** Builds the plan for [roots] without ticking anything. Exposed for the order test. */
    internal fun planOnly(roots: List<Node>) = build(roots, FrameDispatchEpoch.current)

    private fun replay(roots: List<Node>, epoch: Int, frameTimeNanos: Long) {
        // A local: a re-entrant `clear()` swaps the field, not what this frame reads.
        val steps = steps
        var stale = false
        for (index in steps.indices) {
            val (kind, node) = steps[index]
            // Once the tree has changed under this frame, a node that left it is not ticked.
            // The walk would not have reached it either when its parent was entered after the
            // change; it did still tick a sibling removed while their parent was being iterated.
            if (stale && !isStillInTree(node, roots)) continue
            when (kind) {
                FRAME_STEP_OVERRIDE -> node.onFrame(frameTimeNanos)
                FRAME_STEP_SMOOTH -> node.advanceSmoothTransform(frameTimeNanos)
                else -> node.invokeFrameCallbacks(frameTimeNanos)
            }
            if (!stale && FrameDispatchEpoch.current != epoch) stale = true
        }
    }

    /**
     * A planned node is a root or hangs under a planned parent. Without a parent it is either
     * still a root — and a root stays one for the whole frame — or it was detached since.
     * Only asked on a frame whose tree changed mid-way, so the scan of [roots] is not a cost.
     */
    private fun isStillInTree(node: Node, roots: List<Node>): Boolean =
        node.parent != null || roots.any { it === node }

    private fun build(roots: List<Node>, epoch: Int) {
        grounds.clear()
        splats.clear()
        roundShapes.clear()
        steps = buildList { roots.forEach { plan(it, roots) } }
        planRoots = roots
        planEpoch = epoch
        buildCount++
    }

    private fun MutableList<Pair<Byte, Node>>.plan(node: Node, roots: List<Node>) {
        if (node is ShadowGroundNode && node.automatic) grounds.add(GroundFit(node, roots))
        if (node is SplatNode) splats.add(node)
        if (node.overridesOnFrame) {
            add(FRAME_STEP_OVERRIDE to node)
            return
        }
        if (node is GeometryNode && node.adaptiveDetail) roundShapes.add(node)
        if (node.hasSmoothTransform) add(FRAME_STEP_SMOOTH to node)
        node.childNodes.forEach { plan(it, roots) }
        if (node.hasFrameCallbacks) add(FRAME_STEP_CALLBACKS to node)
    }
}

/** The node's class overrides `onFrame`: call it, in full; it ticks its own subtree. */
internal const val FRAME_STEP_OVERRIDE: Byte = 0

/** The node has a smooth-transform target: advance it. Where the walk enters the node. */
internal const val FRAME_STEP_SMOOTH: Byte = 1

/**
 * The node has an `internalOnFrame` hook, an `onFrame` callback or work of its own type
 * (`Node.hasOwnFrameWork`). Where the walk leaves it.
 */
internal const val FRAME_STEP_CALLBACKS: Byte = 2

/**
 * Bumped by every write that can change what a walk of a node tree finds to do on a frame: see
 * [SceneFrameDispatch]. One counter for the process rather than one per scene — a node does not
 * know which scenes hold it, and a spurious rebuild costs one walk.
 */
internal object FrameDispatchEpoch {
    private val epoch = AtomicInteger()

    val current: Int get() = epoch.get()

    fun bump() {
        epoch.incrementAndGet()
    }
}

private val onFrameOverrides = ConcurrentHashMap<Class<*>, Boolean>()

/** [overridesOnFrame], remembered per class: the reflection runs once for each node type. */
internal fun overridesOnFrameCached(type: Class<*>): Boolean =
    onFrameOverrides[type] ?: overridesOnFrame(type).also { onFrameOverrides[type] = it }

/**
 * True when [type] — a [Node] subclass — overrides the public `onFrame(Long)` instead of
 * inheriting [Node]'s.
 *
 * The method is public and `open`, so an app's node type may override it with anything, and an
 * override is the one thing the plan cannot see into: it is called every frame, in full. Only the
 * class can tell the two apart, hence the reflection — once per class, never per node or per
 * frame.
 *
 * Any doubt answers `true`. A shrinker that renamed the method makes the lookup fail, and failing
 * means "tick the node the old way", which is slower and never wrong.
 */
internal fun overridesOnFrame(type: Class<*>): Boolean = try {
    type.getMethod(ON_FRAME_METHOD, Long::class.javaPrimitiveType).declaringClass !in
        inheritedOnFrameOwners
} catch (_: ReflectiveOperationException) {
    true
} catch (_: LinkageError) {
    true
} catch (_: SecurityException) {
    true
}

private const val ON_FRAME_METHOD = "onFrame"

/**
 * The classes whose `onFrame` is [Node]'s own behaviour: [Node], and the two library types that
 * still declare the method for binary compatibility and do nothing in it but call `super`. A
 * class that inherits the method from one of them has not overridden it.
 *
 * Adding a class here is a promise that its `onFrame` is `super.onFrame(frameTimeNanos)` and
 * nothing else — the plan stops calling it. `LibraryOnFrameOverridesContractTest` holds every
 * class of this set to that promise, by reading the compiled body of the method.
 */
internal val inheritedOnFrameOwners: Set<Class<*>> =
    setOf(Node::class.java, ModelNode::class.java, SplatNode::class.java)
