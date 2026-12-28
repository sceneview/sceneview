package io.github.sceneview.demo.fragments

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WebAsset
import androidx.compose.runtime.Composable
import io.github.sceneview.demo.DemoCategory
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.DemoMode
import io.github.sceneview.demo.DemoModeHost
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.TwoDInThreeDDemo

/**
 * Studio showcase: an interactive stand mixer restyled from live Compose UI (`ViewNode`), paired
 * with studio photography (`ImageNode`) and streamed video (`VideoNode`) under `SceneStage.Studio`.
 * Legacy `?tab=inspect`, `?tab=media`, and retired `text`/`image`/`video`/`billboard` routes still
 * resolve to this unified scene while keeping telemetry continuity.
 */
object TwoDInThreeDFragment : DemoFragment {
    val modes = listOf(
        DemoMode("inspect", R.string.demo_mode_inspect, recipe = "two-d-in-three-d"),
        DemoMode("media", R.string.demo_mode_media, recipe = "two-d-in-three-d"),
    )

    override val entry: DemoEntry = DemoEntry(
        id = "two-d-in-three-d",
        modes = modes,
        sourcePath = "src/main/java/io/github/sceneview/demo/demos/TwoDInThreeDDemo.kt",
        recipe = "two-d-in-three-d",
        titleRes = R.string.demo_two_d_in_three_d_title,
        subtitleRes = R.string.demo_two_d_in_three_d_subtitle,
        category = DemoCategory.CREATE,
        icon = Icons.Filled.WebAsset,
        order = 14,
        addedIn = "4.17.0",
        updatedIn = "4.86.0",
        tags = setOf(
            "2d in 3d",
            "2d", "viewnode", "compose", "quad", "image", "video", "occlusion", "picking",
            "material",
        ),
    )

    @Composable
    override fun Screen(onBack: () -> Unit) {
        DemoModeHost(modes = modes, tabToMode = mapOf(0 to 0, 1 to 1), showSwitch = false) {
            TwoDInThreeDDemo(onBack)
        }
    }
}
