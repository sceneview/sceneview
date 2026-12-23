package io.github.sceneview.render

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue

/**
 * Runtime capability gate for the headless Filament render tests.
 *
 * ### Why this exists
 *
 * The render tests read the framebuffer back through Filament's async `readPixels` callback.
 * An emulator whose GPU translation never answers would time every one of them out, so they run
 * only where the runner says it can: the CI emulator (`render-tests.yml`, `-gpu guest`), the
 * AR test phone, the Apple silicon emulator with a host GPU. They skip everywhere else.
 *
 * Until #5100 no runner passed the flag, on the belief that no emulator could answer
 * (#803, #912). The harness was dropping the frame and the callback itself.
 *
 * ### How to opt in
 *
 * Pass the flag as an instrumentation argument or as a system property:
 *
 * ```
 * ./gradlew :sceneview:connectedDebugAndroidTest \
 *   -Pandroid.testInstrumentationRunnerArguments.gpuReadback=true
 * ```
 */
internal object RenderTestCapabilities {

    /**
     * Instrumentation-argument / system-property key that opts a runner into the render
     * tests. Truthy values: `true`, `1`, `yes` (case-insensitive).
     */
    const val GPU_READBACK_FLAG = "gpuReadback"

    /** Truthy string values accepted for [GPU_READBACK_FLAG]. */
    private val TRUTHY = setOf("true", "1", "yes")

    /**
     * Whether the current runner has been declared capable of Filament GPU pixel readback.
     *
     * Reads [GPU_READBACK_FLAG] from, in order of precedence:
     * 1. the instrumentation runner arguments
     *    (`-Pandroid.testInstrumentationRunnerArguments.gpuReadback=true`), then
     * 2. a JVM system property of the same name.
     */
    val isGpuReadbackAvailable: Boolean
        get() {
            val fromArgs = runCatching {
                InstrumentationRegistry.getArguments().getString(GPU_READBACK_FLAG)
            }.getOrNull()
            val raw = fromArgs ?: System.getProperty(GPU_READBACK_FLAG)
            return raw?.trim()?.lowercase() in TRUTHY
        }

    /**
     * Skips the calling test (JUnit assumption) unless the runner advertises working GPU
     * pixel readback.
     *
     * Call this from an `@Before` method of any class that uses [RenderTestHarness].
     * On an incapable runner the test is reported as **skipped**, never **failed** and
     * never silently **ignored** — so the suite stays honest about what it could not
     * verify.
     */
    fun assumeGpuReadbackAvailable() {
        assumeTrue(
            "Skipped: this runner does not declare GPU pixel readback. Pass " +
                "-Pandroid.testInstrumentationRunnerArguments.$GPU_READBACK_FLAG=true.",
            isGpuReadbackAvailable
        )
    }
}
