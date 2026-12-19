package io.github.sceneview

import com.google.android.filament.Engine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stops a Filament upgrade that would bring the main-thread ANR of
 * [#3799](https://github.com/sceneview/sceneview/issues/3799) back.
 *
 * SceneView destroys its swap chain on the main thread at every screen exit, then waits for the
 * backend for [SURFACE_DETACH_WAIT_NANOS] at most. From Filament 1.81.0 on,
 * `Engine.destroySwapChain()` waits for the driver thread itself, with no time limit, so that bound
 * no longer holds. The same Filament change releases the native window that 1.77.3 leaks on every
 * open (#5307), so the upgrade is wanted. It needs a release path that does not wait first, in
 * `SceneRenderer`, `SurfaceMirrorer` and `ModelSnapshot`.
 *
 * Filament's native method gained a `releaseNativeWindow` parameter in that change. This test looks
 * for it, so it needs neither a device nor the version number.
 */
class SwapChainDestroyContractTest {

    @Test
    fun `destroying a swap chain does not wait for the driver thread`() {
        assertFalse(
            "Engine.destroySwapChain() waits for the driver thread with no time limit in this " +
                "Filament version, and SceneView calls it on the main thread at every screen " +
                "exit. Give SceneView a release path that does not wait before upgrading; see " +
                "the note above `filament` in gradle/libs.versions.toml.",
            waitsForTheDriverThread(Engine::class.java)
        )
    }

    @Test
    fun `the signature that waits is recognised`() {
        assertTrue(waitsForTheDriverThread(WaitingEngine::class.java))
    }

    private fun waitsForTheDriverThread(engine: Class<*>): Boolean {
        val destroy = engine.declaredMethods.firstOrNull { it.name == "nDestroySwapChain" }
            ?: error("Filament renamed nDestroySwapChain: check whether destroySwapChain() waits.")
        return destroy.parameterCount > 2
    }

    /** The native method as Filament 1.81.0 to 1.82.0 declare it. */
    @Suppress("unused", "UNUSED_PARAMETER")
    private class WaitingEngine {
        fun nDestroySwapChain(engine: Long, swapChain: Long, releaseNativeWindow: Boolean) = true
    }
}
