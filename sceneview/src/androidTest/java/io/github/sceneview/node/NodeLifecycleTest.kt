package io.github.sceneview.node

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sceneview.EngineTestRule
import io.github.sceneview.onMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests for [Node] lifecycle — creation, parent/child relationships, transform propagation,
 * visibility, and destruction.
 */
@RunWith(AndroidJUnit4::class)
class NodeLifecycleTest {

    @get:Rule
    val engineRule = EngineTestRule()
    private val engine get() = engineRule.engine

    // ── Creation ──────────────────────────────────────────────────────────────

    @Test
    fun node_defaultValues_areCorrect() {
        onMain {
            val node = Node(engine)

            assertNull("name should be null by default", node.name)
            assertTrue("isVisible should be true", node.isVisible)
            assertFalse("isEditable should be false", node.isEditable)
            assertTrue("isTouchable should be true", node.isTouchable)
            assertTrue("isHittable should be true", node.isHittable)
            assertEquals("editableScaleRange", 0.1f..10f, node.editableScaleRange)
            assertEquals("scaleGestureSensitivity", 0.5f, node.scaleGestureSensitivity, 0f)
            assertTrue("childNodes should be empty", node.childNodes.isEmpty())
            assertNull("parent should be null", node.parent)

            node.destroy()
        }
    }

    @Test
    fun editableFlags_requireIsEditable() {
        onMain {
            val node = Node(engine)
            node.isEditable = true
            assertFalse("moving is opt-in", node.isPositionEditable)
            assertTrue("rotating comes with isEditable", node.isRotationEditable)
            assertTrue("scaling comes with isEditable", node.isScaleEditable)

            node.isPositionEditable = true
            assertTrue(node.isPositionEditable)

            node.isEditable = false
            assertFalse(node.isPositionEditable)
            assertFalse(node.isRotationEditable)
            assertFalse(node.isScaleEditable)

            node.destroy()
        }
    }

    // ── Parent / child ───────────────────────────────────────────────────────

    @Test
    fun addChildNode_setsParentRelationship() {
        onMain {
            val parent = Node(engine)
            val child = Node(engine)

            parent.addChildNode(child)

            assertEquals("child's parent should be parent", parent, child.parent)
            assertTrue("parent should contain child", parent.childNodes.contains(child))

            child.destroy()
            parent.destroy()
        }
    }

    @Test
    fun removeChildNode_clearsParentRelationship() {
        onMain {
            val parent = Node(engine)
            val child = Node(engine)

            parent.addChildNode(child)
            parent.removeChildNode(child)

            assertNull("child's parent should be null", child.parent)
            assertFalse("parent should not contain child", parent.childNodes.contains(child))

            child.destroy()
            parent.destroy()
        }
    }

    @Test
    fun clearChildNodes_removesAllChildren() {
        onMain {
            val parent = Node(engine)
            val child1 = Node(engine)
            val child2 = Node(engine)

            parent.addChildNode(child1)
            parent.addChildNode(child2)
            assertEquals("should have 2 children", 2, parent.childNodes.size)

            parent.clearChildNodes()
            assertTrue("children should be empty", parent.childNodes.isEmpty())

            child1.destroy()
            child2.destroy()
            parent.destroy()
        }
    }

    @Test
    fun settingParent_removesFromOldParent() {
        onMain {
            val parent1 = Node(engine)
            val parent2 = Node(engine)
            val child = Node(engine)

            child.parent = parent1
            assertTrue(parent1.childNodes.contains(child))

            child.parent = parent2
            assertFalse("child removed from old parent", parent1.childNodes.contains(child))
            assertTrue("child added to new parent", parent2.childNodes.contains(child))

            child.destroy()
            parent2.destroy()
            parent1.destroy()
        }
    }

    // ── Transform ────────────────────────────────────────────────────────────

    @Test
    fun setScale_uniformHelper_works() {
        onMain {
            val node = Node(engine)

            node.setScale(0.5f)

            assertEquals(0.5f, node.scale.x, 0.01f)
            assertEquals(0.5f, node.scale.y, 0.01f)
            assertEquals(0.5f, node.scale.z, 0.01f)

            node.destroy()
        }
    }

    // ── Visibility ───────────────────────────────────────────────────────────

    @Test
    fun visibility_parentHiddenHidesChild() {
        onMain {
            val parent = Node(engine)
            val child = Node(engine)
            parent.addChildNode(child)

            parent.isVisible = false
            assertFalse("child should be invisible when parent is hidden", child.isVisible)

            parent.isVisible = true
            assertTrue("child should be visible when parent is shown", child.isVisible)

            child.destroy()
            parent.destroy()
        }
    }

    // ── onChildAdded / onChildRemoved callbacks ──────────────────────────────

    @Test
    fun onChildAdded_firesWhenChildAdded() {
        onMain {
            val parent = Node(engine)
            val child = Node(engine)
            var callbackFired = false

            parent.onChildAdded += { callbackFired = true }
            parent.addChildNode(child)

            assertTrue("onChildAdded callback should have fired", callbackFired)

            child.destroy()
            parent.destroy()
        }
    }

    @Test
    fun onChildRemoved_firesWhenChildRemoved() {
        onMain {
            val parent = Node(engine)
            val child = Node(engine)
            var callbackFired = false

            parent.addChildNode(child)
            parent.onChildRemoved += { callbackFired = true }
            parent.removeChildNode(child)

            assertTrue("onChildRemoved callback should have fired", callbackFired)

            child.destroy()
            parent.destroy()
        }
    }

    // ── Destroy ──────────────────────────────────────────────────────────────

    @Test
    fun destroy_detachesFromParent() {
        onMain {
            val parent = Node(engine)
            val child = Node(engine)
            parent.addChildNode(child)

            child.destroy()
            assertFalse("parent should no longer contain destroyed child",
                parent.childNodes.contains(child))

            parent.destroy()
        }
    }
}
