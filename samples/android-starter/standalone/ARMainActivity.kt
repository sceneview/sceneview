package io.github.sceneview.sample.starter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.ar.core.ArCoreApk
import io.github.sceneview.ar.arcore.awaitAvailability

class ARMainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val context = LocalContext.current
            var arSupported by remember { mutableStateOf(false) }
            var showAr by remember { mutableStateOf(false) }
            LaunchedEffect(context) {
                arSupported = ArCoreApk.getInstance().awaitAvailability(context).isSupported
            }
            Box(modifier = Modifier.fillMaxSize()) {
                if (showAr) ARPlacement(MODEL_URL) else StarterViewer()
                if (arSupported) {
                    Button(
                        onClick = { showAr = !showAr },
                        modifier = Modifier.align(Alignment.TopCenter).padding(16.dp),
                    ) {
                        Text(if (showAr) "View in 3D" else "View in AR")
                    }
                }
            }
        }
    }
}
