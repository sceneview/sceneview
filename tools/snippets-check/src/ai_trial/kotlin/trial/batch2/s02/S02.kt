package trial.batch2.s02

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.google.ar.core.AugmentedImage
import com.google.ar.core.AugmentedImageDatabase
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun ArImageMarkerScreen(
    posterBitmap: Bitmap,
    posterWidthMeters: Float = 0.5f,
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    var trackedImages by remember { mutableStateOf(emptyList<AugmentedImage>()) }

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        planeRenderer = false,
        sessionConfiguration = { session, config ->
            config.augmentedImageDatabase = AugmentedImageDatabase(session).also { db ->
                db.addImage("poster", posterBitmap, posterWidthMeters)
            }
        },
        onSessionUpdated = { session, _ ->
            trackedImages = session.getAllTrackables(AugmentedImage::class.java)
                .filter { it.trackingState == TrackingState.TRACKING }
        },
    ) {
        trackedImages.forEach { image ->
            key(image) {
                AugmentedImageNode(augmentedImage = image) {
                    rememberModelInstance(
                        modelLoader,
                        "https://sceneview.dev/models/platforms/Fox.glb",
                    )?.let { instance ->
                        ModelNode(
                            modelInstance = instance,
                            scaleToUnits = image.extentX.coerceAtLeast(0.1f),
                            autoAnimate = true,
                        )
                    }
                }
            }
        }
    }
}
