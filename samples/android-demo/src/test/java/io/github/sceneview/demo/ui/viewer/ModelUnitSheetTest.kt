package io.github.sceneview.demo.ui.viewer

import java.util.Locale
import io.github.sceneview.demo.OpenedModelIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** #3543 — the two pure pieces behind the scale question. */
class ModelUnitSheetTest {

    @Test fun `a unitless file keeps both scales readable in the app locale`() {
        assertEquals("2 mm", formatSize(0.002f, Locale.UK))
        assertEquals("0.08 in", formatSize(0.002f, Locale.US))
        assertEquals("6 ft 7 in", formatSize(2f, Locale.US))
        assertEquals("7 cm", formatSize(0.07f, Locale.UK))
        assertEquals("1,54 m", formatSize(1.54f, Locale.FRANCE))
        assertEquals("1.54 m", formatSize(1.54f, Locale.UK))
        assertEquals("155 m", formatSize(155f, Locale.UK))
        for (locale in listOf(Locale.UK, Locale.FRANCE)) {
            assertEquals("2 m", formatSize(2f, locale))
            assertEquals("2 m", formatSize(1.9999f, locale))
        }
        assertEquals("6 ft 7 in", formatSize(1.9999f, Locale.US))
        assertEquals("0 mm", formatSize(0f, Locale.UK))
        assertEquals("0 mm", formatSize(Float.NaN, Locale.UK))
    }

    @Test fun `only the three unit-less formats are asked about`() {
        assertEquals("stl", OpenedModelIntent.unitLessFormat("part.STL"))
        assertEquals("obj", OpenedModelIntent.unitLessFormat("scan.obj"))
        assertEquals("ply", OpenedModelIntent.unitLessFormat("cloud.ply"))
        // glTF and 3MF both state their size, so neither is ever asked.
        assertNull(OpenedModelIntent.unitLessFormat("helmet.glb"))
        assertNull(OpenedModelIntent.unitLessFormat("print.3mf"))
        assertNull(OpenedModelIntent.unitLessFormat("noextension"))
    }
}
