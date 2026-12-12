package io.github.sceneview.demo.demos.internal

import org.junit.Assert.assertEquals
import org.junit.Test

class MeshyCaptureFrameTest {
    @Test
    fun `Pixel 4a bounds use the 9 by 16 crop from y210 to y2130`() {
        assertEquals(MeshyCaptureFrame(1080, 441, 1784), meshyCaptureFrame(1080, 2340))
    }

    @Test
    fun `native 9 by 16 window has no letterbox offset`() {
        assertEquals(MeshyCaptureFrame(1080, 231, 1574), meshyCaptureFrame(1080, 1920))
    }

    @Test
    fun `taller window centres the crop before applying safe bounds`() {
        assertEquals(MeshyCaptureFrame(1440, 588, 2379), meshyCaptureFrame(1440, 3120))
    }

    @Test
    fun `landscape window fits the frame to its height`() {
        assertEquals(MeshyCaptureFrame(607, 130, 885), meshyCaptureFrame(1920, 1080))
    }
}
