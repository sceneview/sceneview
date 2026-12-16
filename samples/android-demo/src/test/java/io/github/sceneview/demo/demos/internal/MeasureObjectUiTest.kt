package io.github.sceneview.demo.demos.internal

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Review and repeat on both themes. Editor input and provenance are covered by MeasureObjectTest. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rUS-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MeasureObjectUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `review identifies manual values and repeats only width in light theme`() = review(false)
    @Test fun `review identifies manual values and repeats only width in dark theme`() = review(true)

    @Test fun savingRoundedInchesWithoutEditingPreservesTheOriginalMeasurement() {
        val width = ObjectDimension.Width
        val value = ObjectMeasureValue(53.5, ObjectMeasureProvenance.Manual)
        val measure = ObjectMeasure<Int>(
            stage = ObjectMeasureStage.Review,
            dimensions = mapOf(width to ObjectMeasureDimension(value = value)),
        )
        var saved: Double? = null
        compose.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                MeasureObjectCard(measure, true, null, {
                    saved = it.dimension(width).value?.millimeters
                }, MeasureUnitSystem.Imperial)
            }
        }
        compose.onNodeWithText("Width: 2.11 in · manual").performScrollTo().performClick()
        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle { assertNull(saved) }
        compose.onNodeWithText("Width: 2.11 in · manual").performScrollTo().performClick()
        compose.onNodeWithText("2.11").performTextReplacement("2.12")
        compose.onNodeWithText("2.12").performTextReplacement("2.11")
        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle { assertNull(saved) }

        compose.onNodeWithText("Width: 2.11 in · manual").performScrollTo().performClick()
        compose.onNodeWithText("2.11").performTextReplacement("2.5")
        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle { assertEquals(63.5, requireNotNull(saved), 0.0001) }
    }

    private fun review(dark: Boolean) {
        compose.setContent {
            SceneViewDemoTheme(darkTheme = dark) {
                var measure by remember { mutableStateOf(ObjectMeasure<Int>(
                    stage = ObjectMeasureStage.Review,
                    dimensions = mapOf(
                        ObjectDimension.Length to ObjectMeasureDimension(value = ObjectMeasureValue(220.0, ObjectMeasureProvenance.Measured)),
                        ObjectDimension.Width to ObjectMeasureDimension(value = ObjectMeasureValue(53.5, ObjectMeasureProvenance.Manual)),
                        ObjectDimension.Height to ObjectMeasureDimension(value = ObjectMeasureValue(35.0, ObjectMeasureProvenance.Measured)),
                    ),
                )) }
                Column {
                    MeasureObjectCard(measure, true, null, { measure = it }, MeasureUnitSystem.Metric)
                    MeasureObjectButton(measure, { measure = it }, {})
                }
            }
        }
        compose.onNodeWithText("220 mm × 53.5 mm × 35 mm").assertIsDisplayed()
        compose.onNodeWithText(OBJECT_MEASURE_UNCERTAINTY).assertIsDisplayed()
        compose.onNodeWithText("Width: 53.5 mm · manual").assertIsDisplayed()
        compose.onAllNodesWithText("Repeat")[1].performScrollTo().performClick()
        compose.onNodeWithText("Capture width · 2 of 3").assertIsDisplayed()
        compose.onNodeWithText("L: 220 mm").assertIsDisplayed()
        compose.onNodeWithText("H: 35 mm").assertIsDisplayed()
        compose.onNodeWithText("Capture endpoint 1").assertIsDisplayed()
    }
}
