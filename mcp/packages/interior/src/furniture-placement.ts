import { SCENEVIEW_VERSION } from "./sceneview-version.js";

// ─── AR furniture placement code generator ────────────────────────────────────

export type FurnitureCategory =
  | "sofa"
  | "chair"
  | "table"
  | "bed"
  | "desk"
  | "shelf"
  | "wardrobe"
  | "cabinet"
  | "lamp"
  | "rug"
  | "plant"
  | "mirror";

export type FurnitureSize = "small" | "medium" | "large" | "custom";

export const FURNITURE_CATEGORIES: FurnitureCategory[] = [
  "sofa", "chair", "table", "bed", "desk", "shelf",
  "wardrobe", "cabinet", "lamp", "rug", "plant", "mirror",
];

export const FURNITURE_SIZES: FurnitureSize[] = [
  "small", "medium", "large", "custom",
];

export interface FurniturePlacementOptions {
  category: FurnitureCategory;
  size?: FurnitureSize;
  colorHex?: string;
  modelPath?: string;
  rotatable?: boolean;
  scalable?: boolean;
  ar?: boolean;
}

const SIZE_SCALES: Record<FurnitureSize, number> = {
  small: 0.5,
  medium: 1.0,
  large: 1.5,
  custom: 1.0,
};

/**
 * Generates a complete, compilable Kotlin composable for AR furniture placement.
 */
export function generateFurniturePlacement(options: FurniturePlacementOptions): string {
  const {
    category,
    size = "medium",
    colorHex,
    modelPath,
    rotatable = true,
    scalable = true,
    ar = true,
  } = options;

  const model = modelPath ?? `models/furniture/${category}.glb`;
  const scale = SIZE_SCALES[size] ?? 1.0;
  const composableName = `${capitalize(category)}Placement`;
  // `scaleToUnits` is read once: the sliders turn and resize a parent of the model.
  const pivot = [
    rotatable ? "rotation = Rotation(y = rotationY)" : "",
    scalable ? "scale = Scale(scaleFactor)" : "",
  ]
    .filter(Boolean)
    .join(", ");
  const controls = [rotatable ? "turn" : "", scalable ? "resize" : ""].filter(Boolean).join(" and ");

  if (!ar) {
    return generate3DFurniturePreview(composableName, model, scale, options);
  }

  return `package com.example.interior.furniture

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale

/**
 * AR Furniture Placement — ${category} (${size}).
 *
 * Place a ${category} in your real room using AR: tap a surface.${controls ? ` Sliders ${controls} it.` : ""}
 * Model: src/main/assets/${model}
 *${colorHex ? ` Color customization: ${colorHex}` : ""}
 *
 * Required AndroidManifest.xml:
 *   <uses-permission android:name="android.permission.CAMERA" />
 *   <uses-feature android:name="android.hardware.camera.ar" android:required="true" />
 *   <!-- arsceneview declares "optional": overriding it needs xmlns:tools="http://schemas.android.com/tools" on <manifest> -->
 *   <meta-data android:name="com.google.ar.core" android:value="required" tools:replace="android:value" />
 *
 * Gradle: implementation("io.github.sceneview:arsceneview:${SCENEVIEW_VERSION}")
 */
@Composable
fun ${composableName}() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    // Latest ARCore frame — the tap handler hit-tests against it
    var latestFrame by remember { mutableStateOf<Frame?>(null) }

    val modelInstance = rememberModelInstance(modelLoader, "${model}")

    var anchor by remember { mutableStateOf<Anchor?>(null) }
${rotatable ? `    var rotationY by remember { mutableFloatStateOf(0f) }` : ""}
${scalable ? `    var scaleFactor by remember { mutableFloatStateOf(1f) }` : ""}

    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            ARSceneView(
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                modelLoader = modelLoader,
                planeRenderer = true,
                onSessionUpdated = { _, frame -> latestFrame = frame },
                onGestureListener = rememberOnGestureListener(
                    onSingleTapConfirmed = { e, _ ->
                        if (anchor == null && modelInstance != null) {
                            anchor = latestFrame?.hitTest(e)?.firstOrNull { hit ->
                                val plane = hit.trackable as? Plane
                                plane?.type == Plane.Type.HORIZONTAL_UPWARD_FACING &&
                                    plane.trackingState == TrackingState.TRACKING &&
                                    plane.isPoseInPolygon(hit.hitPose)
                            }?.createAnchorOrNull()
                        }
                    }
                )
            ) {
                anchor?.let { placedAnchor ->
                    AnchorNode(anchor = placedAnchor) {
                        Node(${pivot}) {
                            modelInstance?.let { instance ->
                                ModelNode(
                                    modelInstance = instance,
                                    scaleToUnits = ${scale}f
                                )
                            }
                        }
                    }
                }
            }

            // Loading indicator
            if (modelInstance == null) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            // Placement instruction
            if (anchor == null && modelInstance != null) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(24.dp)
                ) {
                    Text(
                        text = "Point at the floor and tap to place your ${category}",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        // ── Controls ──────────────────────────────────────────────────────
        if (anchor != null) {
            FurnitureControls(
${rotatable ? `                rotationY = rotationY,
                onRotationChange = { rotationY = it },` : ""}
${scalable ? `                scaleFactor = scaleFactor,
                onScaleChange = { scaleFactor = it },` : ""}
            )
        }
    }
}

@Composable
private fun FurnitureControls(
${rotatable ? `    rotationY: Float,
    onRotationChange: (Float) -> Unit,` : ""}
${scalable ? `    scaleFactor: Float,
    onScaleChange: (Float) -> Unit,` : ""}
) {
    Surface(
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
${rotatable ? `            Text("Rotation", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = rotationY,
                onValueChange = onRotationChange,
                valueRange = 0f..360f
            )` : ""}
${scalable ? `            Text("Size", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = scaleFactor,
                onValueChange = onScaleChange,
                valueRange = 0.3f..3.0f
            )` : ""}
        }
    }
}`;
}

function generate3DFurniturePreview(
  composableName: string,
  model: string,
  scale: number,
  options: FurniturePlacementOptions
): string {
  return `package com.example.interior.furniture

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.android.filament.LightManager
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberEnvironmentLoader

/**
 * 3D Furniture Preview — ${options.category} (${options.size ?? "medium"}).
 *
 * Preview a ${options.category} in 3D with orbit controls before placing in AR.
 * Model: src/main/assets/${model}
 *
 * Gradle: implementation("io.github.sceneview:sceneview:${SCENEVIEW_VERSION}")
 */
@Composable
fun ${composableName}Preview() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    val modelInstance = rememberModelInstance(modelLoader, "${model}")

    Box(modifier = Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            environment = environmentLoader.createHDREnvironment(
                assetFileLocation = "environments/studio_hdr.ktx"
            )!!,
        ) {
            modelInstance?.let { instance ->
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = ${scale}f
                )
            }

            LightNode(
                type = LightManager.Type.DIRECTIONAL,
                apply = {
                    intensity(100_000f)
                    color(1.0f, 0.97f, 0.93f)
                    direction(0f, -1f, -0.5f)
                }
            )
        }

        if (modelInstance == null) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}`;
}

function capitalize(s: string): string {
  return s
    .split("-")
    .map((w) => w.charAt(0).toUpperCase() + w.slice(1))
    .join("");
}
