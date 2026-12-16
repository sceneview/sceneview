package io.github.sceneview.render

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.View
import io.github.sceneview.createCameraNode
import io.github.sceneview.createMainLightNode
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.node.CubeNode
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MaterialFallbackRenderTest {
    companion object {
        private lateinit var harness: RenderTestHarness

        @JvmStatic
        @BeforeClass
        fun setupClass() {
            harness = RenderTestHarness()
        }

        @JvmStatic
        @AfterClass
        fun teardownClass() = harness.destroy()
    }

    @Test
    fun cubeWithoutMaterialRendersWithDefaultDpcfShadows() = harness.runOnMain {
        val camera = createCameraNode(harness.engine)
        val light = createMainLightNode(harness.engine)
        val cube = CubeNode(harness.engine)
        try {
            camera.setView(harness.view)
            harness.view.camera = camera.camera
            harness.scene.addEntity(light.entity)
            harness.scene.addEntity(cube.entity)
            assertTrue(harness.view.isShadowingEnabled)
            assertEquals(View.ShadowType.DPCF, harness.view.shadowType)
            assertTrue(light.isShadowCaster)
            assertTrue(cube.isShadowReceiver)

            // DPCF draws receivers in the moments pass (#5822). Submit a real frame
            // without requiring GPU readback, so this also runs on the CI emulator.
            // As in capturePixels(), ignore the suggestion to skip this frame.
            harness.renderer.beginFrame(harness.swapChain, System.nanoTime())
            harness.renderer.render(harness.view)
            harness.renderer.endFrame()
            harness.engine.flushAndWait()

            // Also fail on drivers that skip the shadow pass instead of aborting.
            assertEquals("Opaque Unlit Colored", cube.materialInstance.name)
        } finally {
            harness.scene.remove(cube.entity)
            harness.scene.remove(light.entity)
            harness.view.camera = null
            cube.destroy()
            light.destroy()
            camera.destroy()
        }
    }

    @Test
    fun partialListFillsNullAndMissingFacesAndPreservesBuilderOverrides() = harness.runOnMain {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val loader = MaterialLoader(harness.engine, context)
        try {
            val supplied = loader.createColorInstance(android.graphics.Color.CYAN)
            val cube = CubeNode(harness.engine, materialInstances = listOf(supplied, null)) {
                material(2, supplied)
            }
            try {
                assertEquals(6, cube.primitiveCount)
                cube.materialInstances.forEachIndexed { index, instance ->
                    if (index == 0 || index == 2) {
                        assertEquals(supplied.nativeObject, instance.nativeObject)
                    } else {
                        assertEquals("Opaque Unlit Colored", instance.name)
                    }
                }
            } finally {
                cube.destroy()
            }
        } finally {
            loader.destroy()
        }
    }
}
