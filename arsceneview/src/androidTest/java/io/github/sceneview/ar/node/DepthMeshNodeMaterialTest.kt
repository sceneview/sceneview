package io.github.sceneview.ar.node

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Engine
import io.github.sceneview.ar.arcore.buildDepthMeshGeometry
import io.github.sceneview.createEglContext
import io.github.sceneview.createEngine
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.material.materialOrNull
import io.github.sceneview.safeDestroy
import io.github.sceneview.utils.destroy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ShortBuffer

/** Real Filament bindings, with a synthetic depth image in place of an ARCore session (#5820). */
@RunWith(AndroidJUnit4::class)
class DepthMeshNodeMaterialTest {
    @Test
    fun fallbackIsBoundBeforeTheFirstFrameAndSurvivesBufferGrowth() = withEngine { engine ->
        val node = DepthMeshNode(engine)
        try {
            val initial = node.materialInstance
            // The generic fallback must also be registered for Filament wrappers read back here.
            assertEquals("Opaque Unlit Colored", initial.name)
            assertEquals(initial.nativeObject, initial.materialOrNull?.defaultInstance?.nativeObject)
            node.isVisible = false
            node.isVisible = true
            checkRebuild(node, initial.nativeObject)
        } finally {
            node.destroy()
        }
    }

    @Test
    fun callerMaterialSurvivesBufferGrowth() = withEngine { engine ->
        val loader = MaterialLoader(engine, InstrumentationRegistry.getInstrumentation().targetContext)
        try {
            val supplied = loader.createUnlitColorInstance(android.graphics.Color.CYAN)
            val node = DepthMeshNode(engine, materialInstance = supplied)
            try {
                checkRebuild(node, supplied.nativeObject)
            } finally {
                node.destroy()
            }
        } finally {
            loader.destroy()
        }
    }

    private fun checkRebuild(node: DepthMeshNode, expected: Long) {
        fun checkBindings() {
            assertEquals(1, node.primitiveCount)
            node.materialInstances.forEach { assertEquals(expected, it.nativeObject) }
        }
        checkBindings()
        val vertices = node.currentVertexBuffer
        val indices = node.currentIndexBuffer
        // 40 x 40 samples exceed both initial capacities (1,024 vertices and 6,144 indices).
        val side = 40
        node.uploadGeometry(
            buildDepthMeshGeometry(
                depthBuffer = ShortBuffer.wrap(ShortArray(side * side) { 1000 }),
                depthWidth = side, depthHeight = side, rowStrideShorts = side,
                fx = 100f, fy = 100f, cx = 20f, cy = 20f, stride = 1,
            )
        )
        assertNotSame(vertices, node.currentVertexBuffer)
        assertNotSame(indices, node.currentIndexBuffer)
        checkBindings()
    }

    private fun withEngine(test: (Engine) -> Unit) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = createEglContext()
            try {
                val engine = createEngine(context)
                try {
                    test(engine)
                } finally {
                    engine.safeDestroy()
                }
            } finally {
                context.destroy()
            }
        }
    }
}
