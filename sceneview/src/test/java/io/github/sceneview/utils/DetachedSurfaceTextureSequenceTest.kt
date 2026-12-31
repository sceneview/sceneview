package io.github.sceneview.utils

import android.graphics.SurfaceTexture
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/**
 * [detachedSurfaceTexture] asks for no GL call from API 26, where the platform creates a
 * `SurfaceTexture` detached. API 24 and 25 have no such constructor and detach it by hand.
 */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [DetachedSurfaceTextureSequenceTest.CountingSurfaceTexture::class])
class DetachedSurfaceTextureSequenceTest {

    @Before
    fun setUp() {
        detaches = 0
    }

    @Test
    @Config(sdk = [27, 34])
    fun `from API 26 it is created detached`() {
        detachedSurfaceTexture().release()
        assertEquals("detachFromGLContext() is a GL call on the calling thread", 0, detaches)
    }

    @Test
    @Config(sdk = [24])
    fun `on API 24 and 25 it is detached after its creation`() {
        detachedSurfaceTexture().release()
        assertEquals(1, detaches)
    }

    @Implements(SurfaceTexture::class)
    class CountingSurfaceTexture {
        @Implementation
        fun detachFromGLContext() {
            detaches++
        }
    }

    private companion object {
        var detaches = 0
    }
}
