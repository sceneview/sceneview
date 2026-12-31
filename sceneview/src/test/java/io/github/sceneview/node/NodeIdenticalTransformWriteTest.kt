package io.github.sceneview.node

import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Quaternion
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Writing the transform a node already has does nothing (#3718): a physics step or an animation
 * sampler keeps writing after its motion has settled, and each notification asks for a frame, so
 * the scene would never park.
 */
@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.google.android.filament"])
class NodeIdenticalTransformWriteTest {

    private var changes = 0
    private val node = object : Node(FilamentWithoutJni.engine(), entity = 1) {
        override fun onTransformChanged() {
            changes++
            super.onTransformChanged()
        }
    }

    @Test
    fun `an identical write notifies nobody, the smallest move and a spin in place do`() {
        node.position = Position(0.412f, 0.0899f, -1.337f)
        node.quaternion = Quaternion.fromAxisAngle(Float3(y = 1f), 37.5f)
        changes = 0

        repeat(3) {
            node.position = Position(0.412f, 0.0899f, -1.337f)
            node.quaternion = Quaternion.fromAxisAngle(Float3(y = 1f), 37.5f)
        }
        assertEquals("a body at rest", 0, changes)

        node.position = Position(0.412f, 0.0899f + 1e-6f, -1.337f)
        assertEquals("a body still creeping", 1, changes)

        node.quaternion = Quaternion.fromAxisAngle(Float3(y = 1f), 38.5f)
        assertEquals("a body spinning in place", 2, changes)
    }
}
