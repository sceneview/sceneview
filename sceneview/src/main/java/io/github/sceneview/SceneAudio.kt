package io.github.sceneview

import androidx.annotation.RestrictTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.sceneview.audio.SpatialAudioEngine
import io.github.sceneview.audio.SpatialAudioPlayer
import io.github.sceneview.node.CameraNode

internal val LocalAudioEngine = compositionLocalOf<SpatialAudioEngine?> { null }
internal val LocalAudioLifecycle = compositionLocalOf<Lifecycle?> { null }

/** Both scene types supply their own camera and lifecycle, including to nested nodes. */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
@Composable
fun SceneRenderer.ProvideSceneAudio(camera: CameraNode, lifecycle: Lifecycle, content: @Composable () -> Unit) {
    val audio = remember { SpatialAudioEngine() }
    DisposableEffect(this, camera) {
        audio.camera = camera
        spatialAudio = audio
        onDispose {
            spatialAudio = null
            audio.camera = null
        }
    }
    CompositionLocalProvider(LocalAudioEngine provides audio, LocalAudioLifecycle provides lifecycle, content = content)
}

@Composable
internal fun SpatialAudioPlayer.BindPlayback(lifecycle: Lifecycle?) {
    DisposableEffect(this, lifecycle) {
        fun sync() = setStarted(lifecycle == null || lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        val observer = LifecycleEventObserver { _, _ -> sync() }
        lifecycle?.addObserver(observer)
        sync()
        onDispose { lifecycle?.removeObserver(observer) }
    }
}
