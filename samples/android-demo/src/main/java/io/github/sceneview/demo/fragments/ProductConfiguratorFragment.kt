package io.github.sceneview.demo.fragments

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import io.github.sceneview.demo.DemoCategory
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.ProductConfiguratorDemo

/**
 * Append-only fragment for the `product-configurator` demo — interactive per-part glTF picking
 * (`ModelNode.onPartTap`), PBR finish and color editing (`copyMaterialInstance`,
 * `setMaterialInstance`, `reset`), glTF `KHR_materials_variants` editions, and 360° studio lighting.
 */
object ProductConfiguratorFragment : DemoFragment {
    override val entry: DemoEntry = DemoEntry(
        id = "product-configurator",
        sourcePath = "src/main/java/io/github/sceneview/demo/demos/ProductConfiguratorDemo.kt",
        recipe = "product-configurator",
        titleRes = R.string.demo_product_configurator_title,
        subtitleRes = R.string.demo_product_configurator_subtitle,
        category = DemoCategory.VIEW_3D,
        icon = Icons.Filled.Tune,
        order = 7,
        addedIn = "4.84.0",
        updatedIn = "4.88.0",
        tags = setOf(
            "product configurator",
            "configurator",
            "parts",
            "materials",
            "variants",
            "pbr",
            "picking",
            "hotspots",
            "annotations",
            "commerce",
        ),
    )

    @Composable
    override fun Screen(onBack: () -> Unit) {
        ProductConfiguratorDemo(onBack)
    }
}
