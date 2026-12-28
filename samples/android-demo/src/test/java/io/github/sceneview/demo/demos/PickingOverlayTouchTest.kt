package io.github.sceneview.demo.demos

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.demos.internal.TotemPartId
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Touch-isolation, TalkBack focusable stage + custom actions, single-announcement live region,
 * and French 125% / 200% font-scale no-truncation tests for the Picking & Collision chrome.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr-rFR-w360dp-h800dp-notnight-440dpi")
class PickingOverlayTouchTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun tappingStatusPillDoesNotLeakToSceneBehindIt() {
        var backgroundClicks by mutableIntStateOf(0)
        composeRule.setContent {
            SceneViewDemoTheme(darkTheme = false, dynamicColor = false) {
                Box(modifier = Modifier.clickable { backgroundClicks++ }) {
                    PickingSingleLineStatusPill(
                        text = "Totem d'atelier · Arche cobalt",
                        spokenDescription = "Totem d'atelier · Arche cobalt",
                    )
                }
            }
        }

        val pill = composeRule.onNodeWithContentDescription("Totem d'atelier · Arche cobalt")
        pill.performTouchInput {
            click(center)
            click(Offset(width * 0.25f, centerY))
        }
        composeRule.waitForIdle()
        assertEquals("Taps on the status pill must never fall through to the 3D view", 0, backgroundClicks)
    }

    private fun assertFrenchPromptFitsWithoutTruncation(fontScale: Float) {
        val frenchPrompt = "Touchez ou poussez une pièce"
        var layoutResult: TextLayoutResult? = null
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = fontScale),
            ) {
                SceneViewDemoTheme(darkTheme = false, dynamicColor = false) {
                    Box(modifier = Modifier.width(328.dp)) {
                        PickingSingleLineStatusPill(
                            text = frenchPrompt,
                            spokenDescription = frenchPrompt,
                            onTextLayout = { layoutResult = it },
                        )
                    }
                }
            }
        }

        val node = composeRule.onNodeWithContentDescription(frenchPrompt).assertIsDisplayed()
        val semanticsConfig = node.fetchSemanticsNode().config
        assertEquals(LiveRegionMode.Polite, semanticsConfig[SemanticsProperties.LiveRegion])
        assertFalse(
            "clearAndSetSemantics must strip duplicate Text semantics so TalkBack reads the pill once",
            SemanticsProperties.Text in semanticsConfig,
        )
        assertNotNull(layoutResult)
        assertFalse(
            "French prompt at ${(fontScale * 100).toInt()}% font scale on 360 dp phone must not truncate",
            layoutResult!!.hasVisualOverflow,
        )
    }

    @Test
    fun statusPillMergesSemanticsAndWrapsWithoutTruncationInFrenchAt125Percent() {
        assertFrenchPromptFitsWithoutTruncation(1.25f)
    }

    @Test
    fun statusPillWrapsWithoutTruncationInFrenchAt200Percent() {
        assertFrenchPromptFitsWithoutTruncation(2.0f)
    }

    @Test
    fun talkBackStageHasFocusableDescriptionAndCustomActionsForEveryTotemPiece() {
        val selected = mutableListOf<TotemPartId>()
        val stageDesc = "Sculpture 3D Totem d'atelier. Utilisez les actions pour sélectionner une pièce."
        composeRule.setContent {
            SceneViewDemoTheme(darkTheme = false, dynamicColor = false) {
                Box(
                    modifier = Modifier
                        .width(320.dp)
                        .testTag("totem-stage")
                        .totemAccessibilityActions(
                            stageDescription = stageDesc,
                            actionLabelFor = { "Sélectionner ${it.gltfName}" },
                            onSelectPart = { selected.add(it) },
                        ),
                )
            }
        }

        val config = composeRule.onNodeWithTag("totem-stage").fetchSemanticsNode().config
        assertEquals(listOf(stageDesc), config[SemanticsProperties.ContentDescription])
        val actions = config[SemanticsActions.CustomActions]
        assertEquals("Every sculpted piece must have a TalkBack selection action", TotemPartId.entries.size, actions.size)
        assertTrue(actions.first { it.label == "Sélectionner cobalt_arch" }.action())
        assertEquals(listOf(TotemPartId.CobaltArch), selected)
    }
}
