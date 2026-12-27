package io.github.sceneview.gesture

import android.view.MotionEvent
import android.view.ViewConfiguration
import io.github.sceneview.collision.HitResult
import io.github.sceneview.math.Scale
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.Node
import kotlin.math.abs
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * An editable node keeps its size between the fingers: it depends on how far apart they are, and on
 * nothing else. Real two-finger streams through the scene's [GestureDetector] onto a real [Node].
 */
@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.google.android.filament"])
class PinchedNodeTest {

    private val engine = FilamentWithoutJni.engine()
    private fun node() = Node(engine).apply { isEditable = true }

    /** What an app does with the steps it is told, as in the KDoc of `rememberOnGestureListener`. */
    private var appScale = 1f
    private val detector = GestureDetector(
        RuntimeEnvironment.getApplication(),
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onScale(detector: ScaleGestureDetector, e: MotionEvent, node: Node?) {
                appScale *= detector.scaleFactor
            }
        },
    )

    /** How far the fingers go before Android calls it a pinch. */
    private val slop = 2f * ViewConfiguration.get(RuntimeEnvironment.getApplication()).scaledTouchSlop
    private var clock = 0L

    private fun send(node: Node, action: Int, span: Float, fingers: Int = 2) {
        val event = MotionEvent.obtain(
            0L, clock, action, fingers,
            Array(fingers) { MotionEvent.PointerProperties().apply { id = it } },
            Array(fingers) {
                MotionEvent.PointerCoords().apply { x = 500f + it * span; y = 500f; pressure = 1f }
            },
            0, 0, 1f, 1f, 0, 0, 0, 0,
        )
        detector.onTouchEvent(event, HitResult(node))
        event.recycle()
    }

    /** Fingers that go from one of [spans] to the next in 600 ms, at [rate] moves a second. */
    private fun pinch(node: Node, vararg spans: Float, rate: Int = 60, lift: Boolean = true) {
        clock += 5_000L
        appScale = 1f
        send(node, MotionEvent.ACTION_DOWN, spans[0], fingers = 1)
        send(node, MotionEvent.ACTION_POINTER_DOWN or SECOND, spans[0])
        val start = clock
        val moves = 600 * rate / 1_000
        for (leg in 1 until spans.size) for (move in 1..moves) {
            clock = start + (leg - 1) * 600L + move * 600L / moves
            send(node, MotionEvent.ACTION_MOVE, spans[leg - 1] + (spans[leg] - spans[leg - 1]) * move / moves)
        }
        if (!lift) return
        clock += 2L
        send(node, MotionEvent.ACTION_POINTER_UP or SECOND, spans.last())
        send(node, MotionEvent.ACTION_UP, spans.last(), fingers = 1)
    }

    @Test
    fun `the size is the one the fingers say, at any rate`() {
        for ((to, edge) in listOf(800f to 400f + slop, 250f to 400f - slop)) for (rate in RATES) {
            val node = node()
            pinch(node, 400f, to, rate = rate, lift = false)

            assertEquals("400 px to $to, $rate moves a second", to / edge, node.scale.x, 0.002f)
            assertEquals("an app that multiplies the steps", node.scale.x, appScale, 0.002f)
        }
    }

    @Test
    fun `fingers that land closer than a pinch may be give the same size at any rate`() {
        val minSpan = ViewConfiguration.get(RuntimeEnvironment.getApplication()).scaledMinimumScalingSpan
        for (rate in RATES) {
            val node = node()
            pinch(node, minSpan / 2f, minSpan * 1.5f, rate = rate, lift = false)

            assertEquals("$rate moves a second", 1.5f, node.scale.x, 0.002f)
        }
    }

    @Test
    fun `a second finger whose landing the app kept does not resize the node`() {
        // Small, so that a jump stays within `editableScaleRange` instead of being refused.
        val node = node().apply { scale = Scale(0.25f) }
        send(node, MotionEvent.ACTION_DOWN, 600f, fingers = 1)
        repeat(3) {
            clock += 16L
            send(node, MotionEvent.ACTION_MOVE, 600f)
        }

        assertEquals(0.25f, node.scale.x, 0f)
        assertEquals("an app that multiplies the steps", 1f, appScale, 0f)
    }

    @Test
    fun `spreading after a double tap does not shrink the node`() {
        val node = node()
        fun send(action: Int, vararg ys: Float) {
            clock += 50L
            val event = MotionEvent.obtain(
                0L, clock, action, ys.size,
                Array(ys.size) { MotionEvent.PointerProperties().apply { id = it } },
                Array(ys.size) { MotionEvent.PointerCoords().apply { x = 500f; y = ys[it]; pressure = 1f } },
                0, 0, 1f, 1f, 0, 0, 0, 0,
            )
            detector.onTouchEvent(event, HitResult(node))
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, 500f)
        send(MotionEvent.ACTION_UP, 500f)
        send(MotionEvent.ACTION_DOWN, 500f)
        send(MotionEvent.ACTION_POINTER_DOWN or SECOND, 500f, 540f)
        var size = 1f
        for (y in 560..700 step 20) {
            send(MotionEvent.ACTION_MOVE, 500f, y.toFloat())
            assertTrue("the second finger at $y: ${node.scale.x} after $size", node.scale.x >= size)
            size = node.scale.x
        }
        assertTrue("$size", size > 1f)
    }

    @Test
    fun `fingers that come back bring the size back`() {
        for (rate in RATES) {
            val node = node()
            pinch(node, 400f, 800f, 250f, 400f + slop, rate = rate, lift = false)

            assertEquals("$rate moves a second", 1f, node.scale.x, 0.002f)
        }
    }

    @Test
    fun `fingers that tremble in place leave the size alone`() {
        val node = node()
        pinch(node, 400f, 450f, lift = false)
        val held = node.scale.x
        repeat(200) {
            clock += 8L
            send(node, MotionEvent.ACTION_MOVE, if (it % 2 == 0) 453f else 450f)
        }

        assertEquals(held, node.scale.x, 0.001f)
    }

    @Test
    fun `the node does not jump when the pinch is recognized`() {
        val node = node()
        val steps = mutableListOf<Float>()
        node.addEditingListener(object : NodeEditingListener {
            override fun onScaleEdited(node: Node, edit: NodeScaleEdit) { steps += edit.factor }
        })
        pinch(node, 400f, 550f, lift = false)

        // 36 moves of 4 px: none resizes the node by more than its own share.
        assertTrue("$steps", steps.isNotEmpty() && steps.all { abs(it - 1f) <= 4.2f / 400f })
    }

    @Test
    fun `a pinch past the limit waits for the fingers to come back`() {
        val node = node().apply { editableScaleRange = 0.5f..1.5f }
        val badge = NodeEditingFeedbackState(node, scaleBaseline = 1f)
        node.addEditingListener(badge)

        pinch(node, 400f, 1_600f, lift = false)
        assertEquals(NodeScaleLimit.Max, badge.scaleLimit)
        assertEquals("up to the limit, less a move", 1.5f, node.scale.x, 0.05f)

        node.scale = Scale(1f)
        pinch(node, 400f, 1_600f, 500f, lift = false)
        assertEquals("where the fingers are", 500f / (400f + slop), node.scale.x, 0.002f)
        assertEquals(node.scale.x * 100f, badge.scalePercent, 0.01f)
        assertNull(badge.scaleLimit)
    }

    @Test
    fun `a sensitivity is a power of what the fingers say, at any rate`() {
        for (sensitivity in listOf(0f, 0.5f, 2f)) for (rate in RATES) {
            val node = node().apply { scaleGestureSensitivity = sensitivity }
            pinch(node, 400f, 600f, rate = rate, lift = false)

            val expected = (600f / (400f + slop)).pow(sensitivity)
            assertEquals("$sensitivity, $rate moves a second", expected, node.scale.x, 0.003f)
        }
    }

    @Test
    fun `a node that leaves the pinch to its parent is resized with it`() {
        val group = node()
        val child = node().apply { parent = group; isScaleEditable = false }
        pinch(child, 400f, 800f, lift = false)

        assertEquals(800f / (400f + slop), group.scale.x, 0.002f)
        assertEquals(1f, child.scale.x, 0f)
    }

    @Test
    fun `the coast goes on at the speed of the fingers, and only if they were moving`() {
        val coasts = listOf(120, 60, 30).map { rate ->
            val node = node()
            pinch(node, 400f, 600f, rate = rate)
            assertTrue("$rate moves a second", detector.isCoasting)
            val released = node.scale.x
            repeat(300) { detector.advanceInertia(1f / 60f) }
            node.scale.x / released
        }
        // 333 px/s at 600 px, for the 0.35 s of the default inertia.
        for (coast in coasts) assertEquals("$coasts", 1.22f, coast, 0.03f)

        val node = node()
        pinch(node, 400f, 600f, 600f)
        assertTrue("fingers at rest", !detector.isCoasting)
    }

    private companion object {
        val RATES = listOf(120, 60, 20, 5)
        const val SECOND = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
    }
}
