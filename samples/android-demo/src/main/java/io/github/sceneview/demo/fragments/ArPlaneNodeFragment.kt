package io.github.sceneview.demo.fragments

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewQuilt
import androidx.compose.runtime.Composable
import io.github.sceneview.demo.DemoCategory
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.ARPlaneNodeDemo

/** Append-only fragment for the `ar-plane-node` demo. See [DemoFragment]. */
object ArPlaneNodeFragment : DemoFragment {
    override val entry: DemoEntry = DemoEntry(
        id = "ar-plane-node",
        sourcePath = "src/main/java/io/github/sceneview/demo/demos/ARPlaneNodeDemo.kt",
        recipe = "ar-plane-node",
        titleRes = R.string.demo_ar_plane_node_title,
        subtitleRes = R.string.demo_ar_plane_node_subtitle,
        category = DemoCategory.UNDERSTAND,
        icon = Icons.AutoMirrored.Filled.ViewQuilt,
        order = 28,
        addedIn = "4.13.0",
        updatedIn = "4.84.0",
        tags = setOf("plane", "surface", "surfaces", "planenode", "floor", "table", "wall", "outline", "ar", "lifecycle"),
    )

    @Composable
    override fun Screen(onBack: () -> Unit) {
        ARPlaneNodeDemo(onBack)
    }
}
