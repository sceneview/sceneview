// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q14 of the 2026-12-09 agent measurement. Claude Sonnet 5.5, with no tools or
// project context, was asked: "How do I do augmented images (image tracking) with ARCore in a Kotlin Compose app?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: BitmapFactory, fillMaxSize, Composable, remember, Modifier, LocalContext,
//   AugmentedImage, AugmentedImageDatabase, Config, TrackingState, ARScene, AugmentedImageNode,
//   ModelNode, rememberEngine, rememberModelLoader, rememberNodes.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.sonnet.q14

import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.google.ar.core.AugmentedImage
import com.google.ar.core.AugmentedImageDatabase
import com.google.ar.core.Config
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARScene
import io.github.sceneview.ar.node.AugmentedImageNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes

@Composable
fun AugmentedImageScreen() {
    val context = LocalContext.current
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val childNodes = rememberNodes()

    // Tracks which images we've already attached content to
    val trackedImages = remember { mutableSetOf<String>() }

    ARScene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        childNodes = childNodes,
        sessionConfiguration = { session, config ->
            config.focusMode = Config.FocusMode.AUTO // helps image detection a lot
            config.augmentedImageDatabase = AugmentedImageDatabase(session).apply {
                context.assets.open("poster.jpg").use { stream ->
                    val bitmap = BitmapFactory.decodeStream(stream)
                    // Providing the physical width (meters) speeds up detection and improves accuracy
                    addImage("poster", bitmap, 0.20f)
                }
            }
        },
        onSessionUpdated = { _, frame ->
            frame.getUpdatedTrackables(AugmentedImage::class.java)
                .filter {
                    it.trackingState == TrackingState.TRACKING &&
                        it.trackingMethod == AugmentedImage.TrackingMethod.FULL_TRACKING
                }
                .forEach { image ->
                    if (trackedImages.add(image.name)) {
                        childNodes += AugmentedImageNode(engine, image).apply {
                            addChildNode(
                                ModelNode(
                                    modelInstance = modelLoader.createModelInstance("models/robot.glb"),
                                    scaleToUnits = image.extentX // fit model to image width
                                )
                            )
                        }
                    }
                }
        }
    )
}
