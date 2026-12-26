package trial.batch1.s06

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.snapshot.ModelThumbnailState
import io.github.sceneview.snapshot.rememberModelSnapshot
import io.github.sceneview.snapshot.rememberModelThumbnail

data class CatalogProduct(val name: String, val modelLocation: String)

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun Scrolling3dProductListScreen(
    products: List<CatalogProduct> = listOf(
        CatalogProduct("Toy Car", "https://sceneview.dev/models/platforms/ToyCar.glb"),
        CatalogProduct("Sheen Chair", "https://sceneview.dev/models/platforms/SheenChair.glb"),
        CatalogProduct("Fox", "https://sceneview.dev/models/platforms/Fox.glb"),
    ),
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val snapshot = rememberModelSnapshot(engine = engine, modelLoader = modelLoader)
    var activeProduct by remember { mutableStateOf<CatalogProduct?>(null) }

    val selected = activeProduct
    if (selected != null) {
        Box(modifier = Modifier.fillMaxSize()) {
            SceneView(
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                modelLoader = modelLoader,
                stage = SceneStage.Studio,
            ) {
                rememberModelInstance(modelLoader, selected.modelLocation)?.let { instance ->
                    ModelNode(modelInstance = instance, scaleToUnits = 1f)
                }
            }
            Button(
                onClick = { activeProduct = null },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(16.dp),
            ) {
                Text("Back")
            }
        }
        return
    }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(products, key = { it.modelLocation }) { product ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clickable { activeProduct = product },
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.size(96.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        when (
                            val thumb = rememberModelThumbnail(
                                snapshot = snapshot,
                                fileLocation = product.modelLocation,
                                size = 96.dp,
                            )
                        ) {
                            ModelThumbnailState.Loading -> CircularProgressIndicator(Modifier.size(24.dp))
                            is ModelThumbnailState.Failed -> Text("No preview")
                            is ModelThumbnailState.Ready -> Image(
                                bitmap = thumb.bitmap,
                                contentDescription = product.name,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    Text(product.name, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}
