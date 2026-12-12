package io.github.sceneview.snippets.discussions.d503c16536176

import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.google.ar.core.AugmentedImage
import com.google.ar.core.AugmentedImageDatabase
import com.google.ar.core.TrackingState
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.math.Size

// region snippet
@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun Discussion503_16536176() {
    val context = LocalContext.current
    val detectedImages = remember { mutableStateListOf<AugmentedImage>() }

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        sessionConfiguration = { session, config ->
            val poster = context.assets.open("images/poster.jpg").use { BitmapFactory.decodeStream(it) }
            config.augmentedImageDatabase = AugmentedImageDatabase(session).apply {
                addImage("poster", poster, 0.30f) // printed width in meters
            }
        },
        onSessionUpdated = { _, frame ->
            frame.getUpdatedTrackables(AugmentedImage::class.java).forEach { image ->
                if (image.trackingState == TrackingState.TRACKING &&
                    image.trackingMethod == AugmentedImage.TrackingMethod.FULL_TRACKING &&
                    detectedImages.none { it.index == image.index }
                ) {
                    detectedImages.add(image)
                }
            }
            detectedImages.removeAll { it.trackingState == TrackingState.STOPPED }
        }
    ) {
        detectedImages.forEach { image ->
            // applyImageScale = true scales X/Z to the image's measured size,
            // so a 1 x 1 quad in XZ covers the picture exactly
            AugmentedImageNode(augmentedImage = image, applyImageScale = true) {
                VideoNode(videoPath = "videos/clip.mp4", size = Size(1f, 0f, 1f))
            }
        }
    }
}
// endregion
