package io.github.sceneview.snippets.discussions.d343c16536218

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.google.android.filament.RenderableManager
import io.github.sceneview.ar.PlacementScene
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.safeDestroyGeometry

// region snippet
@Composable
fun Discussion343_16536218() {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)

    PlacementScene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        materialLoader = materialLoader,
        onPlaced = { anchor ->
            AnchorNode(anchor = anchor) {
                val material = remember(materialLoader) { materialLoader.createColorInstance(Color.Cyan) }

                // Built-in geometry nodes
                CubeNode(size = Size(0.1f), materialInstance = material, position = Position(y = 0.05f))
                SphereNode(radius = 0.05f, materialInstance = material, position = Position(x = 0.2f, y = 0.05f))
                CylinderNode(radius = 0.03f, height = 0.15f, materialInstance = material,
                    position = Position(x = -0.2f, y = 0.075f))

                // A stroke with real width, like the Sceneform drawing sample: grow `points` from
                // your touch handling (reserve `capacity` so updates reuse the buffers)
                TubeNode(
                    points = listOf(
                        Position(-0.2f, 0.25f, 0f), Position(-0.1f, 0.3f, 0f),
                        Position(0f, 0.25f, 0f), Position(0.1f, 0.3f, 0f), Position(0.2f, 0.25f, 0f)
                    ),
                    radius = 0.005f,
                    capacity = 256,
                    materialInstance = material
                )

                // Fully custom geometry generated at runtime (here one triangle)
                val geometry = remember(engine) {
                    Geometry.Builder(RenderableManager.PrimitiveType.TRIANGLES)
                        .vertices(listOf(
                            Geometry.Vertex(position = Position(0f, 0.4f, 0f), normal = Direction(z = 1f)),
                            Geometry.Vertex(position = Position(-0.1f, 0.35f, 0f), normal = Direction(z = 1f)),
                            Geometry.Vertex(position = Position(0.1f, 0.35f, 0f), normal = Direction(z = 1f))
                        ))
                        .indices(listOf(0, 1, 2))
                        .build(engine)
                }
                // MeshNode borrows the buffers: free them yourself, declared before the MeshNode
                DisposableEffect(geometry) { onDispose { engine.safeDestroyGeometry(geometry) } }
                MeshNode(
                    primitiveType = RenderableManager.PrimitiveType.TRIANGLES,
                    vertexBuffer = geometry.vertexBuffer,
                    indexBuffer = geometry.indexBuffer,
                    boundingBox = geometry.boundingBox,
                    materialInstance = material
                )
            }
        }
    )
}
// endregion
