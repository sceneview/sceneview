package io.github.sceneview.utils

import android.graphics.SurfaceTexture
import android.os.Build
import androidx.annotation.RestrictTo

/**
 * A [SurfaceTexture] attached to no GL context, left for Filament to attach on its backend thread.
 *
 * From API 26 it is created detached, which issues no GL call. `SurfaceTexture(0)` followed by
 * `detachFromGLContext()` deletes texture name 0 on the calling thread whenever that thread has a
 * current EGL context, and SceneView's main thread has one: the context its engine shares. That
 * call then runs concurrently with Filament's backend thread in the same share group. GL allows
 * it, but the Android Emulator's GL encoder keeps the share group's texture records in an
 * unlocked map, and the process dies with a SIGSEGV in `GLClientState::addTextureRec`.
 *
 * Every `SurfaceTexture` Filament reads is made here, in both libraries: `arsceneview`'s
 * `SurfaceTextureCreationContractTest` fails on one that is not. Shared with `arsceneview`, not
 * part of the public API.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
fun detachedSurfaceTexture(): SurfaceTexture =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        SurfaceTexture(false)
    } else {
        SurfaceTexture(0).also { it.detachFromGLContext() }
    }
