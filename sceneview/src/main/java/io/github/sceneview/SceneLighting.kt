package io.github.sceneview

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import com.google.android.filament.IndirectLight
import com.google.android.filament.Scene
import io.github.sceneview.environment.Environment
import io.github.sceneview.node.LightNode
import io.github.sceneview.node.reflectionProbes
import io.github.sceneview.node.setEnvironmentLight
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicReference

/** One claim per main or fill slot. Filament has only one copy of the entity per scene. */
internal fun bindSceneLight(manager: SceneNodeManager, light: LightNode): Runnable {
    val scene = manager.scene
    val owners = light.sceneOwners
    val first = owners.none { it.scene === scene }
    owners.add(manager)
    if (first) manager.addNode(light)
    SceneRenderInvalidators.requestRender(scene)
    return Runnable {
        // Keep the first claim in place while this manager still has another slot.
        val attached = owners.first { it.scene === scene }
        owners.removeAt(owners.indexOfLast { it === manager })
        val next = owners.firstOrNull { it.scene === scene }
        when {
            next == null -> attached.removeNode(light)
            attached !== next -> attached.transferNode(light, next)
        }
        SceneRenderInvalidators.requestRender(scene)
    }
}

// One declaration per composed view, even when two views use the same Environment. The AR
// estimate stays owned by that view and may change between declarations.
private class DeclaredEnvironment(
    val environment: Environment,
    val estimate: AtomicReference<IndirectLight?>?,
) {
    val light get() = estimate?.get() ?: environment.indirectLight

    // Filament's handle getters throw once the engine destroys a resource. An estimate may
    // still sample its baseline's cubemap, so the baseline must be alive too.
    fun isAlive() = runCatching {
        environment.indirectLight?.nativeObject
        environment.skybox?.nativeObject
        estimate?.get()?.nativeObject
    }.isSuccess
}

private val environments = WeakHashMap<Scene, MutableList<DeclaredEnvironment>>()

/** Main thread only. Release the scene's references before the owner can destroy its textures. */
internal fun bindSceneEnvironment(
    scene: Scene,
    environment: Environment,
    estimate: AtomicReference<IndirectLight?>? = null,
): Runnable {
    val declarations = environments.getOrPut(scene) { mutableListOf() }
    val declaration = DeclaredEnvironment(environment, estimate)
    declarations.add(declaration)
    scene.setEnvironmentLight(environment.indirectLight)
    scene.skybox = environment.skybox
    SceneRenderInvalidators.requestRender(scene)
    return Runnable {
        declarations.remove(declaration)
        if (declarations.isEmpty()) environments.remove(scene)
        val previous = declarations.lastOrNull { it.isAlive() }
        if (scene.skybox === environment.skybox) {
            scene.skybox = previous?.environment?.skybox
        }
        // Keep probes and unrelated direct writes. Also withdraw a baseline the caller may
        // have reattached directly after the AR estimate replaced it.
        // A remaining view with IBL explicitly off still has a declaration to release later.
        val fallback = previous?.let { it::light }
        scene.reflectionProbes.releaseEnvironmentLight(environment.indirectLight, fallback)
        estimate?.get()?.let { scene.reflectionProbes.releaseEnvironmentLight(it, fallback) }
        SceneRenderInvalidators.requestRender(scene)
    }
}

@Composable
internal fun SceneLight(manager: SceneNodeManager, light: LightNode?) {
    if (light == null) return
    DisposableEffect(manager, light) {
        val release = bindSceneLight(manager, light)
        onDispose { release.run() }
    }
}
