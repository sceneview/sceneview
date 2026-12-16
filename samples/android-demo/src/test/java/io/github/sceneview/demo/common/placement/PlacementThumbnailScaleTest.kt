package io.github.sceneview.demo.common.placement

import org.junit.Assert.assertEquals
import org.junit.Test

class PlacementThumbnailScaleTest {
    @Test
    fun `Mavic thumbnail is enlarged to match neighbouring objects`() {
        assertEquals(1.6f, placementThumbnailScaleFor("dji_mavic_3_v2"), 0f)
    }

    @Test
    fun `unknown thumbnail keeps its original scale`() {
        assertEquals(1f, placementThumbnailScaleFor("unknown_model"), 0f)
    }
}
