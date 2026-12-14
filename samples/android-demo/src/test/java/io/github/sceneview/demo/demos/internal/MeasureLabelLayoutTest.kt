package io.github.sceneview.demo.demos.internal

import dev.romainguy.kotlin.math.Float3
import io.github.sceneview.math.Position
import java.util.Locale
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Measure's AR labels never pile up (2026 walkthrough, "Measure your space"): one label per
 * measured segment, laid out by rank so none covers another, a moved label tied back to its
 * anchor, and the live length always on the line being drawn.
 */
class MeasureLabelLayoutTest {

    // Standing 2 m back from the origin at eye height, looking down -Z, phone upright.
    private val eye = Position(0f, 1.5f, 2f)
    private val right = Float3(1f, 0f, 0f)
    private val up = Float3(0f, 1f, 0f)

    // The AR nodes' label: 0.12 x 0.03 m at scale 1, lifted 0.025 m.
    private fun layout(spots: List<MeasureLabelSpot>) =
        measureLabelLayout(spots, eye, right, up, labelWidth = 0.12f, labelHeight = 0.03f, lift = 0.025f)

    private fun spot(key: String, at: Position, rank: MeasureLabelRank = MeasureLabelRank.Segment, length: Float = 1f) =
        MeasureLabelSpot(key, key, at, rank, length)

    /** Image-plane rectangle of a placed label, as the layout measures it (without its air). */
    private fun rect(p: MeasureLabelPlaced): FloatArray {
        val v = Float3(p.position.x - eye.x, p.position.y - eye.y, p.position.z - eye.z)
        val anchor = p.spot.anchor
        val a = Float3(anchor.x - eye.x, anchor.y - eye.y, anchor.z - eye.z)
        val depth = -a.z
        val scale = measureLabelScale(kotlin.math.sqrt(a.x * a.x + a.y * a.y + a.z * a.z))
        return floatArrayOf(v.x / depth, v.y / depth, 0.06f * scale / depth, 0.015f * scale / depth)
    }

    private fun assertNoOverlap(placed: List<MeasureLabelPlaced>) {
        for (i in placed.indices) for (j in i + 1 until placed.size) {
            val a = rect(placed[i])
            val b = rect(placed[j])
            val overlap = abs(a[0] - b[0]) < a[2] + b[2] && abs(a[1] - b[1]) < a[3] + b[3]
            assertFalse("${placed[i].spot.key} covers ${placed[j].spot.key}", overlap)
        }
    }

    @Test
    fun `labels far apart stay on their anchors, with no leader`() {
        val placed = layout(listOf(spot("a", Position(-0.8f, 0f, 0f)), spot("b", Position(0.8f, 0f, 0f))))
        assertEquals(2, placed.size)
        placed.forEach { assertFalse(it.spot.key, it.leader) }
    }

    @Test
    fun `two labels on the same spot are both shown, the second moved and tied back`() {
        val at = Position(0f, 0f, 0f)
        val placed = layout(listOf(spot("long", at, length = 2f), spot("short", at, length = 0.3f)))
        assertEquals(2, placed.size)
        assertFalse("the longer segment keeps its anchor", placed.first { it.spot.key == "long" }.leader)
        assertTrue("the shorter one moves", placed.first { it.spot.key == "short" }.leader)
        assertNoOverlap(placed)
    }

    @Test
    fun `the live length stays on the line being drawn and pushes a settled one aside`() {
        val at = Position(0.1f, 0f, 0f)
        val placed = layout(
            listOf(spot("segment", at), spot("live", at, MeasureLabelRank.Live)),
        )
        val live = placed.first { it.spot.key == "live" }
        assertFalse(live.leader)
        assertTrue(placed.first { it.spot.key == "segment" }.leader)
    }

    @Test
    fun `a room's area keeps the floor's centre over a segment that runs through it`() {
        val at = Position(0f, 0f, -0.5f)
        val placed = layout(listOf(spot("segment", at, length = 3f), spot("area", at, MeasureLabelRank.Area)))
        assertFalse(placed.first { it.spot.key == "area" }.leader)
    }

    @Test
    fun `a corner of short walls no longer stacks its pills`() {
        // Five labels within a hand's width of each other: the walkthrough's illegible block.
        val spots = (0 until 5).map { i -> spot("s$i", Position(0.02f * i, 0f, 0.01f * i), length = 0.2f + i * 0.01f) } +
            spot("height", Position(0.03f, 0.05f, 0f), MeasureLabelRank.Height)
        val placed = layout(spots)
        assertNoOverlap(placed)
        // The height and the longest segments win the four slots; the rest wait for the camera.
        assertTrue(placed.any { it.spot.key == "height" })
        assertTrue(placed.size < spots.size)
    }

    @Test
    fun `a label behind the camera is left out`() {
        val placed = layout(listOf(spot("behind", Position(0f, 1.5f, 3f))))
        assertTrue(placed.isEmpty())
    }

    @Test
    fun `one label per segment, plus the walls' height and the room's area`() {
        val f = MeasureUnitSystem.forLocale(Locale.FRANCE)
        val len: (Float) -> String = { formatMeasureLength(it, f, Locale.FRANCE) }
        val area: (Float) -> String = { formatMeasureArea(it, f, Locale.FRANCE) }
        val square = listOf(Position(0f, 0f, 0f), Position(3f, 0f, 0f), Position(3f, 0f, -4f), Position(0f, 0f, -4f))

        val distance = MeasureFigure(mode = MeasureMode.Distance, points = square)
        val open = measureFigureLabelSpots(0, distance, square, measureFigureNumbers(distance, square), 0f, len, area)
        assertEquals(3, open.count { it.rank == MeasureLabelRank.Segment })
        assertEquals(open.size, open.map { it.key }.toSet().size)

        val room = MeasureFigure(mode = MeasureMode.Room, points = square, closed = true, height = 2.5f)
        val numbers = measureFigureNumbers(room, square)
        val roomSpots = measureFigureLabelSpots(1, room, square, numbers, 2.5f, len, area)
        assertEquals(4, roomSpots.count { it.rank == MeasureLabelRank.Segment })
        assertEquals(1, roomSpots.count { it.rank == MeasureLabelRank.Height })
        assertEquals(1, roomSpots.count { it.rank == MeasureLabelRank.Area })
        assertTrue(roomSpots.all { it.key.startsWith("f1-") })
    }
}
