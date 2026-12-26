package io.github.sceneview.collision

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sceneview.EngineTestRule
import io.github.sceneview.node.Node
import io.github.sceneview.onMain
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A node's collider, and its overlap tests outside a scene. */
@RunWith(AndroidJUnit4::class)
class CollisionSystemIntegrationTest {

    @get:Rule
    val engineRule = EngineTestRule()
    private val engine get() = engineRule.engine

    // ── Collision shape assignment ───────────────────────────────────────────

    @Test
    fun collisionShape_setCreatesCollider() {
        onMain {
            val node = Node(engine)
            assertNull("collider should be null initially", node.collider)

            node.collisionShape = Box(
                io.github.sceneview.collision.Vector3(0f, 0f, 0f),
                io.github.sceneview.collision.Vector3(1f, 1f, 1f)
            )
            assertNotNull("collider should be created", node.collider)

            node.collisionShape = null
            assertNull("collider should be null after clearing shape", node.collider)

            node.destroy()
        }
    }

    // ── Overlap test with no collision system ────────────────────────────────

    @Test
    fun overlapTest_withoutCollisionSystem_returnsNull() {
        onMain {
            val node = Node(engine)
            // Not added to scene, so no collision system
            val result = node.overlapTest()
            assertNull("overlapTest without collision system should return null", result)
            node.destroy()
        }
    }

    @Test
    fun overlapTestAll_withoutCollisionSystem_returnsEmptyList() {
        onMain {
            val node = Node(engine)
            val results = node.overlapTestAll()
            assertTrue("overlapTestAll should return empty list", results.isEmpty())
            node.destroy()
        }
    }
}
