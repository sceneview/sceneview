package io.github.sceneview.audio

import io.github.sceneview.node.Node

/** Where this scene hears its [SpatialAudioNode]s. */
sealed interface AudioListenerSource {
    /** Use the active camera of the 3D or AR scene. */
    object Camera : AudioListenerSource

    /** Follow [node] in world space, including its orientation. */
    data class Anchor(val node: Node) : AudioListenerSource
}
