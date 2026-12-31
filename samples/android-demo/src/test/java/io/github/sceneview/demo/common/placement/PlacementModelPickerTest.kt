package io.github.sceneview.demo.common.placement

import io.github.sceneview.demo.ui.viewer.ModelThumbnails
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Which row "View in AR" arms (#3493): the catalogue's own, or one made for a model the catalogue
 * does not carry, which must never be dropped. Also the picker's thumbnails (#3830, #3987).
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
    fun `a blank location arms nothing`() {
        assertNull(PlacementHandoff("", null).placementRow(catalogue))
    }

    @Test
    fun `a full asset path or a bare file stem in the catalogue arms that row`() {
        for (location in listOf("models/quaternius_ranger.glb", "quaternius_ranger")) {
            assertEquals("ranger", PlacementHandoff(location, null).placementRow(catalogue)?.id)
        }
    }

    @Test
    fun `a bundled model outside the catalogue still gets a row, under the viewer's name`() {
        val row = PlacementHandoff("models/phoenix_bird.glb", "Phoenix Bird").placementRow(catalogue)
        assertEquals(REQUESTED_MODEL_PLACEMENT_ROW_ID, row?.id)
        assertEquals("Phoenix Bird", row?.displayName)
        assertEquals("models/phoenix_bird.glb", row?.assetLocation)
    }

    @Test
    fun `an uncatalogued model with no viewer-supplied name derives one from the file stem`() {
        val row = PlacementHandoff("models/phoenix_bird.glb", null).placementRow(catalogue)
        assertEquals("phoenix_bird", row?.displayName)
    }

    @Test
    fun `an opened file is recognised by its scheme and named from openedDisplayName first`() {
        val row = PlacementHandoff(
            location = "file:///data/user/0/io.github.sceneview.demo/cache/opened-model.glb",
            displayName = "should not win for an opened file",
            openedDisplayName = "my_scan.3mf",
            openedSizeMeters = 0.06f,
        ).placementRow(catalogue)
        assertEquals(OPENED_FILE_PLACEMENT_ROW_ID, row?.id)
        assertEquals("my_scan.3mf", row?.displayName)
        assertEquals(0.06f, row?.realWorldSizeMeters)
    }

    @Test
    fun `a measured opened-file size never leaks onto a bundled row`() {
        val row = PlacementHandoff("models/phoenix_bird.glb", null, openedSizeMeters = 0.06f).placementRow(catalogue)
        assertEquals(PlacementModel.DEFAULT_REAL_WORLD_SIZE_METERS, row?.realWorldSizeMeters)
    }

    @Test
    fun `an opened file with no display name falls back to its staged basename`() {
        val row = PlacementHandoff("file:///data/user/0/io.github.sceneview.demo/cache/opened-model.glb", null)
            .placementRow(catalogue)
        assertEquals("opened-model.glb", row?.displayName)
    }

    @Test
    fun `a missing, non-finite or non-positive measured size falls back to the default`() {
        for (size in listOf(null, Float.NaN, Float.POSITIVE_INFINITY, 0f)) {
            val row = PlacementHandoff("file:///tmp/opened-model.glb", null, openedSizeMeters = size)
                .placementRow(catalogue)
            assertEquals(PlacementModel.DEFAULT_REAL_WORLD_SIZE_METERS, row?.realWorldSizeMeters)
        }
    }

    // ── Picker thumbnails (#3830, #3987) ────────────────────────────────────────────────
    // A streamed row's `assetLocation` is its bundled fallback, a different model: the card shows
    // the row's own Sketchfab thumbnail or the glyph, never the fallback's picture.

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
    fun `every catalogue row has its own picture`() {
        BUNDLED_PLACEMENT_MODELS.forEach { assertNotNull(it.id, placementThumbnailResFor(it)) }
    }
}
