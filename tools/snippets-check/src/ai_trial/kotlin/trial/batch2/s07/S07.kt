package trial.batch2.s07

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.node.SphereNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberOnGestureListener
import kotlin.random.Random

private data class BouncingSphere(val id: Int, val spawn: Position)

@Composable
fun Custom3dPrimitivesPhysicsScreen() {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    val floorMat = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFF455A64), roughness = 0.7f)
    }
    val metalCubeMat = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFFFFB300), metallic = 1.0f, roughness = 0.2f)
    }
    val sphereMat = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFFE53935), roughness = 0.35f)
    }
    val tubeMat = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFF4FC3F7), roughness = 0.4f)
    }
    val archPoints = remember {
        listOf(
            Position(-1.2f, 0.05f, -0.5f),
            Position(-0.6f, 0.8f, -0.5f),
            Position(0.0f, 1.1f, -0.5f),
            Position(0.6f, 0.8f, -0.5f),
            Position(1.2f, 0.05f, -0.5f),
        )
    }

    var nextId by remember { mutableIntStateOf(0) }
    var spheres by remember { mutableStateOf(listOf<BouncingSphere>()) }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        materialLoader = materialLoader,
        autoCenterContent = false,
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { _, _ ->
                val spawn = Position(
                    x = Random.nextFloat() * 1.6f - 0.8f,
                    y = 2.2f,
                    z = Random.nextFloat() * 1.6f - 0.8f,
                )
                spheres = spheres + BouncingSphere(nextId++, spawn)
            },
        ),
    ) {
        PlaneNode(
            size = Size(x = 5f, z = 5f),
            materialInstance = floorMat,
        )
        CubeNode(
            size = Size(0.4f),
            position = Position(x = -1.2f, y = 0.2f, z = 0.3f),
            materialInstance = metalCubeMat,
        )
        TubeNode(
            points = archPoints,
            radius = 0.025f,
            materialInstance = tubeMat,
        )

        spheres.forEach { entry ->
            key(entry.id) {
                var sphereNode by remember { mutableStateOf<SphereNode?>(null) }
                SphereNode(
                    radius = 0.12f,
                    position = entry.spawn,
                    materialInstance = sphereMat,
                    apply = { sphereNode = this },
                )
                sphereNode?.let { node ->
                    PhysicsNode(
                        node = node,
                        restitution = 0.75f,
                        floorY = 0f,
                        radius = 0.12f,
                    )
                }
            }
        }
    }
}
