package io.github.sceneview.demo.ui.home

import android.os.Build
import io.github.sceneview.demo.LaunchTiming
import io.github.sceneview.demo.telemetry.CrashKey
import io.github.sceneview.demo.telemetry.Telemetry
import io.github.sceneview.utils.GlRenderer
import io.github.sceneview.utils.OpenGL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * What this device renders with, read once per process, off the main thread because the read
 * creates a GL context.
 */
internal object HomeRenderer {
    private val _canRender = MutableStateFlow(false)

    /** Whether Home may start an engine. False until the renderer is known: Home shows its still. */
    val canRender: StateFlow<Boolean> = _canRender.asStateFlow()

    init {
        CoroutineScope(Dispatchers.Default).launch {
            val renderer = runCatching { OpenGL.queryRenderer() }.getOrNull()
            // A Filament abort leaves no readable stack: the report has to say what drew.
            with(Telemetry.analytics) {
                setCrashKey(CrashKey.GlRenderer, renderer?.renderer ?: "none")
                setCrashKey(CrashKey.GlVersion, renderer?.version ?: "none")
                setCrashKey(CrashKey.Abi, Build.SUPPORTED_ABIS.joinToString(","))
            }
            val ready = homeRendersOn(renderer)
            _canRender.value = ready
            LaunchTiming.onGlProbe(ready, renderer?.renderer ?: "none")
            if (!ready) LaunchTiming.onHomeError("legacy-swiftshader")
        }
    }

    /** Starts the read, which is all that using this object does, before Home needs the answer. */
    fun warmUp() = Unit
}

/**
 * Filament ends the process when a driver cannot link its shaders. The legacy SwiftShader of old
 * virtual devices is known for it, so Home starts no engine there (#4411). A renderer that could
 * not be read is tried.
 */
internal fun homeRendersOn(renderer: GlRenderer?): Boolean = renderer?.isLegacySwiftShader != true
