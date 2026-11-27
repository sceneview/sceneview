package io.github.sceneview

import androidx.compose.runtime.Composable
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.remember

/**
 * A resource created during composition already needs cleanup before effects are applied.
 * Key the observer on the resource so a factory returning the same object keeps its owner.
 * Inline for use from the public reified [rememberNode] helper.
 */
@PublishedApi
@Composable
internal inline fun <reified T : Any> T.releaseOnExit(crossinline release: (T) -> Unit): T {
    remember(this) {
        object : RememberObserver {
            override fun onRemembered() = Unit
            override fun onForgotten() = release(this@releaseOnExit)
            override fun onAbandoned() = release(this@releaseOnExit)
        }
    }
    return this
}
