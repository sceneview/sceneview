package io.github.sceneview.demo

import androidx.compose.runtime.Composable
import io.github.sceneview.ar.replay.LocalARSessionProbe
import java.io.File

/**
 * The ARCore recording this screen replays, or `null` on a live camera. `ARSceneView` replays the
 * dataset of [DemoSettings.arReplayProbe] by itself: read this only to *decide* something on a
 * replay.
 */
@Composable
fun rememberArPlaybackDataset(): File? = LocalARSessionProbe.current?.playbackDataset
