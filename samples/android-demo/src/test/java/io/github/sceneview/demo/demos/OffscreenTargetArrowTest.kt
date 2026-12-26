package io.github.sceneview.demo.demos

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rGB")
class OffscreenTargetArrowTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun `the arrow announces the direction and the displayed distance`() {
        val target = mutableStateOf(OffscreenTarget(0f, 0.75f))
        composeRule.setContent { OffscreenTargetArrow(target.value) }
        composeRule.onNodeWithContentDescription("Butterfly to the right, 75 cm away").assertExists()
        target.value = OffscreenTarget((-PI / 2).toFloat(), 0.5f)
        composeRule.onNodeWithContentDescription("Butterfly above, 50 cm away").assertExists()
    }
}
