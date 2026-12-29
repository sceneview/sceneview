package io.github.sceneview

import io.github.sceneview.loaders.ModelLoader
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Method

/**
 * What is left of the compiled-shape guard for
 * [#2459](https://github.com/sceneview/sceneview/issues/2459), "rememberModelInstance leaks the
 * previous Model into ModelLoader on key change".
 *
 * `rememberModelInstance` no longer disposes through a `DisposableEffect` of its own: it is one
 * `rememberRetainedResource` call. `RetainedResourceCompositionTest` counts the releases in a real
 * composition (a swap, the two frames a replaced model is kept, leaving in the middle), and
 * `ModelLoadStateComposeTest` counts the models left in a real [ModelLoader] on a device. This
 * file keeps the two facts those tests do not pin: the `destroyModel` call the release targets,
 * and the public overloads.
 */
class ModelInstanceDisposeContractTest {

    // Top-level functions in SceneView.kt compile into this facade (`@file:JvmName("SceneKt")`).
    private val sceneClass: Class<*> by lazy {
        Class.forName("io.github.sceneview.SceneKt")
    }

    @Test
    fun `ModelLoader exposes the destroyModel call the release targets`() {
        // The release calls `modelLoader.destroyModel(instance.model)` — the only path that
        // both frees the asset's GPU buffers and removes it from `ModelLoader.models`. Pin its
        // single-Model signature so a rename/removal can't silently strand the factory fix.
        val destroy = ModelLoader::class.java.declaredMethods.firstOrNull {
            it.name == "destroyModel" &&
                it.parameterCount == 1 &&
                // Model is a typealias for FilamentAsset (erased to FilamentAsset on the JVM).
                it.parameterTypes[0] == com.google.android.filament.gltfio.FilamentAsset::class.java
        }
        assertNotNull(
            "ModelLoader must expose `destroyModel(Model)` — the call the rememberModelInstance " +
                "release targets (#2459).",
            destroy
        )
    }

    @Test
    fun `both rememberModelInstance overloads are still public Composable producers`() {
        // Sanity: the fix must not change the public surface — both overloads stay public and keep
        // their Composer parameter (i.e. they remain @Composable). Identified by the distinct
        // ModelLoader + (String | resourceResolver function) parameter shapes.
        val overloads = sceneClass.declaredMethods.filter {
            it.name == "rememberModelInstance" &&
                it.parameterTypes.any { p -> p == ModelLoader::class.java }
        }
        assertTrue(
            "Expected the three public rememberModelInstance overloads (#2459); found " +
                overloads.joinToString { it.signature() },
            overloads.size >= 3
        )
        overloads.forEach { factory ->
            assertTrue(
                "${factory.signature()} must remain a @Composable producer (Composer parameter present)",
                factory.parameterTypes.any { it.name == "androidx.compose.runtime.Composer" }
            )
        }
    }

    private fun Method.signature(): String =
        "$name(${parameterTypes.joinToString { it.simpleName }}): ${returnType.simpleName}"
}
