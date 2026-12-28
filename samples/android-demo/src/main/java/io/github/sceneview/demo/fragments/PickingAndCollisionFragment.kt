package io.github.sceneview.demo.fragments

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.runtime.Composable
import io.github.sceneview.demo.DemoCategory
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.PickingAndCollisionDemo

/**
 * Interactive "Select objects" (`picking-collision`) demo showcasing per-part glTF picking
 * (`CollisionSystem.nearestPart`) and `CollisionSystem` contact (`Node.overlapTestAll`)
 * on the procedural Atelier Totem sculpture.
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
        updatedIn = "4.85.0",
        recipe = "model-parts",
        tags = setOf("picking & collision", "picking", "model-part", "collision", "hit-test", "touch"),
    )

    @Composable
    override fun Screen(onBack: () -> Unit) {
        PickingAndCollisionDemo(onBack)
    }
}
