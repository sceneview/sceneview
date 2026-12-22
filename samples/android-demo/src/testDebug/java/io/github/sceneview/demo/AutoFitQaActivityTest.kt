package io.github.sceneview.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class AutoFitQaActivityTest {
    @Test
    fun `auto-fit is available by explicit intent in debug only`() {
        val name = ".AutoFitQaActivity"
        val manifest = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/debug/AndroidManifest.xml"))
        val activities = manifest.getElementsByTagName("activity")
        val activity = (0 until activities.length).map { activities.item(it) as Element }
            .single { it.getAttribute("android:name") == name }
        assertEquals("true", activity.getAttribute("android:exported"))
        assertEquals(0, activity.getElementsByTagName("intent-filter").length)
        assertFalse(File("src/main/AndroidManifest.xml").readText().contains(name))
    }
}
