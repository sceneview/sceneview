// SceneView code captured from an AI web answer (issue #5216).
//
// Source: chatgpt/q03.md of the 2026-12-10 web measurement.
// Engine: ChatGPT (GPT-6.2), temporary unpersonalized chat.
// Question: "How do I add ARCore augmented reality to a Jetpack Compose app?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: androidx.compose.foundation.layout.*, androidx.compose.runtime.*, androidx.compose.ui.Modifier, androidx.activity.ComponentActivity, androidx.activity.compose.setContent, android.os.Bundle, androidx.compose.material3.*, androidx.compose.ui.Alignment, androidx.compose.ui.graphics.Color, androidx.compose.ui.unit.dp, com.google.ar.core.*.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261210.chatgpt.q03

import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.ar.arcore.getUpdatedPlanes
import io.github.sceneview.rememberModelInstance
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import android.os.Bundle
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.google.ar.core.*

@Composable
fun ARScreen() {
var anchor by remember { mutableStateOf<Anchor?>(null) }
ARSceneView(
modifier = Modifier.fillMaxSize(),
planeRenderer = true,
onSessionUpdated = { _, frame ->
if (anchor == null) {
val plane = frame.getUpdatedPlanes().firstOrNull { it.type == Plane.Type.HORIZONTAL_UPWARD_FACING && it.trackingState == TrackingState.TRACKING }
anchor = plane?.let { it.createAnchorOrNull(it.centerPose) }
}
}
) {
val model = rememberModelInstance(modelLoader, "models/model.glb")
anchor?.let { currentAnchor ->
AnchorNode(anchor = currentAnchor) {
model?.let { instance -> ModelNode(modelInstance = instance, scaleToUnits = 0.5f) }
}
}
}
}

@Composable
fun ARViewer() {
var sceneId by remember { mutableIntStateOf(0) }
Box(modifier = Modifier.fillMaxSize()) {
key(sceneId) { ARScreen() }
Text(text = "Move your phone to scan the floor", color = Color.White, modifier = Modifier.align(Alignment.TopCenter).padding(24.dp))
Button(onClick = { sceneId++ }, modifier = Modifier.align(Alignment.BottomCenter).padding(32.dp)) { Text("Reset AR") }
}
}

class MainActivity : ComponentActivity() { override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { MaterialTheme { ARScreen() } } } }
