package io.github.sceneview.audio

import io.github.sceneview.math.Position
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [SpatialAudioEngine], [panLR] and [rightFromForwardUp], with a fake [AudioListenerTarget] that records the
 * poses it receives. [SpatialAudioPlayerTest] covers the `MediaPlayer` side.
 */
class SpatialAudioNodeTest {
    private val engine = SpatialAudioEngine()

    @After fun reset() = SpatialAudioEngine.resetManualPoseForTest()

    @Test fun onlyOneSourceSignaturePerAudioComposable() {
        val methods = Class.forName("io.github.sceneview.audio.SpatialAudioNodeKt").declaredMethods
        val nodes = methods.filter { it.name == "SpatialAudioNode" }
        assertEquals("keep both previous JVM descriptors", 2, nodes.count { it.isSynthetic })
        assertEquals(1, nodes.count { !it.isSynthetic })
        assertEquals(1, methods.count { it.name == "AudioListener" })
    }

    // ── panLR ─────────────────────────────────────────────────────────────────────────

    @Test fun panLRCenteredWhenSourceOnListener() {
        val listener = Position(x = 0f)
        val right = Position(x = 1f)
        val (l, r) = panLR(listener, listener, right)
        // Both channels equal energy.
        assertEquals(l, r, 1e-4f)
    }

    @Test fun panLRFullRightWhenSourceIsOnRightAxis() {
        val listener = Position(x = 0f)
        val right = Position(x = 1f)
        val source = Position(x = 5f)  // along +x, fully right
        val (l, r) = panLR(source, listener, right)
        // Right channel dominates.
        assertTrue("right > left when source is on right", r > l)
        // Equal-power: l^2 + r^2 ≈ 1
        assertEquals(1f, l * l + r * r, 1e-3f)
    }

    @Test fun panLRFullLeftWhenSourceIsOnLeftAxis() {
        val listener = Position(x = 0f)
        val right = Position(x = 1f)
        val source = Position(x = -5f)  // along -x, fully left
        val (l, r) = panLR(source, listener, right)
        assertTrue("left > right when source is on left", l > r)
        assertEquals(1f, l * l + r * r, 1e-3f)
    }

    // ── rightFromForwardUp ────────────────────────────────────────────────────────────

    @Test fun rightFromForwardUpStandardCameraBasis() {
        // Camera looking down -Z with +Y up → right = +X.
        val right = rightFromForwardUp(Position(z = -1f), Position(y = 1f))
        assertEquals(1f, right.x, 1e-4f)
        assertEquals(0f, right.y, 1e-4f)
        assertEquals(0f, right.z, 1e-4f)
    }

    @Test fun rightFromForwardUpToleratesParallelInput() {
        // forward parallel to up → degenerate cross product → safe +X fallback.
        val right = rightFromForwardUp(Position(y = 1f), Position(y = 2f))
        assertEquals(1f, right.x, 1e-4f)
        assertEquals(0f, right.y, 1e-4f)
        assertEquals(0f, right.z, 1e-4f)
    }

    @Test fun setListenerPoseDerivesRightFromForwardAndUp() {
        // setSpatialAudioListenerPose takes (position, forward, up); the engine must end
        // up with a right vector derived via forward × up.
        val recorder = RecordingTarget()
        engine.register(recorder)
        setSpatialAudioListenerPose(
            position = Position(x = 0f),
            forward = Position(x = 2f),
            up = Position(y = 1f),
        )
        engine.unregister(recorder)
        val right = recorder.lastRight!!
        assertEquals(0f, right.x, 1e-4f)
        assertEquals(0f, right.y, 1e-4f)
        assertEquals(1f, right.z, 1e-4f)
    }

    // ── SpatialAudioEngine lifecycle ──────────────────────────────────────────────────

    @Test fun registerPushesCurrentListenerImmediately() {
        engine.setListenerPose(
            position = Position(x = 7f),
            right = Position(x = 1f),
        )
        val recorder = RecordingTarget()
        engine.register(recorder)
        // Registering must push the *current* pose so the player isn't at full volume
        // for its first frame.
        assertEquals(1, recorder.updateCount)
        assertEquals(7f, recorder.lastPosition!!.x, 1e-4f)
        engine.unregister(recorder)
    }

    @Test fun setListenerPoseUpdatesEveryRegisteredPlayer() {
        val a = RecordingTarget()
        val b = RecordingTarget()
        engine.register(a)
        engine.register(b)
        engine.setListenerPose(
            position = Position(x = 3f),
            right = Position(x = 1f),
        )
        assertEquals(3f, a.lastPosition!!.x, 1e-4f)
        assertEquals(3f, b.lastPosition!!.x, 1e-4f)
        engine.unregister(a)
        engine.unregister(b)
    }

    @Test fun refreshPlayerUpdatesOnlyThatPlayer() {
        val a = RecordingTarget()
        val b = RecordingTarget()
        engine.register(a)
        engine.register(b)
        val baseB = b.updateCount
        engine.refreshPlayer(a)
        // b must NOT be touched — a single source moving only refreshes itself.
        assertEquals("refreshPlayer leaves other players untouched", baseB, b.updateCount)
        engine.unregister(a)
        engine.unregister(b)
    }

    @Test fun unregisterRemovesPlayerFromRegistry() {
        val a = RecordingTarget()
        val b = RecordingTarget()
        engine.register(a)
        engine.register(b)
        assertEquals(2, engine.registeredPlayerCount)
        engine.unregister(a)
        assertEquals(1, engine.registeredPlayerCount)
        val baseA = a.updateCount
        engine.setListenerPose(position = Position(x = 3f), right = Position(x = 1f))
        assertEquals("unregistered player no longer refreshed", baseA, a.updateCount)
        engine.unregister(b)
    }

    @Test fun registerIsIdempotent() {
        val a = RecordingTarget()
        engine.register(a)
        engine.register(a)
        assertEquals("double register adds the player once", 1, engine.registeredPlayerCount)
        engine.unregister(a)
    }

    /** Records the listener poses pushed by the engine — a JNI-free [AudioListenerTarget]. */
    private class RecordingTarget : AudioListenerTarget {
        var updateCount = 0
        var lastPosition: Position? = null
        var lastRight: Position? = null

        override fun updateFromListener(
            listenerPosition: Position,
            listenerRight: Position
        ) {
            updateCount++
            lastPosition = listenerPosition
            lastRight = listenerRight
        }
    }
}
