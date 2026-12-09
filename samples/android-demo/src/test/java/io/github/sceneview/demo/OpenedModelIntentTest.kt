package io.github.sceneview.demo

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.saveable.SaverScope
import io.github.sceneview.core.threemf.ThreeMfUnit
import io.github.sceneview.demo.demos.ModelUnitSaver
import io.github.sceneview.demo.demos.OpenedModelSaver
import io.github.sceneview.demo.demos.RerunInbox
import io.github.sceneview.demo.demos.importSession
import io.github.sceneview.demo.demos.internal.RerunCapturePack
import io.github.sceneview.demo.demos.internal.RerunScanFile
import io.github.sceneview.demo.demos.internal.RerunSessionStore
import io.github.sceneview.demo.demos.rerunSessionStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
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
        OpenedModelIntent.sweep(context, keep = null)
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

        val reopened = OpenedModelIntent.reopenAt(context, opened.displayName, ThreeMfUnit.METER)!!

        assertEquals(opened.displayName, reopened.displayName)
        assertTrue(reopened.location != opened.location)
        assertEquals(2f, glbPositionMax(File(Uri.parse(reopened.location).path!!)), 1e-4f)
        // Measured on the re-converted instance: claimed for it, never for the original.
        assertEquals(2f, reopened.arMeasuredSizeMeters(reopened.location, 2f))
        assertNull(opened.arMeasuredSizeMeters(reopened.location, 2f))
        OpenedModelIntent.sweep(context, keep = null)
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
        // them to the Rerun demo (RerunInbox) before the model path ever sees them.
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
    fun `two activities can claim their own pending delivery of the same URI`() {
        val first = Robolectric.buildActivity(MainActivity::class.java).get()
        val second = Robolectric.buildActivity(MainActivity::class.java).get()
        val uri = Uri.parse("content://provider/room.svscan")
        RerunInbox.post(first, uri, first.openedDelivery.ticket)
        val a = first.pendingScan!!
        RerunInbox.post(second, uri, second.openedDelivery.ticket)
        val b = second.pendingScan!!
        try {
            assertFalse(RerunInbox.claim(b, first))
            assertTrue(RerunInbox.claim(a, first))
            assertTrue(RerunInbox.claim(b, second))
        } finally {
            RerunInbox.read(a)
            RerunInbox.read(b)
        }
    }

    @Test
    fun `both tickets recover the same scan after its source disappears`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val store = rerunSessionStore(context)
        val pack = RerunCapturePack(
            "{}".toByteArray(),
            """{"t":1,"type":"camera_pose","entity":"world/camera","translation":[0,0,0],"quaternion":[0,0,0,1]}""".toByteArray(),
            byteArrayOf(),
        )
        val file = temporary("room.svscan").apply { writeBytes(RerunScanFile.write(pack)) }
        val uri = Uri.fromFile(file)
        val delivery = OpenedFileDelivery()
        // Android takes each snapshot before the import returns to the landing.
        val first = Bundle().also(delivery::save)
        val dir = store.directoryOf(delivery.ticket.toString().uppercase())
        val blocked = File(dir, RerunSessionStore.SOURCE_HASH + ".partial")
        assertTrue(blocked.mkdirs())
        assertTrue(importSession(context, store, uri, delivery.ticket).isFailure)
        assertTrue(store.list().isEmpty())
        assertNull(store.sessionForDelivery(delivery.ticket))
        assertTrue(blocked.delete())

        val kept = importSession(context, store, uri, delivery.ticket).getOrThrow()
        delivery.rearm()
        val second = Bundle().also(delivery::save)
        assertFalse(OpenedFileDelivery.restore(first).ticket == delivery.ticket)
        assertEquals(kept.id, importSession(context, store, uri, delivery.ticket).getOrThrow().id)
        assertTrue(file.delete())
        for (snapshot in listOf(first, second)) {
            val restored = OpenedFileDelivery.restore(snapshot)
            assertFalse(restored.consumed)
            assertTrue(RerunInbox.accepts(context, uri, restored.ticket))
            assertEquals(kept.id, importSession(context, store, uri, restored.ticket).getOrThrow().id)
        }
        assertEquals(listOf(kept.id), store.list().map { it.id })
    }

    // ── The viewer's opened file across a restore ────────────────────────────

    @Test
    fun `viewer snapshots retain the original before adoption and the converted file afterwards`() {
        val context = RuntimeEnvironment.getApplication()
        val file = temporary("bracket.stl").apply { writeBytes(binaryStl(3)) }
        val original = OpenedModelIntent.stage(context, Uri.fromFile(file), "model/stl")!!
        fun snapshot(model: OpenedModel) = with(OpenedModelSaver) { SaverScope { true }.save(model) }!!

        val before = snapshot(original)
        val converted = OpenedModelIntent.reopenAt(context, original.displayName, ThreeMfUnit.METER)!!
        assertEquals(original, OpenedModelSaver.restore(before))
        assertEquals(converted, OpenedModelSaver.restore(snapshot(converted)))
        val unit = with(ModelUnitSaver) { SaverScope { true }.save(ThreeMfUnit.METER) }!!
        assertEquals(ThreeMfUnit.METER, ModelUnitSaver.restore(unit))
        OpenedModelIntent.sweep(context, keep = null)
    }

    @Test
    fun `a viewer showing no opened file saves none`() {
        assertNull(with(OpenedModelSaver) { SaverScope { true }.save(null) })
    }

    @Test
    fun `an opened file whose staged copy is gone is not restored`() {
        val staged = temporaryFolder.newFile("opened-model").apply { writeBytes(byteArrayOf(1)) }
        val opened = OpenedModel(location = Uri.fromFile(staged).toString(), displayName = "bracket.stl")
        val saved = with(OpenedModelSaver) { SaverScope { true }.save(opened) }!!

        staged.delete()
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
