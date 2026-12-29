package io.github.sceneview.gesture

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.google.android.filament.Engine
import io.github.sceneview.SceneTapEffect
import io.github.sceneview.collision.HitResult
import io.github.sceneview.node.Node
import io.github.sceneview.testing.HeadlessComposition
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** The surface listener, with a 20 px toy and an object across the floor in place of a picking ray. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], instrumentedPackages = ["com.google.android.filament"])
class ARTouchDispatcherTest {
    private val engine = Engine::class.java
        .getDeclaredConstructor(Long::class.javaPrimitiveType, Engine.Config::class.java)
        .apply { isAccessible = true }.newInstance(1L, null)
    private val toy = Node(engine, 1).apply { isEditable = true }
    private val other = Node(engine, 2).apply { isEditable = true }
    private var time = SystemClock.uptimeMillis()
    private var down = time
    private var take = false
    private val raw = mutableListOf<Pair<Node?, Int>>()
    private val moves = mutableListOf<Pair<Node?, Float>>()
    private val ends = mutableListOf<Int>()
    private val turns = mutableListOf<Node?>()
    private val taps = mutableListOf<Node?>()
    private val gestures = GestureDetector(
        RuntimeEnvironment.getApplication(),
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onMove(detector: MoveGestureDetector, e: MotionEvent, node: Node?) {
                moves += node to e.x
            }
            override fun onMoveEnd(detector: MoveGestureDetector, e: MotionEvent, node: Node?) {
                ends += e.actionMasked
            }
            override fun onRotateBegin(detector: RotateGestureDetector, e: MotionEvent, node: Node?) {
                turns += node
            }
            override fun onSingleTapConfirmed(e: MotionEvent, node: Node?) {
                taps += node
            }
        },
    )
    private val dispatch = arTouchDispatcher(
        gestures,
        { event ->
            when (event.x) {
                in 90f..110f -> listOf(HitResult(toy).apply { setDistance(event.x) })
                in 190f..210f -> listOf(HitResult(other))
                else -> emptyList()
            }
        },
        { event, hit ->
            if (event.actionMasked == MotionEvent.ACTION_MOVE) raw += hit?.node to event.historySize
            take
        },
    )

    private fun send(action: Int, x: Float, vararg batch: Float) {
        time = maxOf(time + 16L, SystemClock.uptimeMillis())
        if (action == MotionEvent.ACTION_DOWN) down = time
        val event = MotionEvent.obtain(down, time, action, x, 100f, 0)
        for (next in batch) {
            time += 16L
            event.addBatch(time, next, 100f, 1f, 1f, 0)
        }
        dispatch(event)
        event.recycle()
    }

    @Test
    fun `the finger leaves before slop and crosses another object in one batch`() {
        send(MotionEvent.ACTION_DOWN, 100f)
        send(MotionEvent.ACTION_MOVE, 115f, 132f, 170f, 200f)
        send(MotionEvent.ACTION_UP, 200f)

        assertEquals(listOf(toy to 132f, toy to 170f, toy to 200f), moves)
        assertEquals("one raw event with the live hit and full history", listOf(other to 3), raw)
    }

    @Test
    fun `a drag from the floor stays on the floor even when it crosses the toy`() {
        send(MotionEvent.ACTION_DOWN, 50f)
        send(MotionEvent.ACTION_MOVE, 100f)
        send(MotionEvent.ACTION_UP, 100f)
        assertEquals(listOf(null to 100f), moves)
    }

    @Test
    fun `a floor tap stays empty and a floor drag keeps the placed object`() {
        gestures.emptySpaceEditTarget = { toy }
        send(MotionEvent.ACTION_DOWN, 150f)
        send(MotionEvent.ACTION_UP, 150f)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals(listOf<Node?>(null), taps)

        send(MotionEvent.ACTION_DOWN, 150f)
        send(MotionEvent.ACTION_MOVE, 200f)
        send(MotionEvent.ACTION_UP, 200f)
        assertEquals(listOf(toy to 200f), moves)
    }

    @Test
    fun `a second finger beside the toy twists it after the first has slipped off`() {
        fun pair(action: Int, y: Float) {
            time += 16L
            val event = MotionEvent.obtain(
                down, time, action, 2,
                Array(2) { MotionEvent.PointerProperties().apply { id = it } },
                arrayOf(
                    MotionEvent.PointerCoords().apply { x = 115f; this.y = 100f; pressure = 1f },
                    MotionEvent.PointerCoords().apply { x = 215f; this.y = y; pressure = 1f },
                ),
                0, 0, 1f, 1f, 0, 0, 0, 0,
            )
            dispatch(event)
            event.recycle()
        }
        val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        send(MotionEvent.ACTION_DOWN, 100f)
        send(MotionEvent.ACTION_MOVE, 115f)
        pair(MotionEvent.ACTION_POINTER_DOWN or second, 100f)
        pair(MotionEvent.ACTION_MOVE, 100f)
        pair(MotionEvent.ACTION_MOVE, 140f)
        pair(MotionEvent.ACTION_POINTER_UP or second, 140f)
        send(MotionEvent.ACTION_UP, 115f)
        assertEquals(listOf(toy), turns)
    }

    @Test
    fun `when the app takes the rest of a drag it ends once and the next finger starts fresh`() {
        send(MotionEvent.ACTION_DOWN, 100f)
        send(MotionEvent.ACTION_MOVE, 145f)
        take = true
        send(MotionEvent.ACTION_MOVE, 160f, 180f)
        send(MotionEvent.ACTION_UP, 180f)
        take = false
        send(MotionEvent.ACTION_DOWN, 200f)
        send(MotionEvent.ACTION_MOVE, 145f)
        send(MotionEvent.ACTION_UP, 145f)

        assertEquals(listOf(toy to 145f, other to 145f), moves)
        assertEquals(listOf(MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP), ends)
    }

    private fun advance(ms: Long = 1_000L) =
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test
    fun `one confirmation keeps the landing collider and coordinates for both listeners`() {
        val hits = mutableListOf<Pair<Float, HitResult?>>()
        gestures.onSceneTap = { down -> { hit, _ -> hits += down.x to hit } }
        send(MotionEvent.ACTION_DOWN, 109f)
        send(MotionEvent.ACTION_UP, 112f)
        assertEquals(0, hits.size)
        advance()
        assertSame(toy, taps.single())
        assertSame(toy, hits.single().second?.node)
        assertEquals(109f, hits.single().first)
        assertEquals(109f, hits.single().second?.getDistance())

        // An empty landing stays empty even when UP orbits back over a collider.
        send(MotionEvent.ACTION_DOWN, 111f)
        send(MotionEvent.ACTION_UP, 109f)
        advance()
        assertNull(taps.last())
        assertNull(hits.last().second)
        assertEquals(2, hits.size)
    }

    @Test
    fun `a drag long press double tap cancellation or consumed stream never taps the scene`() {
        var count = 0
        gestures.listener = null
        gestures.onSceneTap = { { _, _ -> count++ } }
        send(MotionEvent.ACTION_DOWN, 100f)
        send(MotionEvent.ACTION_MOVE, 170f)
        send(MotionEvent.ACTION_UP, 170f)
        advance()
        send(MotionEvent.ACTION_DOWN, 150f)
        advance()
        send(MotionEvent.ACTION_UP, 150f)
        advance()
        repeat(2) {
            send(MotionEvent.ACTION_DOWN, 150f)
            send(MotionEvent.ACTION_UP, 150f)
            time += 60
        }
        advance()
        send(MotionEvent.ACTION_DOWN, 150f)
        send(MotionEvent.ACTION_CANCEL, 150f)
        advance()
        take = true
        send(MotionEvent.ACTION_DOWN, 150f)
        send(MotionEvent.ACTION_UP, 150f)
        advance()
        assertEquals(0, count)
        take = false
        send(MotionEvent.ACTION_DOWN, 150f)
        send(MotionEvent.ACTION_UP, 150f)
        advance()
        assertEquals(1, count)
    }

    @Test
    fun `confirmation uses the latest composition and cannot cross a pause or disposal`() = runTest {
        val host = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        host.lifecycle.currentState = Lifecycle.State.RESUMED
        val version = mutableStateOf(1)
        val seen = mutableListOf<Int>()
        val composition = HeadlessComposition(this) {
            val current = version.value
            SceneTapEffect(gestures, host.lifecycle) { _, _ -> seen += current }
        }
        fun tap() {
            time = SystemClock.uptimeMillis()
            send(MotionEvent.ACTION_DOWN, 150f)
            send(MotionEvent.ACTION_UP, 150f)
        }
        try {
            tap()
            version.value = 2
            composition.frame()
            advance()
            assertEquals(listOf(2), seen)
            tap()
            host.lifecycle.currentState = Lifecycle.State.STARTED
            advance(100)
            host.lifecycle.currentState = Lifecycle.State.RESUMED
            advance()
            assertEquals(listOf(2), seen)
            tap()
        } finally {
            composition.dispose()
        }
        advance()
        assertEquals(listOf(2), seen)
        assertNull(gestures.onSceneTap)
    }
}
