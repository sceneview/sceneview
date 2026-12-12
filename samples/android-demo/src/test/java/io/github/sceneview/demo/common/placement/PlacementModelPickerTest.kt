package io.github.sceneview.demo.common.placement

import io.github.sceneview.demo.demos.internal.DemoSubjects
import io.github.sceneview.demo.ui.viewer.ModelThumbnails
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the Model Viewer → AR handoff (#3493): what [resolveRequestedExtraPlacementRow] decides
 * to arm when the viewer's "View in AR" button names a model.
 *
 * The bug this guards: the report was filed from the Model Viewer while looking at the bundled
 * Phoenix Bird — deliberately absent from [BUNDLED_PLACEMENT_MODELS] (#2023) — and tapping
 * "View in AR" dropped the user on the model picker instead of opening the camera on the helmet.
 * The handoff silently produced no armed row for any model outside the curated six, so
 * `ARPlacementDemo`'s `flow.enterAr()` never fired.
 */
class PlacementModelPickerTest {

    private val catalogue = listOf(
        PlacementModel(
            id = "ranger",
            displayName = "Ranger",
            assetLocation = "models/quaternius_ranger.glb",
        ),
    )

    @Test
    fun `no handoff means nothing to add`() {
        assertNull(resolveRequestedExtraPlacementRow(requestedModel = null, catalogue = catalogue))
        assertNull(resolveRequestedExtraPlacementRow(requestedModel = "", catalogue = catalogue))
    }

    @Test
    fun `a full asset path already in the catalogue needs no extra row`() {
        // The catalogue's own row is armed instead — see the caller's fallback lookup.
        assertNull(
            resolveRequestedExtraPlacementRow(
                requestedModel = "models/quaternius_ranger.glb",
                catalogue = catalogue,
            ),
        )
    }

    @Test
    fun `a bare file stem already in the catalogue needs no extra row`() {
        assertNull(
            resolveRequestedExtraPlacementRow(requestedModel = "quaternius_ranger", catalogue = catalogue),
        )
    }

    @Test
    fun `the Phoenix Bird — bundled, but outside the curated six — still gets a row`() {
        // This is the exact #3493 repro: a bundled model the Model Viewer shows but the AR
        // placement catalogue does not curate. It must not be dropped on the floor.
        val row = resolveRequestedExtraPlacementRow(
            requestedModel = "models/phoenix_bird.glb",
            catalogue = catalogue,
            requestedDisplayName = "Phoenix Bird",
        )
        assertEquals(REQUESTED_MODEL_PLACEMENT_ROW_ID, row?.id)
        assertEquals("Phoenix Bird", row?.displayName)
        assertEquals("models/phoenix_bird.glb", row?.assetLocation)
    }

    @Test
    fun `an uncatalogued model with no viewer-supplied name derives one from the file stem`() {
        val row = resolveRequestedExtraPlacementRow(
            requestedModel = "models/phoenix_bird.glb",
            catalogue = catalogue,
        )
        assertEquals("phoenix_bird", row?.displayName)
    }

    @Test
    fun `the Home Prism uses authored scale for both route forms`() {
        val prism = DemoSubjects.homeHero
        assertTrue(BUNDLED_PLACEMENT_MODELS.none { it.assetLocation == prism.assetPath })
        for (request in listOf(prism.assetPath, prism.id)) {
            val row = requireNotNull(resolveRequestedExtraPlacementRow(request, catalogue))
            assertEquals(REQUESTED_MODEL_PLACEMENT_ROW_ID, row.id)
            assertEquals(prism.assetPath, row.assetLocation)
            assertEquals(0.25f, row.realWorldSizeMeters, 0f)
            assertTrue(row.sizeIsMeasured)
        }
    }

    @Test
    fun `an opened file is recognised by its scheme and named from openedDisplayName first`() {
        val row = resolveRequestedExtraPlacementRow(
            requestedModel = "file:///data/user/0/io.github.sceneview.demo/cache/opened-model.glb",
            catalogue = catalogue,
            requestedDisplayName = "should not win for an opened file",
            openedDisplayName = "my_scan.3mf",
            openedSizeMeters = 0.06f,
        )
        assertEquals(OPENED_FILE_PLACEMENT_ROW_ID, row?.id)
        assertEquals("my_scan.3mf", row?.displayName)
        assertEquals(0.06f, row?.realWorldSizeMeters)
    }

    @Test
    fun `a measured opened-file size never leaks onto a bundled row`() {
        // DemoSettings.openedModelSizeMeters is a measurement of the file the viewer had
        // loaded. A bundled handoff must not inherit it just because the field was still set.
        val row = resolveRequestedExtraPlacementRow(
            requestedModel = "models/phoenix_bird.glb",
            catalogue = catalogue,
            openedSizeMeters = 0.06f,
        )
        assertEquals(PlacementModel.DEFAULT_REAL_WORLD_SIZE_METERS, row?.realWorldSizeMeters)
    }

    @Test
    fun `an opened file with no display name falls back to its staged basename`() {
        val row = resolveRequestedExtraPlacementRow(
            requestedModel = "file:///data/user/0/io.github.sceneview.demo/cache/opened-model.glb",
            catalogue = catalogue,
        )
        assertEquals("opened-model.glb", row?.displayName)
    }

    @Test
    fun `an opened file with no measured size falls back to the catalogue default`() {
        val row = resolveRequestedExtraPlacementRow(
            requestedModel = "file:///tmp/opened-model.glb",
            catalogue = catalogue,
        )
        assertEquals(PlacementModel.DEFAULT_REAL_WORLD_SIZE_METERS, row?.realWorldSizeMeters)
    }

    @Test
    fun `a non-finite or non-positive measured size is rejected, not trusted blindly`() {
        val nan = resolveRequestedExtraPlacementRow(
            requestedModel = "file:///tmp/opened-model.glb",
            catalogue = catalogue,
            openedSizeMeters = Float.NaN,
        )
        assertEquals(PlacementModel.DEFAULT_REAL_WORLD_SIZE_METERS, nan?.realWorldSizeMeters)

        val zero = resolveRequestedExtraPlacementRow(
            requestedModel = "file:///tmp/opened-model.glb",
            catalogue = catalogue,
            openedSizeMeters = 0f,
        )
        assertEquals(PlacementModel.DEFAULT_REAL_WORLD_SIZE_METERS, zero?.realWorldSizeMeters)
    }

    // ── Picker thumbnails (#3830, #3987) ────────────────────────────────────────────────
    // #3830 gave the streamed rows their bundled fallback's picture; visual QA (#3987) then
    // read it as what it is — the "Coffee Mug" card showing the Olive Dish, "Picture Frame"
    // the Soldier. A streamed card now shows its own Sketchfab thumbnail
    // (`PlacementModel.thumbnailUrl`) or the glyph, so the bundled lookup is Bundled-only.

    @Test
    fun `a bundled row resolves its own generated thumbnail`() {
        val model = PlacementModel(
            id = "toy-car",
            displayName = "Toy Car",
            assetLocation = "models/khronos_toy_car.glb",
            source = PlacementModelSource.Bundled,
        )
        assertEquals(ModelThumbnails.resourceFor("khronos_toy_car"), placementThumbnailResFor(model))
    }

    @Test
    fun `a streamed row pointed at its bundled fallback never shows that fallback's picture`() {
        // Mirrors ARPlacementDemo's model list: a streamed row that has not (yet) resolved
        // to a downloaded file carries its slug's `fallbackBundledPath` as `assetLocation`.
        // That path is a DIFFERENT model (the Olive Dish, for the Coffee Mug row).
        val coffeeMug = PlacementModel(
            id = "streamed-coffee-mug",
            displayName = "Coffee Mug",
            assetLocation = "models/khronos_iridescent_dish.glb",
            source = PlacementModelSource.Streamed,
            pending = true,
        )
        // Guard: the fallback does have a generated thumbnail — otherwise the null below
        // would prove nothing.
        assertNotNull(ModelThumbnails.resourceFor("khronos_iridescent_dish"))
        assertNull(placementThumbnailResFor(coffeeMug))
    }

    @Test
    fun `a streamed row that has landed as a real file has no thumbnail`() {
        val landed = PlacementModel(
            id = "streamed-coffee-mug",
            displayName = "Coffee Mug",
            assetLocation = "file:///data/user/0/io.github.sceneview.demo/cache/coffee-mug.glb",
            source = PlacementModelSource.Streamed,
            pending = false,
        )
        assertNull(placementThumbnailResFor(landed))
    }

    @Test
    fun `an asset stem with no generated thumbnail falls back to null, whatever the source`() {
        val unmapped = PlacementModel(
            id = "unmapped",
            displayName = "Unmapped",
            assetLocation = "models/does_not_exist.glb",
            source = PlacementModelSource.Bundled,
        )
        assertNull(placementThumbnailResFor(unmapped))
    }
    @Test
    fun `every bundled showcase has its own drawable or snapshot source`() {
        BUNDLED_PLACEMENT_MODELS.forEach { model ->
            if (placementThumbnailResFor(model) == null) {
                assertEquals(model.assetLocation, placementThumbnailAssetFor(model))
            } else assertNull(placementThumbnailAssetFor(model))
        }
    }

    @Test
    fun `a streamed fallback without a drawable is never snapshotted as the streamed model`() {
        val streamed = BUNDLED_PLACEMENT_MODELS.first().copy(
            source = PlacementModelSource.Streamed, pending = true,
        )
        assertNull(placementThumbnailAssetFor(streamed))
        assertNull(placementThumbnailAssetFor(streamed.copy(
            assetLocation = "file:///tmp/download.glb", pending = false,
        )))
    }

}
