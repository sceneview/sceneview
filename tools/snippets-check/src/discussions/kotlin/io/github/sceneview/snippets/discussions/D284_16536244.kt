package io.github.sceneview.snippets.discussions.d284c16536244

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.google.ar.core.AugmentedImage
import com.google.ar.core.AugmentedImageDatabase
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView

@Composable
fun Discussion284_16536244() {
    val context = LocalContext.current
    // Placeholders the answer leaves to the reader
    val bitmap = remember { context.assets.open("images/my_image.png").use { BitmapFactory.decodeStream(it) } }
    val widthInMeters = 0.2f

    // region snippet
    ARSceneView(
        sessionConfiguration = { session, config ->
            val imageDatabase = AugmentedImageDatabase(session)
            // Add reference images
            imageDatabase.addImage("my_image", bitmap, widthInMeters)
            config.augmentedImageDatabase = imageDatabase
        },
        onSessionUpdated = { session, frame ->
            val images = frame.getUpdatedTrackables(AugmentedImage::class.java)
            for (image in images) {
                if (image.trackingState == TrackingState.TRACKING) {
                    // Place content at the detected image
                    val anchor = image.createAnchor(image.centerPose)
                }
            }
        }
    ) {
        // Place nodes at image anchors
    }
    // endregion
}
