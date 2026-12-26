package io.github.sceneview.core.splat

import io.github.sceneview.core.model.ModelFormat
import io.github.sceneview.core.model.UnsupportedModelFormat
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RawSplatParserTest {
    // First 32 bytes of Splatware's CC0 Color study (https://splatware.com/samples).
    private val first = bytesOf(
        0xcd, 0xcc, 0x4c, 0xbf, 0x66, 0x66, 0x26, 0x3f, 0, 0, 0, 0,
        0xcd, 0xcc, 0xcc, 0x3c, 0xcd, 0xcc, 0xcc, 0x3c, 0xcd, 0xcc, 0xcc, 0x3c,
        80, 220, 230, 235, 255, 128, 128, 128,
    )

    @Test
    fun decodesPublicRecordWithoutReapplyingActivationsOrChangingAxes() {
        val cloud = SplatParser.fromSplat(first)
        assertEquals(1, cloud.count)
        assertContentEquals(floatArrayOf(-0.8f, 0.65f, 0f), cloud.positions)
        assertContentEquals(floatArrayOf(0.025f, 0.025f, 0.025f), cloud.scales)
        assertContentEquals(floatArrayOf(0f, 0f, 0f, 1f), cloud.rotations)
        assertContentEquals(floatArrayOf(80f / 255, 220f / 255, 230f / 255), cloud.colors)
        assertEquals(235f / 255, cloud.opacities[0], 1e-7f)
    }

    @Test
    fun sameCaptureAsInriaPlyMatchesToByteQuantization() {
        // DC +/- sqrt(pi) maps to 1/0, logit +/- ln(3) to 3/4 and 1/4.
        val ply = buildPly(
            listOf(
                "x", "y", "z", "f_dc_0", "f_dc_1", "f_dc_2", "opacity",
                "scale_0", "scale_1", "scale_2", "rot_0", "rot_1", "rot_2", "rot_3",
            ),
            listOf(
                floatArrayOf(1f, -2f, 3f, 1.7724539f, 0f, -1.7724539f, 1.0986123f,
                    -0.6931472f, 0f, 0.6931472f, 0.5f, -0.5f, 0.5f, 0.5f),
                floatArrayOf(-4f, 5f, -6f, -1.7724539f, 1.7724539f, 0f, -1.0986123f,
                    0f, -1.3862944f, -0.6931472f, 0.8f, 0f, -0.6f, 0f),
            ),
        )
        val raw = record(1f, -2f, 3f, 0.5f, 1f, 2f, 255, 127, 0, 191, 192, 64, 192, 192) +
            record(-4f, 5f, -6f, 1f, 0.25f, 0.5f, 0, 255, 127, 63, 230, 128, 51, 128)
        val a = SplatParser.parse(ply)
        val b = SplatParser.parse(raw, "scan.splat")
        assertEquals(2, b.count)
        assertContentEquals(a.positions, b.positions)
        assertContentEquals(floatArrayOf(0.5f, 1f, 2f, 1f, 0.25f, 0.5f), b.scales)
        assertContentEquals(floatArrayOf(-0.5f, 0.5f, 0.5f, 0.5f), b.rotations.copyOf(4))
        for (i in a.scales.indices) assertEquals(a.scales[i], b.scales[i], 1e-6f)
        for (i in a.colors.indices) assertEquals(a.colors[i], b.colors[i], 1f / 255)
        for (i in a.opacities.indices) assertEquals(a.opacities[i], b.opacities[i], 1f / 255)
        for (i in a.rotations.indices) assertEquals(a.rotations[i], b.rotations[i], 1f / 128)
        assertEquals(1f, quatLength(b.rotations, 4), 1e-6f)
    }

    @Test
    fun needsExplicitFormatOrExtensionEvenForAnAlignedValidRecord() {
        val url = "https://example.org/capture.v2.SpLaT?download=.ply#part"
        assertEquals(ModelFormat.SPLAT, ModelFormat.sniff(url, first))
        assertEquals(1, SplatParser.parse(first, url).count)
        assertFailsWith<UnsupportedModelFormat> { ModelFormat.sniff(null, first) }
        assertFailsWith<SplatParseException> { SplatParser.parse(first) }
        for (name in listOf("scan.ply", "scan.spz", "scan.ksplat", "https://host/scan?next=.splat", "//host/scan#.splat")) {
            assertFailsWith<SplatParseException> { SplatParser.parse(first, name) }
        }
        // A valid float can have the same low two bytes as gzip magic.
        val collision = first.copyOf().apply { bytesOf(0x1f, 0x8b).copyInto(this) }
        assertEquals(1, SplatParser.parse(collision, url).count)
    }

    @Test
    fun aDecodedSplatNameCanContainAHash() {
        for (name in listOf("scan #1.splat", "scan#1.splat", "/scans/scan?.splat")) {
            assertEquals(ModelFormat.SPLAT, ModelFormat.sniff(name, first))
            assertEquals(1, SplatParser.parse(first, name).count)
        }
    }

    @Test
    fun anObjWhoseVerticesPassAllNumericSplatChecksIsStillAMesh() {
        val obj = ("v 0 0 0\nv 1 0 0\nv 0 1 0\ng wheel\n" +
            "v 0 0 1\nf 1 2 3\nf 2 3 4\ng other\n").encodeToByteArray()
        assertEquals(64, obj.size)
        assertEquals(ModelFormat.OBJ, ModelFormat.sniff("scan.splat", obj))
        val error = assertFailsWith<SplatParseException> { SplatParser.parse(obj, "scan.splat") }
        assertTrue("OBJ" in error.message.orEmpty())
        assertFailsWith<SplatParseException> { SplatParser.fromSplat(obj) }
    }

    @Test
    fun budgetIsForFourteenFloatsPerRecordOnTopOfInput() {
        val pair = first + first
        assertEquals(2, SplatParser.parse(pair, "a.splat", 112L).count)
        val error = assertFailsWith<SplatParseException> { SplatParser.parse(pair, "a.splat", 111L) }
        assertTrue("budget" in error.message.orEmpty())
        assertFailsWith<SplatParseException> { SplatParser.fromSplat(first, -1L) }
    }

    @Test
    fun rejectsEmptyPartialAndUnrelatedAlignedFiles() {
        for (size in listOf(0, 1, 31, 33, 63)) {
            val error = assertFailsWith<SplatParseException> { SplatParser.parse(first.copyOf(size), "a.splat") }
            assertTrue("32" in error.message.orEmpty())
        }
        for (other in listOf(ByteArray(32), "glTF".encodeToByteArray().copyOf(64), ByteArray(96) { 0x20 })) {
            assertFailsWith<SplatParseException> { SplatParser.parse(other, "a.splat") }
        }
    }

    @Test
    fun validatesEveryRecordBeforeHandingItToTheRenderer() {
        for (bad in listOf(Float.NaN, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, Float.MAX_VALUE)) {
            assertInvalid("position", first.copyOf().apply { putFloat(8, bad) })
            assertInvalid("scale", first.copyOf().apply { putFloat(12, bad) })
        }
        for (scale in listOf(0f, -1f, 30000f)) {
            assertInvalid("scale", first.copyOf().apply { putFloat(20, scale) })
        }
        for (value in listOf(0, 128, 255)) {
            assertInvalid("quaternion", first.copyOf().apply { fill(value.toByte(), 28, 32) })
        }
    }

    private fun assertInvalid(field: String, bad: ByteArray) {
        val error = assertFailsWith<SplatParseException> { SplatParser.fromSplat(first + bad) }
        val message = error.message.orEmpty()
        assertTrue(field in message && "point 1" in message, message)
    }

    private fun record(x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, vararg rgbaWxyz: Int) =
        ByteArray(24).apply {
            floatArrayOf(x, y, z, sx, sy, sz).forEachIndexed { i, number -> putFloat(i * 4, number) }
        } + bytesOf(*rgbaWxyz)

    private fun ByteArray.putFloat(offset: Int, number: Float) {
        repeat(4) { this[offset + it] = (number.toRawBits() ushr (8 * it)).toByte() }
    }
}
