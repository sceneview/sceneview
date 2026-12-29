package io.github.sceneview.web

import io.github.sceneview.collision.Ray
import io.github.sceneview.collision.Vector3
import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Transform
import io.github.sceneview.math.times
import io.github.sceneview.math.toTransform
import io.github.sceneview.web.nodes.GeometryConfig
import io.github.sceneview.web.nodes.Node
import io.github.sceneview.web.nodes.centerOrigin
import io.github.sceneview.web.splat.SplatWebBuffers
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

    private fun singleSplat() = SplatCloud(
        1, floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 1f, 1f),
        floatArrayOf(0f, 0f, 0f, 1f), floatArrayOf(1f, 0f, 0f), floatArrayOf(1f),
    )

    @AfterTest
    fun restoreGlobalsEvenIfAnAssertionFailedBeforeTheAsyncCleanup() {
        activeFixture?.restore()
        activeFixture = null
    }

    private fun respondWithSplat() {
        window.asDynamic().fetch = { _: dynamic ->
            val response: dynamic = js("({ok: true})")
            val data = js("new Uint8Array(32)")
            js("new Float32Array(data.buffer).set([1, -2, 3, 0.25, 0.5, 1])")
            data.set(arrayOf(255, 0, 0, 255, 255, 128, 128, 128), 24)
            response.arrayBuffer = { -> Promise.resolve<dynamic>(data.buffer) }
            Promise.resolve<dynamic>(response)
        }
    }

    @Test
    fun aSplatUrlPassesTheNameThroughToTheHeaderlessDecoder(): Promise<Unit> {
        val f = fixture()
        respondWithSplat()
        return cleanup(f, f.viewer.addSplatNode("/scan.SPLAT?x=1#view").then { handle ->
            val cloud = (handle.node as io.github.sceneview.web.nodes.SplatNode).splatCloud
            assertEquals(1, cloud.count)
            assertEquals(-2f, cloud.positions[1])
            assertEquals(1, f.visibleCount())
            handle.destroy()
        })
    }

    @Test
    fun aQueryOrFragmentCannotIdentifyARelativeUrlAsSplat(): Promise<Unit> {
        val f = fixture()
        respondWithSplat()
        return cleanup(f, Promise.all(arrayOf(
            rejection(f.viewer.addSplatNode("scan?next=.splat")),
            rejection(f.viewer.addSplatNode("scan#.splat")),
        )).then { assertEquals(0, f.visibleCount()) })
    }

    @Test
    fun oversizedSplatIsRefusedBeforeDecodingAnyRecords(): Promise<Unit> {
        val f = fixture()
        val count = SplatWebBuffers.MAX_SPLATS + 1
        // Report the large response size without allocating 512 MiB. If decoding starts,
        // the one record actually backing the view would fail with an invalid scale instead.
        val buffer = js("new ArrayBuffer(32)")
        val descriptor = js("({})")
        descriptor.value = count * 32
        js("Object").defineProperty(buffer, "byteLength", descriptor)
        window.asDynamic().fetch = { _: dynamic ->
            val response: dynamic = js("({ok: true})")
            response.arrayBuffer = { -> Promise.resolve<dynamic>(buffer) }
            Promise.resolve<dynamic>(response)
        }
        return cleanup(f, f.viewer.addSplatNode("/huge.SPLAT?file=.ply#view").then(
            onFulfilled = { fail("oversized cloud was accepted") },
            onRejected = { error ->
                assertTrue("2^24" in error.message.orEmpty(), error.message)
                assertTrue(count.toString() in error.message.orEmpty())
                assertEquals(0, f.visibleCount())
            },
        ))
    }

    @Test
    fun disposingViewerRejectsPendingSplatEvenIfFetchNeverCompletes(): Promise<Unit> {
        val f = fixture()
        window.asDynamic().fetch = { _: dynamic -> Promise<dynamic> { _, _ -> } }
        val result = rejection(f.viewer.addSplatNode("/pending.splat"))
        f.viewer.dispose()
        return cleanup(f, result)
    }

    @Test
    fun disposingViewerRejectsSplatAndIgnoresLateResponse(): Promise<Unit> {
        val f = fixture()
        f.respond()
        val result = rejection(f.viewer.addSplatNode("/late.splat"))
        f.viewer.dispose()
        return cleanup(f, result.then { lifecycleTick() }.then {
            assertEquals(0, f.visibleCount())
        })
    }

    @Test
    fun missingSplatReportsTheResourceAndHttpStatusBeforeParsing(): Promise<Unit> {
        val f = fixture()
        f.respond(404)
        return cleanup(f, f.viewer.addSplatNode("/missing.splat").then(
            onFulfilled = { fail("missing file was accepted") },
            onRejected = { error ->
                assertTrue("Failed to fetch splat (HTTP 404)" in error.message.orEmpty(), error.message)
                assertEquals(0, f.visibleCount())
            },
        ))
    }

    @Test
    fun aPartialSplatRecordRejectsWithoutCreatingARenderable(): Promise<Unit> {
        val f = fixture()
        f.respond() // 16 bytes
        return cleanup(f, rejection(f.viewer.addSplatNode("/broken.splat")).then {
            assertEquals(0, f.visibleCount())
        })
    }

    @Test
    fun destroyingParentRunsEveryChildDestructorIncludingSplatExactlyOnce() {
        val f = fixture()
        try {
            val parent = f.viewer.addNode()
            val child = f.sceneView.addCubeNode(parent = parent.node)
            val splat = f.sceneView.addSplatNode(singleSplat(), parent = child)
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
            f.withRenderLoop { tick ->
                assertEquals(1, f.visibleCount())
                repeat(RenderGate.SETTLE_FRAMES + 1) { tick() }
                val settled = f.submittedFrames
                assertEquals(RenderGate.SETTLE_FRAMES, settled)
                repeat(5) { tick() }
                assertEquals(settled, f.submittedFrames)
                cube.position = io.github.sceneview.math.Position(1f, 0f, 0f)
                tick()
                assertEquals(settled + 1, f.submittedFrames)
                repeat(RenderGate.SETTLE_FRAMES + 5) { tick() }
                assertEquals(settled + RenderGate.SETTLE_FRAMES, f.submittedFrames)
            }
        })
    }

    @Test
    fun movingAnUnregisteredAncestorRepaintsItsVisibleCube(): Promise<Unit> {
        val f = fixture()
        f.native.progress = 1
        val pivot = Node(f.sceneView.engine)
        val group = Node(f.sceneView.engine)
        group.parent = pivot
        val cube = f.sceneView.addCubeNode(parent = group)
        return cleanup(f, lifecycleTick().then {
            try {
                f.withRenderLoop { tick ->
                    assertEquals(1, f.visibleCount())
                    repeat(RenderGate.SETTLE_FRAMES) { tick() }
                    val settled = f.submittedFrames
                    tick()
                    assertEquals(settled, f.submittedFrames)
                    pivot.position = Position(2f, 0f, 0f)
                    tick()
                    assertEquals(2f, cube.worldPosition.x)
                    assertEquals(settled + 1, f.submittedFrames)
                    repeat(RenderGate.SETTLE_FRAMES) { tick() }
                    assertEquals(settled + RenderGate.SETTLE_FRAMES, f.submittedFrames)
                    group.parent = null
                    tick()
                    assertEquals(0f, cube.worldPosition.x)
                    assertEquals(settled + RenderGate.SETTLE_FRAMES + 1, f.submittedFrames)
                }
            } finally {
                group.destroy()
                pivot.destroy()
            }
        })
    }

    @Test
    fun movingAVisibleCubeAfterGraphRemovalWakesTheRenderer(): Promise<Unit> {
        val f = fixture()
        f.native.progress = 1
        val cube = f.sceneView.addCubeNode()
        return cleanup(f, lifecycleTick().then {
            f.sceneView.removeNode(cube)
            try {
                assertTrue(f.sceneView.sceneGraph.rootNodes.isEmpty())
                assertEquals(1, f.visibleCount())
                f.withRenderLoop { tick ->
                    repeat(RenderGate.SETTLE_FRAMES) { tick() }
                    val settled = f.submittedFrames
                    tick()
                    assertEquals(settled, f.submittedFrames)
                    cube.position = io.github.sceneview.math.Position(2f, 0f, 0f)
                    tick()
                    assertEquals(2.0, f.native.assets[0].getRoot().parent.translationX.unsafeCast<Double>())
                    assertEquals(settled + 1, f.submittedFrames)
                }
            } finally {
                cube.destroy()
            }
        })
    }

    @Test
    fun resumingAfterOneSecondOffscreenKeepsFullSplatDetail() {
        val f = fixture()
        val manager = f.native.engine.getRenderableManager()
        manager.getInstance = { entity: dynamic -> entity }
        manager.setLayerMask = { _: dynamic, _: Int, _: Int -> Unit }
        val count = 30_000
        val splat = f.sceneView.addSplatNode(SplatCloud(
            count, FloatArray(count * 3), FloatArray(count * 3) { 1f },
            FloatArray(count * 4) { 0.5f }, FloatArray(count * 3) { 1f }, FloatArray(count) { 1f },
        ))
        splat.cameraPositionProvider = null
        splat.isInViewProvider = null
        splat.glContext = null // Measure tick to tick, independent of the test browser's GPU.
        val clock = window.performance.asDynamic()
        val originalNow = clock.now
        var now = 0.0
        clock.now = { now }
        try {
            // Reach full detail and pause while its frame latency is still being measured.
            repeat(7) {
                now += 16.0
                splat.onFrame(0.016f)
            }
            assertEquals(count, splat.drawnSplatCount)
            now += 1_016.0
            splat.onFrame(0f) // SceneView resets the frame delta on return.
            now += 16.0
            splat.onFrame(0.016f)
            assertEquals(count, splat.drawnSplatCount)
        } finally {
            clock.now = originalNow
        }
    }

    @Test
    fun destroyingASplatDirectlyRepaintsTheRemainingCube(): Promise<Unit> {
        val f = fixture()
        f.native.progress = 1
        f.sceneView.addCubeNode()
        val splat = f.sceneView.addSplatNode(singleSplat())
        splat.cameraPositionProvider = null // Isolate the repaint caused by destruction.
        return cleanup(f, lifecycleTick().then {
            f.withRenderLoop { tick ->
                repeat(RenderGate.SETTLE_FRAMES) { tick() }
                val settled = f.submittedFrames
                tick()
                assertEquals(settled, f.submittedFrames)
                assertEquals(2, f.visibleCount())
                splat.destroy()
                tick()
                assertEquals(1, f.visibleCount())
                assertEquals(settled + 1, f.submittedFrames)
            }
        })
    }

    @Test
    fun disposingRunsTheLastCommandsOnTheEnginesOwnContextBeforeDestroyingIt() {
        // Filament.js makes a WebGL context current in `execute()` only. Without one between the
        // last `destroy…` and `Engine.destroy`, the commands of a disposed viewer were flushed
        // into the context of the viewer that drew last: the other one on the page.
        val f = fixture()
        val calls = mutableListOf<String>()
        f.native.engine.execute = { calls += "execute" }
        f.native.engine.destroySwapChain = { _: dynamic -> calls += "destroySwapChain" }
        f.native.bindings.Engine.destroy = { _: dynamic -> calls += "Engine.destroy" }

        f.viewer.dispose()

        assertEquals(listOf("destroySwapChain", "execute", "Engine.destroy"), calls.takeLast(3))
    }

    @Test
    fun aRelativeModelUrlGivesItsResourcesAnAbsoluteFolder() {
        // `new URL("chair.bin", "models/")` throws: the folder has to be absolute.
        val folder = absoluteUrl("models/chair.gltf").substringBeforeLast('/') + "/"
        assertTrue(folder.startsWith("http"), folder)
        assertTrue(folder.endsWith("/models/"), folder)
        val resolved: String = js("new URL('chair.bin', folder).href").unsafeCast<String>()
        assertTrue(resolved.endsWith("/models/chair.bin"), resolved)
        assertEquals("https://example.test/a/b.gltf", absoluteUrl("https://example.test/a/b.gltf"))
    }

    @Test
    fun requestRenderRepaintsDirectFilamentChangesAndSettlesAgain() {
        val f = fixture()
        var exposure = 0.0
        f.sceneView.camera.asDynamic().setExposure = { aperture: Double, _: Double, _: Double -> exposure = aperture }
        f.withRenderLoop { tick ->
            repeat(RenderGate.SETTLE_FRAMES) { tick() }
            val settled = f.submittedFrames
            f.sceneView.camera.setExposure(8.0, 0.01, 100.0)
            tick()
            assertEquals(8.0, exposure)
            assertEquals(settled, f.submittedFrames)
            f.sceneView.requestRender()
            tick()
            assertEquals(settled + 1, f.submittedFrames)
            repeat(RenderGate.SETTLE_FRAMES + 1) { tick() }
            assertEquals(settled + RenderGate.SETTLE_FRAMES, f.submittedFrames)
            f.viewer.requestRender()
            tick()
            assertEquals(settled + RenderGate.SETTLE_FRAMES + 1, f.submittedFrames)
        }
    }

    /** Follow the matrices and parents actually sent to Filament, starting in file coordinates. */
    private fun WebLifecycleFixture.assertDrawnAt(point: Position, expected: Position) {
        var entity = native.assets[0].getRoot()
        var drawn = point
        while (entity != null) {
            drawn = entity.matrix.unsafeCast<FloatArray>().toTransform() * drawn
            entity = entity.parent
        }
        assertEquals(expected.x, drawn.x, 1e-4f)
        assertEquals(expected.y, drawn.y, 1e-4f)
        assertEquals(expected.z, drawn.z, 1e-4f)
    }

    @Test
    fun centerOriginKeepsTheModelOnItsPivotThroughEditsAndReparenting(): Promise<Unit> {
        val f = fixture()
        f.respond()
        f.native.progress = 1
        f.native.bounds = js("({min: [2,3,-4], max: [4,7,-2]})")
        val bottom = Position(3f, 3f, -3f)
        val center = Position(3f, 5f, -3f)
        return cleanup(f, f.viewer.addModelNode("chair.glb").then { handle ->
            handle.setPosition(5.0, 1.0, 2.0)
            handle.centerOrigin(0.0, -1.0, 0.0)
            handle.setRotation(0.0, 0.0, 90.0)
            handle.setScale(-2.0, 3.0, 4.0)
            f.assertDrawnAt(bottom, Position(5f, 1f, 2f))
            f.assertDrawnAt(center, Position(-1f, 1f, 2f))
            handle.centerOrigin(0.0, -1.0, 0.0)
            f.assertDrawnAt(bottom, Position(5f, 1f, 2f))
            assertEquals(listOf(5.0, 1.0, 2.0), handle.getWorldPosition().toList())

            handle.setPosition(1.0, 2.0, 3.0)
            val parent = f.viewer.addNode()
            parent.setPosition(10.0, 0.0, 0.0)
            parent.setScaleUniform(2.0)
            parent.addChild(handle)
            val pivot = Position(12f, 4f, 6f)
            f.assertDrawnAt(bottom, pivot)
            handle.centerOrigin(0.0, 0.0, 0.0)
            f.assertDrawnAt(center, pivot)
            handle.node.smoothTransform = Transform(Position(1f, 2f, 3f), Rotation(y = 60f), Scale(2f))
            repeat(10) {
                handle.node.onFrame(0.016f)
                f.assertDrawnAt(center, pivot)
            }
        })
    }

    @Test
    fun centerOriginBeforeLoadUsesTheLastPointAndPickingFollowsTheScaledModel(): Promise<Unit> {
        val f = fixture()
        f.respond()
        f.native.progress = 1
        f.native.bounds = js("({min: [2,3,-4], max: [4,7,-2]})")
        val node = f.sceneView.addModelNode("chair.glb", scale = 2f)
        node.centerOrigin()
        node.centerOrigin(Position(y = -1f))
        fun pick(y: Float) = f.sceneView.hitTest(Ray(Vector3(0f, y, 10f), Vector3(0f, 0f, -1f)))
        return cleanup(f, lifecycleTick().then {
            f.assertDrawnAt(Position(3f, 3f, -3f), Position())
            f.assertDrawnAt(Position(3f, 5f, -3f), Position(0f, 4f, 0f))
            assertEquals(node, pick(4f).single().node)
            node.centerOrigin(Position(y = 1f))
            f.assertDrawnAt(Position(3f, 7f, -3f), Position())
            assertTrue(pick(4f).isEmpty())
            assertEquals(node, pick(-4f).single().node)
            node.collisionShape = null
            node.centerOrigin()
            assertTrue(pick(0f).isEmpty())
        })
    }

    @Test
    fun streamingFlatRootsShareThePivotBeforeTheirBoundsAreReadable(): Promise<Unit> {
        val f = fixture()
        f.respond()
        f.native.progress = 1
        lateinit var secondLoad: Promise<String>
        return cleanup(f, f.viewer.loadModel("https://example.test/first.glb").then {
            f.native.assets[0].bounds = js("({min: [4,-1,-1], max: [6,1,1]})")
            f.native.progress = 0
            f.sceneView.addGeometry(GeometryConfig()) // Already streaming when the pivot is created.
            f.withRenderLoop { tick -> tick() }
            val pivot = f.native.assets[0].getRoot().parent
            assertEquals(-5.0, pivot.translationX.unsafeCast<Double>())
            val geometry = f.native.assets[1]
            assertTrue(geometry.getRoot().parent === pivot)
            assertEquals(0, geometry.boundsReads.unsafeCast<Int>())
            secondLoad = f.viewer.loadModel("https://example.test/second.glb")
            lifecycleTick()
        }.then {
            val second = f.native.assets[2]
            // No frame or resource completion has run since the second asset entered the scene.
            assertTrue(second.getRoot().parent === f.native.assets[0].getRoot().parent)
            assertEquals(0, second.boundsReads.unsafeCast<Int>())
            f.native.progress = 1
            secondLoad
        }.then {
            f.withRenderLoop { tick -> tick() }
            assertTrue(f.native.assets[2].boundsReads.unsafeCast<Int>() > 0)
            assertEquals(-2.5, f.native.assets[0].getRoot().parent.translationX.unsafeCast<Double>())
        })
    }

    @Test
    fun disablingAutoCenterAfterTheFirstModelKeepsTheNextFlatRootInPlace(): Promise<Unit> {
        val f = fixture()
        f.respond()
        f.native.progress = 1
        return cleanup(f, f.viewer.loadModel("https://example.test/first.glb").then {
            f.native.assets[0].bounds = js("({min: [4,-1,-1], max: [6,1,1]})")
            f.withRenderLoop { tick -> tick() }
            assertEquals(-5.0, f.native.assets[0].getRoot().parent.translationX.unsafeCast<Double>())
            f.viewer.setAutoCenterContent(false)
            f.viewer.loadModel("https://example.test/second.glb")
        }.then {
            val second = f.native.assets[1].getRoot()
            f.withRenderLoop { tick ->
                tick()
                assertNull(second.parent, "the second asset must keep its authored placement")
                f.viewer.setAutoCenterContent(true)
                tick()
                assertTrue(second.parent === f.native.assets[0].getRoot().parent)
            }
        })
    }

    @Test
    fun reEnablingAutoCenterAdoptsAStreamingFlatRootBeforeReadingItsBounds(): Promise<Unit> {
        val f = fixture()
        f.respond()
        f.native.progress = 1
        return cleanup(f, f.viewer.loadModel("https://example.test/first.glb").then {
            f.native.assets[0].bounds = js("({min: [4,-1,-1], max: [6,1,1]})")
            f.withRenderLoop { tick -> tick() } // The stable second frame latches auto-centering.
            f.viewer.setAutoCenterContent(false)
            f.native.progress = 0
            f.sceneView.loadModel("https://example.test/second.glb")
            lifecycleTick()
        }.then {
            val pivot = f.native.assets[0].getRoot().parent
            val second = f.native.assets[1]
            assertEquals(-5.0, pivot.translationX.unsafeCast<Double>())
            assertNull(second.getRoot().parent)
            f.withRenderLoop { tick ->
                f.viewer.setAutoCenterContent(true)
                assertTrue(second.getRoot().parent === pivot)
                tick()
                assertEquals(0, second.boundsReads.unsafeCast<Int>())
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
            assertTrue(f.sceneView.sceneGraph.rootNodes.isEmpty())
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
        val signals = mutableListOf<dynamic>()
        window.asDynamic().fetch = { _: dynamic, init: dynamic ->
            signals.add(init?.signal)
            Promise<dynamic> { _, _ -> }
        }
        val flat = rejection(f.viewer.loadModel("https://example.test/flat.glb"))
        val node = rejection(f.viewer.addModelNode("https://example.test/node.glb"))
        f.viewer.dispose()
        return cleanup(f, Promise.all(arrayOf(flat, node)).then {
            assertEquals(2, signals.size)
            assertTrue(signals.all { it?.aborted == true }, "Both downloads must stop on disposal")
        })
    }

    @Test
    fun oversizedMeshStopsBeforeBufferingTheBody(): Promise<Unit> {
        val f = fixture()
        var read = false
        window.asDynamic().fetch = { _: dynamic ->
            val response = js("new Response(null, {headers: {'Content-Length': '33554433'}})")
            response.arrayBuffer = { ->
                read = true
                Promise.resolve<dynamic>(js("new ArrayBuffer(0)"))
            }
            Promise.resolve<dynamic>(response)
        }
        return cleanup(f, Promise.all(arrayOf("large.STL?rev=1", "large.ply#preview").map { url ->
            f.viewer.loadModel(url).then(
                onFulfilled = { fail("Oversized mesh was accepted") },
                onRejected = { error -> assertTrue("33554432" in error.message.orEmpty(), error.message) },
            )
        }.toTypedArray()).then { assertTrue(!read, "The size was already known from Content-Length") })
    }

    @Test
    fun destroyingPendingModelNodeRejectsAndLateFetchCannotCreateAnAsset(): Promise<Unit> {
        val f = fixture()
        var deliver: (() -> Unit)? = null
        var signal: dynamic = null
        window.asDynamic().fetch = { _: dynamic, init: dynamic ->
            signal = init?.signal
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
            assertTrue(signal?.aborted == true, "Destroying the node must stop its download")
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

    @Test
    fun failedReplacementRestoresThePendingDefaultEnvironment(): Promise<Unit> {
        val f = fixture()
        f.respond(404)
        f.sceneView.loadDefaultEnvironment()
        f.sceneView.loadEnvironment("missing.ktx")
        // Only a new request for the displaced default can succeed.
        f.respond()
        return cleanup(f, lifecycleTick().then {
            assertTrue(f.native.indirectLight != null)
        })
    }

    @Test
    fun anEnvironmentIsFreedWhenReplacedAndWhenTheViewerIsDestroyed(): Promise<Unit> {
        val f = fixture()
        f.respond()
        f.sceneView.loadEnvironment("a.ktx", "a-sky.ktx")
        return cleanup(f, lifecycleTick().then {
            val first = f.native.indirectLight
            assertTrue(first != null && f.native.skybox != null)
            assertEquals(0, f.freed("IndirectLight") + f.freed("Skybox"))
            f.sceneView.loadEnvironment("b.ktx", "b-sky.ktx")
            lifecycleTick().then {
                assertTrue(f.native.indirectLight != null && f.native.indirectLight != first)
                assertEquals(1, f.freed("IndirectLight"))
                assertEquals(1, f.freed("Skybox"))
                assertEquals(2, f.freed("Texture"))
                assertEquals(2, f.freed("Ktx1Bundle"))
                f.sceneView.destroy()
                assertNull(f.native.indirectLight)
                assertNull(f.native.skybox)
                assertEquals(2, f.freed("IndirectLight"))
                assertEquals(2, f.freed("Skybox"))
                assertEquals(4, f.freed("Texture"))
                assertEquals(4, f.freed("Ktx1Bundle"))
            }
        }.then { it })
    }

    private fun cleanup(f: WebLifecycleFixture, result: Promise<Unit>): Promise<Unit> = result.then(
        onFulfilled = { f.restore(); activeFixture = null },
        onRejected = { error -> f.restore(); activeFixture = null; throw error },
    )
}
