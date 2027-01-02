package io.github.sceneview.animation

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.os.Looper
import android.util.FloatProperty
import com.google.android.filament.TransformManager
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Quaternion
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Transform
import io.github.sceneview.math.toColumnsFloatArray
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.Node
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** What [NodeAnimator] draws: the matrix that Filament holds, not what the node answers. */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [24, 34, 36],
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [NodeAnimatorTest.Transforms::class],
)
class NodeAnimatorTest {

    private val node = Node(FilamentWithoutJni.engine(), ENTITY)
    private val drawnY get() = drawn[13]

    @Before
    fun setUp() {
        drawn = Transform().toColumnsFloatArray()
        // One frame at a time, or an animation runs to its end at once.
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(FRAME)
    }

    @After
    fun tearDown() = setDurationScale(1f)

    @Test
    fun `the last position is drawn`() {
        node.animatePositions(Position(), Position(y = 2f)).run()
        assertDrawn(Transform(Position(y = 2f)))
    }

    @Test
    fun `the last quaternion is drawn`() {
        node.animateQuaternions(Quaternion(), TURNED).run()
        assertDrawn(Transform(quaternion = TURNED))
    }

    @Test
    fun `the last rotation is drawn`() {
        node.animateRotations(Rotation(), Rotation(y = 90f)).run()
        assertDrawn(Transform(rotation = Rotation(y = 90f)))
    }

    @Test
    fun `the last scale is drawn`() {
        node.animateScales(Scale(1f), Scale(3f)).run()
        assertDrawn(Transform(scale = Scale(3f)))
    }

    @Test
    fun `position, rotation and scale end together`() {
        val end = Transform(Position(1f, 2f, 3f), TURNED, Scale(3f))
        node.animateTransforms(Transform(), end).run()
        assertDrawn(end)
    }

    @Test
    fun `no frame is late`() {
        val animator = node.animatePositions(Position(), Position(y = 1f))
        val values = mutableListOf<Float>()
        val drawnValues = mutableListOf<Float>()
        animator.addUpdateListener {
            values += it.getAnimatedValue("y") as Float
            drawnValues += drawnY
        }
        animator.run()
        assertTrue("${values.size} frames", values.size > 5)
        assertEquals(values, drawnValues)
    }

    @Test
    fun `with the animations of the phone turned off, the node goes to its last value`() {
        setDurationScale(0f)
        node.animatePositions(Position(), Position(y = 1f)).run()
        assertEquals(1f, drawnY, 0f)
    }

    @Test
    fun `with the animations of the phone turned off, a whole transform goes to its last value`() {
        setDurationScale(0f)
        val end = Transform(Position(y = 5f), TURNED, Scale(3f))
        node.animateTransforms(Transform(), end).run()
        assertDrawn(end)
    }

    @Test
    fun `without a duration, the node goes to its last value`() {
        node.animatePositions(Position(), Position(y = 1f)).setDuration(0).run()
        assertEquals(1f, drawnY, 0f)
    }

    @Test
    fun `reversed, it ends on its first value`() {
        val animator = node.animatePositions(Position(y = 1f), Position(y = 2f))
        animator.run()
        animator.reverse()
        idle(2000)
        assertEquals(1f, drawnY, 0f)
    }

    @Test
    fun `reversed halfway, it goes back to its first value`() {
        val animator = node.animatePositions(Position(y = 1f), Position(y = 2f))
        animator.start()
        idle(150)
        assertTrue("$drawnY", animator.isRunning && drawnY > 1f && drawnY < 2f)
        animator.reverse()
        idle(2000)
        assertEquals(1f, drawnY, 0f)
    }

    @Test
    fun `cancelled, it stays on the value of its last frame`() {
        val animator = node.animatePositions(Position(), Position(y = 1f))
        animator.start()
        idle(150)
        val value = animator.getAnimatedValue("y") as Float
        assertTrue("$value", value > 0f && value < 1f)
        animator.cancel()
        idle(500)
        assertEquals(value, drawnY, 0f)
    }

    @Test
    fun `ended early, it goes to its last value`() {
        val animator = node.animatePositions(Position(), Position(y = 1f))
        animator.start()
        idle(150)
        assertTrue("$drawnY", animator.isRunning && drawnY < 1f)
        animator.end()
        assertEquals(1f, drawnY, 0f)
    }

    @Test
    fun `repeated back and forth, it ends where it started`() {
        val animator = node.animatePositions(Position(), Position(y = 1f))
        animator.repeatCount = 1
        animator.repeatMode = ValueAnimator.REVERSE
        animator.run()
        assertEquals(0f, drawnY, 0f)
    }

    @Test
    fun `repeated from the start, it ends on its last value`() {
        val animator = node.animatePositions(Position(), Position(y = 1f))
        animator.repeatCount = 1
        animator.run()
        assertEquals(1f, drawnY, 0f)
    }

    @Test
    fun `a single value starts from where the node is`() {
        node.position = Position(y = 4f)
        val animator = node.animatePositions(Position(y = 6f))
        animator.setCurrentFraction(0f)
        assertEquals(4f, drawnY, 0f)
        animator.setCurrentFraction(1f)
        assertEquals(6f, drawnY, 0f)
    }

    @Test
    fun `the listener of an app runs after the node moved, and what it writes stays`() {
        val animator = node.animatePositions(Position(), Position(y = 1f))
        animator.addUpdateListener { node.position = Position(x = 7f) }
        animator.run()
        assertDrawn(Transform(Position(x = 7f)))
        assertEquals(Position(x = 7f), node.position)
    }

    @Test
    fun `without its listeners, the animator does not move the node`() {
        val animator = node.animatePositions(Position(), Position(y = 1f))
        animator.removeAllUpdateListeners()
        animator.run()
        assertEquals(0f, drawnY, 0f)
    }

    @Test
    fun `the end listener of an app finds the node on its last value`() {
        var atEnd = Float.NaN
        val animator = node.animatePositions(Position(), Position(y = 1f))
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                atEnd = drawnY
            }
        })
        animator.run()
        assertEquals(1f, atEnd, 0f)
        assertEquals(1f, node.position.y, 0f)
    }

    @Test
    fun `a position read during the animation does not change afterwards`() {
        val animator = node.animatePositions(Position(), Position(y = 1f))
        animator.setCurrentFraction(0f)
        val before = node.position
        animator.setCurrentFraction(1f)
        assertEquals(Position(), before)
    }

    @Test
    fun `a copy of the animator moves the node too`() {
        val copy: ObjectAnimator = node.animatePositions(Position(), Position(y = 1f)).clone()
        copy.run()
        assertEquals(1f, drawnY, 0f)
    }

    @Test
    fun `an app can keep only one of the properties`() {
        node.position = Position(x = 3f)
        val animator = node.animatePositions(Position(), Position(y = 1f))
        animator.setValues(PropertyValuesHolder.ofFloat("y", 0f, 5f))
        animator.run()
        assertDrawn(Transform(Position(x = 3f, y = 5f)))

        val turn = node.animateQuaternions(Quaternion(), TURNED)
        turn.setValues(PropertyValuesHolder.ofFloat("w", 1f, 1f))
        turn.run()
        assertDrawn(Transform(Position(x = 3f, y = 5f)))
    }

    @Test
    fun `an app can animate a property with integers`() {
        val animator = node.animatePositions(Position(), Position(y = 1f))
        animator.setValues(PropertyValuesHolder.ofInt("y", 0, 5))
        animator.run()
        assertEquals(5f, drawnY, 0f)
    }

    @Test
    fun `an app can animate the target with a property of its own`() {
        val height = object : FloatProperty<Float3>("height") {
            override fun get(target: Float3) = target.y
            override fun setValue(target: Float3, value: Float) {
                target.y = value
            }
        }
        val animator = node.animatePositions(Position(), Position(y = 1f))
        animator.setValues(PropertyValuesHolder.ofFloat(height, 0f, 5f))
        animator.run()
        // Only Android knows what it writes: the node follows the target, one frame behind.
        assertEquals(5f, (animator.target as Float3).y, 0f)
        assertEquals(5f, drawnY, 0.1f)
    }

    @Test
    fun `a copy with another target leaves the node where it is`() {
        val other = Position()
        val animator = node.animatePositions(Position(), Position(y = 1f))
        node.position = Position(y = 7f)
        val copy = animator.clone()
        copy.setTarget(other)
        copy.run()
        assertEquals(1f, other.y, 0f)
        assertEquals(7f, drawnY, 0f)

        node.quaternion = TURNED
        val turn = node.animateQuaternions(Quaternion(), Quaternion())
        turn.setTarget(Quaternion())
        turn.run()
        assertDrawn(Transform(Position(y = 7f), TURNED))
        node.quaternion = Quaternion()

        animator.run()
        assertEquals(1f, drawnY, 0f)
    }

    @Test
    fun `a set with another target leaves the node where it is`() {
        val other = Position()
        val set = AnimatorSet()
        set.playTogether(
            node.animatePositions(Position(), Position(y = 1f)),
            node.animatePositions(Position(), Position(x = 1f)),
        )
        node.position = Position(y = 7f)
        set.setTarget(other)
        set.run()
        assertDrawn(Transform(Position(y = 7f)))
        assertTrue("$other", other != Position())
    }

    @Test
    fun `the listener of an app finds the target on the frame before`() {
        val animator = node.animatePositions(Position(), Position(y = 1f))
        var moved = 0f
        var frames = 0
        animator.addUpdateListener {
            val step = (it.getAnimatedValue("y") as Float) - (animator.target as Float3).y
            moved += step
            if (step > 0f) frames++
        }
        animator.run()
        assertEquals(1f, moved, 1e-5f)
        assertTrue("$frames frames", frames > 5)
    }

    /** Starts the animator and lets its frames go by. */
    private fun Animator.run() {
        start()
        idle(2000)
        assertFalse("still running", isStarted)
    }

    private fun idle(millis: Long) = repeat((millis / FRAME.toMillis()).toInt()) {
        shadowOf(Looper.getMainLooper()).idleFor(FRAME)
    }

    /** What the phone does with "Remove animations", or "Animator duration scale: off". */
    private fun setDurationScale(scale: Float) {
        ReflectionHelpers.callStaticMethod<Unit>(
            ValueAnimator::class.java, "setDurationScale", ClassParameter.from(Float::class.javaPrimitiveType, scale)
        )
    }

    private fun assertDrawn(expected: Transform) =
        assertArrayEquals(expected.toColumnsFloatArray(), drawn, 1e-5f)

    @Implements(TransformManager::class)
    class Transforms {
        @Implementation fun hasComponent(entity: Int): Boolean = entity == ENTITY
        @Implementation fun getInstance(entity: Int): Int = entity
        @Implementation fun getTransform(instance: Int, out: FloatArray?): FloatArray =
            drawn.copyInto(out ?: FloatArray(16))
        @Implementation fun setTransform(instance: Int, value: FloatArray) { drawn = value.copyOf() }
        @Implementation fun getWorldTransform(instance: Int, out: FloatArray?): FloatArray = getTransform(instance, out)
    }

    companion object {
        private const val ENTITY = 7
        private val FRAME = Duration.ofMillis(16)
        private val TURNED = Quaternion.fromAxisAngle(Float3(z = 1f), 45f)
        private var drawn = FloatArray(16)
    }
}
