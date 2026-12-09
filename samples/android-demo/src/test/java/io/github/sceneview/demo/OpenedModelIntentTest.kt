package io.github.sceneview.demo

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.saveable.SaverScope
import io.github.sceneview.core.threemf.ThreeMfUnit
import androidx.core.os.bundleOf
import io.github.sceneview.demo.demos.OpenedScanIntent
import io.github.sceneview.demo.demos.rerunSessionStore
import io.github.sceneview.demo.demos.internal.RerunCapturePack
import io.github.sceneview.demo.demos.internal.RerunScanFile
import io.github.sceneview.demo.demos.internal.RerunSessionStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import io.github.sceneview.demo.demos.OpenedModelSaver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Tests for "Open with SceneView" (#3482) — the ingress that lets a `.3mf` shared out of ChatGPT
 * land in this app.
 *
 * The two things worth pinning are the two that silently break the feature: which intents are
 * treated as a file (a deep link must not be), and which name/MIME pairs count as a model (a share
 * sheet labels a `.3mf` `application/octet-stream`, so the extension has to carry that case). Both
 * are pure functions; Robolectric is here only for a real `android.net.Uri` parser.
 */
@RunWith(RobolectricTestRunner::class)
class OpenedModelIntentTest {

    @Test
    fun `a VIEW intent on a file is a model`() {
        val uri = Uri.parse("content://com.android.providers.downloads/document/42")
        val intent = Intent(Intent.ACTION_VIEW, uri)

        assertEquals(uri, OpenedModelIntent.modelUri(intent))
    }

    @Test
    fun `a SEND intent carries its file in EXTRA_STREAM`() {
        val uri = Uri.parse("content://media/external/downloads/17")
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "model/3mf"
            putExtra(Intent.EXTRA_STREAM, uri)
        }

        assertEquals(uri, OpenedModelIntent.modelUri(intent))
    }

    @Test
    fun `a deep link is not a file`() {
        // Both deep-link shapes reach the same activity through their own VIEW filters;
        // DeepLinkRouter owns them, and treating either as a file would try to open a demo id.
        assertNull(
            OpenedModelIntent.modelUri(
                Intent(Intent.ACTION_VIEW, Uri.parse("sceneview://demo/model-viewer"))
            )
        )
        assertNull(
            OpenedModelIntent.modelUri(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://sceneview.dev/open?demo=ar-placement"))
            )
        )
    }

    @Test
    fun `a launcher intent carries no file`() {
        assertNull(OpenedModelIntent.modelUri(Intent(Intent.ACTION_MAIN)))
        assertNull(OpenedModelIntent.modelUri(null))
    }

    @Test
    fun `a 3mf is recognised by extension even when the sender calls it a binary blob`() {
        // This is the case that actually happens: most Android share sheets have no MIME type
        // registered for 3MF and fall back to octet-stream.
        assertTrue(OpenedModelIntent.looksLikeModel("dragon.3mf", "application/octet-stream"))
        assertTrue(OpenedModelIntent.looksLikeModel("DRAGON.3MF", null))
        assertTrue(OpenedModelIntent.looksLikeModel("chatgpt export.3mf", "*/*"))
    }

    @Test
    fun `a 3mf is recognised by MIME type when there is no file name`() {
        // A content:// URI often has no usable name — the declared type is all there is.
        assertTrue(OpenedModelIntent.looksLikeModel(null, "model/3mf"))
        assertTrue(
            OpenedModelIntent.looksLikeModel(
                null,
                "application/vnd.ms-package.3dmanufacturing-3dmodel+xml"
            )
        )
        assertTrue(OpenedModelIntent.looksLikeModel(null, "model/gltf-binary; charset=utf-8"))
    }

    @Test
    fun `glTF rides along with 3MF`() {
        assertTrue(OpenedModelIntent.looksLikeModel("helmet.glb", null))
        assertTrue(OpenedModelIntent.looksLikeModel("helmet.gltf", null))
    }

    @Test
    fun `STL OBJ and PLY are recognised by extension and MIME type`() {
        for (extension in listOf("stl", "obj", "ply")) {
            assertTrue(
                OpenedModelIntent.looksLikeModel("part.$extension", "application/octet-stream")
            )
            assertTrue(OpenedModelIntent.looksLikeModel("PART.${extension.uppercase()}", null))
        }
        assertTrue(OpenedModelIntent.looksLikeModel(null, "model/stl"))
        assertTrue(OpenedModelIntent.looksLikeModel(null, "model/x.stl-binary"))
        assertTrue(OpenedModelIntent.looksLikeModel(null, "application/sla"))
        assertTrue(OpenedModelIntent.looksLikeModel(null, "application/vnd.ms-pki.stl"))
        assertTrue(OpenedModelIntent.looksLikeModel(null, "model/obj"))
        assertTrue(OpenedModelIntent.looksLikeModel(null, "application/x-ply"))
    }

    @Test
    fun `anything else is refused`() {
        // The manifest's octet-stream filter is broad by necessity; this is the layer that
        // keeps a PDF or a ZIP from reaching the loader and failing with no explanation.
        assertFalse(OpenedModelIntent.looksLikeModel("invoice.pdf", "application/octet-stream"))
        assertFalse(OpenedModelIntent.looksLikeModel("archive.zip", "application/zip"))
        assertFalse(OpenedModelIntent.looksLikeModel("photo.jpg", "image/jpeg"))
        assertFalse(OpenedModelIntent.looksLikeModel(null, "application/octet-stream"))
        assertFalse(OpenedModelIntent.looksLikeModel(null, null))
    }

    // A file's own bytes are the last word, and on a real share the only word. See
    // `OpenedModelIntent.stage`: measured on emulator-5554, a shared `.3mf` arrives with no
    // queryable display name AND `application/octet-stream`, so both metadata signals are blank.

    @Test
    fun `a real 3MF is recognised from its bytes alone`() {
        val file = temporary("no-name-no-type")
        file.writeBytes(threeMfBytes())

        assertEquals("3mf", OpenedModelIntent.detectFormat(file))
        // The pair that arrives from a share sheet, which metadata alone would refuse.
        assertFalse(OpenedModelIntent.looksLikeModel(null, "application/octet-stream"))
    }

    @Test
    fun `a plain ZIP is not a 3MF`() {
        // A .docx, a .jar and any ordinary archive all open with `PK`; ZIP magic alone would
        // claim every one of them, so the package has to be opened and looked into.
        val file = temporary("archive")
        file.writeBytes(zipOf("notes.txt" to "hello"))

        assertNull(OpenedModelIntent.detectFormat(file))
    }

    @Test
    fun `glTF is recognised binary and text`() {
        val glb = temporary("binary")
        glb.writeBytes("glTF".toByteArray() + byteArrayOf(2, 0, 0, 0, 32, 0, 0, 0))
        assertEquals("glb", OpenedModelIntent.detectFormat(glb))

        val gltf = temporary("text")
        gltf.writeText("""{ "asset": { "version": "2.0" }, "scenes": [] }""")
        assertEquals("gltf", OpenedModelIntent.detectFormat(gltf))
    }

    // STL, OBJ and PLY are the formats a share sheet most often hands over as a nameless
    // `application/octet-stream` (#3490): no extension, no model MIME, only the bytes.

    @Test
    fun `a binary STL is recognised from its bytes alone, past the sniffed header too`() {
        val small = temporary("one-facet")
        small.writeBytes(binaryStl(facets = 1))
        assertEquals("stl", OpenedModelIntent.detectFormat(small))

        // 84 + 50 × 200 bytes: the facet count only matches the file's length, which the 4 KiB
        // header alone cannot show.
        val large = temporary("two-hundred-facets")
        large.writeBytes(binaryStl(facets = 200))
        assertEquals("stl", OpenedModelIntent.detectFormat(large))
    }

    @Test
    fun `an ASCII STL is recognised from its bytes alone`() {
        val file = temporary("ascii-stl")
        file.writeText(
            """
            solid part
              facet normal 0 0 1
                outer loop
                  vertex 0 0 0
                  vertex 10 0 0
                  vertex 0 10 0
                endloop
              endfacet
            endsolid part
            """.trimIndent()
        )
        assertEquals("stl", OpenedModelIntent.detectFormat(file))
    }

    @Test
    fun `an OBJ is recognised from its bytes alone`() {
        val file = temporary("obj")
        file.writeText("# exported\nv 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n")
        assertEquals("obj", OpenedModelIntent.detectFormat(file))
    }

    @Test
    fun `a PLY is recognised from its bytes alone`() {
        val file = temporary("ply")
        file.writeText(
            "ply\nformat ascii 1.0\nelement vertex 3\nproperty float x\nproperty float y\n" +
                "property float z\nelement face 1\nproperty list uchar int vertex_indices\n" +
                "end_header\n0 0 0\n1 0 0\n0 1 0\n3 0 1 2\n"
        )
        assertEquals("ply", OpenedModelIntent.detectFormat(file))
    }

    @Test
    fun `a nameless octet-stream STL is staged, and named for the format its bytes proved`() {
        val context = RuntimeEnvironment.getApplication()
        val shared = temporary("shared file")
        shared.writeBytes(binaryStl(facets = 3))

        val opened = OpenedModelIntent.stage(context, Uri.fromFile(shared), "application/octet-stream")

        assertEquals("shared file.stl", opened?.displayName)
        assertEquals("stl", opened?.displayName?.let(OpenedModelIntent::unitLessFormat))
    }

    @Test
    fun `a file reopened in metres goes to AR as the re-converted file, at its measured size`() {
        // A 2-unit STL is read in millimetres; the user answers "metres". The re-converted GLB is
        // the opened file from then on: it, not the staged original, is what AR must place, and
        // the viewer's 2 m measurement belongs to it alone.
        val context = RuntimeEnvironment.getApplication()
        val shared = temporary("bracket.stl")
        shared.writeText(
            """
            solid part
              facet normal 0 0 1
                outer loop
                  vertex 0 0 0
                  vertex 2 0 0
                  vertex 0 2 0
                endloop
              endfacet
            endsolid part
            """.trimIndent()
        )
        val opened = OpenedModelIntent.stage(context, Uri.fromFile(shared), "model/stl")!!

        val reopened = OpenedModelIntent.reopenAt(opened, ThreeMfUnit.METER)!!

        assertEquals(opened.displayName, reopened.displayName)
        assertTrue(reopened.location != opened.location)
        assertEquals(2f, glbPositionMax(File(Uri.parse(reopened.location).path!!)), 1e-4f)
        // Measured on the re-converted instance: claimed for it, never for the original.
        assertEquals(2f, reopened.arMeasuredSizeMeters(reopened.location, 2f))
        assertNull(opened.arMeasuredSizeMeters(reopened.location, 2f))
    }

    @Test
    fun `an AR size is only claimed for a real measurement of the file itself`() {
        val file = OpenedModel("file:///cache/opened-model", "part.3mf")
        assertEquals(0.06f, file.arMeasuredSizeMeters("file:///cache/opened-model", 0.06f))
        assertNull(file.arMeasuredSizeMeters(null, 0.06f))
        assertNull(file.arMeasuredSizeMeters("file:///cache/opened-model", null))
        assertNull(file.arMeasuredSizeMeters("file:///cache/opened-model", 0f))
        assertNull(file.arMeasuredSizeMeters("file:///cache/opened-model", Float.NaN))
    }

    /** Largest coordinate of a GLB's first accessor `max`, read from its JSON chunk. */
    private fun glbPositionMax(glb: File): Float {
        val bytes = glb.readBytes()
        val jsonLength = ByteBuffer.wrap(bytes, 12, 4).order(ByteOrder.LITTLE_ENDIAN).int
        val json = String(bytes, 20, jsonLength, Charsets.UTF_8)
        val max = Regex(""""max"\s*:\s*\[([^\]]*)]""").find(json)!!.groupValues[1]
        return max.split(',').maxOf { it.trim().toFloat() }
    }

    @Test
    fun `an unrelated file is refused by content too`() {
        val text = temporary("prose")
        text.writeText("this is not a model, it is a shopping list")
        assertNull(OpenedModelIntent.detectFormat(text))

        val json = temporary("other-json")
        json.writeText("""{ "name": "not a model" }""")
        assertNull(OpenedModelIntent.detectFormat(json))

        assertNull(OpenedModelIntent.detectFormat(temporary("empty")))
    }

    @Test
    fun `every advertised extension is one the code accepts`() {
        // The manifest lists path patterns; this object lists extensions. A file type advertised
        // in one and missing from the other opens the chooser and then fails to load.
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val advertised = Regex("""android:pathPattern="\.\*\\\\\.([A-Za-z0-9]+)"""")
            .findAll(manifest)
            .map { it.groupValues[1].lowercase() }
            .toSet()

        assertTrue("no pathPattern found in the manifest", advertised.isNotEmpty())
        // `.svscan` and `.rrd` are the advertised files that are not models: MainActivity hands
        // them to the Rerun demo (OpenedScanIntent) before the model path ever sees them.
        assertEquals(OpenedModelIntent.SupportedExtensions + "svscan" + "rrd", advertised)
    }

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun temporary(name: String): File = temporaryFolder.newFile(name)

    /** A binary STL: an 80-byte header, a little-endian facet count, then 50 bytes per facet. */
    private fun binaryStl(facets: Int): ByteArray {
        val buffer = ByteBuffer.allocate(84 + 50 * facets).order(ByteOrder.LITTLE_ENDIAN)
        buffer.position(80)
        buffer.putInt(facets)
        repeat(facets) { index ->
            val x = index.toFloat()
            // Normal, three vertices, attribute byte count.
            floatArrayOf(0f, 0f, 1f, x, 0f, 0f, x + 1f, 0f, 0f, x, 1f, 0f).forEach(buffer::putFloat)
            buffer.putShort(0)
        }
        return buffer.array()
    }

    // ── The delivery across an activity recreation ───────────────────────────

    @Test
    fun `a file handed to the viewer is not staged again by a recreated activity`() {
        val delivery = OpenedFileDelivery.restore(null)
        assertFalse(delivery.consumed)
        delivery.consume(delivery.ticket)

        val recreated = OpenedFileDelivery.restore(Bundle().also(delivery::save))
        assertTrue(recreated.consumed)
    }

    @Test
    fun `a staging the recreation cut short runs again`() {
        // Saved while the copy was still running: nothing was handed over.
        val delivery = OpenedFileDelivery.restore(null)

        assertFalse(OpenedFileDelivery.restore(Bundle().also(delivery::save)).consumed)
    }

    @Test
    fun `a second explicit open is a new delivery`() {
        val delivery = OpenedFileDelivery.restore(null)
        delivery.consume(delivery.ticket)

        delivery.rearm()
        assertFalse(delivery.consumed)
        // And it survives a recreation that lands before its own hand-over.
        assertFalse(OpenedFileDelivery.restore(Bundle().also(delivery::save)).consumed)

        delivery.consume(delivery.ticket)
        assertTrue(OpenedFileDelivery.restore(Bundle().also(delivery::save)).consumed)
    }

    @Test
    fun `a staging a newer intent overtook does not consume that intent's delivery`() {
        val delivery = OpenedFileDelivery.restore(null)
        val first = delivery.ticket
        delivery.rearm()

        delivery.consume(first)
        assertFalse(delivery.consumed)
    }

    @Test
    fun `late staging and a late acknowledgement of A leave B pending`() {
        val owner = OpenedFileDelivery()
        val ticketA = owner.ticket
        owner.publish(ticketA, "model-viewer", Bundle())
        val observedA = owner.deliveries.value!!
        owner.rearm()
        owner.publish(owner.ticket, "model-viewer", Bundle())
        val observedB = owner.deliveries.value!!

        owner.publish(ticketA, "model-viewer", Bundle())
        owner.deliver(observedA) { error("stale navigation") }
        assertFalse(owner.consumed)
        assertSame(observedB, owner.deliveries.value)
        owner.deliver(observedB) { assertSame(observedB, it) }
        assertTrue(owner.consumed)
        assertNull(owner.deliveries.value)
    }

    @Test
    fun `two owners opening the same URI restore only their own delivery`() {
        val first = OpenedFileDelivery()
        val second = OpenedFileDelivery()
        val sameUri = Uri.parse("content://provider/scan.svscan")
        for (owner in listOf(first, second)) {
            owner.publish(owner.ticket, OpenedScanIntent.DEMO_ID, bundleOf("uri" to sameUri))
        }
        val waiting = second.deliveries.value!!
        first.deliver(first.deliveries.value!!) {}
        val restored = OpenedFileDelivery.restore(Bundle().also(first::save))
        assertEquals(first.ticket, restored.ticket)
        assertNotEquals(restored.ticket, waiting.ticket)
        assertTrue(restored.consumed)
        assertNull(restored.deliveries.value)
        assertSame(waiting, second.deliveries.value)
        val restoredSecond = OpenedFileDelivery.restore(Bundle().also(second::save))
        assertEquals(waiting.ticket, restoredSecond.deliveries.value?.ticket)
        restored.deliver(waiting) { error("another activity's file") }
    }

    @Test
    fun `an unacknowledged scan retries the committed import after losing its source`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val owner = OpenedFileDelivery()
        // Android saved state before the IO worker committed its session.
        val snapshot = Bundle().also(owner::save)
        val pack = RerunCapturePack(
            "{}".toByteArray(),
            """{"t":1,"type":"camera_pose","entity":"world/camera","translation":[0,0,0],"quaternion":[0,0,0,1]}""".toByteArray(),
            byteArrayOf(),
        )
        val external = temporary("room.svscan").apply { writeBytes(RerunScanFile.write(pack)) }
        val uri = Uri.fromFile(external)
        // Interrupt the source-hash write. A session must not list until that write succeeds.
        val store = rerunSessionStore(context)
        val dir = store.directoryOf(owner.ticket.uppercase())
        val blocked = File(dir, RerunSessionStore.SOURCE_HASH + ".partial")
        assertTrue(blocked.mkdirs())
        assertTrue(OpenedScanIntent.importIfScan(context, uri, owner.ticket)!!.isFailure)
        assertTrue(store.list().isEmpty())
        assertTrue(blocked.delete())

        val first = OpenedScanIntent.importIfScan(context, uri, owner.ticket)!!.getOrThrow()
        assertTrue(external.delete())

        val recreated = OpenedFileDelivery.restore(snapshot)
        assertFalse(recreated.consumed)
        val retried = OpenedScanIntent.importIfScan(context, uri, recreated.ticket)!!.getOrThrow()
        assertEquals(first.id, retried.id)
        assertEquals(listOf(first.id), store.list().map { it.id })
    }

    // ── The viewer's opened file across a restore ────────────────────────────

    @Test
    fun `a saved viewer keeps its own staged bytes after another viewer opens a model`() {
        val context = RuntimeEnvironment.getApplication()
        val source = temporary("bracket.stl")
        val firstBytes = binaryStl(1)
        source.writeBytes(firstBytes)
        val first = OpenedModelIntent.stage(context, Uri.fromFile(source), "model/stl")!!
        val saved = first.descriptor()

        source.writeBytes(binaryStl(3))
        val second = OpenedModelIntent.stage(context, Uri.fromFile(source), "model/stl")!!
        assertNotEquals(first.location, second.location)
        assertArrayEquals(firstBytes, OpenedModelSaver.restore(saved)!!.file()!!.readBytes())
        // A saved identity for A cannot validate B, even when both display names match.
        saved[0] = second.location
        assertNull(OpenedModelSaver.restore(saved))
        assertNull(OpenedModelSaver.restore(arrayListOf(first.location, first.displayName)))
    }

    @Test
    fun `a conversion interrupted before adoption restores the unanswered original`() {
        val source = temporary("bracket.stl").apply { writeBytes(binaryStl(3)) }
        val original = OpenedModelIntent.stage(RuntimeEnvironment.getApplication(), Uri.fromFile(source), "model/stl")!!
        val converted = OpenedModelIntent.reopenAt(original, ThreeMfUnit.METER)!!
        // The worker has finished but the viewer still holds the original at snapshot time.
        val before = OpenedModelSaver.restore(original.descriptor())!!
        assertEquals(original.location, before.location)
        assertNull(before.unit)
        val after = OpenedModelSaver.restore(converted.descriptor())!!
        assertEquals(converted.location, after.location)
        assertEquals(ThreeMfUnit.METER, after.unit)
    }

    @Test
    fun `a viewer showing no opened file saves none`() {
        assertNull(with(OpenedModelSaver) { SaverScope { true }.save(null) })
    }

    @Test
    fun `an opened file whose staged copy is gone is not restored`() {
        val source = temporary("bracket.stl").apply { writeBytes(binaryStl(1)) }
        val opened = OpenedModelIntent.stage(RuntimeEnvironment.getApplication(), Uri.fromFile(source), "model/stl")!!
        val saved = with(OpenedModelSaver) { SaverScope { true }.save(opened) }!!
        assertEquals(opened, OpenedModelSaver.restore(saved))
        assertTrue(opened.file()!!.delete())
        assertNull(OpenedModelSaver.restore(saved))
    }

    /** A minimal but genuine 3MF package: an OPC ZIP holding a `3D/3dmodel.model` part. */
    private fun threeMfBytes(): ByteArray = zipOf(
        "[Content_Types].xml" to
            """<?xml version="1.0"?><Types xmlns="http://schemas.openxmlformats.org/""" +
            """package/2006/content-types"><Default Extension="model" ContentType="application/""" +
            """vnd.ms-package.3dmanufacturing-3dmodel+xml"/></Types>""",
        "3D/3dmodel.model" to
            """<?xml version="1.0"?><model unit="millimeter"><resources><object id="1"><mesh>""" +
            """<vertices><vertex x="0" y="0" z="0"/><vertex x="10" y="0" z="0"/>""" +
            """<vertex x="0" y="10" z="0"/></vertices>""" +
            """<triangles><triangle v1="0" v2="1" v3="2"/></triangles>""" +
            """</mesh></object></resources><build><item objectid="1"/></build></model>"""
    )

    private fun zipOf(vararg entries: Pair<String, String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }
}
