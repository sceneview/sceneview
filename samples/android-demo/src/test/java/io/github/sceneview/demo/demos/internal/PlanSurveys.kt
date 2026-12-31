package io.github.sceneview.demo.demos.internal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import kotlin.math.abs
import kotlin.math.hypot

/**
 * A room over the outline [corners] (x, y pairs in metres, clockwise on the page, y down), every
 * wall seen but the [unseen] ones, whose lengths are estimates. With [spread] 0 it is a room
 * traced corner by corner: each figure measured end to end, none with a scatter. With a [spread]
 * it reads like a scan, each figure carrying it, the area [areaSpread]. When it is not [measured],
 * a wall and the ceiling are missing, and its width is the one figure of the room it gives.
 */
internal fun planSurvey(
    vararg corners: Float,
    spread: Float = 0f,
    height: Float? = 2.5f,
    areaSpread: Float = spread,
    unseen: Set<Int> = emptySet(),
    measured: Boolean = true,
): RoomSurvey {
    val n = corners.size / 2
    val walls = List(n) { i ->
        val j = (i + 1) % n
        val ax = corners[i * 2]
        val ay = corners[i * 2 + 1]
        val bx = corners[j * 2]
        val by = corners[j * 2 + 1]
        val length = hypot(bx - ax, by - ay)
        val seen = i !in unseen
        SurveyWall(
            tag = ('A' + i).toString(),
            ax = ax,
            ay = ay,
            bx = bx,
            by = by,
            length = SurveyFigure.of(length, spread, estimate = !seen),
            seenShare = if (seen) 1f else 0f,
            seen = seen,
            unseen = if (seen) emptyList() else listOf(0f..length),
        )
    }
    var twice = 0f
    for (i in 0 until n) {
        val j = (i + 1) % n
        twice += corners[i * 2] * corners[j * 2 + 1] - corners[j * 2] * corners[i * 2 + 1]
    }
    val length = (0 until n).maxOf { corners[it * 2] }
    val width = (0 until n).maxOf { corners[it * 2 + 1] }
    return RoomSurvey(
        walls = walls,
        planLength = length,
        planWidth = width,
        length = SurveyFigure(length, spread).takeIf { measured },
        width = SurveyFigure(width, spread),
        area = SurveyFigure(abs(twice) / 2, areaSpread).takeIf { measured },
        perimeter = SurveyFigure(walls.sumOf { it.length.value.toDouble() }.toFloat(), spread).takeIf { measured },
        ceilingHeight = height?.takeIf { measured }?.let { SurveyFigure(it, spread) },
        gaps = listOfNotNull(
            SurveyGap.MissingWall.takeIf { !measured },
            SurveyGap.Ceiling.takeIf { !measured || height == null },
        ),
        floorY = 0f,
        floorThickness = 0f,
        yaw = 0f,
    )
}

/** The plan's words in English, its figures in [units], its scale bar read through [scaleBar]. */
internal fun planWording(units: MeasureUnitSystem = MeasureUnitSystem.Metric, scaleBar: String = "%1\$s m") = SurveyWording(
    heading = "%1\$s · %2\$s",
    area = "Floor area",
    dimensions = "Length × width",
    perimeter = "Perimeter",
    height = "Ceiling height",
    volume = "Volume",
    rooms = "Rooms",
    room = "Room %1\$d",
    total = "Total",
    span = "Between facing walls",
    walls = "Walls",
    wall = "Wall %1\$s",
    notSeen = "not seen",
    notMeasured = "not measured",
    estimated = "estimated",
    estimateNote = "≈ and dashed walls are estimates.",
    spreadNote = "± is the scatter of the scan, not an accuracy.",
    notice = "Indicative plan — not a certified measurement.",
    madeWith = "Made with SceneView.",
    scaleBar = scaleBar,
    gaps = mapOf(
        SurveyGap.NoDepth to "This scan has no depth.",
        SurveyGap.NoWalls to "Scan the walls.",
        SurveyGap.WallEnd to "Walk along the wall to the corner.",
        SurveyGap.MissingWall to "Scan the missing wall.",
        SurveyGap.ObliqueWall to "This wall is not square to the others.",
        SurveyGap.Ceiling to "Raise the phone to the ceiling.",
    ),
    units = units,
    door = "Door",
    window = "Window",
    netWallArea = "Net wall area",
)

/** [planWording] with its figures in feet and inches. */
internal fun imperialWording(scaleBar: String = "%1\$s ft") = planWording(MeasureUnitSystem.Imperial, scaleBar)

/** A fixed stand-in for a font: each character is half the text's size wide. */
internal val planMetrics = PlanMetrics(1f) { text, size -> text.length * size * 0.5f }

/** Fails when a text or a line of [drawing] leaves the page, or when two of its texts overlap. */
internal fun assertClean(drawing: RoomPlanDrawing) {
    val texts = drawing.texts
    for (i in texts.indices) {
        val a = texts[i]
        val onPage = a.left >= 0f && a.top >= 0f && a.right <= drawing.width && a.bottom <= drawing.height
        assertTrue("${a.text} leaves the page", onPage)
        for (j in i + 1 until texts.size) assertFalse("${a.text} over ${texts[j].text}", a.overlaps(texts[j]))
    }
    for (line in drawing.lines) {
        val onPage = minOf(line.x0, line.x1) >= -0.5f && maxOf(line.x0, line.x1) <= drawing.width + 0.5f &&
            minOf(line.y0, line.y1) >= -0.5f && maxOf(line.y0, line.y1) <= drawing.height + 0.5f
        assertTrue("a ${line.stroke} line leaves the page", onPage)
    }
}
