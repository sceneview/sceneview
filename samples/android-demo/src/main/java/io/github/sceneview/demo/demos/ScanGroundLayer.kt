package io.github.sceneview.demo.demos

import android.os.SystemClock
import android.util.Log
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.google.android.filament.Engine
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import io.github.sceneview.SceneScope
import io.github.sceneview.demo.demos.internal.ArDebugGeometry
import io.github.sceneview.demo.demos.internal.ArDebugStyle
import io.github.sceneview.demo.demos.internal.DebugMesh
import io.github.sceneview.demo.demos.internal.ScanGround
import io.github.sceneview.demo.demos.internal.ScanGroundMeshes
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.loaders.MaterialLoader

/** Flat layers on the ground, one per colour, and their materials. Main thread, as every Filament call. */
private class ScanGroundNodes(engine: Engine, private val materialLoader: MaterialLoader, colors: List<Color>) {
    private val materials = mutableListOf<MaterialInstance>()
    val nodes = colors.map { color ->
        val material = materialLoader.createUnlitColorInstance(color).also {
            it.setCullingMode(Material.CullingMode.NONE)
            materials += it
        }
        DebugLayerNode(engine, material, PRIORITY)
    }

    /** The mark last uploaded, so the same one is not sent again. */
    var shown: DebugMesh? = null

    fun destroy() = materials.forEach { materialLoader.destroyMaterialInstance(it) }

    companion object {
        const val PRIORITY = 1
    }
}

/**
 * The ground under a scan's result (#4719): [meshes], the slab and its edge, in the scan's own
 * world space next to the model. The stage's card is near-black like its ground, where a slab
 * would read as a hole: the two take the theme's colours that lift off it.
 */
@Composable
internal fun SceneScope.ScanGroundLayer(meshes: ScanGroundMeshes, engine: Engine, materialLoader: MaterialLoader) {
    val scheme = MaterialTheme.colorScheme
    // Remembered before the node, so Compose releases the materials after the node destroyed the layers.
    val layers = remember(engine, materialLoader, meshes) {
        val started = SystemClock.elapsedRealtimeNanos()
        ScanGroundNodes(engine, materialLoader, listOf(scheme.surfaceContainerHigh, scheme.outlineVariant)).also {
            val (slab, edge) = it.nodes
            slab.upload(meshes.slab)
            edge.upload(meshes.edge)
            // The ground's cost on the main thread, once, and what it adds to every frame.
            Log.i(
                TAG,
                "ground: ${meshes.triangles} triangles, uploaded in " +
                    "${(SystemClock.elapsedRealtimeNanos() - started) / NS_PER_US} µs",
            )
        }
    }
    DisposableEffect(layers) { onDispose { layers.destroy() } }
    key(layers) {
        Node(apply = { layers.nodes.forEach { addChildNode(it) } })
    }
}

/**
 * The mark on the live model's floor (`ScanHoleMarks`): the gap the guidance names, in [color].
 * One layer, made once and refilled with each new [marks]; `null` draws nothing.
 */
@Composable
internal fun SceneScope.ScanHoleMarksLayer(marks: DebugMesh?, color: Color, engine: Engine, materialLoader: MaterialLoader) {
    val layers = remember(engine, materialLoader) { ScanGroundNodes(engine, materialLoader, listOf(color)) }
    DisposableEffect(layers) { onDispose { layers.destroy() } }
    SideEffect {
        val layer = layers.nodes.single()
        if (marks != null && marks !== layers.shown) {
            layer.upload(marks)
            layers.shown = marks
        }
        layer.isVisible = marks != null
    }
    key(layers) {
        Node(apply = { layers.nodes.forEach { addChildNode(it) } })
    }
}

private const val TAG = "ScanGround"
private const val NS_PER_US = 1_000L

/**
 * The replay's floor grid under a scan's result ([ResultGridNodes]), round the slab and fading out
 * with the distance from it: it gives the room its scale. Just under the slab's top, so the slab
 * hides it inside the room. [style] sizes its lines for the camera the result opens on.
 */
@Composable
internal fun SceneScope.ScanGridLayer(
    ground: ScanGround,
    style: ArDebugStyle,
    engine: Engine,
    materialLoader: MaterialLoader,
) {
    val chrome = LocalStageChrome.current
    val layers = remember(engine, materialLoader) { ResultGridNodes(engine, materialLoader, ScanGroundNodes.PRIORITY) }
    DisposableEffect(layers) { onDispose { layers.destroy() } }
    // On the main dispatcher, as Filament needs; again whenever the ground or the style changes.
    LaunchedEffect(layers, ground, style) {
        val y = ground.floorY - ScanGroundMeshes.SLAB_DROP_M - UNDER_SLAB_M
        val bounds = floatArrayOf(
            ground.originX, y, ground.originZ,
            ground.originX + ground.columns * ground.cellM, y, ground.originZ + ground.rows * ground.cellM,
        )
        layers.upload(ResultGridNodes.meshes(bounds, style), ArDebugGeometry.gridFade(bounds))
    }
    SideEffect { layers.paint(chrome.debug.gridMinor, chrome.debug.gridMajor) }
    key(layers) {
        Node(apply = { layers.nodes.forEach { addChildNode(it) } })
    }
}

/** How far under the slab's top the grid lies, so the slab hides it with no z-fighting. */
private const val UNDER_SLAB_M = 0.005f
