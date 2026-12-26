package io.github.sceneview.demo.common

import io.github.sceneview.demo.demos.internal.DemoSubjects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BundledModelCreditsTest {
    @Test
    fun `visible credits come from generated bundled rows and include every screen subject`() {
        val file = listOf(File("src/main/assets/CREDITS.md"), File("samples/android-demo/src/main/assets/CREDITS.md"))
            .first { it.isFile }
        val rows = bundledModelCredits(file.readText())
        val subjects = listOf(
            DemoSubjects.modelViewer, DemoSubjects.lighting, DemoSubjects.cameraPath,
            DemoSubjects.cameraGestures, DemoSubjects.contactShadows, DemoSubjects.secondaryCamera,
            DemoSubjects.productPage, DemoSubjects.pointAndAsk, DemoSubjects.arPlacement,
            DemoSubjects.arPlaneNodeFloor, DemoSubjects.arPlaneNodeTable, DemoSubjects.arPlaneNodeWall,
            DemoSubjects.arCloudAnchor, DemoSubjects.arCollaborative,
            DemoSubjects.arGeospatial, DemoSubjects.arRecordPlayback, DemoSubjects.rerun,
            DemoSubjects.arDebug, DemoSubjects.spatialAnswer,
        ) + DemoSubjects.surprise
        subjects.forEach { subject ->
            assertTrue("${subject.displayName} attribution must be visible offline",
                rows.any { it.path == subject.assetPath })
        }
        assertFalse(rows.any { Regex("chair|sofa|stool|barn", RegexOption.IGNORE_CASE).containsMatchIn(it.path) })
        val statue = rows.first { it.path == "models/polyhaven_gothic_statue.glb" }
        assertEquals("Gothic Statue", statue.title)
        assertEquals("Benny Weimer", statue.author)
        assertEquals("CC0-1.0", statue.license)
        assertEquals("https://polyhaven.com/a/gothic_statue", statue.source)
        val car = rows.first { it.path == "models/khronos_car_concept.glb" }
        assertEquals("Car Concept", car.title)
        assertEquals("Khronos Group (CC0) and Darmstadt Graphics Group (CC BY 4.0)", car.author)
        assertTrue(car.source.endsWith("/CarConcept"))
    }
}
