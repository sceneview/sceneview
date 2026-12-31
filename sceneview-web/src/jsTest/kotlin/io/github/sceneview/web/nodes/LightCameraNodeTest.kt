package io.github.sceneview.web.nodes

import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import io.github.sceneview.web.bindings.Camera
import io.github.sceneview.web.bindings.Entity
import io.github.sceneview.web.bindings.LightManager
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * [LightNode] and [CameraNode] against recording Filament objects. The real `LightManager` and
 * `Camera` are covered in a browser by the web demo's `kotlin-bundle.spec.ts`.
 */
class LightCameraNodeTest {

    private class RecordingBackend : NodeBackend {
        var destroyCalls = 0
        val adopted = mutableListOf<Entity>()
        override fun setLocalTransform(transform: Transform) = Unit
        override fun setParent(parent: NodeBackend?) = Unit
        override fun adoptChildEntity(child: Entity) { adopted.add(child) }
        override fun destroy() { destroyCalls++ }
    }

    /** Records `name(entity, value)` for every write; its instances are the entities themselves. */
    private val calls = mutableListOf<String>()
    private val lightManager: LightManager = run {
        val manager: dynamic = js("({ getInstance: function(entity) { return entity; } })")
        for (name in listOf("setIntensity", "setColor", "setDirection", "setPosition")) {
            manager[name] = { instance: dynamic, value: dynamic -> calls += "$name($instance, [$value])"; Unit }
        }
        manager.unsafeCast<LightManager>()
    }

    private fun fakeEntity(id: Int): Entity = id.asDynamic().unsafeCast<Entity>()

    private fun boundLight(backend: NodeBackend = RecordingBackend(), config: LightConfig = LightConfig()) =
        LightNode(backend, config.type).also { it.bind(lightManager, fakeEntity(11), config) }

    // --- LightNode -----------------------------------------------------------

    @Test
    fun lightNodeIsANodeAndCarriesItsType() {
        val light = LightNode(RecordingBackend(), LightType.POINT)
        assertEquals(LightType.POINT, light.type)

        val root = Node(RecordingBackend())
        light.parent = root
        assertSame(root, light.parent)
        assertTrue(root.childNodes.contains(light))
    }

    @Test
    fun mutatorsReachTheBoundLight() {
        val light = boundLight()
        light.intensity = 42_000.5
        light.color(0.1, 0.2, 0.3)
        light.direction(1.5, 0.5, 0.25)
        light.position(2.5, 3.5, 4.5)

        assertEquals(
            listOf(
                "setIntensity(11, [42000.5])", "setColor(11, [0.1,0.2,0.3])",
                "setDirection(11, [1.5,0.5,0.25])", "setPosition(11, [2.5,3.5,4.5])",
            ),
            calls,
        )
    }

    @Test
    fun bindingReadsTheIntensityOfTheConfigAndWritesNothing() {
        val light = boundLight(config = LightConfig().apply { intensity(500_000.0) })

        assertEquals(500_000.0, light.intensity)
        assertTrue(calls.isEmpty(), "the light was already built from the config")
    }

    @Test
    fun aLightWithoutAnEntityKeepsItsIntensity() {
        val light = LightNode(RecordingBackend(), LightType.POINT)
        light.intensity = 7_000.0
        assertEquals(7_000.0, light.intensity)
    }

    @Test
    fun mutationsAfterDestroyNeverReachTheLight() {
        val light = boundLight()
        light.destroy()
        light.intensity = 1.0
        light.color(0.0, 0.0, 0.0)
        light.position(9.0, 9.0, 9.0)

        assertTrue(calls.isEmpty(), "post-destroy mutations must not reach the freed light")
    }

    @Test
    fun destroyingALightNodeDoesNotTouchTheAdoptedLightEntity() {
        val backend = RecordingBackend()
        val light = boundLight(backend)
        light.adoptChildEntity(fakeEntity(11))

        light.destroy()

        // Only its own pivot: the light entity belongs to the SceneView light tracker.
        assertEquals(1, backend.destroyCalls)
        assertEquals(1, backend.adopted.size)
    }

    // --- CameraNode ----------------------------------------------------------

    private val matrices = mutableListOf<FloatArray>()
    private val camera: Camera = run {
        val camera: dynamic = js("({})")
        camera.setModelMatrix = { matrix: FloatArray -> matrices += matrix.copyOf(); Unit }
        camera.unsafeCast<Camera>()
    }

    @Test
    fun cameraNodeIsANode() {
        val node = CameraNode(RecordingBackend())
        val root = Node(RecordingBackend())
        node.parent = root
        assertTrue(root.childNodes.contains(node))
    }

    @Test
    fun onFramePushesTheWorldTransformToTheCamera() {
        val node = CameraNode(RecordingBackend())
        node.camera = camera
        node.position = Position(2f, 3f, 4f)

        node.onFrame(0.016f)

        // Column-major mat4: translation lives in elements 12/13/14.
        val m = matrices.single()
        assertContentEquals(floatArrayOf(2f, 3f, 4f), floatArrayOf(m[12], m[13], m[14]))
    }

    @Test
    fun onFrameIsANoOpWithoutACamera() {
        CameraNode(RecordingBackend()).onFrame(0.016f)
    }

    @Test
    fun onFrameAfterDestroyNeverSyncsTheCamera() {
        val node = CameraNode(RecordingBackend())
        node.camera = camera

        node.destroy()
        node.onFrame(0.016f)

        assertTrue(matrices.isEmpty(), "a destroyed camera node must not touch the camera")
    }
}
