package io.github.sceneview.testing

import android.os.Looper
import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.robolectric.Shadows.shadowOf

/**
 * A composition with no UI, on the scheduler of the test: it moves only when the test says so.
 *
 * In a class that also holds the state [content] reads, declare it last: [content] runs right away.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class HeadlessComposition(private val scope: TestScope, content: @Composable () -> Unit) {
    private val clock = BroadcastFrameClock()
    private val recomposer = Recomposer(scope.backgroundScope.coroutineContext + clock)
    private val composition = Composition(NoNodes(), recomposer)
    private var frameTime = 0L

    val hasFrameAwaiters: Boolean get() = clock.hasAwaiters

    init {
        scope.backgroundScope.launch(clock) { recomposer.runRecomposeAndApplyChanges() }
        composition.setContent(content)
        settle()
    }

    /** One frame: pending state writes are recomposed, then frame-awaiting effects resume. */
    fun frame(nanos: Long = 1L) {
        settle()
        clock.sendFrame(frameTime)
        frameTime += nanos
        settle()
    }

    /** Lets a load hop between dispatchers and the main looper until [done], for up to 5 s. */
    fun settleUntil(done: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!done() && System.currentTimeMillis() < deadline) {
            settle()
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    fun dispose() {
        composition.dispose()
        recomposer.cancel()
    }

    /**
     * Runs what is ready, then reports the state it wrote — what Android's global snapshot
     * manager does on its own — so the recomposer is waiting for the next frame.
     */
    private fun settle() = repeat(2) {
        Snapshot.sendApplyNotifications()
        scope.runCurrent()
    }
}

/** For a composition that emits no UI node. */
internal class NoNodes : AbstractApplier<Unit>(Unit) {
    override fun insertTopDown(index: Int, instance: Unit) = Unit
    override fun insertBottomUp(index: Int, instance: Unit) = Unit
    override fun remove(index: Int, count: Int) = Unit
    override fun move(from: Int, to: Int, count: Int) = Unit
    override fun onClear() = Unit
}
