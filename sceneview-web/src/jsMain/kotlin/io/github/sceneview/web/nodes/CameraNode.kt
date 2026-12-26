package io.github.sceneview.web.nodes

import io.github.sceneview.math.copyColumnsInto
import io.github.sceneview.web.bindings.Camera
import io.github.sceneview.web.bindings.Engine
import io.github.sceneview.web.bindings.Entity
import io.github.sceneview.web.bindings.newEntity

/**
 * A [Node] that drives the scene [Camera], as Android's `CameraNode`: every frame, its
 * [worldTransform] becomes the camera's model matrix.
 *
 * Use it with `cameraControls(false)`: the orbit controller writes the same camera.
 */
class CameraNode internal constructor(
    backend: NodeBackend,
) : Node(backend) {

    /** See [Node]'s secondary constructor. */
    constructor(engine: Engine, entity: Entity = newEntity()) :
        this(FilamentNodeBackend(engine, entity))

    /** The camera to drive, set by `SceneView.addCameraNode`. */
    internal var camera: Camera? = null

    /** Reused every frame; Filament copies it during the call. */
    private val matrixScratch = FloatArray(16)

    override fun onFrame(deltaSeconds: Float) {
        super.onFrame(deltaSeconds) // First, so a smooth move reaches the camera in the same frame.
        if (isDestroyed) return
        camera?.setModelMatrix(worldTransform.copyColumnsInto(matrixScratch))
    }
}
