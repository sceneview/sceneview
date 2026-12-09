package io.github.sceneview.web

import io.github.sceneview.core.splat.SplatCloud
import kotlinx.browser.window
import kotlin.js.Promise
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/** Public entry points with recording Filament objects, without WASM or WebGL. */
class WebLifecycleTest {
    private var activeFixture: WebLifecycleFixture? = null

    private fun fixture() = WebLifecycleFixture().also { activeFixture = it }

    @AfterTest
    fun restoreGlobalsEvenIfAnAssertionFailedBeforeTheAsyncCleanup() {
        activeFixture?.restore()
        activeFixture = null
    }

    @Test
    fun destroyingParentRunsEveryChildDestructorIncludingSplatExactlyOnce() {
        val f = fixture()
        try {
            val parent = f.viewer.addNode()
            val child = f.sceneView.addCubeNode(parent = parent.node)
            val splat = f.sceneView.addSplatNode(
                SplatCloud(1, floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 1f, 1f),
                    floatArrayOf(0f, 0f, 0f, 1f), floatArrayOf(1f, 0f, 0f), floatArrayOf(1f)),
                parent = child,
            )
            assertEquals(2, f.visibleCount(), "cube mesh and splat batch registered")
            parent.destroy()
            parent.destroy()
            splat.destroy()
            child.destroy()
            assertTrue(parent.node.isDestroyed && child.isDestroyed && splat.isDestroyed)
            assertTrue(f.sceneView.sceneGraph.findAllNodes { true }.isEmpty())
            assertEquals(0, f.visibleCount())
            assertEquals(4, f.freed("Entity"), "parent, cube, splat pivot and batch freed once")
            assertEquals(5, f.freed("Texture"))
            assertEquals(1, f.freed("VertexBuffer"))
            assertEquals(1, f.freed("IndexBuffer"))
            assertEquals(1, f.freed("Material"))
            assertEquals(1, f.freed("MaterialInstance"))
        } finally {
            f.restore()
            activeFixture = null
        }
    }

    @Test
    fun staticCubeStopsSubmittingGpuFramesAndMovingItWakesTheRenderer(): Promise<Unit> {
        val f = fixture()
        f.native.progress = 1
        val cube = f.sceneView.addCubeNode()
        return cleanup(f, lifecycleTick().then {
            val originalRaf = window.asDynamic().requestAnimationFrame
            val originalCancel = window.asDynamic().cancelAnimationFrame
            var nextFrame: ((Double) -> Unit)? = null
            var time = 0.0
            fun tick() {
                time += 16.0
                nextFrame!!(time)
            }
            window.asDynamic().requestAnimationFrame = { callback: (Double) -> Unit ->
                nextFrame = callback
                1
            }
            window.asDynamic().cancelAnimationFrame = { _: Int -> Unit }
            try {
                assertEquals(1, f.visibleCount())
                f.sceneView.startRendering()
                repeat(RenderGate.SETTLE_FRAMES + 1) { tick() }
                val settled = f.native.submittedFrames.unsafeCast<Int>()
                assertEquals(RenderGate.SETTLE_FRAMES, settled)
                repeat(5) { tick() }
                assertEquals(settled, f.native.submittedFrames.unsafeCast<Int>())
                cube.position = io.github.sceneview.math.Position(1f, 0f, 0f)
                tick()
                assertEquals(settled + 1, f.native.submittedFrames.unsafeCast<Int>())
                repeat(RenderGate.SETTLE_FRAMES + 5) { tick() }
                assertEquals(settled + RenderGate.SETTLE_FRAMES, f.native.submittedFrames.unsafeCast<Int>())
            } finally {
                f.sceneView.stopRendering()
                window.asDynamic().requestAnimationFrame = originalRaf
                window.asDynamic().cancelAnimationFrame = originalCancel
            }
        })
    }

    @Test
    fun destroyingCubeRemovesOnlyItsMeshAndDefersReleaseUntilUploadStops(): Promise<Unit> {
        val f = fixture()
        val first = f.viewer.addCubeNode(1.0)
        val second = f.viewer.addCubeNode(2.0)
        assertEquals(2, f.visibleCount())
        first.destroy()
        first.destroy()
        assertEquals(1, f.visibleCount(), "the other cube stays in the scene")
        assertNull((first.node as io.github.sceneview.web.nodes.GeometryNode).asset)
        assertEquals(0, f.freed("asset"), "upload still owns the native asset")
        f.native.progress = 1
        return cleanup(f, lifecycleTick().then {
            assertEquals(1, f.freed("asset"), "removed cube freed after its loader stops")
            second.destroy()
            assertEquals(0, f.visibleCount())
            assertEquals(2, f.freed("asset"))
        })
    }

    @Test
    fun failedGeometryUploadReleasesMeshAndClearsTheNodeAsset(): Promise<Unit> {
        val f = fixture()
        f.native.resourceFails = true
        val cube = f.viewer.addCubeNode(1.0)
        return cleanup(f, lifecycleTick().then {
            assertEquals(0, f.visibleCount())
            assertEquals(1, f.freed("asset"))
            assertNull((cube.node as io.github.sceneview.web.nodes.GeometryNode).asset)
            cube.setVisible(true)
            cube.destroy()
            assertEquals(0, f.visibleCount())
            assertEquals(1, f.freed("asset"))
        })
    }

    @Test
    fun loadModelAndAddModelNodeRejectOn404(): Promise<Unit> = failedPublicLoads(404, false)

    @Test
    fun loadModelAndAddModelNodeRejectOnInvalidGlb(): Promise<Unit> = failedPublicLoads(200, true)

    private fun failedPublicLoads(status: Int, invalidGlb: Boolean): Promise<Unit> {
        val f = fixture()
        f.respond(status)
        f.native.parseFails = invalidGlb
        return cleanup(f, Promise.all(arrayOf(
            rejection(f.viewer.loadModel("https://example.test/flat.glb")),
            rejection(f.viewer.addModelNode("https://example.test/node.glb")),
        )).then {
            assertEquals(0, f.visibleCount())
            if (status == 404) assertEquals(0, f.native.assets.length.unsafeCast<Int>())
        })
    }

    @Test
    fun bothPublicPromisesRejectOnResourceDecodeFailure(): Promise<Unit> {
        val f = fixture()
        f.respond()
        f.native.resourceFails = true
        return cleanup(f, Promise.all(arrayOf(
            rejection(f.viewer.loadModel("https://example.test/flat.glb")),
            rejection(f.viewer.addModelNode("https://example.test/node.glb")),
        )).then {
            assertEquals(0, f.visibleCount())
            assertEquals(2, f.freed("asset"))
        })
    }

    @Test
    fun successfulSameUrlModelNodesKeepIndependentAssets(): Promise<Unit> {
        val f = fixture()
        f.respond()
        f.native.progress = 1
        return cleanup(f, Promise.all(arrayOf(
            f.viewer.addModelNode("https://example.test/chair.glb"),
            f.viewer.addModelNode("https://example.test/chair.glb"),
        )).then { handles ->
            assertTrue(handles[0] !== handles[1])
            assertEquals(2, f.visibleCount())
            handles[0].destroy()
            assertEquals(1, f.visibleCount())
            assertEquals(1, f.freed("asset"))
            handles[1].destroy()
            assertEquals(0, f.visibleCount())
            assertEquals(2, f.freed("asset"))
        })
    }

    @Test
    fun pendingPublicPromisesRejectImmediatelyOnViewerDisposal(): Promise<Unit> {
        val f = fixture()
        window.asDynamic().fetch = { _: dynamic -> Promise<dynamic> { _, _ -> } }
        val flat = rejection(f.viewer.loadModel("https://example.test/flat.glb"))
        val node = rejection(f.viewer.addModelNode("https://example.test/node.glb"))
        f.viewer.dispose()
        return cleanup(f, Promise.all(arrayOf(flat, node)).then { Unit })
    }

    @Test
    fun destroyingPendingModelNodeRejectsAndLateFetchCannotCreateAnAsset(): Promise<Unit> {
        val f = fixture()
        var deliver: (() -> Unit)? = null
        window.asDynamic().fetch = { _: dynamic ->
            Promise<dynamic> { resolve, _ ->
                deliver = {
                    val response: dynamic = js("({ok: true})")
                    response.arrayBuffer = { -> Promise.resolve<dynamic>(js("new ArrayBuffer(16)")) }
                    resolve(response)
                }
            }
        }
        val result = rejection(f.viewer.addModelNode("https://example.test/node.glb"))
        val pending = f.sceneView.sceneGraph.findNode { true } as io.github.sceneview.web.nodes.Node
        pending.destroy()
        return cleanup(f, result.then {
            deliver!!()
            lifecycleTick()
        }.then {
            assertEquals(0, f.native.assets.length.unsafeCast<Int>())
            assertEquals(0, f.visibleCount())
        })
    }

    @Test
    fun replacementRejectsOldDirectLoadAndNewLoadResolves(): Promise<Unit> {
        val f = fixture()
        window.asDynamic().fetch = { _: dynamic -> Promise<dynamic> { _, _ -> } }
        val old = rejection(f.viewer.loadModel("https://example.test/model.glb"))
        f.respond()
        f.native.progress = 1
        val current = f.viewer.loadModel("https://example.test/model.glb")
        return cleanup(f, Promise.all(arrayOf(old, current.then {
            assertEquals("https://example.test/model.glb", it)
        })).then { Unit })
    }

    /** A pending promise must fail the test, instead of hanging until Karma's timeout. */
    private fun <T> rejection(promise: Promise<T>): Promise<Unit> {
        val rejected = promise.then(
            onFulfilled = { fail("load unexpectedly resolved") },
            onRejected = { error -> assertTrue(error.message?.isNotEmpty() == true) },
        )
        val timeout = Promise<Unit> { _, reject ->
            window.setTimeout({ reject(Throwable("public load promise stayed pending")) }, 1000)
        }
        return Promise.race(arrayOf(rejected, timeout))
    }

    private fun cleanup(f: WebLifecycleFixture, result: Promise<Unit>): Promise<Unit> = result.then(
        onFulfilled = { f.restore(); activeFixture = null },
        onRejected = { error -> f.restore(); activeFixture = null; throw error },
    )
}
