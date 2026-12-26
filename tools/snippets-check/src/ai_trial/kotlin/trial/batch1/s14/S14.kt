package trial.batch1.s14

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.CinematicCameraProfile
import io.github.sceneview.CinematicHero
import io.github.sceneview.DimensionMarks
import io.github.sceneview.math.Size
import io.github.sceneview.rememberModelInstance
import kotlin.math.roundToInt

@Composable
fun EcommerceProductPageScreen() {
    val listState = rememberLazyListState()
    val heroHeight = 360.dp
    var showDimensions by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        CinematicHero(
            listState = listState,
            height = heroHeight,
            profile = CinematicCameraProfile.HeroProduct,
        ) {
            rememberModelInstance(
                modelLoader,
                "https://sceneview.dev/models/platforms/SheenChair.glb",
            )?.let { instance ->
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = 1.0f,
                    autoAnimate = false,
                )
                if (showDimensions) {
                    DimensionMarks(
                        size = Size(0.75f, 0.85f, 0.72f),
                        format = { meters -> "${(meters * 100).roundToInt()} cm" },
                    )
                }
            }
        }

        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            item { Spacer(Modifier.fillMaxWidth().height(heroHeight)) }
            item {
                Column(
                    modifier = Modifier
                        .fillParentMaxHeight()
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(20.dp),
                ) {
                    Text("Sheen Lounge Chair", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Scroll to rotate the 3D hero and inspect the dimensions.",
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                    Button(onClick = { showDimensions = !showDimensions }) {
                        Text(if (showDimensions) "Hide dimensions" else "Show dimensions")
                    }
                }
            }
        }
    }
}
