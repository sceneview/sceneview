package io.github.sceneview.demo.fragments

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.sceneview.demo.DemoCategory
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.placement.PlacementHandoff
import io.github.sceneview.demo.demos.ARPlacementDemo

/**
 * Append-only fragment for the `ar-placement` demo. See [DemoFragment].
 *
 * One screen, one placement: pick a model, open the camera, and the SDK's `AutoPlacementScene`
 * places it on the floor or wall selected in the showroom. There is no mode pill.
 * Quick place (One call) and Free pose were the same placement written three
 * ways (#5262); their links (`ar-pose`, `placement-scene`, `?tab=free-pose`, `?tab=one-call`)
 * open this screen.
 */
object ArPlacementFragment : DemoFragment {
    override val entry: DemoEntry = DemoEntry(
        id = "ar-placement",
        sourcePath = "src/main/java/io/github/sceneview/demo/demos/ARPlacementDemo.kt",
        recipe = "ar-tap-to-place",
        titleRes = R.string.demo_ar_placement_title,
        subtitleRes = R.string.demo_ar_placement_subtitle,
        category = DemoCategory.PLACE_AR,
        icon = Icons.Filled.ViewInAr,
        order = 20,
        addedIn = "4.0.0",
        updatedIn = "4.80.0",
        tags = setOf(
            "ar placement",
            "ar", "plane", "auto-place", "anchor", "gltf", "model", "floor", "wall", "tv",
            "pose", "transform", "gesture", "tap-to-place", "sceneform", "quick place",
        ),
    )

    @Composable
    override fun Screen(onBack: () -> Unit) {
        // Consume once and retain the model and its colourway across recreation.
        val handoff by rememberSaveable(stateSaver = PlacementHandoff.Saver) {
            mutableStateOf(DemoSettings.consumePlacementHandoff())
        }
        ARPlacementDemo(onBack = onBack, handoff = handoff)
    }
}
