package io.github.sceneview.demo.demos

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import io.github.sceneview.demo.demos.internal.MeasureUnitSystem
import io.github.sceneview.demo.demos.internal.PlanMetrics
import io.github.sceneview.demo.demos.internal.ResultFloor
import io.github.sceneview.demo.demos.internal.RoomPlanLayout
import io.github.sceneview.demo.demos.internal.SurveyReport
import io.github.sceneview.demo.demos.internal.structuredSurvey
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.StageChrome
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The plan of a scanned room, in light and in dark (#4735): its floor squared by the grid every
 * result view stands on, a line every quarter metre. Each run leaves its render in
 * `build/plan-renders/` (not committed).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RerunPlanLookRenderTest {

    @get:Rule
    val composeRule = createComposeRule()

    /** 4 × 3 m, read off a scan: on the page, its frame is the scan's. */
    private val survey = structuredSurvey(0f, 0f, 4f, 0f, 4f, 3f, 0f, 3f)

    private class Render(val image: Bitmap, val origin: FloatArray, val pxPerMetre: Float)

    /** Shows the room's plan under [chrome], saves its drawing as [name]. */
    private fun render(chrome: StageChrome, name: String): Render {
        var words: PlanWords? = null
        var unit = 0f
        composeRule.setContent {
            words = rememberPlanWords(MeasureUnitSystem.Metric, Locale.UK)
            val density = LocalDensity.current
            unit = density.density * density.fontScale.coerceAtMost(1.3f)
            CompositionLocalProvider(LocalStageChrome provides chrome) {
                RerunPlanView(
                    survey = survey, title = "Scanned room", date = null,
                    units = MeasureUnitSystem.Metric, locale = Locale.UK,
                )
            }
        }
        composeRule.waitForIdle()
        val image = composeRule.onNodeWithTag(RERUN_PLAN_DRAWING_TAG).captureToImage().asAndroidBitmap()
        File("build/plan-renders").apply { mkdirs() }.resolve("$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        // The layout the card drew, laid out again on the same size.
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val metrics = PlanMetrics(unit) { text, size ->
            paint.textSize = size
            paint.measureText(text)
        }
        val texts = SurveyReport.planTexts(survey, words!!.survey)
        val drawing = RoomPlanLayout.layout(survey, texts, image.width.toFloat(), image.height.toFloat(), metrics)
        val origin = ResultFloor.planOrigin(drawing, survey)!!
        return Render(image, origin, drawing.pxPerMetre)
    }

    private fun Render.x(u: Float) = (origin[0] + u * pxPerMetre).roundToInt()
    private fun Render.y(v: Float) = (origin[1] + v * pxPerMetre).roundToInt()

    private fun luminance(argb: Int) = 0.299f * Color.red(argb) + 0.587f * Color.green(argb) + 0.114f * Color.blue(argb)

    /** How many of the room's inner quarter-metre lines cross the floor a little above its bottom wall. */
    private fun Render.gridLinesAcross(): Int {
        val row = y(2.375f)
        val from = x(0.1f)
        val to = x(3.9f)
        val floor = (from..to).map { luminance(image.getPixel(it, row)) }.sorted().let { it[it.size / 2] }
        return (1..15).count { k ->
            val at = x(k * 0.25f)
            (at - 2..at + 2).any { abs(luminance(image.getPixel(it, row)) - floor) > GRID_CONTRAST }
        }
    }

    private fun assertLook(chrome: StageChrome, name: String) {
        val lines = render(chrome, name).gridLinesAcross()
        assertTrue("$lines of the 15 inner grid lines cross the floor", lines >= 14)
    }

    @Test
    fun `in light the plan stands on its grid`() =
        assertLook(StageChrome.Light, "look-light")

    @Test
    fun `in dark the plan stands on its grid`() =
        assertLook(StageChrome.Media, "look-dark")

    private companion object {
        /** A grid line's least step in luminance from the floor it crosses. */
        const val GRID_CONTRAST = 8f
    }
}
