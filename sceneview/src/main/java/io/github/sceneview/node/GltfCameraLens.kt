package io.github.sceneview.node

import com.google.android.filament.Camera
import io.github.sceneview.utils.scaling
import kotlin.math.abs
import kotlin.math.withSign

/** Rebuild a model camera's lens or its app replacement for a new visible area or clip plane. */
internal fun interface ModelProjection {
    fun project(camera: Camera, aspect: Double, near: Double, far: Double)
}

/** Snapshot before any view, padding or app override changes this gltfio camera. */
internal class GltfCameraLens(camera: Camera) : ModelProjection {
    val scaling = camera.scaling
    val near = camera.near.toFloat()
    val far = camera.cullingFar.toFloat()
    val focalMillimeters: Double
    private val type: Camera.Projection
    private val frameAspect: Double
    private val halfHeight: Double

    init {
        val p = camera.getProjectionMatrix(null)
        if (p[15] == 1.0) {
            type = Camera.Projection.ORTHO
            // glTF 2.0 §3.10.3.4 defines xmag and ymag as half extents. gltfio 1.77.3
            // passes ±mag/2 to setProjection, so the two diagonal entries are 2/mag.
            focalMillimeters = Double.POSITIVE_INFINITY
            halfHeight = 2.0 / p[5]
            frameAspect = p[5] / p[0]
        } else {
            type = Camera.Projection.PERSPECTIVE
            // gltfio projects yfov at aspect 1 and puts the reciprocal aspect in scaling.x.
            focalMillimeters = camera.focalLength * 1000.0
            halfHeight = 1.0 / p[5]
            frameAspect = 1.0 / scaling.x
        }
    }

    override fun project(camera: Camera, aspect: Double, near: Double, far: Double) {
        // Fit the frame by expanding the shorter dimension. Always start from the file.
        val top = if (type == Camera.Projection.ORTHO) halfHeight else halfHeight * near
        val height = top * maxOf(1.0, abs(frameAspect) / aspect)
        val width = height * aspect.withSign(frameAspect)
        camera.setProjection(type, -width, width, -height, height, near, far)
    }
}
