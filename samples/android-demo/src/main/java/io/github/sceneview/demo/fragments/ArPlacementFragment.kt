package io.github.sceneview.demo.fragments

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.sceneview.demo.DemoCategory
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.DemoMode
import io.github.sceneview.demo.DemoModeHost
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.LocalDemoModeSwitch
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.placement.PlacementHandoff
import io.github.sceneview.demo.common.placement.PlaceModeMemory
import io.github.sceneview.demo.demos.ARPlacementDemo
import io.github.sceneview.demo.demos.ARPoseDemo
import io.github.sceneview.demo.demos.PlacementSceneDemo

/**
 * Append-only fragment for the `ar-placement` demo. See [DemoFragment].
 *
 * The mode pill reads as intents, not API names (2026 walkthrough, item "Place a model"):
 * **Floor** and **Wall** are the two surfaces of [ARPlacementDemo] (hand-written on
 * `ARSceneView` through `TapToPlaceArSession`), **Quick place** is the whole screen as one
 * `AutoPlacementScene` call ([PlacementSceneDemo], `placement-scene`, `?tab=one-call`, launch
 * tab 3), the only floor demo of that API. The old labels — Place / Free pose / One call —
 * named implementation details a visitor could not decode.
 *
 * Free pose (`ar-pose`, `?tab=free-pose`, launch tab 2) is a developer view — X/Y/Z sliders
 * over a `PoseNode` — so it left the pill and stays reachable by deep link only, the way
 * 3D Scan keeps its Session MP4 mode.
 */
object ArPlacementFragment : DemoFragment {
    val modes = listOf(
        DemoMode("place", R.string.demo_mode_floor),
        DemoMode("wall", R.string.demo_mode_wall),
        DemoMode("one-call", R.string.demo_mode_quick_place),
    )

    override val entry: DemoEntry = DemoEntry(
        id = "ar-placement",
        sourcePath = "src/main/java/io/github/sceneview/demo/demos/ARPlacementDemo.kt",
        titleRes = R.string.demo_ar_placement_title,
        subtitleRes = R.string.demo_ar_placement_subtitle,
        category = DemoCategory.PLACE_AR,
        icon = Icons.Filled.ViewInAr,
        order = 20,
        addedIn = "4.0.0",
        updatedIn = "4.77.0",
        tags = setOf(
            "ar placement",
            "ar", "plane", "auto-place", "anchor", "gltf", "model", "floor", "wall", "tv",
            "pose", "transform", "gesture", "tap-to-place", "sceneform", "quick place",
        ),
    )

    @Composable
    override fun Screen(onBack: () -> Unit) {
        // Free pose is opened by its deep link only: decided once, before the host consumes
        // the launch tab.
        // Keep the consumed handoff when a Settings mode switch disposes the floor screen.
        val handoff by rememberSaveable(stateSaver = PlacementHandoff.Saver) {
            mutableStateOf(DemoSettings.consumePlacementHandoff())
        }
        val modelHandoff = handoff != null
        val freePose = rememberSaveable { !modelHandoff && isFreePoseLaunch(DemoSettings.initialTab) }
        if (freePose) {
            SideEffect { DemoSettings.initialTab = null }
            ARPoseDemo(onBack)
            return
        }
        // Held outside the modes, which the host disposes on every switch: what Floor or Wall
        // had armed survives a trip to Quick place, and coming back reopens its camera (#4531).
        val placeMemory = rememberSaveable(saver = PlaceModeMemory.Saver) { PlaceModeMemory() }
        DemoModeHost(
            modes = modes,
            // An explicit model handoff always starts on the floor, even with a stale launch tab.
            tabToMode = if (modelHandoff) emptyMap() else mapOf(WALL_TAB to WALL_MODE, ONE_CALL_TAB to QUICK_PLACE_MODE),
        ) { mode ->
            val switch = LocalDemoModeSwitch.current
            SideEffect { if (mode == QUICK_PLACE_MODE) placeMemory.visitedOtherMode = true }
            when (mode) {
                QUICK_PLACE_MODE -> PlacementSceneDemo(onBack)
                else -> ARPlacementDemo(
                    onBack = onBack,
                    placeMemory = placeMemory,
                    handoff = handoff,
                    hostWallMode = mode == WALL_MODE,
                    // The chooser's Floor | Wall toggle and the pill are one choice.
                    onWallModeChange = { wall -> switch?.onSelect?.invoke(if (wall) WALL_MODE else FLOOR_MODE) },
                )
            }
        }
    }
}

/** Whether a launch tab opens the deep-link-only Free pose view. */
internal fun isFreePoseLaunch(tab: Int?): Boolean = tab == FREE_POSE_TAB

/** Indices of [ArPlacementFragment.modes]. */
internal const val FLOOR_MODE = 0
internal const val WALL_MODE = 1
internal const val QUICK_PLACE_MODE = 2

/** Launch tab of the wall (`wall-placement`, `?tab=wall`). */
private const val WALL_TAB = 1

/** Launch tab of Free pose (`ar-pose`, `?tab=free-pose`), outside the pill. */
private const val FREE_POSE_TAB = 2

/** Launch tab of Quick place (`placement-scene`, `?tab=one-call`). */
private const val ONE_CALL_TAB = 3
