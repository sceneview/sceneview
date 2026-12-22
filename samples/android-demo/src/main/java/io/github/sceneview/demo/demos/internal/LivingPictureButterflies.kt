package io.github.sceneview.demo.demos.internal

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.google.ar.core.AugmentedImage
import com.google.ar.core.TrackingState
import io.github.sceneview.NodeScope
import io.github.sceneview.ar.node.ARCameraNode
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.model
import io.github.sceneview.utils.readBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

private const val BUTTERFLY_ASSET = "procedural/cobalt-butterfly.glb"
private const val SWARM_SIZE = 20
private const val TAG = "LivingPicture"

/** A swarm that covers the tracked picture, bursts out of it, whirls round the phone and returns. */
@Composable
internal fun NodeScope.LivingPictureButterflies(
    image: AugmentedImage,
    camera: ARCameraNode,
    modelLoader: ModelLoader,
) {
    val instances = rememberSwarm(modelLoader) ?: return
    val picture = remember(image, instances) { PictureFlight(image, camera) }
    instances.forEachIndexed { index, instance ->
        key(instance) {
            val flight = picture.flights[index]
            ModelNode(
                modelInstance = instance,
                scaleToUnits = picture.perches[index].size * picture.unit,
                position = Position(flight.perchX, flight.perchY, flight.perchZ) * picture.unit,
                isVisible = false,
                autoAnimate = false,
                // Neighbours start their wing beat apart: a swarm never flaps in step.
                apply = { ButterflyModel(this, picture, flight, wingPhase = index * 0.618f % 1f).bind() },
            )
        }
    }
}

/** One GLB, [SWARM_SIZE] instances that share its mesh and texture. `null` while it loads. */
@Composable
private fun rememberSwarm(modelLoader: ModelLoader): List<ModelInstance>? {
    val context = LocalContext.current
    val swarm by produceState<List<ModelInstance>?>(null, modelLoader) {
        val bytes = withContext(Dispatchers.IO) { context.assets.readBuffer(BUTTERFLY_ASSET) }
        // Filament: back on the main thread.
        val created = modelLoader.createInstancedModel(bytes, SWARM_SIZE)
        if (created.size == SWARM_SIZE) value = created else Log.w(TAG, "${created.size} of $SWARM_SIZE butterflies")
        awaitDispose { created.firstOrNull()?.let { modelLoader.destroyModel(it.model) } }
    }
    return swarm
}

/** Samples the same image transform and camera pose for every butterfly. */
private class PictureFlight(
    private val image: AugmentedImage,
    private val camera: ARCameraNode,
) {
    /**
     * Metres per unit of flight. A mural is looked at from across the street: the swarm grows with
     * a picture over 60 cm, so it fills the screen as it does in front of a poster at arm's length.
     */
    val unit = (max(image.extentX, image.extentZ) / 0.6f).coerceIn(1f, 5f)
    val perches = butterflyPerches(
        count = SWARM_SIZE,
        width = (image.extentX / unit).coerceIn(0.08f, 0.8f),
        depth = (image.extentZ / unit).coerceIn(0.08f, 0.8f),
        seed = image.index,
    )
    val flights = perches.mapIndexed { index, perch ->
        ButterflyFlight(
            seed = image.index * 31 + index,
            takeoffDelay = perch.takeoffDelay,
            perchX = perch.x,
            perchY = perch.y,
            perchZ = perch.z,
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
        val dx = ((pose?.tx() ?: 0f) - imageMatrix[12]) / unit
        val dy = ((pose?.ty() ?: 0f) - imageMatrix[13]) / unit
        val dz = ((pose?.tz() ?: 0f) - imageMatrix[14]) / unit
        val localX = if (cameraTracked) dx * imageMatrix[0] + dy * imageMatrix[1] + dz * imageMatrix[2]
            else Float.POSITIVE_INFINITY
        val localY = dx * imageMatrix[4] + dy * imageMatrix[5] + dz * imageMatrix[6]
        val localZ = dx * imageMatrix[8] + dy * imageMatrix[9] + dz * imageMatrix[10]
        // Not FULL_TRACKING: whoever turns to follow the swarm takes the picture out of frame, and
        // its last known pose holds as long as ARCore tracks the room.
        val tracked = cameraTracked && image.trackingState == TrackingState.TRACKING
        for (flight in flights) {
            flight.advance(dt, tracked, localX, localY, localZ, imageMatrix[1], imageMatrix[5], imageMatrix[9])
        }
    }
}

/** Owns the scratch transform and keeps the GLB's Flutter clip in phase as speed changes. */
private class ButterflyModel(
    private val node: ModelNode,
    private val picture: PictureFlight,
    private val flight: ButterflyFlight,
    wingPhase: Float,
) {
    private val matrix = FloatArray(16).apply { this[15] = 1f }
    private val scale = node.scale.x
    private val clipDuration = if (node.animationCount > 0) node.animator.getAnimationDuration(0) else 0f
    private var wingTime = wingPhase * clipDuration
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
        matrix[12] = flight.x * picture.unit
        matrix[13] = flight.y * picture.unit
        matrix[14] = flight.z * picture.unit

        // SceneView's general transform setter copies/decomposes its input. These nodes
        // own their transforms, so submit the reused matrix and invalidate the SDK caches.
        node.transformManager.setTransform(node.transformInstance, matrix)
        node.invalidateTransformCache()
        node.onTransformChanged()
    }
}
