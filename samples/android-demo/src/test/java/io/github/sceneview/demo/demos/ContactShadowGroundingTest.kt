package io.github.sceneview.demo.demos

import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactShadowGroundingTest {
    @Test
    fun `loaded bounds rest on the floor regardless of their authored origin or longest axis`() {
        for (center in listOf(Position(1f, -3f, -2f), Position(0f), Position(-2f, 4f, 3f))) {
            for (half in listOf(Size(1f, 0.5f, 2f), Size(0.2f, 2f, 0.3f))) {
                for (extent in listOf(0.5f, 1f)) {
                    val pose = contactShadowGrounding(center, half, extent)
                    assertEquals(0f, (center.y - half.y) * pose.scale + pose.offset.y, 0.000001f)
                    assertEquals(pose.height, (center.y + half.y) * pose.scale + pose.offset.y, 0.000001f)
                    assertEquals(extent, 2f * maxOf(half.x, half.y, half.z) * pose.scale, 0.000001f)
                    assertEquals(0f, center.x * pose.scale + pose.offset.x, 0.000001f)
                    assertEquals(0f, center.z * pose.scale + pose.offset.z, 0.000001f)
                }
            }
        }
    }

    @Test
    fun `empty bounds never produce an infinite scale`() {
        assertTrue(contactShadowGrounding(Position(), Size(0f), 0.5f).scale.isFinite())
    }

    @Test
    fun `the label clears the loaded subject top for tall and wide models`() {
        for (half in listOf(Size(1f, 0.5f, 2f), Size(0.2f, 2f, 0.3f))) {
            val pose = contactShadowGrounding(Position(), half, SUBJECT_SIZE_METERS)
            val labelBottom = pose.height + CONTACT_LABEL_GAP_METERS - CONTACT_LABEL_HEIGHT_METERS / 2f
            assertTrue(labelBottom > pose.height)
        }
    }
}
