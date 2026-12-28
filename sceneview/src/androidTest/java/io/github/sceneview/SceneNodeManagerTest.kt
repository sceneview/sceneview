package io.github.sceneview

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.filament.Scene
import com.google.android.filament.View
import com.google.android.filament.Viewport
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import io.github.sceneview.render.ModelHierarchyRenderTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A node and its children enter the scene and its collision system, and leave them, together. */
@RunWith(AndroidJUnit4::class)
class SceneNodeManagerTest {

    @get:Rule
    val engineRule = EngineTestRule()
    private val engine get() = engineRule.engine

    private lateinit var filamentScene: Scene
    private lateinit var filamentView: View
    private lateinit var collisionSystem: CollisionSystem
    private lateinit var nodeManager: SceneNodeManager

    @Before
    fun setup() = onMain {
        filamentScene = engine.createScene()
        filamentView = createView(engine)
        collisionSystem = CollisionSystem(filamentView)
        nodeManager = SceneNodeManager(filamentScene, collisionSystem)
    }

    @After
    fun teardown() = onMain {
        engine.destroyScene(filamentScene)
        engine.destroyView(filamentView)
    }

    private fun assertManaged(node: Node) {
        assertTrue("in the Filament scene", filamentScene.hasEntity(node.entity))
        assertSame(filamentScene, node.attachedScene)
        assertSame(collisionSystem, node.collisionSystem)
    }

    private fun assertNotManaged(node: Node) {
        assertFalse("still in the Filament scene", filamentScene.hasEntity(node.entity))
        assertNull(node.attachedScene)
        assertNull(node.collisionSystem)
    }

    /** A child of the camera is a HUD element: it must not outlive the camera's removal (#1143). */
    @Test
    fun addAndRemove_cascadeToTheChildren() = onMain {
        val camera = CameraNode(engine)
        val hud = Node(engine)
        camera.addChildNode(hud)
        assertNotManaged(camera)

        nodeManager.addNode(camera)
        assertManaged(camera)
        assertManaged(hud)

        nodeManager.removeNode(camera)
        assertNotManaged(camera)
        assertNotManaged(hud)

        hud.destroy()
        camera.destroy()
    }

    @Test
    fun switchingAwayFromAnOrthographicCameraLeavesItsLampInTheModel() = onMain {
        val file = JSONObject(ModelHierarchyRenderTest.RIG)
        val nodes = file.getJSONArray("nodes")
        nodes.getJSONObject(1).getJSONArray("children").remove(0)
        nodes.getJSONObject(4).put("children", JSONArray().put(2))
        file.getJSONArray("cameras").put(0, JSONObject("""
            {"type":"orthographic","orthographic":{"xmag":4,"ymag":2,"znear":0,"zfar":40}}
        """))
        val model = ModelNode(engineRule.modelLoader.createModelInstance(ModelHierarchyRenderTest.rig(file.toString())))
        val camera = model.cameraNodes.single()
        val lamp = model.renderableNodes.single { it.name == "Lamp" }
        assertSame(camera, lamp.parent)
        nodeManager.addNode(model)
        nodeManager.addNode(camera)
        filamentView.viewport = Viewport(0, 0, 800, 400)
        camera.setView(filamentView)
        assertEquals(1f, camera.projectionTransform.w.w, 0f)
        assertEquals(0.25f, camera.projectionTransform.x.x, 1e-5f)
        assertEquals(0.5f, camera.projectionTransform.y.y, 1e-5f)
        assertEquals(0f, camera.near, 0f)
        assertEquals(40f, camera.far, 0f)
        filamentView.viewport = Viewport(0, 0, 400, 800)
        camera.updateProjection()
        assertEquals(0.125f, camera.projectionTransform.y.y, 1e-5f)
        nodeManager.removeNode(camera)
        assertManaged(lamp)
        nodeManager.removeNode(model)
        assertNotManaged(lamp)
        model.destroy()
    }

    @Test
    fun aChildAddedLater_isManagedWithItsParent() = onMain {
        val parent = Node(engine)
        val child = Node(engine)
        nodeManager.addNode(parent)

        parent.addChildNode(child)
        assertManaged(child)

        nodeManager.removeNode(parent)
        assertNotManaged(child)

        child.destroy()
        parent.destroy()
    }

    /** #646: a second removal crashed. */
    @Test
    fun addAndRemove_areIdempotent() = onMain {
        val node = Node(engine)
        nodeManager.removeNode(node) // never added
        nodeManager.addNode(node)
        nodeManager.addNode(node)
        assertManaged(node)

        nodeManager.removeNode(node)
        nodeManager.removeNode(node)
        assertNotManaged(node)

        node.destroy()
    }

    @Test
    fun replaceNode_acceptsNullOnEitherSide() = onMain {
        val first = Node(engine)
        val second = Node(engine)

        nodeManager.replaceNode(null, first)
        assertManaged(first)

        nodeManager.replaceNode(first, second)
        assertNotManaged(first)
        assertManaged(second)

        nodeManager.replaceNode(second, null)
        assertNotManaged(second)

        first.destroy()
        second.destroy()
    }
}
