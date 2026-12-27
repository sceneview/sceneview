package io.github.sceneview.loaders

import com.google.android.filament.Engine.FeatureState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * What the shader preparation asks Filament for (#3717). A program nobody draws is built on the
 * same single compiler thread as the ones a model is held back for.
 */
class ModelShadersTest {

    @Test
    fun aMaterialOfSkinnedMeshesOnlyAsksForItsSkinnedProgram() {
        assertEquals(FeatureState.ENABLED, ModelShaders.skinningFor(skinned = true, rigid = false))
    }

    @Test
    fun aMaterialOfRigidMeshesOnlyAsksForItsRigidProgram() {
        assertEquals(FeatureState.DISABLED, ModelShaders.skinningFor(skinned = false, rigid = true))
        assertEquals(FeatureState.DISABLED, ModelShaders.skinningFor(skinned = false, rigid = false))
    }

    @Test
    fun onlyAMaterialOfBothAsksForBoth() {
        assertEquals(FeatureState.INDETERMINATE, ModelShaders.skinningFor(skinned = true, rigid = true))
    }

    @Test
    fun theEngineCompilesBesideTheRenderThreadNotInTheBackground() {
        val factories = sequenceOf("src/main/java", "sceneview/src/main/java")
            .map { File(it, "io/github/sceneview/SceneFactories.kt") }
            .first { it.exists() }
            .readText()
        // Matched by Filament as a string: a typo would silently keep the thread in the background.
        assertEquals("backend.enable_priority_override_mitigation", io.github.sceneview.COMPILER_PRIORITY_MITIGATION)
        assertTrue(
            "a model held back for its programs must not wait for a background thread",
            factories.contains(".feature(COMPILER_PRIORITY_MITIGATION, false)"),
        )
    }
}
