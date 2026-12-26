package io.github.sceneview.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** [PreparePlayGate]: a `play()` before `onPrepared` waits. [SpatialAudioPlayerTest] covers the player. */
class PreparePlayGateTest {

    @Test
    fun `play requested after prepared starts immediately`() {
        val gate = PreparePlayGate()
        gate.markPrepared()
        assertTrue("already prepared — play() should start now", gate.requestPlay())
    }

    @Test
    fun `play requested before prepared is deferred`() {
        val gate = PreparePlayGate()
        assertFalse("not prepared yet — play() must wait", gate.requestPlay())
        assertFalse(gate.isPrepared)
    }

    @Test
    fun `markPrepared honours a play requested earlier`() {
        val gate = PreparePlayGate()
        gate.requestPlay()
        assertTrue("a pending play() must be honoured once prepared", gate.markPrepared())
        assertTrue(gate.isPrepared)
    }

    @Test
    fun `markPrepared without a prior play request does not start playback`() {
        val gate = PreparePlayGate()
        assertFalse(gate.markPrepared())
    }

    @Test
    fun `markPrepared only honours a pending play once`() {
        val gate = PreparePlayGate()
        gate.requestPlay()
        assertTrue(gate.markPrepared())
        // A second onPrepared callback (should not happen in practice, but the gate must
        // not replay a stale request) must not re-trigger playback.
        assertFalse(gate.markPrepared())
    }

    @Test
    fun `cancelPlay clears a deferred play request`() {
        val gate = PreparePlayGate()
        gate.requestPlay()
        gate.cancelPlay()
        assertFalse(
            "pause()/stop() before prepared must cancel the deferred play",
            gate.markPrepared()
        )
    }

    @Test
    fun `cancelPlay does not affect the prepared flag`() {
        val gate = PreparePlayGate()
        gate.markPrepared()
        gate.cancelPlay()
        assertTrue(gate.isPrepared)
    }

    @Test
    fun `play requested twice before prepared still starts once prepared`() {
        val gate = PreparePlayGate()
        gate.requestPlay()
        gate.requestPlay()
        assertTrue(gate.markPrepared())
    }
}
