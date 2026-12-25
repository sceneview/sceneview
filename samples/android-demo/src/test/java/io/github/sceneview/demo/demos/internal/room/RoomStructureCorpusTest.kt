package io.github.sceneview.demo.demos.internal.room

import io.github.sceneview.demo.demos.RerunCaptureBuilder
import io.github.sceneview.demo.demos.internal.ArDebugEvent
import io.github.sceneview.demo.demos.internal.DenseFusion
import io.github.sceneview.demo.demos.internal.FakeRerunImageCodec
import io.github.sceneview.demo.demos.internal.ReplayManifest
import io.github.sceneview.demo.demos.internal.RerunScanFile
import io.github.sceneview.demo.demos.internal.ScanDevice
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.math.abs

/**
 * The room engine over a folder of real recordings, for whoever holds them:
 *
 * ```
 * SCENEVIEW_SCAN_CORPUS=/path/to/scans SCENEVIEW_SCAN_OUT=/path/to/out \
 *   ./gradlew :samples:android-demo:testDebugUnitTest --rerun --tests '*RoomStructureCorpusTest*'
 * ```
 *
 * Each `*.svscan`, `*.rrd` or kept session directory (the app's `rerun/sessions/<id>/`, pulled from a
 * phone) gets `<name>.json` (area, height, perimeter, walls with their lengths
 * and whether each was seen or deduced, openings; the area measured from ARCore's planes beside the
 * engine's; timings) and `<name>.png` (the plan from above). Without the two variables the real-scan test is
 * skipped; the synthetic one always runs the same path on a recording built here.
 */
class RoomStructureCorpusTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `the corpus of real scans`() {
        val corpus = System.getenv(CORPUS)
        val out = System.getenv(OUT)
        assumeTrue("$CORPUS and $OUT not set", !corpus.isNullOrBlank() && !out.isNullOrBlank())
        val results = RoomCorpus.run(File(corpus!!), File(out!!))
        assertTrue("no *.svscan, *.rrd or session directory under $corpus", results.isNotEmpty())
    }

    @Test
    fun `the corpus runs end to end on a synthetic recording`() {
        val room = RoomStructureTest.OPENINGS
        val pack = syntheticPack()
        val corpus = folder.newFolder("corpus")
        File(corpus, "synthetic-room.svscan").writeBytes(RerunScanFile.write(pack))
        val out = folder.newFolder("out")

        val results = RoomCorpus.run(corpus, out)

        val result = results.single()
        assertNull(result.error)
        val structure = assertNotNull(result.structure).let { result.structure!! }
        val area = structure.area!!.value
        assertTrue("area $area for ${room.area}", abs(area - room.area) / room.area < MAX_ERROR)

        val root = Json.parseToJsonElement(File(out, "synthetic-room.json").readText()).jsonObject
        val after = root["after"]!!.jsonObject
        assertEquals(area, after["area"]!!.jsonObject["value"]!!.jsonPrimitive.float, 1e-4f)
        assertEquals(4, after["walls"]!!.jsonArray.size)
        assertEquals(2, after["openings"]!!.jsonArray.size)
        val png = File(out, "synthetic-room.png").readBytes()
        assertTrue("a plan image", png.size > PlanCanvas.SIGNATURE.size && png.copyOf(PlanCanvas.SIGNATURE.size).contentEquals(PlanCanvas.SIGNATURE))
        assertEquals(1, Json.parseToJsonElement(File(out, "summary.json").readText()).jsonArray.size)
    }

    @Test
    fun `a kept session directory reads like its scan file`() {
        val pack = syntheticPack()
        val corpus = folder.newFolder("corpus")
        File(corpus, "room.svscan").writeBytes(RerunScanFile.write(pack))
        val session = File(corpus, "sessions/0F1E2D3C").apply { mkdirs() }
        for ((name, bytes) in pack.files()) File(session, name).writeBytes(bytes)

        val results = RoomCorpus.run(corpus, folder.newFolder("out")).associateBy { it.name }

        assertEquals(setOf("room", "0F1E2D3C"), results.keys)
        val file = results.getValue("room").structure!!.area!!.value
        val kept = results.getValue("0F1E2D3C").structure!!.area!!.value
        assertEquals(file, kept, 1e-4f)
    }

    /** [RoomStructureTest.OPENINGS] recorded and built into a capture, as the phone keeps it. */
    private fun syntheticPack() = runBlocking {
        val capture = RoomStructureTest.capture("openings", RoomStructureTest.OPENINGS)
        val lens = ReplayManifest.parse(String(FakeRerunImageCodec.showcase().manifest))!!.lens
        val device = ScanDevice("android", "Pixel 9", ScanDevice.TIER_DEPTH, ScanDevice.SOURCE_RAW_DEPTH)
        RerunCaptureBuilder.build(eventsOf(capture), lens, emptyList(), device, capture.cloud, DenseFusion.VOXEL_M)
    }

    /** The journal a phone would keep of [capture]: its walk. */
    private fun eventsOf(capture: SyntheticCapture): List<ArDebugEvent> =
        capture.poses.mapIndexed { i, pose -> ArDebugEvent.CameraPose(i * FRAME_NANOS, pose) }

    companion object {
        private const val CORPUS = "SCENEVIEW_SCAN_CORPUS"
        private const val OUT = "SCENEVIEW_SCAN_OUT"
        private const val MAX_ERROR = 0.01f
        private const val FRAME_NANOS = 100_000_000L
    }
}
