package io.github.sceneview.demo.fragments

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterCenterFocus
import androidx.compose.runtime.Composable
import io.github.sceneview.demo.DemoCategory
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.SplatPreviewDemo

/**
 * Append-only fragment for the `splat-preview` demo — a real phone capture rendered as Gaussian
 * splats (#2646, rebuilt around a concrete capture in #3620). See [DemoFragment].
 */
object SplatPreviewFragment : DemoFragment {
    override val entry: DemoEntry = DemoEntry(
        id = "splat-preview",
        sourcePath = "src/main/java/io/github/sceneview/demo/demos/SplatPreviewDemo.kt",
        recipe = "splat-preview",
        titleRes = R.string.demo_splat_preview_title,
        subtitleRes = R.string.demo_splat_preview_subtitle,
        category = DemoCategory.VIEW_3D,
        icon = Icons.Filled.FilterCenterFocus,
        order = 6,
        addedIn = "4.23.0",
        // #4459: the scan opens framed and sorted in one step, under its loading cover.
        updatedIn = "4.55.0",
        tags = setOf("real-world scan", "splat", "gaussian", "radiance-field", "point-cloud", "scan", "spz", "ply"),
    )

    @Composable
    override fun Screen(onBack: () -> Unit) {
        SplatPreviewDemo(onBack)
    }
}
