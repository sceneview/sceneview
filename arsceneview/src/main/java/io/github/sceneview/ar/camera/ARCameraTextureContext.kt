package io.github.sceneview.ar.camera

import android.opengl.EGL14
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import com.google.ar.core.exceptions.FatalException

/** Borrows the EGL binding used to create the camera stream's external textures. */
internal class ARCameraTextureContext private constructor(
    private val context: EGLContext,
    private val display: EGLDisplay,
    private val drawSurface: EGLSurface,
    private val readSurface: EGLSurface,
) {
    fun makeCurrent() {
        if (EGL14.eglGetCurrentContext() == context) return
        if (!EGL14.eglMakeCurrent(display, drawSurface, readSurface, context)) {
            val error = EGL14.eglGetError().toString(16)
            throw FatalException("Could not restore the AR camera texture context (eglMakeCurrent: 0x$error)")
        }
    }

    companion object {
        fun capture(): ARCameraTextureContext? {
            val context = EGL14.eglGetCurrentContext() ?: return null
            if (context == EGL14.EGL_NO_CONTEXT) return null
            return ARCameraTextureContext(
                context,
                EGL14.eglGetCurrentDisplay(),
                EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW),
                EGL14.eglGetCurrentSurface(EGL14.EGL_READ),
            )
        }
    }
}
