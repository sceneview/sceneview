package io.github.sceneview.demo.fragments

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.runtime.Composable
import io.github.sceneview.demo.DemoCategory
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.PickingAndCollisionDemo

/**
 * Unified "Picking & Collision" demo — consolidates the retired `collision` and
 * `view-node` demos behind one entry with an internal segmented-button toggle
 * (#2239 Batch 1). The old `collision` and `view-node` deep-link ids stay
 * routable through [io.github.sceneview.demo.DeepLinkRouter.DEMO_ID_ALIASES].
 */
object PickingAndCollisionFragment : DemoFragment {
    override val entry: DemoEntry = DemoEntry(
        id = "picking-collision",
        sourcePath = "src/main/java/io/github/sceneview/demo/demos/PickingAndCollisionDemo.kt",
        titleRes = R.string.demo_picking_collision_title,
        subtitleRes = R.string.demo_picking_collision_subtitle,
        category = DemoCategory.VIEW_3D,
        icon = Icons.Filled.TouchApp,
        order = 5,
        addedIn = "4.17.0",
        updatedIn = "4.84.0",
        recipe = "model-parts",
        tags = setOf("picking & collision", "picking", "model-part", "collision", "physics", "hit-test", "touch"),
    )

    @Composable
    override fun Screen(onBack: () -> Unit) {
        PickingAndCollisionDemo(onBack)
    }
}
