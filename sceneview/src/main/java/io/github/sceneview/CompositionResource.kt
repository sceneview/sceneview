package io.github.sceneview

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.remember

/**
 * A resource created during composition already needs cleanup before effects are applied.
 * Key the observer on the resource so a factory returning the same object keeps its owner.
 * Inline for use from the public reified [rememberNode] helper.
 *
 * `onForgotten` runs on the applier (main) thread. `onAbandoned` runs on whichever thread
 * cancels the composition — a `PausableComposition` can be cancelled off-main — and Filament
 * JNI is main-thread only, so that path is posted to the main looper when needed.
 */
@PublishedApi
@Composable
internal inline fun <reified T : Any> T.releaseOnExit(crossinline release: (T) -> Unit): T {
    remember(this) {
        object : RememberObserver {
            override fun onRemembered() = Unit
            override fun onForgotten() = release(this@releaseOnExit)
            override fun onAbandoned() = runOnMainThread { release(this@releaseOnExit) }
        }
    }
    return this
}

@PublishedApi
internal fun runOnMainThread(block: () -> Unit) {
    val main = Looper.getMainLooper()
    if (main == null || Looper.myLooper() == main) block() else Handler(main).post(block)
}
