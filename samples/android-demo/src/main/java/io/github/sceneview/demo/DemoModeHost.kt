package io.github.sceneview.demo

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Surface
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import io.github.sceneview.demo.telemetry.LocalSampleId
import io.github.sceneview.demo.telemetry.logSampleModeChange
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.ConnectedChoiceRow

/**
 * One mode of a consolidated card (samples step 0): a demo that used to be a card of its own
 * and now lives under another card's id.
 *
 * [key] is the lowercase token used three ways — the `?tab=<key>` deep-link name
 * ([DeepLinkRouter.TAB_NAMES]), the `sample_interaction` control (`mode_<key>`) and the pill's
 * test tag (`demo_mode_<key>`) — so the three never drift apart. A host that draws no switch
 * (`showSwitch = false`) has no pill, and so no such tag: its modes open by deep link only.
 *
 * [recipe] is the recipe of this mode's scene, like [DemoEntry.recipe]; [sourcePath] its file, when
 * it is not the card's. Without a recipe the mode has no "Get the code": the card's recipe is never
 * shown in its place, since it is not the code of what is on screen.
 */
@Immutable
data class DemoMode(
    val key: String,
    @StringRes val labelRes: Int,
    val recipe: String? = null,
    val sourcePath: String? = null,
)

/** The code of the mode on screen, which replaces [DemoEntry.recipe] and [DemoEntry.sourcePath]. */
@Immutable
data class DemoModeCode(val recipe: String?, val sourcePath: String? = null)

/** Set by [DemoModeHost]; null in a demo without modes, whose code is its card's. */
val LocalDemoModeCode = compositionLocalOf<DemoModeCode?> { null }

/** This demo with the code of the mode on screen: what "Get the code" and "View source" open. */
internal fun DemoEntry.showing(mode: DemoModeCode?): DemoEntry =
    if (mode == null) this else copy(recipe = mode.recipe, sourcePath = mode.sourcePath ?: sourcePath)

/**
 * The mode switch a [DemoModeHost] hands to the [DemoScaffold] of whichever demo it is
 * showing. The scaffold draws it as the shared mode pill at the foot of its bottom band, just
 * above the dock, so every consolidated card switches modes in the same place.
 */
@Immutable
class DemoModeSwitch internal constructor(
    val modes: List<DemoMode>,
    val selected: Int,
    val onSelect: (Int) -> Unit,
)

/**
 * The switch of the [DemoModeHost] around the current demo, or `null` outside one — and inside
 * a host that keeps its modes off the screen (`showSwitch = false`).
 */
val LocalDemoModeSwitch = compositionLocalOf<DemoModeSwitch?> { null }

/**
 * Hosts the modes of a consolidated card: [content] is called with the selected mode index and
 * shows that mode's demo, keyed so switching disposes the previous demo — its scene, its AR
 * session — before the next one starts.
 *
 * **Launch tab.** A mode can be the target of a deep link (`?tab=pendulum`, or a retired id
 * such as `double-pendulum` through [DeepLinkRouter.ALIAS_INITIAL_TAB]). [tabToMode] names the
 * launch tabs the host owns and the mode each one opens. Any other launch tab is left in
 * [DemoSettings.initialTab] for mode 0's own demo when [defaultModeReadsTab] is set.
 * Otherwise the host drops it so it cannot pre-select a tab of the next demo opened.
 *
 * **No switch on screen.** [showSwitch] `= false` publishes no [LocalDemoModeSwitch]: the
 * card opens on its first mode and nothing on screen leads to the others, which stay
 * reachable by deep link (`?tab=<key>`, a retired id). 3D Scan does this — its
 * "Session MP4" mode is a developer tool the QA harness opens, not a choice to put in front
 * of whoever came to scan a room.
 */
@Composable
fun DemoModeHost(
    modes: List<DemoMode>,
    tabToMode: Map<Int, Int>,
    defaultModeReadsTab: Boolean = false,
    showSwitch: Boolean = true,
    content: @Composable (mode: Int) -> Unit,
) {
    val sampleId = LocalSampleId.current
    var mode by rememberSaveable {
        mutableIntStateOf(initialHostMode(tabToMode, defaultModeReadsTab, modes.size))
    }
    val switch = DemoModeSwitch(
        modes = modes,
        selected = mode,
        onSelect = { selected ->
            if (selected != mode) {
                mode = selected
                logSampleModeChange(sampleId, modes[selected].key)
            }
        },
    )
    val shown = modes[mode]
    CompositionLocalProvider(
        LocalDemoModeSwitch provides switch.takeIf { showSwitch },
        LocalDemoModeCode provides DemoModeCode(shown.recipe, shown.sourcePath),
    ) {
        key(mode) { content(mode) }
    }
}

/**
 * The mode a [DemoModeHost] opens on, consuming the launch tab when the host owns it. Pure
 * apart from [DemoSettings.initialTab], so the routing is unit-tested on the JVM.
 */
internal fun initialHostMode(
    tabToMode: Map<Int, Int>,
    defaultModeReadsTab: Boolean,
    modeCount: Int,
): Int {
    val tab = DemoSettings.initialTab ?: return 0
    val owned = tabToMode[tab]
    if (owned == null && defaultModeReadsTab) return 0
    DemoSettings.initialTab = null
    return owned?.takeIf { it in 0 until modeCount } ?: 0
}

/**
 * The shared mode pill (`mode-pill-*` tokens, `DESIGN.md`): the same segmented glass pill
 * Cosmos draws for its Starlight / Spacetime views, so a consolidated card reads as one demo
 * with modes rather than a stack of screens.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DemoModePill(switch: DemoModeSwitch, modifier: Modifier = Modifier) {
    val pill = SceneViewTokens.ModePill
    Surface(
        shape = CircleShape,
        color = pill.container,
        contentColor = pill.onContainer,
        border = BorderStroke(pill.outlineWidth, pill.outline),
        modifier = modifier.testTag(DEMO_MODE_PILL_TAG),
    ) {
        ConnectedChoiceRow(
            options = switch.modes.indices.toList(),
            selected = switch.selected,
            onSelect = switch.onSelect,
            label = { stringResource(switch.modes[it].labelRes) },
            modifier = Modifier.padding(horizontal = SceneViewTokens.Space.xs),
            optionTestTag = { "demo_mode_${switch.modes[it].key}" },
            colors = ToggleButtonDefaults.colors(
                containerColor = pill.container,
                contentColor = pill.onContainer,
                checkedContainerColor = pill.selectedContainer,
                checkedContentColor = pill.onSelected,
            ),
            fillWidth = false,
        )
    }
}

/** Test tag of the shared [DemoModePill]. */
const val DEMO_MODE_PILL_TAG = "demo-mode-pill"
