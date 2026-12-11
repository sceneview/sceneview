package io.github.sceneview.demo.fragments

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.runtime.Composable
import io.github.sceneview.demo.DemoCategory
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.DemoStatus
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.MeshyVoyageDemo

/** Android-first Meshy showcase; camera permission is requested only at the AR cut. */
object MeshyVoyageFragment : DemoFragment {
    override val entry: DemoEntry = DemoEntry(
        id = "meshy-voyage",
        sourcePath = "src/main/java/io/github/sceneview/demo/demos/MeshyVoyageDemo.kt",
        titleRes = R.string.demo_meshy_voyage_title,
        subtitleRes = R.string.demo_meshy_voyage_subtitle,
        category = DemoCategory.PLAY,
        icon = Icons.Filled.AutoAwesome,
        order = 16,
        addedIn = "4.80.0",
        status = DemoStatus.InReview,
        tags = setOf("meshy", "pbr", "animation", "ar", "space", "bloom", "capture"),
    )

    @Composable
    override fun Screen(onBack: () -> Unit) = MeshyVoyageDemo(onBack)
}
