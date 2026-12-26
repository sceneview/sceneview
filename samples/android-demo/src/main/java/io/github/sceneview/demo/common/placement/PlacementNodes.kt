package io.github.sceneview.demo.common.placement

import androidx.compose.runtime.Composable
import io.github.sceneview.NodeScope
import io.github.sceneview.SceneScope
import io.github.sceneview.ar.AutoPlacementModel
import io.github.sceneview.ar.AutoPlacementResult
import io.github.sceneview.ar.PlacementSize
import io.github.sceneview.ar.ARSceneScope
import io.github.sceneview.demo.demos.internal.DemoMath
import io.github.sceneview.math.Rotation
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.math.Position
import io.github.sceneview.node.ModelNode as ModelNodeImpl

/** Canonical app adapter for the SDK's grounded, surface-constrained model hierarchy. */
@Composable
internal fun ARSceneScope.PlacedModelNode(
    placement: AutoPlacementResult,
    spec: PlacementModel,
    modelInstance: ModelInstance?,
    controller: io.github.sceneview.ar.AutoPlacementState,
    onScaleChanged: (Int, Boolean, Boolean) -> Unit,
    onDragOffSurface: (Boolean) -> Unit,
) {
    modelInstance?.let {
        AutoPlacementModel(
            placement = placement,
            state = controller,
            modelInstance = it,
            // A measured file arrives at its authored size, untouched; a catalogue row is a
            // preview fitted into its nominal size.
            size = if (spec.sizeIsMeasured) {
                PlacementSize.RealWorld
            } else {
                PlacementSize.FitInto(spec.realWorldSizeMeters)
            },
            assetRotation = DemoMath.placementRotationFor(spec.assetLocation),
            onInvalidMove = onDragOffSurface,
            onScaleChanged = onScaleChanged,
        )
    }
}

/**
 * The two nodes every editable model in this app is built from: a geometry-free pivot that takes the
 * twist and the pinch, and the model under it, which carries [assetRotation]. [PlacementHierarchy]
 * says which node takes which gesture, and why.
 *
 * A node that declines an axis forwards the gesture to its parent: the touch lands on the model, the
 * twist and the pinch stop at the pivot, and the drag goes on to the `AnchorNode`.
 *
 * @param assetRotation what the asset needs to stand upright, never the user's yaw. `Rotation()` for
 *   an asset authored Y-up.
 * @param groundBase puts the bottom of the model's bounds on the pivot, so the twist and the pinch act
 *   about the object's base. Not needed by an asset that already sits on `y = 0`.
 * @param applyContent configures the model node, after its role's flags are set.
 * @param content children that follow the model's fit and pinch scale in its authored frame.
 */
@Composable
internal fun SceneScope.PivotedModelNode(
    modelInstance: ModelInstance,
    assetRotation: Rotation,
    scaleToUnits: Float? = null,
    groundBase: Boolean = false,
    isVisible: Boolean = true,
    applyContent: ModelNodeImpl.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null,
) {
    val pivotRole = PlacementHierarchy.pivot()
    val contentRole = PlacementHierarchy.content(assetRotation)

    Node(
        rotation = pivotRole.restRotation,
        isEditable = pivotRole.isEditable,
        apply = {
            // `Node`'s per-axis defaults differ (position off, rotation and scale on), so every axis
            // is set from the role.
            isPositionEditable = pivotRole.isPositionEditable
            isRotationEditable = pivotRole.isRotationEditable
            isScaleEditable = pivotRole.isScaleEditable
        },
    ) {
        ModelNode(
            modelInstance = modelInstance,
            scaleToUnits = scaleToUnits,
            centerOrigin = if (groundBase) Position(x = 0f, y = -1f, z = 0f) else null,
            rotation = contentRole.restRotation,
            isVisible = isVisible,
            isEditable = contentRole.isEditable,
            apply = {
                isPositionEditable = contentRole.isPositionEditable
                isRotationEditable = contentRole.isRotationEditable
                isScaleEditable = contentRole.isScaleEditable
                applyContent()
            },
            content = content,
        )
    }
}
