package com.google.android.filament.gltfio

import io.github.sceneview.loaders.GltfLimits
import io.github.sceneview.loaders.recordFraming
import io.github.sceneview.model.RestPoseBounds
import io.github.sceneview.model.restPoseBoundingBox
import io.github.sceneview.model.startPoseBoundingBox
import io.github.sceneview.node.FilamentWithoutJni
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** gltfio's package gives access to its Java constructors and handle reset without any JNI. */
class ModelPoseBoundsTest {
    private var clips = 0
    private val model = object : FilamentAsset(FilamentWithoutJni.engine(), 1L) {
        override fun getInstance(): FilamentInstance = object : FilamentInstance(this, 1L) {
            override fun getAnimator(): Animator = object : Animator(1L) {
                override fun getAnimationCount() = clips
            }
        }
    }

    @Test
    fun `the Animator can veto a candidate even when its first key was readable`() {
        val rest = floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f)
        val start = floatArrayOf(9f, 0f, 0f, 10f, 1f, 1f)
        val framing = GltfLimits.Parsed.Framing(rest, null, start)
        recordFraming(model, framing)
        assertEquals(0.5f, model.startPoseBoundingBox.center[0], 0f)
        clips = 1
        recordFraming(model, framing)
        assertEquals(9.5f, model.startPoseBoundingBox.center[0], 0f)
    }

    @Test
    fun `a late bounds query after cache removal never reaches JNI`() {
        val corners = floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f)
        RestPoseBounds.record(model, corners, corners)
        RestPoseBounds.forget(model)
        model.clearNativeObject()
        assertThrows(IllegalStateException::class.java) { model.startPoseBoundingBox }
        assertThrows(IllegalStateException::class.java) { model.restPoseBoundingBox }
    }

    @Test
    fun `record copies the input and each query returns an independent box`() {
        val corners = floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f)
        RestPoseBounds.record(model, corners, corners)
        corners.fill(42f)
        model.startPoseBoundingBox.setCenter(9f, 9f, 9f)
        assertEquals(0.5f, model.startPoseBoundingBox.center[0], 0f)
        assertEquals(0.5f, model.restPoseBoundingBox.center[0], 0f)
    }

    @Test
    fun `large finite bounds stay finite after conversion to center and half extent`() {
        val corners = floatArrayOf(2e38f, -2e38f, 0f, 2e38f, 2e38f, 1f)
        RestPoseBounds.record(model, corners, corners)
        assertEquals(2e38f, model.startPoseBoundingBox.center[0], 0f)
        assertEquals(2e38f, model.restPoseBoundingBox.halfExtent[1], 0f)
    }

    @Test
    fun `an unrepresentable start pose keeps the valid rest pose`() {
        val rest = floatArrayOf(0f, 0f, 0f, 2f, 2f, 2f)
        RestPoseBounds.record(model, rest, rest.copyOf().apply { this[3] = Float.POSITIVE_INFINITY })
        assertNull(RestPoseBounds.start(model))
        assertEquals(1f, model.startPoseBoundingBox.center[0], 0f)
    }
}
