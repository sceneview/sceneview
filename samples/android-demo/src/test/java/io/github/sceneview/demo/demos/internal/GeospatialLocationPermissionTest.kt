package io.github.sceneview.demo.demos.internal

import android.Manifest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The location request of the two Geospatial screens — anchors and Streetscape — without a
 * device: what is asked, and which answer opens the AR scene.
 *
 * What it is **not**: proof that the system dialog appears. That takes an Android 12 device with
 * no location permission granted yet.
 */
class GeospatialLocationPermissionTest {

    /** Asked alone, the precise location is ignored on some releases of Android 12. */
    @Test
    fun `approximate and precise are asked together`() {
        assertArrayEquals(
            arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION),
            GeospatialLocationPermission.REQUEST,
        )
    }

    @Test
    fun `the precise answer opens the scene`() {
        val access = completeAnswer(result(coarse = true, fine = true))
        assertEquals(LocationAccess.Precise, access)
        assertTrue(access.opensScene)
    }

    /** "Approximate" in the system dialog: a grant, but not the one `Session.configure` needs. */
    @Test
    fun `the approximate answer does not open the scene`() {
        val access = completeAnswer(result(coarse = true, fine = false))
        assertEquals(LocationAccess.ApproximateOnly, access)
        assertFalse(access.opensScene)
    }

    @Test
    fun `approximate then precise - only the second answer opens the scene`() {
        val answers = listOf(result(coarse = true, fine = false), result(coarse = true, fine = true))
        assertEquals(listOf(false, true), answers.map { completeAnswer(it).opensScene })
    }

    @Test
    fun `a refusal is told apart from the approximate answer`() {
        val access = completeAnswer(result(coarse = false, fine = false))
        assertEquals(LocationAccess.Denied, access)
        assertFalse(access.opensScene)
    }

    @Test
    fun `interrupted and partial answers preserve current grants`() {
        assertEquals(
            LocationAccess.ApproximateOnly,
            GeospatialLocationPermission.answer(emptyMap()) { LocationAccess.ApproximateOnly },
        )
        assertEquals(
            LocationAccess.ApproximateOnly,
            GeospatialLocationPermission.answer(mapOf(Manifest.permission.ACCESS_FINE_LOCATION to false)) {
                LocationAccess.ApproximateOnly
            },
        )
        assertEquals(
            LocationAccess.Precise,
            GeospatialLocationPermission.answer(mapOf(Manifest.permission.ACCESS_COARSE_LOCATION to true)) {
                LocationAccess.Precise
            },
        )
    }

    /** What the screens read back from the system on resume, after a trip to the settings. */
    @Test
    fun `grants read from the system add up the same way`() {
        assertEquals(LocationAccess.Precise, GeospatialLocationPermission.access(fine = true, coarse = true))
        assertEquals(LocationAccess.ApproximateOnly, GeospatialLocationPermission.access(fine = false, coarse = true))
        assertEquals(LocationAccess.Denied, GeospatialLocationPermission.access(fine = false, coarse = false))
    }

    /**
     * Both screens, first request and retry: each launches the shared pair, never one permission
     * by itself, and decides through [GeospatialLocationPermission.answer].
     */
    @Test
    fun `both screens ask the pair, at first and on retry`() {
        for (name in listOf("ARGeospatialAnchorsDemo.kt", "ARSceneGeometryDemo.kt")) {
            val source = source(name)
            assertEquals(
                "$name: the first request and the retry",
                2,
                Regex("""[lL]auncher\.launch\(GeospatialLocationPermission\.REQUEST\)""").findAll(source).count(),
            )
            assertEquals("$name: no other launch", 2, Regex("""[lL]auncher\.launch\(""").findAll(source).count())
            assertTrue("$name: several permissions in one request", "ActivityResultContracts.RequestMultiplePermissions()" in source)
            assertFalse("$name: a single-permission request", "ActivityResultContracts.RequestPermission()" in source)
            assertTrue("$name: the answer decides", "GeospatialLocationPermission.answer(result, ::readAccess)" in source)
        }
    }

    private fun completeAnswer(result: Map<String, Boolean>) =
        GeospatialLocationPermission.answer(result) { error("A complete result contains both grants") }

    private fun result(coarse: Boolean, fine: Boolean) = mapOf(
        Manifest.permission.ACCESS_COARSE_LOCATION to coarse,
        Manifest.permission.ACCESS_FINE_LOCATION to fine,
    )

    /** The Gradle test task runs in the module directory; walk up for a runner at the root. */
    private fun source(name: String): String {
        val relative = "samples/android-demo/src/main/java/io/github/sceneview/demo/demos/$name"
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val candidate = File(dir, relative)
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile
        }
        throw AssertionError("Could not locate $relative from ${File("").absolutePath}")
    }
}
