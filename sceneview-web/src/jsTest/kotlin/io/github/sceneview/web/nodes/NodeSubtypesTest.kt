package io.github.sceneview.web.nodes

import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import io.github.sceneview.web.AssetResourceTracker
import io.github.sceneview.web.bindings.Entity
import io.github.sceneview.web.bindings.FilamentAsset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Unit tests for the #2024 slice-2 node subtypes ([ModelNode], [GeometryNode]
 * and its primitives) and the slice-2 [Node] hardening (the `isDestroyed`
 * transform-write guard, `adoptChildEntity`).
 *
 * Same recording-fake strategy as [NodeTest]: graph semantics are pure
 * Kotlin; the engine seam is asserted through the recorder. The
 * SceneView-side factories (`addModelNode`/`addCubeNode`/…) need the
 * Filament WASM module and are exercised in-browser by the web-demo
 * Playwright suite instead (the DSL now delegates to them, so every
 * existing `model{}`/`geometry{}` spec drives this path).
 */
class NodeSubtypesTest {

    private class RecordingBackend : NodeBackend {
        var transformWrites = 0
        var destroyCalls = 0
        val adopted = mutableListOf<Entity>()

        override fun setLocalTransform(transform: Transform) {
            transformWrites++
        }

        override fun setParent(parent: NodeBackend?) = Unit

        override fun adoptChildEntity(child: Entity) {
            adopted.add(child)
        }

        override fun destroy() {
            destroyCalls++
        }
    }

    private fun fakeEntity(id: Int): Entity = id.asDynamic().unsafeCast<Entity>()

    // --- isDestroyed transform-write guard (slice-1 review carry-over) ------

    @Test
    fun transformWriteAfterDestroyNeverReachesTheEngine() {
        val backend = RecordingBackend()
        val node = Node(backend)
        val writesBeforeDestroy = backend.transformWrites

        node.destroy()
        node.position = Position(1f, 2f, 3f)
        node.scale = io.github.sceneview.math.Scale(2f)

        assertEquals(
            writesBeforeDestroy, backend.transformWrites,
            "post-destroy transform writes must not reach the engine (freed entity)",
        )
        assertEquals(1, backend.destroyCalls)
    }

    @Test
    fun kotlinStateStillReadableAfterDestroy() {
        val node = Node(RecordingBackend())
        node.position = Position(1f, 0f, 0f)
        node.destroy()
        // The pure-Kotlin state survives (only the engine push is guarded).
        assertEquals(1f, node.position.x)
    }

    // --- adoptChildEntity ----------------------------------------------------

    @Test
    fun adoptChildEntityForwardsToTheBackend() {
        val backend = RecordingBackend()
        val node = Node(backend)
        val assetRoot = fakeEntity(7)

        node.adoptChildEntity(assetRoot)

        assertEquals(1, backend.adopted.size)
        assertSame(assetRoot, backend.adopted[0])
    }

    // --- Subtype contracts ----------------------------------------------------

    @Test
    fun modelNodeStartsWithNullAssetAndIsAGraphNode() {
        val model = ModelNode(RecordingBackend())
        assertNull(model.asset, "asset is null while the async load is in flight")

        // It participates in the hierarchy like any Node.
        val root = Node(RecordingBackend())
        model.parent = root
        assertSame(root, model.parent)
        assertTrue(root.childNodes.contains(model))
    }

    @Test
    fun geometryPrimitivesAreGeometryNodesAreNodes() {
        val cube: GeometryNode = CubeNode(RecordingBackend())
        val sphere: GeometryNode = SphereNode(RecordingBackend())
        val cylinder: GeometryNode = CylinderNode(RecordingBackend())
        val plane: GeometryNode = PlaneNode(RecordingBackend())

        for (node in listOf(cube, sphere, cylinder, plane)) {
            assertNull(node.asset)
            // Each is a real Node — transform state works.
            node.position = Position(0f, 1f, 0f)
            assertEquals(1f, node.position.y)
        }
    }

    @Test
    fun destroyingAnUnloadedModelNodeReleasesOnlyItsPivot() {
        val backend = RecordingBackend()
        val model = ModelNode(backend)
        model.adoptChildEntity(fakeEntity(9))

        model.destroy()

        // An empty node has no asset release hook; only its own pivot is freed.
        assertEquals(1, backend.destroyCalls)
        assertEquals(1, backend.adopted.size)
    }

    /** A JS binding stand-in that fails if centerOrigin reads a freed asset. */
    private class FakeAsset {
        var destroyed = false
        var boxReads = 0
        val handle = js("({})").unsafeCast<FilamentAsset>()

        init {
            handle.asDynamic().getBoundingBox = {
                check(!destroyed) { "getBoundingBox on a freed asset" }
                boxReads++
                js("({ min: [-1, -1, -1], max: [1, 1, 1] })")
            }
        }
    }

    @Test
    fun sameUrlNodesKeepIndependentAssetsAndDestroyOnlyTheirOwn() {
        val first = ModelNode(RecordingBackend())
        val second = ModelNode(RecordingBackend())
        val firstAsset = FakeAsset()
        val secondAsset = FakeAsset()
        val freed = mutableListOf<FilamentAsset>()
        val tracker = AssetResourceTracker<FilamentAsset> { asset ->
            freed += asset
            if (asset === firstAsset.handle) firstAsset.destroyed = true
            if (asset === secondAsset.handle) secondAsset.destroyed = true
        }
        // addModelNode uses the node itself as key, regardless of the fetched URL.
        first.onReleaseAsset = { tracker.release(first) }
        second.onReleaseAsset = { tracker.release(second) }
        tracker.replaceWith(first, firstAsset.handle)
        first.asset = firstAsset.handle
        tracker.replaceWith(second, secondAsset.handle)
        second.asset = secondAsset.handle

        assertTrue(freed.isEmpty(), "loading the second chair must keep the first alive")
        first.centerOrigin()
        second.centerOrigin()
        assertEquals(1, firstAsset.boxReads)
        assertEquals(1, secondAsset.boxReads)

        first.destroy()
        first.destroy()
        first.centerOrigin()
        assertNull(first.asset, "a destroyed node must expose no freed handle")
        assertEquals(1, firstAsset.boxReads, "centerOrigin must be inert after destroy")
        assertEquals(listOf(firstAsset.handle), freed)
        assertSame(secondAsset.handle, tracker.current(second))
        second.centerOrigin()
        assertEquals(2, secondAsset.boxReads, "the other chair stays usable")

        second.destroy()
        tracker.release()
        assertEquals(listOf(firstAsset.handle, secondAsset.handle), freed)
    }

    @Test
    fun parentDestroyReleasesAModelWhoseResourcesAreStillLoading() {
        val root = Node(RecordingBackend())
        val model = ModelNode(RecordingBackend()).apply { parent = root }
        val asset = FakeAsset()
        var releases = 0
        val tracker = AssetResourceTracker<FilamentAsset> { releases++; asset.destroyed = true }
        tracker.replaceWith(model, asset.handle)
        model.onReleaseAsset = { tracker.release(model) }
        assertNull(model.asset, "resources have not finished loading")

        root.destroy()
        tracker.release()
        assertTrue(asset.destroyed)
        assertNull(model.onReleaseAsset)
        assertEquals(1, releases, "pending assets must also be freed exactly once")
    }
}
