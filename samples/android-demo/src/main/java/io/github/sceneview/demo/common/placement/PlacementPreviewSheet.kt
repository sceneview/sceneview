@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.sceneview.demo.common.placement

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.google.android.filament.Engine
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneView
import io.github.sceneview.demo.DEFAULT_ORBIT_ELEVATION_DEGREES
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoModalBottomSheet
import io.github.sceneview.demo.common.MODEL_DEMO_HDR
import io.github.sceneview.demo.fitOrbitRadius
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.environment.rememberHDREnvironment
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Size
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.model
import io.github.sceneview.model.restPoseBoundingBox
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEnvironmentLoader

/** The room every "View in 3D" preview shows its subject in: a bright, mostly white living room. */
internal const val PLACEMENT_PREVIEW_HDR: String = MODEL_DEMO_HDR

/** Camera distance that frames a subject [extent] metres across in the square preview stage. */
internal fun placementPreviewOrbitRadius(extent: Size): Float = fitOrbitRadius(
    extent.x, extent.y, extent.z,
    aspect = 1f,
    elevationDegrees = DEFAULT_ORBIT_ELEVATION_DEGREES,
)

/**
 * Width, height and depth, in metres, of a model whose unscaled bounding box has [halfExtent]
 * once `ModelNode(scaleToUnits = units)` has fitted its longest side to [units].
 */
internal fun scaledToUnitsExtent(halfExtent: FloatArray, units: Float): Size {
    val longest = 2f * maxOf(halfExtent[0], halfExtent[1], halfExtent[2])
    // ModelNode leaves an empty box unscaled; so does this.
    val scale = if (longest > 0f) units / longest else 1f
    return Size(2f * halfExtent[0] * scale, 2f * halfExtent[1] * scale, 2f * halfExtent[2] * scale)
}

/** [scaledToUnitsExtent] for a loaded model. */
internal fun ModelInstance.extentScaledTo(units: Float): Size =
    scaledToUnitsExtent(model.restPoseBoundingBox.halfExtent, units)

/**
 * "View in 3D": the object a placement demo places, without AR, in a studio room, framed to fill a
 * square stage you orbit by dragging (#3864, #3884).
 *
 * - The studio HDRI is drawn as the backdrop, so a dark subject reads against it and a glossy one has
 *   something to reflect. The room is media, not a themed surface: the same in light and dark.
 * - The camera starts at [placementPreviewOrbitRadius] for [subjectExtent]. Until that and the room
 *   are known, a spinner holds the stage.
 * - The sheet opens fully and its own drag is off: Compose hands a touch to the sheet before the
 *   Android view the scene draws in, so the sheet would take every vertical drag on the stage. The
 *   scrim, Back and "Close preview" dismiss it.
 *
 * The subject must not be editable (`isEditable`): SceneView gives a touch on an editable node to that
 * node and never to the camera, so the stage could not be orbited.
 */
@Composable
internal fun PlacementPreviewSheet(
    title: String,
    subjectExtent: Size?,
    engine: Engine,
    modelLoader: ModelLoader,
    materialLoader: MaterialLoader,
    onDismiss: () -> Unit,
    content: @Composable SceneScope.() -> Unit,
) {
    DemoModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetGesturesEnabled = false,
        dragHandle = null,
    ) {
        // #3716: the container reaches the true bottom edge. Clear the navigation bar
        // explicitly, or "Close preview" lands under it.
        Column(Modifier.navigationBarsPadding()) {
            Text(title, Modifier.padding(SceneViewTokens.Space.md))
            PlacementPreviewStage(
                subjectExtent, engine, modelLoader, materialLoader,
                Modifier.fillMaxWidth().aspectRatio(1f), content,
            )
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ar_place_close_preview)) }
        }
    }
}

@OptIn(ExperimentalSceneViewApi::class)
@Composable
private fun PlacementPreviewStage(
    subjectExtent: Size?,
    engine: Engine,
    modelLoader: ModelLoader,
    materialLoader: MaterialLoader,
    modifier: Modifier,
    content: @Composable SceneScope.() -> Unit,
) {
    val environmentLoader = rememberEnvironmentLoader(engine)
    val room = rememberHDREnvironment(environmentLoader, PLACEMENT_PREVIEW_HDR, createSkybox = true)
    Box(modifier, contentAlignment = Alignment.Center) {
        if (room == null || subjectExtent == null) {
            CircularProgressIndicator()
        } else {
            val orbitRadius = remember(subjectExtent) { placementPreviewOrbitRadius(subjectExtent) }
            SceneView(
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                modelLoader = modelLoader,
                materialLoader = materialLoader,
                environmentLoader = environmentLoader,
                environment = room,
                cameraManipulator = rememberCameraManipulator(orbitRadius = orbitRadius),
                content = content,
            )
        }
    }
}
