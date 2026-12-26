package io.github.sceneview.loaders

import io.github.sceneview.node.FilamentWithoutJni
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.google.android.filament"])
class EnvironmentLoaderScopeTest {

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
