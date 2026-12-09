package io.github.sceneview.audio

import android.content.res.AssetFileDescriptor
import android.media.MediaPlayer
import android.os.Looper
import android.os.ParcelFileDescriptor
import io.github.sceneview.math.Position
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.ShadowMediaPlayer.MediaInfo

/**
 * [SpatialAudioPlayer] against Robolectric's `MediaPlayer` shadow: what the native player is
 * told between `prepareAsync()` and `start()`. The pure-JVM engine and pan maths stay in
 * [SpatialAudioNodeTest].
 */
@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
class SpatialAudioPlayerTest {

    @Before
    fun setUp() {
        ShadowMediaPlayer.setMediaInfoProvider { MediaInfo(MEDIA_DURATION_MS, 0) }
    }

    @After
    fun tearDown() {
        SpatialAudioEngine.resetForTest()
        ShadowMediaPlayer.resetStaticState()
    }

    @Test
    fun `a source started before it is prepared plays at its spatial gain without a new listener pose`() {
        val listener = Position(x = 0f)
        val right = Position(x = 1f)
        SpatialAudioEngine.setListenerPose(listener, Position(z = -1f), right)
        val falloff = AudioFalloff.Inverse()
        val sourcePosition = Position(x = 3f)
        val player = player(falloff, volume = 0.8f)
        player.sourcePosition = sourcePosition

        // What `SpatialAudioNode` does with `autoPlay = true`.
        SpatialAudioEngine.register(player)
        player.play()
        val native = shadowOf(nativePlayer(player))
        assertFalse("start() waits for onPrepared", native.isReallyPlaying)

        // onPrepared fires; nothing publishes a listener pose afterwards.
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(native.isReallyPlaying)
        assertTrue(player.isPlayingState.value)
        val gain = 0.8f * AudioFalloff.gainFor(falloff, distance3(sourcePosition, listener))
        val (panLeft, panRight) = panLR(sourcePosition, listener, right)
        assertTrue("the source is audible", gain * panRight > 0.1f)
        assertEquals(gain * panLeft, native.leftVolume, 1e-4f)
        assertEquals(gain * panRight, native.rightVolume, 1e-4f)

        player.destroy()
    }

    @Test
    fun `a source prepared before any play request stays stopped`() {
        val player = player(AudioFalloff.Inverse(), volume = 1f)
        SpatialAudioEngine.register(player)

        shadowOf(Looper.getMainLooper()).idle()

        assertFalse(shadowOf(nativePlayer(player)).isReallyPlaying)
        assertFalse(player.isPlayingState.value)

        player.destroy()
    }

    private fun player(falloff: AudioFalloff, volume: Float): SpatialAudioPlayer {
        val file = File.createTempFile("sceneview-spatial-audio", ".wav").apply {
            writeBytes(ByteArray(8))
            deleteOnExit()
        }
        return SpatialAudioPlayer(
            source = AudioSource(RuntimeEnvironment.getApplication(), "audio/test.wav", MEDIA_DURATION_MS.toLong()),
            initialFalloff = falloff,
            initialLoop = false,
            initialVolume = volume,
            initialPitch = 1f,
            openFd = {
                AssetFileDescriptor(
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY),
                    0,
                    file.length(),
                )
            },
        )
    }

    /** The player's private `MediaPlayer`, which nothing exposes: its shadow is the witness. */
    private fun nativePlayer(player: SpatialAudioPlayer): MediaPlayer {
        val field = SpatialAudioPlayer::class.java.getDeclaredField("mediaPlayer")
        field.isAccessible = true
        return requireNotNull(field.get(player) as MediaPlayer?) { "MediaPlayer was not created" }
    }

    private companion object {
        const val MEDIA_DURATION_MS = 1_000
    }
}
