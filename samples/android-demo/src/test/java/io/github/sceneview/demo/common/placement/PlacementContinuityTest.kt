package io.github.sceneview.demo.common.placement

import androidx.compose.runtime.saveable.SaverScope
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.OpenedModel
import io.github.sceneview.demo.demos.BUNDLED_VIEWER_MODELS
import io.github.sceneview.demo.demos.BundledViewerModelSaver
import io.github.sceneview.demo.demos.openProductPageInAr
import io.github.sceneview.demo.demos.viewerPlacementHandoff
import io.github.sceneview.demo.ui.viewer.BundledViewerModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM only. Exercise the same locations, saved selections and row resolution as the two screens. */
class PlacementContinuityTest {
    private val standIn = "models/khronos_lantern.glb"
    private val hd = BundledViewerModel(standIn, "Museum lamp", hdAssetId = "lamp")
    private val cached = "file:///data/files/hd-pack/lamp.glb"

    @Test
    fun `Home and Model Viewer place every bundled selection and Back restores its key`() {
        for (model in BUNDLED_VIEWER_MODELS) {
            val handoff = requireNotNull(viewerPlacementHandoff(model, model.assetPath))
            val row = requireNotNull(handoff.placementRow())
            assertEquals(model.assetPath, row.assetLocation)
            assertNotNull("${model.assetPath} has no picture", placementThumbnailResFor(row))
            assertFalse(row.usesStandIn)
            val saved = with(BundledViewerModelSaver) { SaverScope { true }.save(model) }
            val viewer = requireNotNull(BundledViewerModelSaver.restore(requireNotNull(saved)))
            val nextHandoff = viewerPlacementHandoff(viewer, viewer.assetPath)
            assertEquals(handoff, nextHandoff)
        }
    }

    @Test
    fun `a local HD file wins even for a scan with no stand-in`() {
        for (model in listOf(hd, hd.copy(assetPath = null, thumbnailStem = "lamp"))) {
            val handoff = requireNotNull(viewerPlacementHandoff(
                model, cached, hdLocation = cached, longestSideMeters = 1.75f,
            ))
            val row = requireNotNull(restored(handoff).placementRow())
            assertEquals(cached, row.assetLocation)
            assertEquals("Museum lamp", row.displayName)
            assertEquals(1.75f, row.realWorldSizeMeters, 0f)
            assertFalse(row.usesStandIn)
        }
    }

    @Test
    fun `an unavailable HD file names the actual substitute and keeps its notice only on that row`() {
        val handoff = requireNotNull(viewerPlacementHandoff(hd, standIn))
        assertEquals("Lantern", handoff.displayName)
        val row = requireNotNull(restored(handoff).placementRow(catalogue = emptyList()))
        assertEquals(standIn, row.assetLocation)
        assertEquals("Lantern", row.displayName)
        assertTrue(row.usesStandIn)
        assertFalse(BUNDLED_PLACEMENT_MODELS.first { it.assetLocation == standIn }.usesStandIn)
        assertNull(viewerPlacementHandoff(hd.copy(assetPath = null, thumbnailStem = "lamp"), null))
    }

    @Test
    fun `a pending swap cannot send the previous model or the stand-in while HD decodes`() {
        assertNull(viewerPlacementHandoff(hd, standIn, hdLocation = cached))
        assertNull(viewerPlacementHandoff(hd, "models/other.glb"))
        assertNull(viewerPlacementHandoff(hd, "file:///old.glb", hdLocation = cached))
    }

    @Test
    fun `opened and cached files retain their own location and only the opened file inherits its measurement`() {
        val print = OpenedModel("file:///cache/reconverted.glb", "Part.3mf")
        val handoff = requireNotNull(viewerPlacementHandoff(hd, print.location, print, longestSideMeters = 0.06f))
        val row = requireNotNull(restored(handoff).placementRow())
        assertEquals(print.location, row.assetLocation)
        assertEquals(print.displayName, row.displayName)
        assertEquals(0.06f, row.realWorldSizeMeters, 0f)
        assertTrue(row.sizeIsMeasured)
        assertFalse(row.usesStandIn)
        assertNull(viewerPlacementHandoff(hd, cached, print))
        val stream = requireNotNull(viewerPlacementHandoff(hd, cached))
        assertEquals(cached, stream.location)
        assertNull(stream.openedSizeMeters)
        assertFalse(stream.usesStandIn)
    }

    @Test
    fun `navigation preserves file escapes and clears a staged substitute notice on the next launch`() {
        val previousRoute = DemoSettings.requestedRoute
        try {
            val fallback = "file:///cache/sketchfab/fallback/staged.glb"
            val download = "file:///cache/sketchfab/part%20A+B.glb"
            for (file in listOf(fallback, download)) {
                val handoff = requireNotNull(viewerPlacementHandoff(hd, file, longestSideMeters = 0.8f))
                DemoSettings.requestPlacement(handoff)
                val argument = requireNotNull(DemoSettings.requestedRoute).substringAfter("?model=")
                DemoSettings.requestedModel = java.net.URLDecoder.decode(argument, "UTF-8")
                val received = requireNotNull(DemoSettings.consumePlacementHandoff())
                assertEquals(file, received.location)
                assertEquals(file == fallback, received.usesStandIn)
                assertEquals(handoff, received)
                assertNull(DemoSettings.consumePlacementHandoff())
            }
        } finally {
            DemoSettings.requestedRoute = previousRoute
        }
    }

    @Test
    fun `the framing default is silent but a measured file of exactly the same size keeps its size`() {
        val car = BUNDLED_VIEWER_MODELS.single { it.displayName == "Car Concept" }
        val fallback = requireNotNull(viewerPlacementHandoff(car, car.assetPath)?.placementRow())
        val part = OpenedModel("file:///cache/part.glb", "Part.3mf")
        val measured = requireNotNull(viewerPlacementHandoff(
            car, part.location, part, longestSideMeters = 0.3f,
        )?.placementRow())

        assertEquals(fallback.realWorldSizeMeters, measured.realWorldSizeMeters, 0f)
        assertEquals("Car Concept", fallback.placementTitleLine("30 cm"))
        assertEquals("Part.3mf · 30 cm", measured.placementTitleLine("30 cm"))
    }

    @Test
    fun `Gothic Statue hands off to AR at its real 170 cm size`() {
        val statue = BUNDLED_VIEWER_MODELS.first()
        val handoff = requireNotNull(viewerPlacementHandoff(statue, statue.assetPath))
        val row = requireNotNull(restored(handoff).placementRow())
        assertEquals("models/polyhaven_gothic_statue.glb", row.assetLocation)
        assertEquals(1.7f, row.realWorldSizeMeters, 0f)
        assertFalse(row.sizeIsFallback)
        assertFalse(row.usesStandIn)
    }

    @Test
    fun `identity includes the selected colourway and omits blank variants without losing the localized size`() {
        val shoe = BUNDLED_PLACEMENT_MODELS.single { it.id == "khronos_materials_variants_shoe" }
        val selected = shoe.copy(materialVariant = "street")
        assertEquals("Materials Variants Shoe · Street · 30 cm", selected.placementTitleLine("30 cm"))
        assertEquals("Materials Variants Shoe · 30 cm", shoe.placementTitleLine("30 cm"))
        val vespa = BUNDLED_PLACEMENT_MODELS.single { it.id == "vespa_et3" }
        assertEquals("Vespa ET3 · 1,80 m", vespa.copy(materialVariant = " ").placementTitleLine("1,80 m"))
    }

    @Test
    fun `reselecting the Product shoe on Wall restores the colourway after a different Floor pick`() {
        val shoe = "models/khronos_materials_variants_shoe.glb"
        val previousRoute = DemoSettings.requestedRoute
        try {
            openProductPageInAr("Materials Variants Shoe", "street")
            DemoSettings.requestedModel = requireNotNull(DemoSettings.requestedRoute).substringAfter("?model=")
            val original = requireNotNull(DemoSettings.consumePlacementHandoff())
            val armed = requireNotNull(original.placementRow())
            val rows = listOf(armed, BUNDLED_PLACEMENT_MODELS.first())
            val other = requireNotNull(rows.placementForSurface(rows.last().id, wallMode = false))
            assertNull(other.materialVariant)
            val restored = requireNotNull(restored(original).placementRow())
            assertEquals(shoe, restored.assetLocation)
            assertEquals("street", restored.materialVariant)
            assertEquals(armed, rows.placementForSurface(restored.id, wallMode = true))
        } finally {
            DemoSettings.requestedRoute = previousRoute
        }
    }

    private fun restored(handoff: PlacementHandoff): PlacementHandoff {
        val saved = with(PlacementHandoff.Saver) { SaverScope { true }.save(handoff) }
        return requireNotNull(PlacementHandoff.Saver.restore(requireNotNull(saved)))
    }
}
