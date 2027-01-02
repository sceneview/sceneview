package io.github.sceneview.demo.demos

import androidx.compose.runtime.staticCompositionLocalOf
import com.google.android.filament.Engine
import com.google.android.filament.View
import io.github.sceneview.camera.CameraPathPlayer
import io.github.sceneview.node.CameraNode

/** Only the film instrumentation supplies a recorder. The demo owns the scene and all its motion. */
internal val LocalDemoFilm = staticCompositionLocalOf<DemoFilm?> { null }

internal interface DemoFilm {
    /** Called on the main thread once the content is ready, with the player paused. */
    suspend fun record(
        engine: Engine,
        view: View,
        camera: CameraNode,
        player: CameraPathPlayer,
        animate: (seconds: Float) -> Unit,
    )

    /** Called if required content fails to load so instrumentation fails without timing out. */
    fun fail(error: Throwable) = Unit
}
