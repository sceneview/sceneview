package io.github.sceneview.demo.demos

import java.io.File
import java.security.MessageDigest
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactShadowGroundingTest {
    private val min = CONTACT_CAR_BOUNDS_MIN
    private val max = CONTACT_CAR_BOUNDS_MAX
    private val center = (min + max) / 2f
    private val half = (max - min) / 2f

    @Test
    fun `the tight bounds belong to the shipped GLB and must be remeasured if it changes`() {
        val asset = File("src/main/assets/models/khronos_car_concept.glb")
        val sha256 = MessageDigest.getInstance("SHA-256").digest(asset.readBytes())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        assertEquals("Remeasure the decoded mesh bounds when replacing Car Concept",
            "dfc737d8c70c44da0d823a002f5281684235086f1c242b866ffb62afde4f74a5", sha256)
    }

    @Test
    fun `the fitted car bounds rest on the floor regardless of their authored origin`() {
        for (extent in listOf(0.473f, 1f)) {
            val pose = contactShadowGrounding(center, half, extent)
            assertEquals("bottom is the ground", 0f, min.y * pose.scale + pose.offset.y, 0.000001f)
            assertEquals("roof follows the fitted bounds", pose.height,
                max.y * pose.scale + pose.offset.y, 0.000001f)
            assertEquals(extent, (max.z - min.z) * pose.scale, 0.000001f)
            assertEquals(0f, center.x * pose.scale + pose.offset.x, 0.000001f)
            assertEquals(0f, center.z * pose.scale + pose.offset.z, 0.000001f)
        }
    }

    @Test
    fun `an offset origin on either side of the floor is grounded once after scaling`() {
        for (centerY in listOf(-3f, 0f, 2f)) {
            val pose = contactShadowGrounding(Position(1f, centerY, -2f), Size(1f, 0.5f, 2f), 1f)
            assertEquals(0f, (centerY - 0.5f) * pose.scale + pose.offset.y, 0.000001f)
        }
    }

    @Test
    fun `the label's lower edge clears the actual car roof`() {
        val pose = contactShadowGrounding(center, half, STOOL_SIZE_METERS)
        assertEquals(STOOL_HEIGHT_METERS, pose.height, 0.001f)
        val labelBottom = pose.height + CONTACT_LABEL_GAP_METERS - CONTACT_LABEL_HEIGHT_METERS / 2f
        assertTrue("label has clear space above the roof", labelBottom > pose.height)
    }
}
