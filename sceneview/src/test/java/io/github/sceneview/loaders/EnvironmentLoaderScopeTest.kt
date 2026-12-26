package io.github.sceneview.loaders

import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.utils.FileLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.google.android.filament"])
class EnvironmentLoaderScopeTest {

    @Test
    @OptIn(ExperimentalSceneViewApi::class)
    fun `a failed panorama read logs only the path and exception type`() = runBlocking {
        val loader = EnvironmentLoader(FilamentWithoutJni.engine(), RuntimeEnvironment.getApplication())
        val path = "https://example.invalid/sky.hdr"
        val original = FileLoader.httpFetcher
        try {
            FileLoader.httpFetcher = FileLoader.HttpFetcher { url, _ -> throw IOException("offline at $url") }
            assertNull(loader.loadEnvironment("$path?session=DEMO#sky"))
            val warning = ShadowLog.getLogsForTag("EnvironmentLoader").single()
            assertEquals("Panorama load failed for $path: IOException", warning.msg)
            assertNull(warning.throwable)
        } finally {
            FileLoader.httpFetcher = original
            loader.destroy()
        }
    }

    @Test
    fun `clear leaves the loader's scope alive, destroy cancels it (#933)`() {
        val scope = CoroutineScope(Job())
        val loader = EnvironmentLoader(FilamentWithoutJni.engine(), RuntimeEnvironment.getApplication(), scope)

        loader.clear()
        assertTrue(scope.isActive)

        loader.destroy()
        assertFalse(scope.isActive)
    }
}
