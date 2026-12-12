package io.github.sceneview.ar.camera

import android.opengl.EGL14
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import com.google.ar.core.exceptions.FatalException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [ARCameraTextureContextTest.EglShadow::class])
class ARCameraTextureContextTest {
    private val camera = Binding(handle(1), handle(2), handle(3), handle(4))
    private val other = Binding(handle(5), handle(6), handle(7), handle(8))

    @Before
    fun setUp() {
        EglShadow.current = camera
        EglShadow.bindCalls = 0
        EglShadow.failBind = false
    }

    @Test
    fun `restores all camera binding handles after a context switch and leaves it current`() {
        val binding = checkNotNull(ARCameraTextureContext.capture())
        EglShadow.current = other

        binding.makeCurrent()
        binding.makeCurrent()

        assertEquals(camera, EglShadow.current)
        assertEquals(1, EglShadow.bindCalls)
    }

    @Test
    fun `a rejected rebind reports the EGL error as fatal`() {
        val binding = checkNotNull(ARCameraTextureContext.capture())
        EglShadow.current = other
        EglShadow.failBind = true

        val failure = assertThrows(FatalException::class.java) { binding.makeCurrent() }

        assertTrue(failure.message.orEmpty().contains("eglMakeCurrent: 0x3006"))
        assertEquals(1, EglShadow.bindCalls)
    }

    @Test
    fun `capture with no current context produces no binding`() {
        EglShadow.current = null

        assertNull(ARCameraTextureContext.capture())
        assertEquals(0, EglShadow.bindCalls)
    }

    data class Binding(
        val context: EGLContext,
        val display: EGLDisplay,
        val draw: EGLSurface,
        val read: EGLSurface,
    )

    @Implements(EGL14::class)
    class EglShadow {
        companion object {
            var current: Binding? = null
            var bindCalls = 0
            var failBind = false

            @JvmStatic @Implementation
            fun eglGetCurrentContext(): EGLContext? = current?.context ?: EGL14.EGL_NO_CONTEXT

            @JvmStatic @Implementation
            fun eglGetCurrentDisplay(): EGLDisplay = checkNotNull(current).display

            @JvmStatic @Implementation
            fun eglGetCurrentSurface(which: Int): EGLSurface = checkNotNull(current).let {
                if (which == EGL14.EGL_DRAW) it.draw else it.read
            }

            @JvmStatic @Implementation
            fun eglMakeCurrent(
                display: EGLDisplay,
                draw: EGLSurface,
                read: EGLSurface,
                context: EGLContext,
            ): Boolean {
                bindCalls++
                if (failBind) return false
                current = Binding(context, display, draw, read)
                return true
            }

            @JvmStatic @Implementation
            fun eglGetError(): Int = EGL14.EGL_BAD_CONTEXT
        }
    }

    private inline fun <reified T> handle(id: Long): T = ReflectionHelpers.callConstructor(
        T::class.java,
        ClassParameter.from(Long::class.javaPrimitiveType, id),
    )
}
