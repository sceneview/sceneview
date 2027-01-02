package io.github.sceneview.sample.print

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import java.util.Locale

private const val TRAY = "desk-tray.3mf"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val colors = darkColorScheme(
                background = Color(0xFF0D1117), onBackground = Color(0xFFF3F4F6),
                primary = Color(0xFF7D9BFF), onPrimary = Color(0xFF0D1117),
            )
            MaterialTheme(colorScheme = colors) {
                Surface(Modifier.fillMaxSize(), color = colors.background) {
                    PrintPreview()
                }
            }
        }
    }
}

@Composable
private fun PrintPreview() {
    var file by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) file = uri.toString()
    }
    val selected = file
    if (selected == null) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Print preview", style = MaterialTheme.typography.headlineLarge)
            Text("Open a 3MF, allow camera access and slowly move your phone over a well-lit table.")
            // Providers often label a 3MF as a ZIP or generic binary. SceneView reads the bytes.
            Button(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Open a 3MF") }
            HorizontalDivider()
            Image(painterResource(R.drawable.tray), "Orange desk tray", Modifier.widthIn(max = 320.dp))
            Text("SceneView sample · 120 × 60 × 24 mm")
            Text("We made this tray in Python. It is not a Claude export.")
            OutlinedButton(onClick = { file = TRAY }) { Text("Try the sample tray") }
        }
        return
    }

    BackHandler { file = null }
    val placement = rememberPrintPlacement()
    Column(Modifier.safeDrawingPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { file = null }) { Text("Back") }
            Column(Modifier.weight(1f)) {
                Text(if (selected == TRAY) "SceneView sample tray" else "Your file")
                val size = placement.placedSize
                if (size != null && placement.isAtRealWorldSize) {
                    // SceneView is Y-up. Read width, depth, then height from the placed model.
                    Text(
                        String.format(Locale.US, "%.1f × %.1f × %.1f mm", size.x * 1000, size.z * 1000, size.y * 1000),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        PrintInRoom(selected, placement)
    }
}
