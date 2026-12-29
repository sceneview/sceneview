package io.github.sceneview.loaders

import com.google.android.filament.Engine.FeatureState
import org.junit.Assert.assertEquals
import org.junit.Test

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
}
