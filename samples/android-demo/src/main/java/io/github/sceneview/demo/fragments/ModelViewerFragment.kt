package io.github.sceneview.demo.fragments

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled._3dRotation
import androidx.compose.runtime.Composable
import io.github.sceneview.demo.DemoCategory
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.ModelViewerDemo

/** Append-only fragment for the `model-viewer` demo. See [DemoFragment]. */
object ModelViewerFragment : DemoFragment {
    override val entry: DemoEntry = DemoEntry(
        id = "model-viewer",
        sourcePath = "src/main/java/io/github/sceneview/demo/demos/ModelViewerDemo.kt",
        recipe = "model-viewer",
        titleRes = R.string.demo_model_viewer,
        subtitleRes = R.string.demo_model_viewer_subtitle,
        category = DemoCategory.VIEW_3D,
        icon = Icons.Filled._3dRotation,
        order = 1,
        addedIn = "4.0.0",
        updatedIn = "4.49.0",
        tags = setOf("models", "gltf", "glb", "hdr", "ibl", "orbit", "ar", "viewer"),
        // #3543 frames an opened model at any scale; #3482 opens .3mf.
    )

    @Composable
    override fun Screen(onBack: () -> Unit) {
        ModelViewerDemo(onBack)
    }
}
