package io.github.sceneview.node

import com.google.android.filament.Scene
import com.google.android.filament.gltfio.Animator
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.FrameRateGate
import io.github.sceneview.RenderInvalidator
import io.github.sceneview.SceneRenderInvalidators
import io.github.sceneview.animation.ModelAnimationState
import io.github.sceneview.animation.rememberModelAnimationState
import io.github.sceneview.testing.HeadlessComposition
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/** Index validation on real ModelNodes, with Filament's native side replaced by Robolectric. */
@RunWith(RobolectricTestRunner::class)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [ModelNodeAnimationIndexTest.RecordingAnimator::class]
)
class ModelNodeAnimationIndexTest {

    @Test
    fun `a one-shot resumes on the same pose after fifteen seconds without a frame`() {
        val node = model()
        node.playAnimation(0, loop = false)
        val start = node.playingAnimations.getValue(0).startTime
        node.onFrame(start + 2 * SECOND)
        node.setAnimationSpeed(0, 0f)
        node.setAnimationSpeed(0, 1f)

        node.onFrame(start + 17 * SECOND)
        assertEquals(2f, appliedTime, 0f)
        assertTrue(node.isFrameActive)
        node.onFrame(start + 18 * SECOND)
        assertEquals(3f, appliedTime, 0f)
        node.isVisible = false
        node.onFrame(start + 20 * SECOND)
        node.isVisible = true
        node.onFrame(start + 26 * SECOND)
        assertEquals(10f, appliedTime, 0.00001f)
        assertTrue(appliedTime < 10f)
        assertTrue(node.playingAnimations.isEmpty())
    }

    @Test
    fun `reversing a hidden one-shot keeps the time it played forward`() {
        val node = model()
        node.playAnimation(0, loop = false)
        val start = node.playingAnimations.getValue(0).startTime
        node.onFrame(start + 2 * SECOND)
        node.isVisible = false
        node.onFrame(start + 4 * SECOND)
        node.setAnimationSpeed(0, -1f)
        assertFalse(node.isFrameActive)
        assertEquals(1, boneUpdates)

        node.isVisible = true
        node.onFrame(start + 5 * SECOND)
        assertEquals(3f, appliedTime, 0f)
        assertTrue(node.isFrameActive)
    }

    @Test
    fun `hidden speed edits stay on the app clock for loops and one-shots`() {
        for (loop in listOf(true, false)) for (origin in listOf(0L, System.nanoTime() - 1_000_000 * SECOND)) {
            val node = model()
            val clip = ModelNode.PlayingAnimation(startTime = origin, loop = loop)
            node.playingAnimations[0] = clip
            node.onFrame(origin + SECOND)
            node.isVisible = false
            node.onFrame(origin + 2 * SECOND)
            clip.speed = 2f
            node.isVisible = true
            node.onFrame(origin + 3 * SECOND)
            assertEquals(4f, appliedTime, 0f)
            node.onFrame(origin + 4 * SECOND)
            assertEquals(6f, appliedTime, 0f)
        }
    }

    @Test
    fun `a speed edit before the first frame waits for the app clock`() {
        for (origin in listOf(0L, System.nanoTime() - 1_000_000 * SECOND)) {
            val node = model()
            val clip = ModelNode.PlayingAnimation(startTime = origin)
            node.playingAnimations[0] = clip
            node.isVisible = false
            clip.speed = 2f
            node.isVisible = true
            node.onFrame(origin + SECOND)
            assertEquals(2f, appliedTime, 0f)
        }
    }

    @Test
    fun `a speed edit while the hidden scene is parked splits the elapsed interval`() =
        reverseParkedClip(model(), showFirst = false)

    @Test
    fun `reversing right after showing the model keeps the time it played forward`() =
        reverseParkedClip(model(), showFirst = true)

    @Test
    fun `reversing right after showing the parent keeps the time it played forward`() =
        reverseParkedClip(model().apply { parent = Node(engine) }, showFirst = true)

    private fun reverseParkedClip(node: ModelNode, showFirst: Boolean) {
        val hidden = node.parent ?: node
        // The last frame was two seconds ago. There is no frame at the speed change.
        val start = System.nanoTime() - 4 * SECOND
        val clip = ModelNode.PlayingAnimation(startTime = start, loop = false)
        node.playingAnimations[0] = clip
        node.onFrame(start + 2 * SECOND)
        hidden.isVisible = false
        val before = System.nanoTime()
        if (showFirst) hidden.isVisible = true
        clip.speed = -1f
        val after = System.nanoTime()
        if (!showFirst) hidden.isVisible = true
        node.onFrame(after + SECOND)

        // Forward until the edit, then backward until the first visible frame.
        val earliest = ((before - start - (after - before) - SECOND) / SECOND.toDouble()).toFloat()
        val latest = ((after - start - SECOND) / SECOND.toDouble()).toFloat()
        assertTrue("expected $earliest..$latest, got $appliedTime", appliedTime in earliest..latest)
        assertTrue(node.isFrameActive)
    }

    @Test
    fun `a replacement reversed before its first frame starts at its own end`() {
        val node = model()
        node.playAnimation(0, loop = false)
        node.isVisible = false
        node.isVisible = true
        // Even a value-equal replacement at the same index is a new play.
        val replacement = node.playingAnimations.getValue(0).copy()
        node.playingAnimations[0] = replacement
        replacement.speed = -1f
        node.onFrame(replacement.startTime + SECOND)
        assertEquals(9f, appliedTime, 0f)
    }

    @Test
    fun `showing a paused clip leaves the next clip free to start in reverse`() {
        val node = model()
        node.playAnimation(0, speed = 0f)
        node.isVisible = false
        node.isVisible = true
        node.onFrame(System.nanoTime())
        node.playAnimation(1, loop = false)
        node.setAnimationSpeed(1, -1f)
        node.onFrame(node.playingAnimations.getValue(1).startTime + SECOND)
        assertEquals(9f, appliedTime, 0f)
    }

    @Test
    fun `reversing after a hidden one-shot ended leaves each endpoint immediately`() {
        durations = listOf(2f, 10f)
        for (elapsed in listOf(5L, 20L)) for (speed in listOf(1f, -1f)) {
            val node = model()
            val play = ModelNode.PlayingAnimation(speed = speed, loop = false)
            node.playingAnimations[0] = play
            node.playingAnimations[1] = play
            node.isVisible = false
            val turn = play.startTime + elapsed * SECOND
            node.onFrame(turn)
            play.speed = -speed
            node.isVisible = true
            val frame = turn + SECOND
            node.onFrame(frame)
            val forward = minOf(elapsed, 10L) - 1f
            assertEquals(if (speed > 0) forward else 10f - forward, appliedTime, 0f)
            assertEquals(1.0, play.timeAt(frame, 2f), 0.0)
        }
    }

    @Test
    fun `resuming while hidden counts only the time after the resume frame`() {
        val node = model()
        node.playAnimation(0, loop = false)
        val clip = node.playingAnimations.getValue(0)
        node.onFrame(clip.startTime + 2 * SECOND)
        clip.speed = 0f
        node.isVisible = false
        node.onFrame(clip.startTime + 10 * SECOND)
        clip.speed = 1f
        node.onFrame(clip.startTime + 17 * SECOND)
        assertFalse(node.isFrameActive)
        assertEquals(listOf(0), appliedIndices)
        node.isVisible = true
        node.onFrame(clip.startTime + 20 * SECOND)
        assertEquals(5f, appliedTime, 0f)
    }

    @Test
    fun `changing speed and reversing a one-shot only affect the remaining distance`() {
        val node = model()
        node.playAnimation(0, loop = false)
        val clip = node.playingAnimations.getValue(0)
        node.onFrame(clip.startTime + 2 * SECOND)
        node.setAnimationSpeed(0, 2f)
        node.onFrame(clip.startTime + 3 * SECOND)
        assertEquals(4f, appliedTime, 0f)
        clip.speed = -1f
        node.onFrame(clip.startTime + 4 * SECOND)
        assertEquals(3f, appliedTime, 0f)
        node.onFrame(clip.startTime + 7 * SECOND)
        assertEquals(0f, appliedTime, 0f)
        assertTrue(node.playingAnimations.isEmpty())
    }

    @OptIn(ExperimentalSceneViewApi::class)
    @Test
    fun `direct speed writes keep a loop and its progress together across both ends`() = runTest {
        val node = model()
        val clip = ModelNode.PlayingAnimation(startTime = 0L)
        node.playingAnimations[0] = clip
        node.onFrame(12 * SECOND)
        clip.speed = 0f
        // An observer attached during the pause has never seen the moving clip.
        lateinit var state: ModelAnimationState
        val host = HeadlessComposition(this) { state = rememberModelAnimationState(node) }
        assertEquals(0.2f, state.progress, 0f)
        assertFalse(node.isFrameActive)
        assertEquals(listOf(0), appliedIndices)
        clip.speed = -1f
        node.onFrame(27 * SECOND)
        assertEquals(2f, appliedTime, 0f)
        node.onFrame(30 * SECOND)
        assertEquals(9f, appliedTime, 0f)
        assertEquals(0.9f, state.progress, 0f)
        clip.speed = 2f
        node.onFrame(31 * SECOND)
        assertEquals(1f, appliedTime, 0f)
        assertEquals(0.1f, state.progress, 0f)
        host.dispose()
    }

    @OptIn(ExperimentalSceneViewApi::class)
    @Test
    fun `backward progress follows the pose from the end of the clip`() {
        val node = model()
        node.playAnimation(0, speed = -1f, loop = false)
        val state = ModelAnimationState(node)
        node.addInternalFrameStep(state::update)
        val start = node.playingAnimations.getValue(0).startTime
        node.onFrame(start)
        assertEquals(10f, appliedTime, 0.00001f)
        assertTrue(appliedTime < 10f)
        node.onFrame(start + 2 * SECOND)
        assertEquals(8f, appliedTime, 0f)
        assertEquals(0.8f, state.progress, 0f)
    }

    @OptIn(ExperimentalSceneViewApi::class)
    @Test
    fun `pausing keeps the last progress of this clip only`() {
        val node = model()
        val state = ModelAnimationState(node)
        node.playAnimation(0)
        val start = node.playingAnimations.getValue(0).startTime
        state.update(start + 5_000_000_000L)
        assertEquals(0.5f, state.progress, 0f)
        node.setAnimationSpeed(0, 0f)
        state.update(start + 8_000_000_000L)
        assertEquals(0.5f, state.progress, 0f)
        node.stopAnimation(0)
        node.playAnimation(0, speed = 0f)
        state.update(start + 9_000_000_000L)
        assertEquals(0f, state.progress, 0f)
    }

    @Before
    fun resetAnimator() {
        clipCount = 2
        durations = listOf(10f, 10f)
        appliedIndices.clear()
        boneUpdates = 0
    }

    @Test
    fun `the first visible frame uses the elapsed clip time after hiding`() {
        val node = model()
        node.playAnimation(0)
        val start = node.playingAnimations.getValue(0).startTime
        node.isVisible = false
        node.onFrame(start + 1_000_000_000L)
        assertFalse(node.isFrameActive)
        assertTrue(appliedIndices.isEmpty())
        assertEquals(0, boneUpdates)

        node.isVisible = true
        node.onFrame(start + 4_000_000_000L)
        assertEquals(listOf(0), appliedIndices)
        assertEquals(4f, appliedTime, 0f)
        assertEquals(1, boneUpdates)
    }

    @Test
    fun `a clip that finished while hidden shows its last pose once in either direction`() {
        for (speed in listOf(1f, -1f)) {
            val node = model()
            node.playAnimation(0, speed, loop = false)
            val start = node.playingAnimations.getValue(0).startTime
            node.isVisible = false
            node.onFrame(start + 12_000_000_000L)
            node.isVisible = true
            node.onFrame(start + 14_000_000_000L)
            assertEquals(if (speed > 0) 10f else 0f, appliedTime, 0.00001f)
            assertTrue(appliedTime < 10f)
            assertTrue(node.playingAnimations.isEmpty())
        }
        assertEquals(listOf(0, 0), appliedIndices)
    }

    @Test
    fun `one entry shared by two clips keeps the time of each`() {
        durations = listOf(2f, 10f)
        val node = model()
        val play = ModelNode.PlayingAnimation(startTime = 0L)
        node.playingAnimations[0] = play
        node.playingAnimations[1] = play
        for ((seconds, expected) in listOf(1L to 1f, 3L to 3f, 9L to 9f, 13L to 3f)) {
            node.onFrame(seconds * SECOND)
            assertEquals(expected, appliedTime, 0.00001f)
        }
        assertEquals(listOf(0, 1), appliedIndices.takeLast(2))
        play.speed = -1f
        node.onFrame(15 * SECOND)
        assertEquals(1f, appliedTime, 0.00001f)
    }

    @Test
    fun `a shared one-shot plays the longer clip to its end`() {
        durations = listOf(2f, 10f)
        for (speed in listOf(1f, -1f)) {
            val node = model()
            val play = ModelNode.PlayingAnimation(startTime = 0L, speed = speed, loop = false)
            node.playingAnimations[0] = play
            node.playingAnimations[1] = play
            node.onFrame(3 * SECOND)
            assertEquals(setOf(1), node.playingAnimations.keys)
            assertEquals(if (speed > 0f) 3f else 7f, appliedTime, 0.00001f)
            node.onFrame(60 * SECOND)
            assertTrue(node.playingAnimations.isEmpty())

            // Kept by the app and played back from the pose it ended on.
            play.speed = -speed
            node.playingAnimations[1] = play
            node.onFrame(61 * SECOND)
            assertEquals(if (speed > 0f) 9f else 1f, appliedTime, 0.00001f)
        }
    }

    @Test
    fun `resuming an entry shared by two models wakes both`() {
        val play = ModelNode.PlayingAnimation(startTime = 0L, speed = 0f)
        val gates = List(2) { index ->
            val scene = Scene.wrap(100L + index)
            val gate = FrameRateGate()
            SceneRenderInvalidators.register(scene, RenderInvalidator().apply { attach(gate) })
            model().apply { attachedScene = scene }.playingAnimations[0] = play
            gate.apply { shouldRender(active = false, frameTimeNanos = 0) }
        }
        assertEquals(listOf(false, false), gates.map { it.isDirty })
        play.speed = 1f
        assertEquals(listOf(true, true), gates.map { it.isDirty })
    }

    @Test
    fun `only moving clips write poses and ask for more frames`() {
        val node = model()
        node.playAnimation(0, speed = 0f)
        node.playAnimation(1, speed = -1f)
        assertTrue(node.isFrameActive)
        node.onFrame(System.nanoTime())
        assertEquals(listOf(1), appliedIndices)

        node.setAnimationSpeed(1, 0f)
        node.onFrame(System.nanoTime())
        assertEquals(1, boneUpdates)
        assertFalse(node.isFrameActive)
        assertEquals(2, node.playingAnimations.size)
    }

    private fun model() = ModelNode(
        FilamentWithoutJni.modelInstance(FilamentWithoutJni.engine()),
        autoAnimate = false
    )

    @Test
    fun `invalid play indices never reach Filament on empty or animated models`() {
        for (count in listOf(0, 2)) {
            clipCount = count
            val node = model()
            for (index in listOf(Int.MIN_VALUE, -1, count, Int.MAX_VALUE)) {
                node.playAnimation(index)
                assertTrue("count=$count index=$index", node.playingAnimations.isEmpty())
            }
            node.onFrame(System.nanoTime() + 1_000_000_000L)
        }
        assertTrue(appliedIndices.isEmpty())
    }

    @Test
    fun `invalid speed and stop indices leave playback unchanged`() {
        for (count in listOf(0, 2)) {
            clipCount = count
            val node = model()
            val invalidIndices = listOf(Int.MIN_VALUE, -1, count, Int.MAX_VALUE)
            // The public map can contain arbitrary keys. Even then an invalid argument is a no-op.
            for (index in invalidIndices) {
                node.playingAnimations[index] = ModelNode.PlayingAnimation(speed = 1f)
            }
            if (count > 0) node.playAnimation(0)
            val before = node.playingAnimations.mapValues { it.value.copy() }

            for (index in invalidIndices) {
                node.setAnimationSpeed(index, 3f)
                node.stopAnimation(index)
            }

            assertEquals(before, node.playingAnimations)
            assertTrue(appliedIndices.isEmpty())
        }
    }

    @Suppress("DEPRECATION")
    @Test
    fun `the no-argument stopAnimation clears every playing clip`() {
        val node = model()
        node.playAnimation(0, speed = 1f)
        node.playAnimation(clipCount - 1, speed = 2f)
        assertTrue(node.playingAnimations.isNotEmpty())
        node.stopAnimation()
        assertTrue(node.playingAnimations.isEmpty())
    }

    @Test
    fun `first and last valid clips still play change speed and stop`() {
        val node = model()
        node.playAnimation(0, speed = 1f)
        node.playAnimation(clipCount - 1, speed = 2f)
        node.setAnimationSpeed(0, -1f)
        assertEquals(-1f, node.playingAnimations[0]!!.speed, 0f)
        assertEquals(2f, node.playingAnimations[1]!!.speed, 0f)

        node.onFrame(System.nanoTime() + 1_000_000_000L)
        assertEquals(listOf(0, 1), appliedIndices)

        node.stopAnimation(0)
        assertFalse(node.playingAnimations.containsKey(0))
        assertTrue(node.playingAnimations.containsKey(1))
        node.stopAnimation(1)
        assertTrue(node.playingAnimations.isEmpty())
    }

    @Suppress("UnusedParameter") // Robolectric matches the shadowed signature.
    @Implements(Animator::class)
    class RecordingAnimator {
        @Implementation
        fun getAnimationCount(): Int = clipCount

        @Implementation
        fun getAnimationDuration(index: Int): Float {
            check(index in 0 until clipCount) { "invalid animation index $index reached Filament" }
            return durations[index]
        }

        @Implementation
        fun applyAnimation(index: Int, time: Float) {
            check(index in 0 until clipCount) { "invalid animation index $index reached Filament" }
            appliedIndices += index
            appliedTime = time
        }

        @Implementation fun updateBoneMatrices() { boneUpdates++ }
    }

    companion object {
        private const val SECOND = 1_000_000_000L
        var clipCount = 2
        var durations = listOf(10f, 10f)
        val appliedIndices = mutableListOf<Int>()
        var appliedTime = 0f
        var boneUpdates = 0
    }
}
