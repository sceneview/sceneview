package io.github.sceneview.demo

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.demos.ProductPageDetails
import io.github.sceneview.demo.demos.ProductPageSpinHint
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
    @Config(qualifiers = "fr-w640dp-h320dp-land")
    fun compactHeroLeavesTheShoeClear() {
        compose.setContent { ProductPageSpinHint(rememberLazyListState()) }
        compose.onNodeWithText("Défilez pour tourner", substring = true).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "fr-w320dp-h640dp")
    fun tallHeroOnlyShowsTheHintAtTheTop() {
        lateinit var list: LazyListState
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                list = rememberLazyListState()
                LazyColumn(state = list) {
                    item { Box(Modifier.fillMaxWidth().height(317.dp)) { ProductPageSpinHint(list) } }
                    item { Spacer(Modifier.height(800.dp)) }
                }
            }
        }
        val hint = compose.onNodeWithText("Défilez pour tourner")
        hint.assertExists()
        for (offset in listOf(1, with(compose.density) { 100.dp.roundToPx() })) {
            compose.runOnIdle { list.requestScrollToItem(0, offset) }
            hint.assertDoesNotExist()
        }
        compose.runOnIdle { list.requestScrollToItem(0) }
        hint.assertExists()
    }

    @Test
    fun `product page is registered with its category, source, deep link and temporary preview`() {
        val demo = ALL_DEMOS.single { it.id == "product-page" }
        assertEquals(DemoCategory.VIEW_3D, demo.category)
        assertEquals(R.string.demo_product_page_title, demo.titleRes)
        assertEquals(R.string.demo_product_page_subtitle, demo.subtitleRes)
        assertTrue(demo.sourcePath!!.endsWith("/ProductPageDemo.kt"))
        assertEquals("product-page", DeepLinkRouter.validate(demo.id, ALL_DEMOS))
        assertEquals(R.drawable.preview_product_page_light, DemoPreviews.resourceFor(demo.id))
        assertEquals(R.drawable.preview_product_page_dark, DemoPreviews.resourceFor(demo.id, dark = true))
    }

    @Test
    @Config(qualifiers = "en-rUS")
    fun `colour and dimensions controls retain their selection and AR invokes the handoff`() {
        var arOpens = 0
        var arVariant: String? = null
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
                        dimensions, { dimensions = it }, "1 ft", ready = true, loadFailed = false,
                        onViewInAr = {
                            arOpens++
                            arVariant = it
                        })
                }
            }
        }
        compose.onNodeWithText("Estimated size, scaled to a 1 ft length.").assertExists()
        compose.onNodeWithText("Beach").assertIsSelected()
        compose.onNodeWithText("Street").performClick().assertIsSelected()
        compose.onNodeWithText("Beach").assertIsNotSelected()
        compose.onNodeWithText("Midnight").assertExists()
        compose.runOnIdle { assertEquals("street", appliedVariant) }
        compose.onNodeWithContentDescription("Show dimensions").performScrollTo().assertIsOff()
            .performClick().assertIsOn().performClick().assertIsOff()
        compose.onNodeWithText("See it in your room").performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(1, arOpens)
            assertEquals("street", arVariant)
        }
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
    fun `AR button is disabled with an explanation when the device does not support AR`() {
        compose.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ProductPageDetails(
                        variants = listOf("beach", "street"),
                        selectedVariant = "beach",
                        onVariantChange = {},
                        showDimensions = false,
                        onDimensionsChange = {},
                        measurements = "1 ft",
                        ready = true,
                        loadFailed = false,
                        onViewInAr = {},
                        arSupported = false,
                    )
                }
            }
        }
        compose.onNodeWithText("AR is not supported on this device.").assertExists()
        compose.onNodeWithText("See it in your room").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun `AR receives the bundled sneaker and each colourway once without previous file metadata`() {
        val route = DemoSettings.requestedRoute
        val openedSize = DemoSettings.openedModelSizeMeters
        val openedName = DemoSettings.openedModelDisplayName
        val requestedModel = DemoSettings.requestedModel
        val requestedName = DemoSettings.requestedModelDisplayName
        val requestedVariant = DemoSettings.requestedModelVariant
        val asset = "models/khronos_materials_variants_shoe.glb"
        val shoe = "Materials Variants Shoe"
        val expectedRoute = "demo/ar-placement?model=$asset"
        try {
            for (variant in listOf("beach", "street", "midnight", null)) {
                DemoSettings.openedModelSizeMeters = 12f
                DemoSettings.openedModelDisplayName = "Previous print"
                DemoSettings.requestedModelVariant = "Previous variant"
                openProductPageInAr(shoe, variant)

                assertEquals(expectedRoute, DemoSettings.requestedRoute)
                assertEquals(shoe, DemoSettings.requestedModelDisplayName)
                assertEquals(variant, DemoSettings.requestedModelVariant)
                assertNull(DemoSettings.openedModelSizeMeters)
                assertNull(DemoSettings.openedModelDisplayName)
                // Navigation supplies the model query argument to the receiving demo.
                DemoSettings.requestedModel = requireNotNull(DemoSettings.requestedRoute).substringAfter("?model=")

                val handoff = requireNotNull(DemoSettings.consumePlacementHandoff())
                assertEquals(asset, handoff.location)
                assertEquals(shoe, handoff.displayName)
                assertEquals(variant, handoff.materialVariant)
                assertNull(handoff.openedSizeMeters)
                assertNull(handoff.openedDisplayName)
                assertNull(DemoSettings.requestedModelVariant)
                assertNull(DemoSettings.consumePlacementHandoff())

                DemoSettings.requestedModel = "models/phoenix_bird.glb"
                assertNull(requireNotNull(DemoSettings.consumePlacementHandoff()).materialVariant)
            }
        } finally {
            DemoSettings.requestedRoute = route
            DemoSettings.openedModelSizeMeters = openedSize
            DemoSettings.openedModelDisplayName = openedName
            DemoSettings.requestedModel = requestedModel
            DemoSettings.requestedModelDisplayName = requestedName
            DemoSettings.requestedModelVariant = requestedVariant
        }
    }
}
