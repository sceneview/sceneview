package io.github.sceneview

import com.google.android.filament.Engine
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The automatic-framing playback key is built on every rendering tick, latched or not (#5319).
 *
 * Real [Node]s and [ModelNode]s over a Filament without JNI (Robolectric). The count is the number
 * of [Node.isVisible] reads, the work a whole-tree walk did: each read walks the node's ancestors,
 * so a 1,000-node chain cost 500,500 of them per frame, with nothing to report.
 */
@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.google.android.filament"])
class AutoFramingPlaybackTrackerTest {

    private val engine: Engine = FilamentWithoutJni.engine()
    private var nextEntity = 1
    private var visibilityReads = 0

    private inner class CountingNode : Node(engine, nextEntity++) {
        override var isVisible: Boolean
            get() {
                visibilityReads++
                return super.isVisible
            }
            set(value) {
                super.isVisible = value
            }
    }

    /** [length] nodes, each the parent of the next: the root first, the deepest last. */
    private fun chain(length: Int): List<Node> {
        val nodes = mutableListOf<Node>()
        repeat(length) { nodes += CountingNode().apply { parent = nodes.lastOrNull() } }
        return nodes
    }

    private fun model() = ModelNode(FilamentWithoutJni.modelInstance(engine), autoAnimate = false)

    @Test
    fun `reset, empty roots and explicit fit each release the cached roots and models`() {
        val camera = CameraNode(engine, nextEntity++)
        val root = CountingNode().apply { childNodes = setOf(model()) }
        val roots = listOf(root)
        val state = SceneAutoFitState()

        fun populate() {
            state.maybeFit(camera, roots)
            assertTrue(state.playbackTracker.hasCachedNodes)
        }

        populate()
        state.reset() // SceneView also calls this when auto-fit is disabled.
        assertFalse(state.playbackTracker.hasCachedNodes)

        populate()
        state.maybeFit(camera, emptyList())
        assertFalse(state.playbackTracker.hasCachedNodes)
        assertFalse(state.isFramingPending)

        populate()
        state.maybeFit(camera, roots, fitMode = FitMode.Corners)
        assertFalse(state.playbackTracker.hasCachedNodes)
    }

    @Test
    fun `a settled hidden group costs one visibility read per frame regardless of model count`() {
        val models = List(128) { model() }
        val group = CountingNode().apply { childNodes = models.toSet() }
        val roots = listOf(group)
        val tracker = AutoFramingPlaybackTracker()
        assertEquals(models.size, tracker.signature(roots).size)

        group.isVisible = false
        visibilityReads = 0
        repeat(10) {
            assertSame(emptyList<AutoFramingPlayback>(), tracker.signature(roots))
        }
        assertEquals(10, visibilityReads)

        group.isVisible = true
        assertEquals(
            models.map { System.identityHashCode(it) },
            tracker.signature(roots).map { it.modelIdentity },
        )
        assertEquals(1, tracker.scans)
    }

    @Test
    fun `a settled tree without models is not walked again`() {
        val roots = listOf(chain(1_000).first())
        val tracker = AutoFramingPlaybackTracker()
        tracker.signature(roots)
        visibilityReads = 0

        repeat(10) { assertTrue(tracker.signature(roots).isEmpty()) }

        // The whole-tree walk read every node's visibility on each of these frames: 5,005,000.
        assertEquals(0, visibilityReads)
        assertEquals(1, tracker.scans)
    }

    @Test
    fun `a remembered model is read once per frame, not the rest of the tree`() {
        val nodes = chain(1_000)
        val roots = listOf(nodes.first())
        val model = model().apply { parent = nodes[1] }
        val tracker = AutoFramingPlaybackTracker()
        tracker.signature(roots)
        visibilityReads = 0

        val playback = tracker.signature(roots)

        assertEquals(listOf(System.identityHashCode(model)), playback.map { it.modelIdentity })
        // One visibility read for the model, which asks its two ancestors.
        assertEquals(2, visibilityReads)
        assertEquals(1, tracker.scans)
    }

    @Test
    fun `the remembered signature follows playback, visibility and the hierarchy`() {
        val nodes = chain(20)
        val roots = listOf(nodes.first())
        val first = model().apply { parent = nodes.last() }
        val tracker = AutoFramingPlaybackTracker()
        assertEquals(autoFramingPlaybackSignature(roots), tracker.signature(roots))

        // Playback: read on every call. A speed written into an entry reports nothing at all.
        first.playingAnimations[1] = ModelNode.PlayingAnimation(speed = 0f)
        assertEquals(listOf(1), tracker.signature(roots).single().pausedClips)
        val scans = tracker.scans
        first.playingAnimations[1]?.speed = 1f
        assertEquals(listOf(1), tracker.signature(roots).single().clips)

        // Visibility: a hidden ancestor hides the model, without a walk.
        nodes[5].isVisible = false
        assertTrue(tracker.signature(roots).isEmpty())
        nodes[5].isVisible = true
        assertEquals(1, tracker.signature(roots).size)
        assertEquals(scans, tracker.scans)

        // Hierarchy: a model attached later is found, in the order a full walk finds it.
        val second = model().apply { parent = nodes[3] }
        val signature = tracker.signature(roots)
        assertEquals(autoFramingPlaybackSignature(roots), signature)
        assertEquals(
            listOf(System.identityHashCode(first), System.identityHashCode(second)),
            signature.map { it.modelIdentity },
        )
        assertEquals(scans + 1, tracker.scans)

        // And one that leaves is forgotten.
        first.parent = null
        assertEquals(listOf(System.identityHashCode(second)), tracker.signature(roots).map { it.modelIdentity })

        // Other roots are walked afresh.
        assertEquals(listOf(System.identityHashCode(first)), tracker.signature(listOf(first)).map { it.modelIdentity })
    }
}
