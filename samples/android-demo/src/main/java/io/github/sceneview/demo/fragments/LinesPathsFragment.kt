package io.github.sceneview.demo.fragments

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.runtime.Composable
import io.github.sceneview.demo.DemoCategory
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.LinesPathsDemo

/** Append-only fragment for the `lines-paths` demo. See [DemoFragment]. */
object LinesPathsFragment : DemoFragment {
    override val entry: DemoEntry = DemoEntry(
        id = "lines-paths",
        sourcePath = "src/main/java/io/github/sceneview/demo/demos/LinesPathsDemo.kt",
        titleRes = R.string.demo_lines_paths_title,
        subtitleRes = R.string.demo_lines_paths_subtitle,
        category = DemoCategory.CREATE,
        icon = Icons.Filled.Timeline,
        order = 12,
        addedIn = "4.0.1",
        updatedIn = "4.85.0",
        recipe = "text-labels",
        tags = setOf(
            "lines & paths",
            "line", "polyline", "path", "spline", "curve", "bezier", "catmull-rom",
            "tube", "stroke", "dashed", "points", "point cloud", "trail",
            "text", "billboard", "label", "labels", "dimension",
        ),
    )

    @Composable
    override fun Screen(onBack: () -> Unit) {
        LinesPathsDemo(onBack)
    }
}
