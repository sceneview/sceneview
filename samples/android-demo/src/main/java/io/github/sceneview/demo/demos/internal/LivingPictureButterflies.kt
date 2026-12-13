package io.github.sceneview.demo.demos.internal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import com.google.ar.core.AugmentedImage
import com.google.ar.core.TrackingState
import io.github.sceneview.NodeScope
import io.github.sceneview.ar.node.ARCameraNode
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import io.github.sceneview.rememberModelInstance
import kotlin.math.cos
import kotlin.math.sin

private const val BUTTERFLY_ASSET = "procedural/cobalt-butterfly.glb"
private const val INITIAL_PERCH_SECONDS = 1.2f
private const val TAKEOFF_INTERVAL_SECONDS = 3f

@Composable
internal fun NodeScope.LivingPictureButterflies(
    image: AugmentedImage,
    camera: ARCameraNode,
    modelLoader: ModelLoader,
) {
    // Start the shared clock once all three instances are ready to join the scene.
    val first = rememberModelInstance(modelLoader, BUTTERFLY_ASSET)
    val second = rememberModelInstance(modelLoader, BUTTERFLY_ASSET)
    val third = rememberModelInstance(modelLoader, BUTTERFLY_ASSET)
    if (first == null || second == null || third == null) return

    val picture = remember(image, first, second, third) { PictureFlight(image, camera) }
    listOf(first, second, third).forEachIndexed { index, instance ->
        key(instance) {
            val flight = picture.flights[index]
            ModelNode(
                modelInstance = instance,
                scaleToUnits = picture.modelSize,
                position = Position(flight.perchX, flight.perchY, flight.perchZ),
                isVisible = false,
                autoAnimate = false,
                apply = { ButterflyModel(this, picture, flight).bind() },
            )
        }
    }
}

/** Samples the same image transform and camera pose for every butterfly. */
private class PictureFlight(
    private val image: AugmentedImage,
    private val camera: ARCameraNode,
) {
    private val width = image.extentX.coerceIn(0.08f, 0.6f)
    private val depth = image.extentZ.coerceIn(0.08f, 0.6f)
    val modelSize = width * 0.42f * 0.55f
    val flights = Array(3) { index ->
        val angle = index * (2f * kotlin.math.PI.toFloat() / 3f)
        ButterflyFlight(
            seed = image.index * 31 + index,
            takeoffDelay = INITIAL_PERCH_SECONDS + index * TAKEOFF_INTERVAL_SECONDS,
            perchX = cos(angle) * width * 0.28f,
            perchY = modelSize * 0.8f + 0.008f,
            perchZ = sin(angle) * depth * 0.28f,
        )
    }

    private val imageMatrix = FloatArray(16)
    private var lastFrame = 0L
    var dt = 0f
        private set
    var cameraTracked = false
        private set

    fun update(frameTimeNanos: Long, imageNode: Node) {
        if (lastFrame == frameTimeNanos) return
        dt = if (lastFrame == 0L) 0f else {
            // Limit catch-up after a stall or app resume.
            ((frameTimeNanos - lastFrame) / 1_000_000_000f).coerceIn(0f, 0.1f)
        }
        lastFrame = frameTimeNanos
        val pose = camera.pose
        cameraTracked = pose != null && camera.trackingState == TrackingState.TRACKING
        imageNode.transformManager.getWorldTransform(imageNode.transformInstance, imageMatrix)
        // The unscaled image transform is rigid. Its transposed basis maps world vectors
        // into image space. The second row also gives world up in image coordinates.
        val dx = (pose?.tx() ?: 0f) - imageMatrix[12]
        val dy = (pose?.ty() ?: 0f) - imageMatrix[13]
        val dz = (pose?.tz() ?: 0f) - imageMatrix[14]
        val localX = if (cameraTracked) dx * imageMatrix[0] + dy * imageMatrix[1] + dz * imageMatrix[2]
            else Float.POSITIVE_INFINITY
        val localY = dx * imageMatrix[4] + dy * imageMatrix[5] + dz * imageMatrix[6]
        val localZ = dx * imageMatrix[8] + dy * imageMatrix[9] + dz * imageMatrix[10]
        val fullTracking = cameraTracked && image.trackingState == TrackingState.TRACKING &&
            image.trackingMethod == AugmentedImage.TrackingMethod.FULL_TRACKING
        for (flight in flights) {
            flight.advance(dt, fullTracking, localX, localY, localZ, imageMatrix[1], imageMatrix[5], imageMatrix[9])
        }
    }
}

/** Owns the scratch transform and keeps the GLB's Flutter clip in phase as speed changes. */
private class ButterflyModel(
    private val node: ModelNode,
    private val picture: PictureFlight,
    private val flight: ButterflyFlight,
) {
    private val matrix = FloatArray(16).apply { this[15] = 1f }
    private val scale = node.scale.x
    private val clipDuration = if (node.animationCount > 0) node.animator.getAnimationDuration(0) else 0f
    private var wingTime = 0f
    private var shown = false

    fun bind() {
        node.onFrame = { frameTimeNanos ->
            val imageNode = node.parent
            if (imageNode != null && !node.isModelDestroyed) {
                picture.update(frameTimeNanos, imageNode)
                val visible = picture.cameraTracked && flight.clearOfCamera
                if (shown != visible) {
                    shown = visible
                    node.isVisible = visible
                }
                if (visible) poseModel()
            }
        }
    }

    private fun poseModel() {
        if (clipDuration > 0f) {
            wingTime = (wingTime + picture.dt * flight.flapSpeed) % clipDuration
            node.animator.applyAnimation(0, wingTime)
            node.animator.updateBoneMatrices()
            val parts = node.nodes
            for (index in parts.indices) parts[index].invalidateTransformCache()
        }
        val sy = sin(flight.yaw)
        val cy = cos(flight.yaw)
        val sp = sin(flight.pitch)
        val cp = cos(flight.pitch)
        val sb = sin(flight.bank)
        val cb = cos(flight.bank)
        // The model's head points along +Y and its wings lie in XY. Store right,
        // heading, and wing-plane normal as the three columns, banking around heading.
        matrix[0] = (cy * cb - sy * sp * sb) * scale
        matrix[1] = cp * sb * scale
        matrix[2] = (-sy * cb - cy * sp * sb) * scale
        matrix[4] = sy * cp * scale
        matrix[5] = sp * scale
        matrix[6] = cy * cp * scale
        matrix[8] = (cy * sb + sy * sp * cb) * scale
        matrix[9] = -cp * cb * scale
        matrix[10] = (-sy * sb + cy * sp * cb) * scale
        matrix[12] = flight.x
        matrix[13] = flight.y
        matrix[14] = flight.z

        // SceneView's general transform setter copies/decomposes its input. These nodes
        // own their transforms, so submit the reused matrix and invalidate the SDK caches.
        node.transformManager.setTransform(node.transformInstance, matrix)
        node.invalidateTransformCache()
        node.onTransformChanged()
    }
}
