package io.github.sceneview.utils

import android.opengl.EGL14
import android.opengl.EGLDisplay
import android.opengl.GLES30
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * [detachedSurfaceTexture] must issue no GL call on the thread that creates it.
 *
 * SceneView's main thread keeps an EGL context current, the one its engine shares, while
 * Filament's backend thread works in the same share group. `SurfaceTexture(0)` followed by
 * `detachFromGLContext()` deleted texture name 0 from that main thread on every `VideoNode`
 * creation. The Android Emulator's GL encoder keeps a share group's texture records in an unlocked
 * map, so that call raced the backend's texture work and killed the process, about once in two
 * hundred runs of `VideoNodeTest.destroy_rapidCycle_doesNotCrash`.
 *
 * Here a second thread stands for the backend: it creates, binds and deletes textures in the share
 * group for as long as this thread creates surface textures. With a GL call per creation the
 * emulator crashes within the first hundreds of them; a device with a thread-safe driver passes
 * either way.
 */
@RunWith(AndroidJUnit4::class)
class DetachedSurfaceTextureTest {

    @Test
    fun creation_doesNotCrash_whileAnotherThreadUsesTheShareGroup() {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        // Current on this thread from here on, as the engine's shared context is on the main thread.
        val context = OpenGL.createEglContext()
        val stop = AtomicBoolean(false)
        val started = CountDownLatch(1)
        val workerFailure = AtomicReference<Throwable>()
        val worker = thread(name = "share-group-worker") {
            try {
                val shared = checkNotNull(OpenGL.createEglContext(context))
                try {
                    val name = IntArray(1)
                    started.countDown()
                    while (!stop.get()) {
                        GLES30.glGenTextures(1, name, 0)
                        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, name[0])
                        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
                        GLES30.glDeleteTextures(1, name, 0)
                    }
                } finally {
                    releaseFromThisThread(display)
                    OpenGL.destroyEglContext(shared)
                }
            } catch (t: Throwable) {
                workerFailure.set(t)
            } finally {
                started.countDown()
            }
        }
        try {
            assertTrue("The share-group thread did not start", started.await(10, TimeUnit.SECONDS))
            repeat(CREATIONS) { detachedSurfaceTexture().release() }
        } finally {
            stop.set(true)
            worker.join(10_000)
            releaseFromThisThread(display)
            OpenGL.destroyEglContext(context)
        }
        workerFailure.get()?.let { throw it }
    }

    private fun releaseFromThisThread(display: EGLDisplay) {
        EGL14.eglMakeCurrent(
            display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT
        )
    }

    private companion object {
        const val CREATIONS = 3_000
    }
}
