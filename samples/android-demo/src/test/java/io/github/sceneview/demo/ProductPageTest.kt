package io.github.sceneview.demo

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import io.github.sceneview.demo.demos.ProductPageDetails
import io.github.sceneview.demo.demos.openProductPageInAr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProductPageTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `product page is registered with its category, source, deep link and temporary preview`() {
        val demo = ALL_DEMOS.single { it.id == "product-page" }
        assertEquals(DemoCategory.VIEW_3D, demo.category)
        assertEquals(R.string.demo_product_page_title, demo.titleRes)
        assertEquals(R.string.demo_product_page_subtitle, demo.subtitleRes)
        assertTrue(demo.sourcePath!!.endsWith("/ProductPageDemo.kt"))
        assertEquals("product-page", DeepLinkRouter.validate(demo.id, ALL_DEMOS))
        assertEquals(R.drawable.preview_model_viewer_light, DemoPreviews.resourceFor(demo.id))
        assertEquals(R.drawable.preview_model_viewer_dark, DemoPreviews.resourceFor(demo.id, dark = true))
    }

    @Test
    fun `colour and dimensions controls retain their selection and AR invokes the handoff`() {
        var arOpens = 0
        var appliedVariant: String? = null
        compose.setContent {
            var selected by remember { mutableStateOf("beach") }
            var dimensions by remember { mutableStateOf(false) }
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ProductPageDetails(listOf("beach", "street", "midnight"), selected, {
                        selected = it
                        appliedVariant = it
                    },
                        dimensions, { dimensions = it }, "30 cm", ready = true, loadFailed = false,
                        onViewInAr = { arOpens++ })
                }
            }
        }
        compose.onNodeWithText("Beach").assertIsSelected()
        compose.onNodeWithText("Street").performClick().assertIsSelected()
        compose.onNodeWithText("Beach").assertIsNotSelected()
        compose.onNodeWithText("Midnight").assertExists()
        compose.runOnIdle { assertEquals("street", appliedVariant) }
        compose.onNodeWithContentDescription("Show dimensions").performScrollTo().assertIsOff()
            .performClick().assertIsOn().performClick().assertIsOff()
        compose.onNodeWithText("See it in your room").performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, arOpens) }
    }

    @Test
    fun `an unavailable model cannot show dimensions or open AR`() {
        compose.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ProductPageDetails(emptyList(), null, {}, false, {}, null,
                        ready = false, loadFailed = true, onViewInAr = {})
                }
            }
        }
        compose.onNodeWithText("The bundled sneaker could not be loaded.").assertExists()
        compose.onNodeWithContentDescription("Show dimensions").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("See it in your room").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun `AR receives the bundled sneaker without a previous opened file name or size`() {
        val route = DemoSettings.requestedRoute
        val openedSize = DemoSettings.openedModelSizeMeters
        val openedName = DemoSettings.openedModelDisplayName
        val requestedName = DemoSettings.requestedModelDisplayName
        try {
            DemoSettings.openedModelSizeMeters = 12f
            DemoSettings.openedModelDisplayName = "Previous print"
            openProductPageInAr("Materials Variants Shoe")
            assertEquals("demo/ar-placement?model=models/khronos_materials_variants_shoe.glb", DemoSettings.requestedRoute)
            assertEquals("Materials Variants Shoe", DemoSettings.requestedModelDisplayName)
            assertNull(DemoSettings.openedModelSizeMeters)
            assertNull(DemoSettings.openedModelDisplayName)
        } finally {
            DemoSettings.requestedRoute = route
            DemoSettings.openedModelSizeMeters = openedSize
            DemoSettings.openedModelDisplayName = openedName
            DemoSettings.requestedModelDisplayName = requestedName
        }
    }
}
