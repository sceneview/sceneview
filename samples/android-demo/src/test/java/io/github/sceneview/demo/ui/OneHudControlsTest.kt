package io.github.sceneview.demo.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.LocalDemoSceneCover
import io.github.sceneview.demo.LocalDemoSceneRestingCover
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demoSceneFrame
import io.github.sceneview.demo.demos.ConfiguratorBottomPanel
import io.github.sceneview.demo.demos.ConfiguratorTrayTab
import io.github.sceneview.demo.demos.ContactShadowControls
import io.github.sceneview.demo.demos.ContactShadowSurfaceMode
import io.github.sceneview.demo.demos.EnvironmentSwatches
import io.github.sceneview.demo.demos.LightingRig
import io.github.sceneview.demo.demos.LightingSettingsControls
import io.github.sceneview.demo.demos.OnStageRigPill
import io.github.sceneview.demo.demos.SpatialAudioHudPill
import io.github.sceneview.demo.demos.SwitchRow
import io.github.sceneview.demo.demos.internal.ConfiguratorLighting
import io.github.sceneview.demo.demos.internal.FalloffMode
import io.github.sceneview.demo.demos.internal.LightingStage
import io.github.sceneview.demo.demos.internal.PartStyleOverride
import io.github.sceneview.demo.demos.internal.configuratorBundledCredit
import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.StageChrome
import io.github.sceneview.sample.ui.LabeledSlider
import io.github.sceneview.sample.ui.StudioSlider
import io.github.sceneview.sample.ui.StudioSliderDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-w411dp-h891dp-notnight-440dpi")
class OneHudControlsTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `Tab skips disabled sliders and keys finish each labeled adjustment on release`() {
        var value by mutableFloatStateOf(5f)
        val finished = mutableListOf<Float>()
        rule.setContent {
            Column {
                StudioSlider(0f, {}, enabled = false)
                LabeledSlider(
                    label = "Speed",
                    value = value,
                    onValueChange = { value = it },
                    valueRange = 1f..9f,
                    steps = 3,
                    decimals = 0,
                    onValueChangeFinished = { finished += value },
                )
            }
        }
        rule.onRoot().performKeyInput { pressKey(Key.Tab) }
        val slider = rule.onNodeWithContentDescription("Speed").assertIsFocused()
        slider.performKeyInput { keyDown(Key.DirectionRight) }
        slider.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "7"))
        assertTrue(finished.isEmpty())
        slider.performKeyInput { keyUp(Key.DirectionRight) }
        slider.performKeyInput { pressKey(Key.MoveHome) }
        slider.performKeyInput { pressKey(Key.MoveEnd) }
        rule.waitForIdle()
        assertEquals(listOf(7f, 1f, 9f), finished)
    }

    @Test
    fun `RTL mirrors horizontal keys on a continuous StudioSlider`() {
        var value by mutableFloatStateOf(50f)
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                StudioSlider(value, { value = it }, Modifier.testTag("slider"), valueRange = 0f..100f)
            }
        }
        val slider = rule.onNodeWithTag("slider").requestFocus().assertIsFocused()
        slider.performKeyInput { pressKey(Key.DirectionRight) }
        rule.waitForIdle()
        assertEquals(49f, value, 0.001f)
        slider.performKeyInput { pressKey(Key.DirectionLeft) }
        rule.waitForIdle()
        assertEquals(50f, value, 0.001f)
    }

    @Test
    fun `cancelling an active scrub finishes it once so playback can resume`() = interruptScrub(disable = false)

    @Test
    fun `disabling a slider during a scrub finishes it once`() = interruptScrub(disable = true)

    private fun interruptScrub(disable: Boolean) {
        var value by mutableFloatStateOf(0.5f)
        var enabled by mutableStateOf(true)
        var finishes = 0
        rule.setContent {
            StudioSlider(
                value = value,
                onValueChange = { value = it },
                modifier = Modifier.testTag("scrub"),
                enabled = enabled,
                onValueChangeFinished = { finishes++ },
            )
        }
        val slider = rule.onNodeWithTag("scrub")
        slider.performTouchInput {
            down(center)
            moveTo(percentOffset(0.65f, 0.5f))
            moveTo(percentOffset(0.8f, 0.5f))
        }
        rule.waitForIdle()
        assertTrue(value > 0.5f)
        assertEquals(0, finishes)
        if (disable) {
            enabled = false
            slider.assertIsNotEnabled()
            assertEquals(1, finishes)
        }
        slider.performTouchInput { cancel() }
        rule.waitForIdle()
        assertEquals(1, finishes)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `the 12 dp thumb is centered on the 4 dp track`() {
        rule.setContent {
            Box(Modifier.width(300.dp)) {
                StudioSlider(
                    value = 0.5f,
                    onValueChange = {},
                    modifier = Modifier.testTag("slider"),
                    colors = StudioSliderDefaults.colors(thumbColor = Color.Red, activeTrackColor = Color.Blue),
                )
            }
        }
        val pixels = rule.onNodeWithTag("slider").captureToImage().toPixelMap()
        val middle = pixels.height / 2
        val rows = 0 until pixels.height
        // At mdpi each row is one dp. Sample the solid center of each shape.
        val track = rows.filter { with(pixels[pixels.width / 4, it]) { blue - red > 0.5f } }
        val thumb = rows.filter { with(pixels[pixels.width / 2, it]) { red - blue > 0.5f } }
        assertEquals((middle - 2 until middle + 2).toList(), track)
        assertEquals((middle - 6 until middle + 6).toList(), thumb)
    }

    @Test
    fun `StudioSlider meets 48 dp touch target and exposes TalkBack progress actions`() {
        var value by mutableFloatStateOf(2f)
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                Box(Modifier.width(300.dp)) {
                    StudioSlider(
                        value = value,
                        onValueChange = { value = it },
                        valueRange = 0f..10f,
                        steps = 9,
                        modifier = Modifier.fillMaxWidth().testTag("slider"),
                    )
                }
            }
        }
        val slider = rule.onNodeWithTag("slider")
        slider.assertHeightIsAtLeast(SceneViewTokens.Layout.touchTarget)
        slider.assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo(2f, 0f..10f, 9),
            ),
        )
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(6.8f) }
        rule.waitForIdle()
        assertEquals(7f, value, 0.01f)
    }

    @Test
    fun `StudioSlider reverses drag in RTL and reports disabled semantics`() {
        var rtlValue by mutableFloatStateOf(0.5f)
        var enabled by mutableStateOf(true)
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(Modifier.width(300.dp)) {
                        StudioSlider(
                            value = rtlValue,
                            onValueChange = { rtlValue = it },
                            enabled = enabled,
                            modifier = Modifier.fillMaxWidth().testTag("rtl-slider"),
                        )
                    }
                }
            }
        }
        val node = rule.onNodeWithTag("rtl-slider")
        node.performTouchInput { swipeRight() }
        rule.waitForIdle()
        assertTrue("Swiping right in RTL should decrease value from 0.5f, got $rtlValue", rtlValue < 0.5f)

        enabled = false
        rule.waitForIdle()
        node.assertIsNotEnabled()
        val before = rtlValue
        node.performTouchInput { swipeRight() }
        node.performSemanticsAction(SemanticsActions.SetProgress) { assertFalse(it(1f)) }
        rule.waitForIdle()
        assertEquals(before, rtlValue, 0f)
    }

    @Test
    fun `Spatial audio announces the current curve on the same button after a switch`() {
        var mode by mutableStateOf(FalloffMode.Inverse)
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                SpatialAudioHudPill("Headphones", 0f, 0f, mode) { mode = it }
            }
        }
        rule.onNodeWithContentDescription("Distance falloff")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Inverse"))
            .performClick()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Linear"))
    }

    @Test
    fun `Lighting exposes the selected environment as the swatch ring moves`() {
        var environment by mutableStateOf(LightingStage.environments.first())
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                Column {
                    EnvironmentSwatches(environment, loading = false) { environment = it }
                }
            }
        }
        val studio = rule.onNodeWithContentDescription("Studio")
        val warm = rule.onNodeWithContentDescription("Warm studio")
        studio.assertIsSelected()
        warm.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .assertIsNotSelected().performClick().assertIsSelected()
        studio.assertIsNotSelected()
    }

    @Test
    fun `DemoChoiceChip and ConnectedChoiceRow keep 48 dp targets and expected semantics`() {
        var picked by mutableStateOf("One")
        var checked by mutableStateOf(false)
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                Column {
                    DemoChoiceChip(
                        label = "3D",
                        selected = picked == "One",
                        onClick = { picked = "One" },
                        modifier = Modifier.testTag("choice-a"),
                    )
                    DemoChoiceChip(
                        label = "Toggle B",
                        selected = checked,
                        toggle = true,
                        onClick = { checked = !checked },
                        modifier = Modifier.testTag("toggle-b"),
                    )
                    ConnectedChoiceRow(
                        options = listOf("One", "Two"),
                        selected = picked,
                        onSelect = { picked = it },
                        label = { it },
                        optionTestTag = { "segment-$it" },
                    )
                }
            }
        }
        rule.onNodeWithTag("choice-a")
            .assertHeightIsAtLeast(SceneViewTokens.Layout.touchTarget)
            .assertWidthIsAtLeast(SceneViewTokens.Layout.touchTarget)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .assertIsSelected()

        rule.onNodeWithTag("toggle-b")
            .assertHeightIsAtLeast(SceneViewTokens.Layout.touchTarget)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
            .assertIsOff()
            .performClick()
            .assertIsOn()

        rule.onNodeWithTag("segment-One").assertIsSelected().assertIsOn()
        rule.onNodeWithTag("segment-Two").performClick()
        rule.waitForIdle()
        assertEquals("Two", picked)
        rule.onNodeWithTag("segment-Two").assertIsSelected().assertIsOn()
        rule.onNodeWithTag("choice-a").assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))
    }

    @Test
    fun `adjacent dock buttons are separated by 6 dp breathing gap`() {
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                DemoScaffold(
                    title = "Viewer",
                    onBack = {},
                    hasScene = false,
                    dock = listOf(
                        DockItem(Icons.Outlined.WbSunny, "First", {}, selected = true),
                        DockItem(Icons.Outlined.WbSunny, "Second", {}, selected = true),
                    ),
                ) { Box(Modifier.fillMaxSize()) }
            }
        }
        val first = rule.onNodeWithContentDescription("First").getUnclippedBoundsInRoot()
        val second = rule.onNodeWithContentDescription("Second").getUnclippedBoundsInRoot()
        assertTrue(
            "Adjacent dock items need ~6 dp separation, measured ${second.left - first.right}",
            second.left - first.right >= 5.5.dp,
        )
    }

    @Test
    fun `adaptive StageModePill works in light and dark studio themes`() {
        var mode by mutableStateOf("Balls")
        var dark by mutableStateOf(false)
        rule.setContent {
            SceneViewDemoTheme(darkTheme = dark) {
                CompositionLocalProvider(
                    LocalStageChrome provides if (dark) StageChrome.Media else StageChrome.Light,
                ) {
                    StageModePill(
                        options = listOf("Balls", "Pendulum", "Table"),
                        selected = mode,
                        onSelect = { mode = it },
                        label = { it },
                        optionTestTag = { "mode-$it" },
                        adaptive = true,
                    )
                }
            }
        }
        rule.onNodeWithTag("mode-Balls").assertIsSelected().assertIsDisplayed()
        rule.onNodeWithTag("mode-Pendulum").performClick()
        rule.waitForIdle()
        assertEquals("Pendulum", mode)
        dark = true
        rule.waitForIdle()
        rule.onNodeWithTag("mode-Pendulum").assertIsSelected().assertIsDisplayed()
    }

    @Test
    fun `ScrollingChipRow keeps chips laid out in overflowing Ltr and Rtl containers`() {
        var rtl by mutableStateOf(false)
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                ) {
                    Box(Modifier.width(180.dp)) {
                        ScrollingChipRow {
                            listOf("Original", "Brushed", "Polished", "Matte").forEachIndexed { i, label ->
                                DemoChoiceChip(
                                    label = label,
                                    selected = i == 0,
                                    onClick = {},
                                    modifier = Modifier.testTag("overflow-chip-$label"),
                                )
                            }
                        }
                    }
                }
            }
        }
        rule.onNodeWithTag("overflow-chip-Original").assertIsDisplayed()
        rtl = true
        rule.waitForIdle()
        rule.onNodeWithTag("overflow-chip-Original").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w952dp-h426dp-land-notnight-440dpi")
    fun `ProductConfigurator panel and credit fit above dock in landscape`() {
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                DemoScaffold(
                    title = "Product configurator",
                    onBack = {},
                    hasScene = false,
                    themedStage = true,
                    dock = listOf(
                        DockItem(Icons.Outlined.WbSunny, "Rotate", {}),
                        DockItem(Icons.Outlined.WbSunny, "Recenter", {}),
                    ),
                    bottomOverlay = {
                        ConfiguratorBottomPanel(
                            selectedPartLabel = null,
                            selectedOverride = PartStyleOverride(),
                            activeRole = null,
                            activeTab = ConfiguratorTrayTab.Parts,
                            onSelectTab = {},
                            variantNames = emptyList(),
                            selectedVariantIndex = -1,
                            onSelectEdition = {},
                            activeLighting = ConfiguratorLighting.Showroom,
                            onSelectLighting = {},
                            onSelectRole = {},
                            onSelectFinish = {},
                            onSelectSwatch = {},
                            canResetSelected = false,
                            onResetSelected = {},
                            credit = configuratorBundledCredit(null),
                        )
                    },
                ) { Box(Modifier.fillMaxSize()) }
            }
        }
        val panel = rule.onNodeWithTag("configurator-panel").assertIsDisplayed().getUnclippedBoundsInRoot()
        val dock = rule.onNodeWithTag(DemoScaffoldTestTags.DOCK).assertIsDisplayed().getUnclippedBoundsInRoot()
        val credit = rule.onNodeWithTag("configurator-credit").assertIsDisplayed().getUnclippedBoundsInRoot()
        rule.onNodeWithTag("configurator-part-case").assertIsDisplayed()
        rule.onNodeWithTag("configurator-finish-original").assertIsDisplayed()
        rule.onNodeWithTag("configurator-swatch-original").assertIsDisplayed()
        assertTrue("Credit $credit must stay inside panel $panel without being cut off", credit.bottom <= panel.bottom)
        assertTrue("Panel $panel must clear dock $dock", panel.bottom <= dock.top)
    }

    /** Sideways the bar wraps when its labels are long, and the second row pushes chips over the hint. */
    @Test
    @Config(qualifiers = "fr-w914dp-h411dp-land-notnight-420dpi")
    fun `five-button bars stay on one row sideways in French`() {
        val bars = listOf(
            listOf(R.string.demo_rolling_balls_tilt_drag, R.string.demo_rolling_balls_board_chip, R.string.demo_rolling_balls_reset),
            listOf(R.string.demo_geometry_animate, R.string.demo_lighting_fog, R.string.demo_lighting_section_reflections),
            listOf(R.string.ui_points, R.string.demo_lines_paths_labels, R.string.demo_geometry_animate),
            listOf(R.string.demo_finger_drawing_orbit, R.string.demo_finger_drawing_undo, R.string.demo_finger_drawing_clear),
            listOf(R.string.demo_two_d_in_three_d_pause, R.string.demo_two_d_in_three_d_spin, R.string.demo_two_d_in_three_d_reset),
            listOf(R.string.demo_model_picker_title, R.string.home_scene_light, R.string.viewer_dock_animate),
        )
        var bar by mutableStateOf(bars.first())
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                DemoScaffold(
                    title = "Demo",
                    onBack = {},
                    hasScene = false,
                    themedStage = true,
                    dock = bar.map { DockItem(Icons.Outlined.WbSunny, stringResource(it), {}) } + recenterDockItem {},
                    controls = { Text("Settings") },
                ) { Box(Modifier.fillMaxSize()) }
            }
        }
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        for (labels in bars) {
            bar = labels
            rule.waitForIdle()
            val words = labels.map(resources::getString)
            rule.onNodeWithText(words.last(), useUnmergedTree = true).assertIsDisplayed()
            val dock = rule.onNodeWithTag(DemoScaffoldTestTags.DOCK).getUnclippedBoundsInRoot()
            assertTrue("$words wraps: ${dock.bottom - dock.top}, ${dock.right - dock.left} wide", dock.bottom - dock.top < 96.dp)
        }
    }

    @Test
    @Config(qualifiers = "en-w952dp-h426dp-land-notnight-440dpi")
    fun `landscape Home preserves top floating tab inset when floatTitle is false`() {
        var topPadding = 0.dp
        rule.setContent {
            CompositionLocalProvider(
                LocalDemoSceneCover provides PaddingValues(top = 80.dp, bottom = 24.dp),
                LocalDemoSceneRestingCover provides PaddingValues(top = 80.dp, bottom = 24.dp),
            ) {
                BoxWithConstraints(Modifier.requiredSize(952.dp, 426.dp)) {
                    topPadding = demoSceneFrame(floatTitle = false).contentPadding.calculateTopPadding()
                }
            }
        }
        rule.waitForIdle()
        assertEquals(80.dp, topPadding)
    }

    @Test
    fun `SwitchRow meets 48 dp target and exposes Role Switch semantics`() {
        var checked by mutableStateOf(false)
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                SwitchRow(
                    label = "Contact shading",
                    checked = checked,
                    hint = "Darkens creases",
                    onCheckedChange = { checked = it },
                    modifier = Modifier.testTag("switch-row"),
                )
            }
        }
        val row = rule.onNodeWithTag("switch-row")
        row.assertHeightIsAtLeast(SceneViewTokens.Layout.touchTarget)
        row.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        row.assertIsOff().performClick().assertIsOn()
        assertTrue(checked)
    }

    @Test
    fun `portrait settings sheet caps height to keep upper stage visible and exposes header Reset`() {
        var resetTapped by mutableStateOf(false)
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                DemoScaffold(
                    title = "Lighting",
                    onBack = {},
                    hasScene = false,
                    onResetSettings = { resetTapped = true },
                    controls = { Box(Modifier.fillMaxWidth().height(900.dp)) },
                ) { Box(Modifier.fillMaxSize()) }
            }
        }
        rule.onNodeWithTag(DemoScaffoldTestTags.SETTINGS_FAB).performClick()
        rule.waitForIdle()
        val sheet = rule.onNodeWithTag(DemoScaffoldTestTags.SETTINGS_SHEET).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Tall sheet $sheet must leave >= 300 dp above for the 3D scene", sheet.top >= 300.dp)
        rule.onNodeWithTag(DemoScaffoldTestTags.SETTINGS_RESET).assertIsDisplayed().performClick()
        assertTrue(resetTapped)
    }

    @Test
    fun `LightingSettingsControls hides disabled reflection and fog sub-controls until enabled`() {
        var probeEnabled by mutableStateOf(false)
        var fogEnabled by mutableStateOf(false)
        rule.setContent {
            val lightingStrings = io.github.sceneview.demo.common.demoStrings()
            val timeFormat = android.text.format.DateFormat.getTimeFormat(
                androidx.compose.ui.platform.LocalContext.current,
            )
            SceneViewDemoTheme(darkTheme = false) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    LightingSettingsControls(
                        rig = LightingRig.Sun,
                        onSelectRig = {},
                        environmentOption = LightingStage.defaultEnvironment,
                        lightingPending = false,
                        lightingFailed = false,
                        onEnvironmentOptionChange = {},
                        imageIblIntensity = LightingStage.IBL_INTENSITY_DEFAULT,
                        onImageIblIntensityChange = {},
                        environmentRotation = 0f,
                        onEnvironmentRotationChange = {},
                        showSky = false,
                        onShowSkyChange = {},
                        keyAzimuth = 0f,
                        onKeyAzimuthChange = {},
                        keyIntensity = LightingStage.KEY_INTENSITY_DEFAULT,
                        onKeyIntensityChange = {},
                        keyColor = LightingStage.keyColors.first(),
                        onKeyColorChange = {},
                        fillEnabled = true,
                        onFillEnabledChange = {},
                        rimEnabled = true,
                        onRimEnabledChange = {},
                        hour = 16.5f,
                        onHourChange = {},
                        haze = 2.5f,
                        onHazeChange = {},
                        timeFormat = timeFormat,
                        lightingStrings = lightingStrings,
                        exposure = LightingStage.EXPOSURE_DEFAULT,
                        onExposureChange = {},
                        probeEnabled = probeEnabled,
                        onProbeEnabledChange = { probeEnabled = it },
                        probeZone = LightingStage.PROBE_ZONE_DEFAULT,
                        onProbeZoneChange = {},
                        ssaoEnabled = true,
                        onSsaoEnabledChange = {},
                        fogEnabled = fogEnabled,
                        onFogEnabledChange = { fogEnabled = it },
                        fogDensity = 0.12f,
                        onFogDensityChange = {},
                        fogColor = LightingStage.fogColors.first(),
                        onFogColorChange = {},
                        msaaEnabled = true,
                        onMsaaEnabledChange = {},
                        fxaaEnabled = true,
                        onFxaaEnabledChange = {},
                        ditheringEnabled = true,
                        onDitheringEnabledChange = {},
                    )
                }
            }
        }
        rule.onNodeWithContentDescription("Reflection area").assertDoesNotExist()
        rule.onNodeWithText("Reflection area", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithContentDescription("Fog density").assertDoesNotExist()
        rule.onNodeWithText("Fog density", useUnmergedTree = true).assertDoesNotExist()
        rule.runOnIdle {
            probeEnabled = true
            fogEnabled = true
        }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
        rule.onNodeWithText("Reflection area", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithContentDescription("Reflection area").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Fog density", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithContentDescription("Fog density").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `OnStageRigPill and ContactShadowControls share StageModePill radio semantics`() {
        var rig by mutableStateOf(LightingRig.Image)
        var surface by mutableStateOf(ContactShadowSurfaceMode.Floor)
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                CompositionLocalProvider(LocalStageChrome provides StageChrome.Light) {
                    Column {
                        OnStageRigPill(current = rig, onSelect = { rig = it })
                        ContactShadowControls({ 0f }, {}, surface, { surface = it })
                    }
                }
            }
        }
        rule.onNodeWithText("Image")
            .assertIsSelected()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        rule.onNodeWithText("Sun")
            .assertIsNotSelected()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .performClick()
        rule.waitForIdle()
        assertEquals(LightingRig.Sun, rig)

        rule.onNodeWithText("Floor")
            .assertIsSelected()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        rule.onNodeWithText("Wall")
            .assertIsNotSelected()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .performClick()
        rule.waitForIdle()
        assertEquals(ContactShadowSurfaceMode.Wall, surface)
    }
}
