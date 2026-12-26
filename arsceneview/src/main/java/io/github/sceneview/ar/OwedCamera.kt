package io.github.sceneview.ar

private const val PAUSE_NANOS = 100_000_000L
private const val PATIENCE_NANOS = 2_000_000_000L

/**
 * A camera that a recorder switched off to change its resolution, and that ARCore refused to
 * switch on again.
 *
 * After a change of camera config, `Session.resume()` throws while the app still holds an acquired
 * image, typically one that a detector reads on another thread. Nothing else would resume the
 * session before the person leaves the app and comes back: the picture would stay frozen. So
 * [ARCore] tries again from the render loop, quietly for about two seconds.
 *
 * The limit is a time, not a number of attempts: ARCore can wait a whole second for the image
 * before it refuses, on the main thread, and twenty such attempts froze the app for as many
 * seconds. The pause runs from the end of an attempt, so that the app can close its image.
 */
internal class OwedCamera(private val reopen: () -> Unit) {

    private var firstAttemptNanos: Long? = null
    private var nextAttemptNanos = 0L

    /** Call it on each frame. Returns `false` once the time for quiet attempts is over. */
    fun tryAgain(nanoTime: () -> Long): Boolean {
        val now = nanoTime()
        val first = firstAttemptNanos ?: now.also {
            firstAttemptNanos = it
            nextAttemptNanos = it
        }
        if (now - nextAttemptNanos < 0L) return true
        if (now - first >= PATIENCE_NANOS) return false
        reopen()
        nextAttemptNanos = nanoTime() + PAUSE_NANOS
        return true
    }
}
