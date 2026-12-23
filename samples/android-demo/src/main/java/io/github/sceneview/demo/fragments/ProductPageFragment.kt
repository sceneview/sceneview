package io.github.sceneview.demo.fragments

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.runtime.Composable
import io.github.sceneview.demo.DemoCategory
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.ProductPageDemo

object ProductPageFragment : DemoFragment {
    override val entry = DemoEntry(
        id = "product-page",
        sourcePath = "src/main/java/io/github/sceneview/demo/demos/ProductPageDemo.kt",
        recipe = "product-page",
        titleRes = R.string.demo_product_page_title,
        subtitleRes = R.string.demo_product_page_subtitle,
        category = DemoCategory.VIEW_3D,
        icon = Icons.Filled.ShoppingBag,
        // The free position before View 3D keeps other fragments unchanged.
        order = 0,
        addedIn = "4.80.0",
        tags = setOf("product", "commerce", "scroll", "hero", "variants", "dimensions", "ar"),
    )

    @Composable
    override fun Screen(onBack: () -> Unit) = ProductPageDemo(onBack)
}
