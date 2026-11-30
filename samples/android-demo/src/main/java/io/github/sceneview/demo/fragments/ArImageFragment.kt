package io.github.sceneview.demo.fragments

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.runtime.Composable
import io.github.sceneview.demo.DemoCategory
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.ARImageDemo

/** Append-only fragment for the `ar-image` demo. See [DemoFragment]. */
object ArImageFragment : DemoFragment {
    override val entry: DemoEntry = DemoEntry(
        id = "ar-image",
        sourcePath = "src/main/java/io/github/sceneview/demo/demos/ARImageDemo.kt",
        titleRes = R.string.demo_ar_image_title,
        subtitleRes = R.string.demo_ar_image_subtitle,
        category = DemoCategory.PLACE_AR,
        icon = Icons.Filled.Image,
        order = 22,
        addedIn = "4.0.0",
        updatedIn = "4.78.0",
        tags = setOf("image tracking", "ar", "image", "tracking", "augmented-image", "marker", "picture", "photo", "poster", "butterfly", "living picture"),
    )

    @Composable
    override fun Screen(onBack: () -> Unit) {
        ARImageDemo(onBack)
    }
}
