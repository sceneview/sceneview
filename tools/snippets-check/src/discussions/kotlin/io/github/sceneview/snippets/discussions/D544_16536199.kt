package io.github.sceneview.snippets.discussions.d544c16536199

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener

// region snippet
@Composable
fun Discussion544_16536199() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/model.glb")
    val details = mapOf("parcel-42" to "Parcel 42: 1,250 m², zoned residential")
    var info by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            onGestureListener = rememberOnGestureListener(
                // node is the tapped node, or null when the tap hit nothing
                onSingleTapConfirmed = { _, node -> info = details[node?.name] }
            )
        ) {
            model?.let {
                ModelNode(modelInstance = it, scaleToUnits = 1f, apply = { name = "parcel-42" })
            }
        }
        info?.let { text ->
            AlertDialog(
                onDismissRequest = { info = null },
                confirmButton = { TextButton(onClick = { info = null }) { Text("OK") } },
                text = { Text(text) }
            )
        }
    }
}
// endregion
