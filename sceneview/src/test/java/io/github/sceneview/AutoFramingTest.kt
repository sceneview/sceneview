package io.github.sceneview

import com.google.android.filament.Box
import io.github.sceneview.model.AnimationEnvelope
import io.github.sceneview.node.AnimationCompositionTracker
import io.github.sceneview.node.ModelNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoFramingTest {
    @Test
    fun `automatic mode truth table`() {
        assertEquals(FitMode.Corners, resolveAutoFitMode(0, hasStaticContent = false))
        assertEquals(FitMode.Corners, resolveAutoFitMode(0, hasStaticContent = true))
        assertEquals(FitMode.Corners, resolveAutoFitMode(1, hasStaticContent = true))
        assertEquals(FitMode.Silhouette, resolveAutoFitMode(1, hasStaticContent = false))
        assertEquals(FitMode.Silhouette, resolveAutoFitMode(3, hasStaticContent = false))
        assertEquals(
            FitMode.Corners,
            resolveAutoFitMode(
                1, hasStaticContent = false, requiresMeasuredPose = true
            )
        )
    }

    @Test
    fun `concurrent clips retain their application order for composed sampling`() {
        val tracker = AnimationCompositionTracker()

        tracker.record(linkedMapOf(
            0 to ModelNode.PlayingAnimation(),
            1 to ModelNode.PlayingAnimation(),
        ))

        assertTrue(tracker.hasRetainedComposition)
        assertEquals(listOf(0, 1), tracker.retainedClips)
    }

    @Test
    fun `a fully overridden concurrent translation does not widen the framing envelope`() {
        val playing = linkedMapOf(
            0 to ModelNode.PlayingAnimation(),
            1 to ModelNode.PlayingAnimation(),
        )
        val tracker = AnimationCompositionTracker()
        tracker.record(playing) { _, _ -> true } // Both clips write the same joint's translation.

        fun pose(x: Float) = Box(x, 0f, 0f, 0.5f, 0.5f, 0.5f)
        val translations = listOf(100f, 1f)
        val clips = autoFitClips(playing.keys, translations.size, tracker.retainedClips.singleOrNull())
        val envelope = mergeEnvelopes(clips.map {
            AnimationEnvelope(listOf(pose(0f), pose(translations[it])))
        })!!

        assertEquals(1.5f, envelope.bounds.toAabb().max.x, 0f)
        assertEquals(tracker.retainedClips, clips)
    }

    @Test
    fun `sequential clips retain a composed pose`() {
        val tracker = AnimationCompositionTracker()
        tracker.record(mapOf(0 to ModelNode.PlayingAnimation()))

        tracker.record(mapOf(1 to ModelNode.PlayingAnimation()))

        assertTrue(tracker.hasRetainedComposition)
        assertEquals(1, tracker.lastAppliedClip)
    }

    @Test
    fun `a clip replacing every earlier channel drops the stale composition`() {
        val tracker = AnimationCompositionTracker()
        tracker.record(mapOf(0 to ModelNode.PlayingAnimation()))

        tracker.record(mapOf(1 to ModelNode.PlayingAnimation())) { covering, covered ->
            covering == 1 && covered == 0
        }

        assertTrue(!tracker.hasRetainedComposition)
        assertEquals(listOf(1), tracker.retainedClips)
        assertEquals(1, tracker.lastAppliedClip)
    }

    @Test
    fun `animation envelopes require every owned renderable to be visible`() {
        assertTrue(qualifiesForAnimationEnvelope(listOf(true, true)))
        assertTrue(!qualifiesForAnimationEnvelope(listOf(true, false)))
        assertTrue(!qualifiesForAnimationEnvelope(listOf(false, false)))
        assertTrue(!qualifiesForAnimationEnvelope(emptyList()))
    }

    @Test
    fun `playing clips win are validated and capped by playback precedence`() {
        assertEquals(listOf(4, 2, 1), autoFitClips(listOf(4, 2, 9, -1, 1), 5))
        assertEquals((4 until 12).toList(), autoFitClips(emptyList(), 12))
        assertEquals(listOf(2, 1), autoFitClips(listOf(2, 1), 5, max = 2))
        assertTrue(autoFitClips(emptyList(), 0).isEmpty())
        assertTrue(autoFitClips(listOf(0), 0).isEmpty())
    }

    @Test
    fun `clip cap keeps the last applied pose controller`() {
        val clips = autoFitClips(emptyList(), animationCount = 9, retainedClip = 0)

        assertEquals(MAX_AUTO_FIT_CLIPS, clips.size)
        assertEquals((2..8).toList() + 0, clips)
        assertTrue(clips.contains(0))
    }

    @Test
    fun `paused selection keeps the clip that last wrote the displayed pose`() {
        val clips = autoFitClips(
            playing = emptyList(),
            animationCount = 2,
            retainedClip = 0,
            playbackPresent = true,
        )

        assertEquals(listOf(0), clips)
        assertTrue(
            AutoFramingPlayback(1, clips = emptyList(), pausedClips = listOf(1), retainedClip = 0) !=
                AutoFramingPlayback(1, clips = listOf(1), retainedClip = 1)
        )
    }

    @Test
    fun `merged envelopes keep poses separate`() {
        val rest = Box(0f, 0f, 0f, 0.1f, 0.2f, 0.1f)
        val left = Box(-1f, 0.2f, 0.1f, 0.35f, 1.2f, 0.4f)
        val right = Box(1f, -0.1f, -0.2f, 0.45f, 0.9f, 0.5f)
        val merged = mergeEnvelopes(
            listOf(AnimationEnvelope(listOf(rest, left)), AnimationEnvelope(listOf(rest, right)))
        )!!
        assertEquals(3, merged.poses.size) // One rest pose, plus both sampled poses.
    }
}
