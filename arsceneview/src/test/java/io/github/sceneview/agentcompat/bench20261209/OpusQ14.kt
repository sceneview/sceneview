// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q14 of the 2026-12-09 agent measurement. Claude Opus 5.5, with no tools or
// project context, was asked: "How do I do augmented images (image tracking) with ARCore in a Kotlin Compose app?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: BitmapFactory, fillMaxSize, Composable, remember, Modifier, LocalContext,
//   AugmentedImage, AugmentedImageDatabase, Config, TrackingState, ARScene, AnchorNode,
//   ModelNode, rememberEngine, rememberModelLoader, rememberNodes.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.opus.q14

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
import io.github.sceneview.ar.node.AnchorNode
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

    // Track which images already have content attached
    val anchoredImages = remember { mutableMapOf<Int, AnchorNode>() }

    ARScene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        childNodes = childNodes,
        sessionConfiguration = { session, config ->
            // Autofocus helps image detection a lot
            config.focusMode = Config.FocusMode.AUTO
            config.planeFindingMode = Config.PlaneFindingMode.DISABLED

            config.augmentedImageDatabase = AugmentedImageDatabase(session).apply {
                val bitmap = context.assets.open("images/poster.jpg")
                    .use(BitmapFactory::decodeStream)
                // Physical width in meters, if known; it speeds up detection
                addImage("poster", bitmap, 0.30f)
            }
        },
        onSessionUpdated = { session, frame ->
            frame.getUpdatedTrackables(AugmentedImage::class.java).forEach { image ->
                when (image.trackingState) {
                    TrackingState.TRACKING -> {
                        // Only react when the image is actively tracked,
                        // not just at its last known pose
                        if (image.trackingMethod == AugmentedImage.TrackingMethod.FULL_TRACKING &&
                            image.index !in anchoredImages
                        ) {
                            val anchorNode = AnchorNode(
                                engine = engine,
                                anchor = image.createAnchor(image.centerPose)
                            ).apply {
                                addChildNode(
                                    ModelNode(
                                        modelInstance = modelLoader.createModelInstance(
                                            "models/robot.glb"
                                        ),
                                        scaleToUnits = image.extentX // fit model to image width
                                    )
                                )
                            }
                            anchoredImages[image.index] = anchorNode
                            childNodes += anchorNode
                        }
                    }
                    TrackingState.STOPPED -> {
                        anchoredImages.remove(image.index)?.let {
                            childNodes -= it
                            it.destroy()
                        }
                    }
                    else -> Unit
                }
            }
        }
    )
}
