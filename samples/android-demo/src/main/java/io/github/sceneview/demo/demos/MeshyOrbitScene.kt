@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.google.android.filament.Engine
import com.google.android.filament.LightManager
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.demo.common.rememberFilmicView
import io.github.sceneview.demo.demos.internal.CosmosVoyageCamera
import io.github.sceneview.demo.demos.internal.MeshyCaptureFrame
import io.github.sceneview.demo.demos.internal.MeshyGlow
import io.github.sceneview.demo.demos.internal.MeshyGlowNode
import io.github.sceneview.demo.demos.internal.MeshyVoyage
import io.github.sceneview.environment.rememberHDREnvironment
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.colorOf
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.model
import io.github.sceneview.model.restPoseBoundingBox
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.toAabb
import io.github.sceneview.node.Node as NodeImpl

/** Studio IBL lights PBR; the additive Cosmos field is only a backdrop. */
@Composable
internal fun MeshyOrbitScene(
    engine: Engine, modelLoader: ModelLoader, materialLoader: MaterialLoader,
    models: List<ModelInstance>, glow: MeshyGlow?, seconds: Float, focus: Int?,
    onFrame: (Long) -> Unit, onReady: (Boolean) -> Unit, onFailure: () -> Unit,
    captureFrame: MeshyCaptureFrame?, viewport: IntSize,
    modifier: Modifier = Modifier,
) {
    val view = rememberFilmicView(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val environment = rememberHDREnvironment(environmentLoader, "environments/studio_showroom_dark_2k.hdr", createSkybox = false)
    val fallback = rememberEnvironment(environmentLoader, isOpaque = false)
    val currentEnvironment = rememberUpdatedState(environment)
    LaunchedEffect(environment) {
        environment?.indirectLight?.intensity = 25_000f
        onReady(environment != null)
    }
    // The usual bounded loading cover becomes an explicit error if the HDR never decodes.
    LaunchedEffect(environmentLoader) {
        kotlinx.coroutines.delay(30_000)
        if (currentEnvironment.value == null) onFailure()
    }
    val camera = rememberCameraNode(engine) { near = 0.01f; far = 200f }
    val voyage = remember { CosmosVoyageCamera() }
    val warpPose = remember { FloatArray(9) }
    val handles = remember { arrayOfNulls<NodeImpl>(4) }
    val aspect = remember { floatArrayOf(9f / 16f) }
    val padding = captureFrame?.let { frame ->
        with(LocalDensity.current) {
            PaddingValues.Absolute(frame.left.toDp(), frame.top.toDp(),
                (viewport.width - frame.right).toDp(), (viewport.height - frame.bottom).toDp())
        }
    } ?: PaddingValues(0.dp)
    val roverScale = remember(models.getOrNull(2)) {
        models.getOrNull(2)?.let {
            val bounds = it.model.restPoseBoundingBox.toAabb().extents
            MeshyVoyage.ROVER_SIZE / maxOf(bounds.x, bounds.y, bounds.z).coerceAtLeast(0.01f)
        } ?: 1f
    }
    val explorerScale = remember(models.firstOrNull()) {
        models.firstOrNull()?.let {
            MeshyVoyage.heightScale(MeshyVoyage.EXPLORER_HEIGHT, it.model.restPoseBoundingBox.toAabb().extents.y)
        } ?: 1f
    }
    val swimIndex = remember(models.firstOrNull()) {
        models.firstOrNull()?.animator?.let { animator ->
            (0 until animator.animationCount).firstOrNull { animator.getAnimationName(it) == "Swim_Idle" }
        }
    }
    Box(modifier.fillMaxSize().background(Color(0xFF07090F))) {
        SceneView(
            modifier = Modifier.fillMaxSize().onSizeChanged { if (it.height > 0) aspect[0] = it.width.toFloat() / it.height },
            engine = engine, modelLoader = modelLoader, materialLoader = materialLoader,
            contentPadding = padding,
            environmentLoader = environmentLoader, environment = environment ?: fallback,
            // Match Cosmos's opaque target. Its additive sprites output alpha=1 even at
            // zero radiance; compositing that alpha over Compose exposes black quad skirts.
            // Keep TextureSurface for stacking over the camera while it warms beneath us.
            isOpaque = true, surfaceType = SurfaceType.TextureSurface,
            view = view, cameraNode = camera, mainLightNode = null,
            cameraManipulator = null, autoCenterContent = false,
            frameRatePolicy = FrameRatePolicy.Continuous(),
            onFrame = { nanos ->
                onFrame(nanos)
                val index = focus ?: MeshyVoyage.shotIndex(seconds)
                val shot = MeshyVoyage.shots[index]
                val t = if (focus != null) shot.seconds / 2f else seconds - MeshyVoyage.shotStart(index)
                val framingAspect = captureFrame?.let { it.width.toFloat() / it.height } ?: aspect[0]
                voyage.evaluate(shot, t, seconds, MeshyVoyage.cameraAspect(index, framingAspect), false)
                if (index == 0) voyage.pose[4] += MeshyVoyage.drift(seconds)
                if (seconds >= MeshyVoyage.ORBIT_END) {
                    voyage.pose.copyInto(warpPose)
                    val focal = voyage.focal
                    // Exactly Cosmos's focal surge and streak envelope, stretched to four seconds.
                    voyage.warpAway(warpPose, focal, (seconds - MeshyVoyage.ORBIT_END) / MeshyVoyage.WARP_SECONDS)
                }
                val p = voyage.pose
                camera.lookAt(Position(p[0], p[1], p[2]), Position(p[3], p[4], p[5]), Direction(p[6], p[7], p[8]))
                camera.focalLength = voyage.focal.toDouble()
                handles[0]?.position = Position(MeshyVoyage.EXPLORER_X, MeshyVoyage.drift(seconds), 0f)
                handles[2]?.position = Position(MeshyVoyage.BEACON_X, 0.008f * kotlin.math.sin(seconds * 0.3f + 1f), MeshyVoyage.BEACON_Z)
                handles[3]?.position = Position(0f, 0.01f * kotlin.math.sin(seconds * 0.25f), MeshyVoyage.ROVER_Z)
                handles[1]?.let {
                    it.position = Position(p[0], p[1], p[2])
                    it.lookAt(Position(p[3], p[4], p[5]), upDirection = Direction(p[6], p[7], p[8]), smooth = false)
                }
                glow?.update(seconds, voyage.streaks)
                models.firstOrNull()?.animator?.let { animator ->
                    if (swimIndex != null) {
                        animator.applyAnimation(swimIndex, seconds % animator.getAnimationDuration(swimIndex).coerceAtLeast(0.1f))
                        animator.updateBoneMatrices()
                    }
                }
            },
        ) {
            LightNode(type = LightManager.Type.DIRECTIONAL, intensity = 65_000f,
                color = colorOf(1f, 241f / 255f, 214f / 255f), direction = Direction(-1f, -1.414f, -1f))
            LightNode(type = LightManager.Type.DIRECTIONAL, intensity = 28_000f,
                color = colorOf(122f / 255f, 215f / 255f, 1f), direction = Direction(1f, -0.5f, 1f))
            if (glow != null) {
                MeshyGlowNode(glow.stars, glow.skyMaterial)
                Node(position = Position(0f, -3f, -12f), scale = Scale(7f)) {
                    MeshyGlowNode(glow.galaxy, glow.skyMaterial)
                }
                Node(apply = { handles[1] = this }) { MeshyGlowNode(glow.warp, glow.warpMaterial) }
            }
            models.getOrNull(0)?.let { instance ->
                Node(position = Position(MeshyVoyage.EXPLORER_X, 0f, 0f), scale = Scale(explorerScale), apply = { handles[0] = this }) {
                    ModelNode(modelInstance = instance, autoAnimate = false)
                    if (glow != null) MeshyGlowNode(glow.chest, glow.glowMaterial)
                }
            }
            models.getOrNull(1)?.let { instance ->
                Node(position = Position(MeshyVoyage.BEACON_X, 0f, MeshyVoyage.BEACON_Z), apply = { handles[2] = this }) {
                    ModelNode(modelInstance = instance, autoAnimate = false, centerOrigin = Position(0f, -1f, 0f))
                    if (glow != null) MeshyGlowNode(glow.core, glow.glowMaterial)
                }
            }
            models.getOrNull(2)?.let { instance ->
                Node(position = Position(0f, 0f, MeshyVoyage.ROVER_Z), scale = Scale(roverScale), apply = { handles[3] = this }) {
                    ModelNode(modelInstance = instance, autoAnimate = false, centerOrigin = Position(0f, -1f, 0f))
                    if (glow != null) MeshyGlowNode(glow.headlights, glow.glowMaterial)
                }
            }
        }
        // After SceneView's own quality effects, like Cosmos; threshold protects matte armor.
        LaunchedEffect(view) {
            view.bloomOptions = view.bloomOptions.also {
                it.enabled = true; it.strength = 0.18f; it.threshold = true
                it.levels = 6; it.resolution = 512; it.lensFlare = false
            }
        }
        // Hold the final streak frame until the parent can cut to the anchored camera.
    }
}
