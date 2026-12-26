package io.github.sceneview.demo.demos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ContactShadowLabelsVisibleTest {

    @Test
    fun eachSurfaceModeHasDistinctLocalizedLabel() {
        val labels = ContactShadowSurfaceMode.entries.map { it.labelRes }.toSet()
        assertEquals(ContactShadowSurfaceMode.entries.size, labels.size)
    }

    @Test
    fun demoKeepsStageFreeOf3dTextPlaquesAndGridClutter() {
        val candidates = listOf(
            File("src/main/java/io/github/sceneview/demo/demos/ContactShadowPreviewDemo.kt"),
            File("samples/android-demo/src/main/java/io/github/sceneview/demo/demos/ContactShadowPreviewDemo.kt"),
        )
        val source = candidates.firstOrNull { it.exists() }?.readText()
            ?: error("Could not find ContactShadowPreviewDemo.kt")
        assertTrue("3D TextNode billboards must not clutter the stage", !source.contains("TextNode("))
        assertTrue("Floor grid must not compete with contact shadows", !source.contains("ViewerGroundGrid("))
    }
}
