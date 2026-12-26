package io.github.sceneview.demo.demos

import io.github.sceneview.demo.demos.internal.ArDebugTrace
import io.github.sceneview.demo.demos.internal.ReplayManifest
import io.github.sceneview.demo.demos.internal.RerunReplayAssets
import io.github.sceneview.demo.demos.internal.RerunScanFile
import io.github.sceneview.demo.demos.internal.model.CleanModelCorpusTest
import io.github.sceneview.demo.demos.internal.model.SurfelSplats
import io.github.sceneview.demo.demos.internal.of
import io.github.sceneview.demo.demos.internal.parseArDebugLog
import io.github.sceneview.demo.demos.internal.ScanResultFraming
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The example is the bundled room replay; what a result opens on is checked on a scan read from a file. */
class ScanExampleTest {
    private val dir = listOf(
        File("src/main/assets"),
        File("samples/android-demo/src/main/assets"),
    ).first { File(it, RerunReplayAssets.DIR).isDirectory }

    private val manifest = requireNotNull(ReplayManifest.parse(String(fileCapture.manifest)))
    private val trace = ArDebugTrace.of(parseArDebugLog(fileCapture.log))
    private val dense = ReplayDenseLayer.of(manifest, fileCapture.media)
    private val media = RerunReplayMedia(trace, manifest, emptyMap(), emptyMap(), fileCapture.media, dense = dense)

    @Test
    fun `the bundled room is a replay with photos and planes rather than a model result`() {
        val roomManifest = requireNotNull(ReplayManifest.parse(File(dir, RerunReplayAssets.MANIFEST).readText()))
        val roomArchive = File(dir, RerunReplayAssets.MEDIA).readBytes()
        val roomTrace = ArDebugTrace.of(File(dir, RerunReplayAssets.LOG).useLines { parseArDebugLog(it) })
        val room = RerunReplayMedia(roomTrace, roomManifest, emptyMap(), emptyMap(), roomArchive)
        assertNull(RerunModelSource.of(pack = null, media = room))
        assertTrue("the room has no video strip", roomTrace.imageCount > 0)
        assertTrue("the room has no planes to measure", roomTrace.lastPlanes().isNotEmpty())
        assertNotNull("the room has no floor", roomManifest.floorY)
        for (i in 0 until roomTrace.imageCount) {
            val span = requireNotNull(roomManifest.media[roomTrace.imagePath(i)])
            assertTrue(span.offset + span.length <= roomArchive.size)
        }
    }

    @Test
    fun `a scan opened from a file has a surfel result`() {
        val source = RerunModelSource.of(pack = fileCapture, media = media)
        assertTrue("no result to open: $source", source is RerunModelSource.Surfels)
    }

    @Test
    fun `the result offers its Photo layer in every build, with splats to draw`() {
        val source = RerunModelSource.of(pack = fileCapture, media = media)
        assertTrue(photoOffered(source, dense?.cloud))
        val cloud = requireNotNull(photoCloudOf(source, dense?.cloud))
        assertTrue(SurfelSplats.of(cloud).count > 0)
        // Reopened from its kept model, with no source to build from, the scan's surfels still offer it.
        assertTrue(photoOffered(source = null, surfels = dense?.cloud))
    }

    @Test
    fun `the result opens on the scan's own surfels, framed as its model will be`() {
        val source = RerunModelSource.of(pack = fileCapture, media = media)
        val cloud = requireNotNull(photoFirstCloud(source, dense?.cloud)) { "the result opens on a bare stage" }
        val frame = requireNotNull(ScanResultFraming.of(cloud))
        // A box a few metres wide, standing on its floor: the room, not a speck nor the horizon.
        val width = frame.local[3] - frame.local[0]
        val depth = frame.local[5] - frame.local[2]
        assertTrue("framed ${width} m by ${depth} m", width in 2f..40f && depth in 2f..40f)
        // The QA room is ray-cast first: it opens on its model, as before.
        assertNull(photoFirstCloud(RerunModelSource.Synthetic(), surfels = null))
    }

    @Test
    fun `the Photo layer grows in the order the scan found it, most of it in the first second`() {
        assertEquals(0f, grownShare(0f), 0f)
        assertEquals(1f, grownShare(1f), 0f)
        assertEquals(1f, grownShare(2f), 0f)
        assertTrue("a third of the way in", grownShare(1_000f / GROW_MS) > 0.75f)
        var last = 0f
        for (step in 1..GROW_STEPS) {
            val share = grownShare(step.toFloat() / GROW_STEPS)
            assertTrue(share >= last)
            last = share
        }
        // Half grown: the first half of the splats, less those their face hides.
        val faces = booleanArrayOf(true, false, true, true, true, true)
        assertArrayEquals(booleanArrayOf(true, false, true, false, false, false), grownFilter(faces, 6, 0.5f))
        assertArrayEquals(booleanArrayOf(true, true, false, false), grownFilter(null, 4, 0.5f))
        // Whole: the faces' own filter, not a copy — the scene compares it by identity.
        assertSame(faces, grownFilter(faces, 6, 1f))
        assertNull(grownFilter(null, 4, 1f))
    }

    @Test
    fun `the finished model takes the Photo preview's place unless a layer was chosen`() {
        val opened = ResultLayers(offered = true, photoFirst = true)
        assertTrue(opened.photoPicked)
        assertEquals(0f, opened.grown, 0f)
        assertFalse("the model is not there yet", opened.handsOverToModel(modelReady = false, busy = false))
        assertFalse("a film is being taken of it", opened.handsOverToModel(modelReady = true, busy = true))
        assertTrue(opened.handsOverToModel(modelReady = true, busy = false))
        opened.userPicked = true
        assertFalse("the user chose Photo", opened.handsOverToModel(modelReady = true, busy = false))
        // A result that opens on its model has nothing to hand over, and is whole from the start.
        val onModel = ResultLayers(offered = true)
        assertFalse(onModel.handsOverToModel(modelReady = true, busy = false))
        assertEquals(1f, onModel.grown, 0f)
    }

    private companion object {
        /** The ray-cast room as the recorder saves it, written to a scan file and read back. */
        val fileCapture by lazy {
            requireNotNull(RerunScanFile.read(RerunScanFile.write(CleanModelCorpusTest().syntheticRecording())))
        }
    }
}
