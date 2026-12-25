package io.github.sceneview.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.UIKitView
import dev.romainguy.kotlin.math.Float3

/**
 * iOS implementation: RealityKit, through `SceneViewSwift`.
 *
 * RealityKit stays the Apple renderer — it is what ARKit and visionOS align with, and
 * what the published App Store app uses. Reaching it requires one integration step from
 * the host app, because a Kotlin Multiplatform module cannot depend on a Swift Package:
 * see [SceneViewerBridge].
 *
 * With no bridge registered this draws a visible notice rather than an empty viewport.
 */
@Composable
public actual fun SceneViewer(
    model: ModelSource,
    modifier: Modifier,
    camera: CameraState,
    lighting: Lighting,
    environment: EnvironmentSource,
    onTap: ((ModelHit?) -> Unit)?,
    onFrame: ((frameTimeNanos: Long) -> Unit)?,
    onError: ((SceneViewerError) -> Unit)?,
) {
    val factory = SceneViewerBridge.factory

    if (factory == null) {
        NoRendererNotice(modifier)
        return
    }

    // Kept fresh without rebuilding the spec's identity: the callbacks are handed to the
    // Swift side once, at view creation, and must keep pointing at the latest lambdas.
    val currentOnTap by rememberUpdatedState(onTap)
    val currentCamera by rememberUpdatedState(camera)
    val currentOnError by rememberUpdatedState(onError)

    val color = environment as? EnvironmentSource.Color
    val hdr = environment as? EnvironmentSource.Hdr
    val spec = SceneViewerSpec(
        modelAssetPath = (model as? ModelSource.Asset)?.path,
        modelUrl = (model as? ModelSource.Url)?.url,
        modelBytes = (model as? ModelSource.Bytes)?.bytes,

        cameraTargetX = camera.target.x,
        cameraTargetY = camera.target.y,
        cameraTargetZ = camera.target.z,
        cameraDistance = camera.distance,
        cameraAzimuthDegrees = camera.azimuth,
        cameraElevationDegrees = camera.elevation,
        cameraGesturesEnabled = camera.gesturesEnabled,

        lightDirectionX = lighting.direction.x,
        lightDirectionY = lighting.direction.y,
        lightDirectionZ = lighting.direction.z,
        lightIntensity = lighting.intensity,
        ambientIntensity = lighting.ambientIntensity,
        castShadows = lighting.castShadows,

        environmentKind = environment.kind,
        environmentRed = color?.red ?: 0f,
        environmentGreen = color?.green ?: 0f,
        environmentBlue = color?.blue ?: 0f,
        environmentAlpha = color?.alpha ?: 1f,
        environmentHdrPath = hdr?.path,
        environmentShowSkybox = hdr?.showSkybox ?: true,

        onTap = { hit, x, y, z, distance ->
            currentOnTap?.invoke(
                if (hit) {
                    ModelHit(
                        position = Float3(x, y, z),
                        distance = distance,
                    )
                } else {
                    null
                },
            )
        },

        // Writes gestures back into CameraState so reads observe what the user did.
        // Without this the state would only ever report what the app last wrote, and
        // every drag would be invisible to the caller — the defect this API must avoid.
        onCameraMoved = { distance, azimuth, elevation ->
            currentCamera.distance = distance
            currentCamera.azimuth = azimuth
            currentCamera.elevation = elevation
        },

        // The renderer lives in Swift, so a load failure has no Kotlin exception to
        // carry — only the message the RealityKit side reports.
        onError = { message -> currentOnError?.invoke(SceneViewerError(message)) },
    )

    // Compared by value: an unchanged recomposition does not call `update`.
    val currentSpec by rememberUpdatedState(spec)

    UIKitView(
        factory = { factory.create(currentSpec) },
        modifier = modifier,
        update = { view -> factory.update(view, currentSpec) },
    )

    // `onFrame` is not wired: SceneViewSwift has no per-frame callback, and polled times would
    // not be the renderer's.
}

/** Says why the viewport is empty: a blank one would look like a model that failed to load. */
@Composable
private fun NoRendererNotice(modifier: Modifier) {
    Box(
        modifier = modifier.background(Color(0xFF1B1B1F)),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = "SceneViewer is not available on iOS yet —\n" +
                "no renderer is registered — set SceneViewerBridge.factory " +
                "from your iOS app, see the module README.",
            modifier = Modifier.padding(24.dp),
            style = TextStyle(
                color = Color(0xFFE3E2E6),
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
            ),
        )
    }
}

/** Stable tag the Swift side switches on. */
private val EnvironmentSource.kind: String
    get() = when (this) {
        is EnvironmentSource.Default -> "default"
        is EnvironmentSource.Color -> "color"
        is EnvironmentSource.Hdr -> "hdr"
    }
