package io.github.sceneview.ar.scene

import com.google.ar.core.Config
import io.github.sceneview.ar.PlaneRevealAnimation
import io.github.sceneview.ar.depth.DepthOcclusionFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PlaneRendererDepthOcclusionTest {
    private val filter = DepthOcclusionFilter()
    private val pixel = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN)

    private fun frame(
        now: Long, image: Long?, mm: Short, mode: Config.DepthMode = Config.DepthMode.AUTOMATIC,
    ) = filter.updatePlaneDepth(mode, now, image, { it }) { _, uploadNs, measurementNs ->
        filter.update(uploadNs, pixel.putShort(0, mm), 1, 1, 2, measurementTimestampNs = measurementNs)
    }

    @Test fun `raw reprojections update once per camera frame even with the same measurement`() {
        val raw = Config.DepthMode.RAW_DEPTH_ONLY
        assertEquals(true, frame(10, 10, 1000, raw))
        assertEquals(true, frame(11, 10, 1100, raw))
        assertEquals(1050, filter.output.getShort(0).toInt())
        assertEquals(false, frame(11, 10, 1100, raw))
        assertNull(frame(12, null, 0, raw))
        assertEquals(true, frame(13, 10, 5000, raw))
        assertEquals(5000, filter.output.getShort(0).toInt())
    }

    @Test fun `raw reprojections cannot confirm a near jump until a new measurement arrives`() {
        val raw = Config.DepthMode.RAW_DEPTH_ONLY
        frame(10, 10, 3000, raw)
        for (now in 11L..14L) {
            assertEquals(true, frame(now, 11, 500, raw))
            assertEquals("camera frame $now", 3000, filter.output.getShort(0).toInt())
        }
        assertEquals(true, frame(15, 15, 510, raw))
        assertEquals(510, filter.output.getShort(0).toInt())
    }

    @Test fun `automatic depth a frame late keeps hiding the marks`() {
        val cameraFrame = 33_000_000L
        assertEquals(true, frame(cameraFrame, cameraFrame, 400))
        // ARCore repeats its last image: nothing to upload, the silhouette stays.
        assertEquals(false, frame(2 * cameraFrame, cameraFrame, 400))
        // A newer image, still one frame late, replaces it.
        assertEquals(true, frame(4 * cameraFrame, 3 * cameraFrame, 400))
        assertEquals(400, filter.output.getShort(0).toInt())
    }

    @Test fun `missing or old automatic depth drops the old silhouette and reuses storage`() {
        // Acquisition failed, repeated an old image, or supplied a newer but still old one.
        val now = 10L + MAX_PLANE_DEPTH_LAG_NS + 2
        for (missingOrOld in listOf(null, 10L, 11L)) {
            filter.reset()
            assertEquals(true, frame(10, 10, 400))
            val storage = filter.output
            assertEquals(false, frame(10, 10, 400)) // Same frame needs no second upload.
            assertNull(frame(now, missingOrOld, 400))
            assertEquals(true, frame(now + 1, now + 1, 5000))
            assertSame(storage, filter.output)
            assertEquals(5000, filter.output.getShort(0).toInt())
        }
    }

    @Test fun `a gap clears pending jumps and restarts the hole hold time`() {
        frame(1, 1, 400)
        frame(2, 2, 5000) // Unconfirmed jump away from the camera.
        assertNull(frame(3, null, 0))
        frame(4, 4, 1000)
        frame(5, 5, 5000)
        assertEquals(1000, filter.output.getShort(0).toInt())

        frame(6, 6, 0) // One held hole before the gap.
        assertNull(frame(7, null, 0))
        frame(8, 8, 2000)
        repeat(filter.holdFrames) { frame(9L + it, 9L + it, 0) }
        assertEquals(2000, filter.output.getShort(0).toInt())
    }

    @Test fun `plane depth runs through fade-out then stops until marks return`() {
        val animation = PlaneRevealAnimation()
        assertFalse(animation.hasVisibleMarks(show = false))
        // First visible frame must acquire depth even before opacity advances from zero.
        assertTrue(animation.hasVisibleMarks(show = true))
        animation.advance(dtSeconds = 1f, show = true, focusTarget = 0f)
        animation.advance(dtSeconds = 0.01f, show = false, focusTarget = 0f)
        assertTrue("Fading marks still need depth", animation.hasVisibleMarks(show = false))
        animation.advance(dtSeconds = 1f, show = false, focusTarget = 0f)
        repeat(120) {
            assertFalse("Placed state must not process plane depth", animation.hasVisibleMarks(false))
            animation.advance(dtSeconds = 1f / 60f, show = false, focusTarget = 0f)
        }
        assertTrue("Showing marks again restarts plane depth", animation.hasVisibleMarks(true))
    }

    @Test fun `plane depth stops only after the last visible plane finishes fading`() {
        val planes = listOf(PlaneRevealAnimation(), PlaneRevealAnimation())
        planes.forEach { it.advance(dtSeconds = 1f, show = true, focusTarget = 0f) }
        planes[0].advance(dtSeconds = 1f, show = false, focusTarget = 0f)
        planes[1].advance(dtSeconds = 0.01f, show = false, focusTarget = 0f)
        assertTrue(planes.any { it.hasVisibleMarks(false) })
        planes[1].advance(dtSeconds = 1f, show = false, focusTarget = 0f)
        assertFalse(planes.any { it.hasVisibleMarks(false) })
    }

    @Test fun `automatic depth occludes plane marks`() {
        assertTrue(shouldOccludePlanes(Config.DepthMode.AUTOMATIC))
    }

    @Test fun `raw depth also occludes plane marks by default`() {
        assertTrue(shouldOccludePlanes(Config.DepthMode.RAW_DEPTH_ONLY))
    }

    @Test fun `unsupported or explicitly disabled depth does not occlude marks`() {
        // ARSession.configure downgrades unsupported modes to DISABLED before ARCore runs.
        assertFalse(shouldOccludePlanes(Config.DepthMode.DISABLED))
    }

    @Test fun `changing configuration turns off stale depth then restores occlusion`() {
        assertTrue(shouldOccludePlanes(Config.DepthMode.AUTOMATIC))
        assertFalse(shouldOccludePlanes(Config.DepthMode.DISABLED))
        assertTrue(shouldOccludePlanes(Config.DepthMode.AUTOMATIC))
    }

    @Test fun `plane opt-out wins for every configured depth mode`() {
        Config.DepthMode.values().forEach { mode ->
            assertFalse(shouldOccludePlanes(mode, enabled = false))
        }
    }

    @Test fun `plane opt-out can be reversed while depth stays enabled`() {
        assertTrue(shouldOccludePlanes(Config.DepthMode.AUTOMATIC))
        assertFalse(shouldOccludePlanes(Config.DepthMode.AUTOMATIC, enabled = false))
        assertTrue(shouldOccludePlanes(Config.DepthMode.AUTOMATIC, enabled = true))
    }

    @Test fun `plain scene leaves model occlusion under explicit app control`() {
        val source = File("src/main/java/io/github/sceneview/ar/ARSceneView.kt").readText()
        val writes = Regex("""cameraStream\??\.isDepthOcclusionEnabled\s*=\s*([^\n]+)""")
            .findAll(source).map { it.groupValues[1].trim() }.toList()
        assertEquals(listOf("enabled"), writes)
        assertTrue(source.contains("applyModelDepthOcclusion(sceneUnderstanding) { enabled ->"))
        assertTrue(source.contains("arPlaneRenderer.isDepthOcclusionEnabled = planeDepthOcclusion"))
        val publicSignature = source.substringAfter("fun ARSceneView(").substringBefore("\n) {")
        assertTrue(publicSignature.contains("depthMode: Config.DepthMode? = null"))
        assertTrue(publicSignature.contains("planeDepthOcclusion: Boolean = true"))
        val alias = source.substringAfter("fun ARScene(").substringBefore("\n) = ARSceneView(")
        assertTrue(alias.contains("planeDepthOcclusion: Boolean = true"))
    }

    @Test fun `placement scenes never infer model occlusion from depth availability`() {
        listOf("PlacementScene.kt", "AutoPlacementScene.kt").forEach { name ->
            val source = File("src/main/java/io/github/sceneview/ar/$name").readText()
            assertFalse("$name must leave the default camera stream under app control",
                source.contains("isDepthOcclusionEnabled"))
            assertFalse("$name must not opt in to grouped model occlusion",
                source.contains("sceneUnderstanding ="))
            val streams = Regex("""\bcameraStream\s*(?::[^=,\n]+)?=(?!=)[^\n]*""")
                .findAll(source).map { it.value.trim() }.toList()
            if (name == "PlacementScene.kt") {
                assertTrue("PlacementScene must use ARSceneView's default camera stream", streams.isEmpty())
            } else {
                assertEquals(
                    "AutoPlacementScene must forward the caller's stream unchanged",
                    listOf(
                        "cameraStream: ARCameraStream? = rememberARCameraStream(materialLoader),",
                        "cameraStream = cameraStream,",
                    ),
                    streams,
                )
            }
        }
    }
}
