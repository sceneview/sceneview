package io.github.sceneview.ar

private const val RETRY_NANOS = 100_000_000L
private const val MAX_ATTEMPTS = 20

/**
 * A camera that a recorder switched off to change its resolution, and that ARCore refused to
 * switch on again.
 *
 * After a change of camera config, `Session.resume()` throws while the app still holds an acquired
 * image, typically one that a detector reads on another thread. Nothing else would resume the
 * session before the person leaves the app and comes back: the picture would stay frozen. So
 * [ARCore] tries again from the render loop, quietly for about two seconds.
 */
internal class OwedCamera(private val reopen: () -> Unit) {

    private var attempts = 0
    private var nextAttemptNanos = 0L

    /** Call it on each frame. Returns `false` once the quiet attempts are used up. */
    fun tryAgain(nowNanos: Long): Boolean {
        if (attempts > 0 && nowNanos - nextAttemptNanos < 0L) return true
        if (attempts == MAX_ATTEMPTS) return false
        attempts++
        nextAttemptNanos = nowNanos + RETRY_NANOS
        reopen()
        return true
    }
}
