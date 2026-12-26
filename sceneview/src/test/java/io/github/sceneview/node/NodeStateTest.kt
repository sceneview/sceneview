package io.github.sceneview.node

import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Quaternion
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.google.android.filament"])
class NodeStateTest {

    @Test
    fun `default constructor produces expected defaults`() {
        val state = NodeState()

        assertEquals(Float3(0f, 0f, 0f), state.position)
        assertEquals(Quaternion(), state.quaternion)
        assertEquals(Float3(1f, 1f, 1f), state.scale)
        assertTrue(state.isVisible)
        assertFalse(state.isEditable)
        assertTrue(state.isTouchable)
    }

    @Test
    fun `a state applied to a node is the state read back from it`() {
        // Every value away from its default: a property left out of either half would show.
        val state = NodeState(
            position = Position(1f, 2f, 3f),
            quaternion = Quaternion(0f, 0.6f, 0f, 0.8f),
            scale = Scale(2f, 3f, 4f),
            isVisible = false,
            isEditable = true,
            isTouchable = false,
        )
        val node = Node(FilamentWithoutJni.engine(), entity = 1)

        node.applyState(state)

        assertEquals(state, node.toState())
    }
}
