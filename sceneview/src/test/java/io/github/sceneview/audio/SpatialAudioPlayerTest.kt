package io.github.sceneview.audio

import android.content.Context
import android.content.Intent
import android.content.res.AssetFileDescriptor
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.mutableStateListOf
import dev.romainguy.kotlin.math.distance
import io.github.sceneview.SceneScope
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.ModelNodeAfterDestroyTest.Companion.allocateWithoutJni
import io.github.sceneview.testing.HeadlessComposition
import java.io.File
import java.time.Duration
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.ShadowMediaPlayer.MediaInfo
import org.robolectric.shadows.ShadowMediaPlayer.State

/**
 * [SpatialAudioPlayer] against Robolectric's `MediaPlayer` shadow: what the native player is
 * told between `prepareAsync()` and `start()`. The pure-JVM engine and pan maths stay in
 * [SpatialAudioNodeTest].
 */
@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = [34], shadows = [SpatialAudioPlayerTest.SpeedStartingPlayer::class])
class SpatialAudioPlayerTest {
    private val engine = SpatialAudioEngine()

    /** Robolectric's stock shadow does not implement the implicit start in setPlaybackParams. */
    @Implements(MediaPlayer::class)
    class SpeedStartingPlayer : ShadowMediaPlayer() {
        val speedChanges = mutableListOf<Float>()
        val speedsAtStart = mutableListOf<Float?>()
        var reportedPlaying: Boolean? = null
        var beforeNextStart: (() -> Unit)? = null
        var gainAtSpeedChange = 0f to 0f
            private set

        @Implementation
        protected override fun isPlaying(): Boolean = reportedPlaying ?: super.isPlaying()

        @Implementation
        protected override fun start() {
            speedsAtStart += speedChanges.lastOrNull()
            beforeNextStart?.invoke()
            beforeNextStart = null
            super.start()
        }

        @Implementation
        protected fun getPlaybackParams(): PlaybackParams = PlaybackParams().allowDefaults()

        @Implementation
        protected fun setPlaybackParams(params: PlaybackParams) {
            gainAtSpeedChange = leftVolume to rightVolume
            speedChanges += params.speed
            if (params.speed != 0f && state in setOf(State.PREPARED, State.PAUSED, State.PLAYBACK_COMPLETED)) {
                super.start()
            }
        }
    }

    @Before
    fun setUp() {
        ShadowMediaPlayer.setMediaInfoProvider { MediaInfo(MEDIA_DURATION_MS, 0) }
    }

    @After
    fun tearDown() {
        players.forEach { it.destroy() }
        ShadowMediaPlayer.resetStaticState()
    }

    private val app get() = RuntimeEnvironment.getApplication()
    private val audio get() = shadowOf(app.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
    private val focus get() = checkNotNull(audio.lastAudioFocusRequest) { "never asked for the focus" }.listener
    private val unplugged = Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
    private val listensForUnplug
        get() = shadowOf(app).registeredReceivers.any { it.intentFilter.hasAction(unplugged.action) }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun isHeard(player: SpatialAudioPlayer) = shadowOf(nativePlayer(player)).isReallyPlaying

    @Test
    fun `a pending play waits for start even if preparation finishes off screen`() {
        val bell = player()
        bell.play()
        bell.setStarted(false)
        idle()
        assertFalse(isHeard(bell))
        bell.setStarted(true)
        assertTrue(isHeard(bell))
        bell.setStarted(false)
        assertFalse(isHeard(bell))
        bell.pause()
        bell.setStarted(true)
        assertFalse(isHeard(bell))
        bell.setStarted(false)
        bell.play()
        assertFalse(isHeard(bell))
        bell.stop()
        bell.setStarted(true)
        assertFalse(isHeard(bell))
    }

    @Test
    fun `a late focus gain cannot start a background sound or replay a finished clip`() {
        val voice = player(handleAudioFocus = true)
        voice.play()
        idle()
        val previous = focus
        previous.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        voice.setStarted(false)
        assertSame(previous, audio.lastAbandonedAudioFocusListener)
        previous.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertFalse(isHeard(voice))
        voice.setStarted(true)
        assertTrue(isHeard(voice))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(MEDIA_DURATION_MS.toLong()))
        voice.setStarted(false)
        voice.setStarted(true)
        assertFalse(isHeard(voice))
    }

    @Test
    fun `by default a sound plays over the music and goes on without headphones`() {
        val bell = player()
        bell.play()
        idle()
        assertNull(audio.lastAudioFocusRequest)
        app.sendBroadcast(unplugged)
        idle()
        assertTrue(isHeard(bell))
    }

    @Test
    @Config(sdk = [24, 26, 36])
    fun `two scenes share one request from the first sound to the last`() {
        val music = player(handleAudioFocus = true)
        val voice = player(handleAudioFocus = true)
        music.play()
        assertNull("no request before the clip can start", audio.lastAudioFocusRequest)
        idle()
        val request = audio.lastAudioFocusRequest
        assertEquals(AudioManager.AUDIOFOCUS_GAIN, request.durationHint)
        voice.play()
        assertSame(request, audio.lastAudioFocusRequest)
        assertTrue(listensForUnplug)

        music.destroy()
        assertNull(audio.lastAbandonedAudioFocusListener)
        assertTrue(isHeard(voice))
        voice.pause()
        assertSame(request.listener, audio.lastAbandonedAudioFocusListener)
        assertFalse(listensForUnplug)
    }

    @Test
    fun `a call pauses every sound and only those still wanted play after it`() {
        val (music, stopped, left, late) = List(4) { player(handleAudioFocus = true) }
        listOf(music, stopped, left).forEach { it.play() }
        idle()
        focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertFalse(isHeard(music))
        assertFalse(music.isPlaying.value)

        stopped.stop()
        left.destroy() // The scene it was in closes during the call.
        late.play()
        assertFalse(isHeard(late))
        assertNull(audio.lastAbandonedAudioFocusListener)
        focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertTrue(isHeard(music))
        assertTrue(isHeard(late))
        assertFalse(isHeard(stopped))
    }

    @Test
    fun `a scene opened during a call is silent until the call ends`() {
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_DELAYED)
        val voice = player(handleAudioFocus = true)
        voice.play()
        idle()
        // A speed starts a prepared player, and a native pause() breaks one that never started.
        voice.setPitch(1.5f)
        voice.pause()
        assertSame(focus, audio.lastAbandonedAudioFocusListener)
        voice.play()
        assertFalse(isHeard(voice))
        focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertTrue(isHeard(voice))
        assertEquals(listOf(1.5f), (shadowOf(nativePlayer(voice)) as SpeedStartingPlayer).speedChanges)
    }

    @Test
    @Config(sdk = [24, 36])
    fun `a refused sound stays silent and can be played again`() {
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        val voice = player(handleAudioFocus = true)
        voice.play()
        idle()
        assertFalse(isHeard(voice))
        assertFalse(listensForUnplug)
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        voice.play()
        assertTrue(isHeard(voice))
    }

    @Test
    fun `music started elsewhere and unplugged headphones pause until the next play`() {
        val music = player(handleAudioFocus = true)
        music.play()
        idle()
        val first = focus
        first.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        assertFalse(isHeard(music))
        assertSame(first, audio.lastAbandonedAudioFocusListener)

        music.play()
        first.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        assertTrue("a late callback of the first request", isHeard(music))
        app.sendBroadcast(unplugged)
        idle()
        assertFalse(isHeard(music))

        music.play()
        val last = focus
        last.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        app.sendBroadcast(unplugged)
        idle()
        last.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertFalse("unplugged during a call", isHeard(music))
    }

    @Test
    fun `a clip gives the focus back when it ends and when it fails`() {
        val voice = player(handleAudioFocus = true)
        voice.play()
        idle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(MEDIA_DURATION_MS.toLong()))
        assertSame(focus, audio.lastAbandonedAudioFocusListener)
        voice.play()
        shadowOf(nativePlayer(voice)).invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, 0)
        assertSame(focus, audio.lastAbandonedAudioFocusListener)
    }

    @Test
    fun `a source started before it is prepared plays at its spatial gain without a new listener pose`() {
        val listener = Position(x = 0f)
        val right = Position(x = 1f)
        engine.setListenerPose(listener, right)
        val falloff = AudioFalloff.Inverse()
        val sourcePosition = Position(x = 3f)
        val player = player(falloff, volume = 0.8f)
        player.sourcePosition = sourcePosition

        // What `SpatialAudioNode` does with `autoPlay = true`.
        engine.register(player)
        player.play()
        val mp = nativePlayer(player)
        val native = shadowOf(mp) as SpeedStartingPlayer
        // Distinguish the prepare-time gain refresh from the earlier registration update.
        mp.setVolume(0f, 0f)
        assertFalse("start() waits for onPrepared", native.isReallyPlaying)

        // onPrepared fires; nothing publishes a listener pose afterwards.
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(native.isReallyPlaying)
        assertTrue(player.isPlaying.value)
        val gain = 0.8f * AudioFalloff.gainFor(falloff, distance(sourcePosition, listener))
        val (panLeft, panRight) = panLR(sourcePosition, listener, right)
        assertTrue("the source is audible", gain * panRight > 0.1f)
        assertEquals(gain * panLeft, native.gainAtSpeedChange.first, 1e-4f)
        assertEquals(gain * panRight, native.gainAtSpeedChange.second, 1e-4f)
        assertEquals(gain * panLeft, native.leftVolume, 1e-4f)
        assertEquals(gain * panRight, native.rightVolume, 1e-4f)

        player.destroy()
    }

    @Test
    fun `a source prepared before any play request stays stopped`() {
        val player = player(AudioFalloff.Inverse(), volume = 1f)
        engine.register(player)

        shadowOf(Looper.getMainLooper()).idle()

        assertFalse(shadowOf(nativePlayer(player)).isReallyPlaying)
        assertFalse(player.isPlaying.value)

        player.destroy()
    }

    @Test
    fun `live pitch updates work while isPlaying still reports false after play`() {
        val player = player(AudioFalloff.Inverse(), volume = 1f)
        val mp = nativePlayer(player)
        val native = shadowOf(mp) as SpeedStartingPlayer
        shadowOf(Looper.getMainLooper()).idle()
        native.reportedPlaying = false

        player.play()
        assertTrue(native.isReallyPlaying)
        assertFalse(mp.isPlaying)
        assertTrue(player.isPlaying.value)
        player.setPitch(1.25f)
        native.reportedPlaying = null
        player.setPitch(1.5f)
        assertEquals(listOf(1f, 1.25f, 1.5f), native.speedChanges)

        // A second play during the same clip still accepts its eventual completion.
        player.play()
        Handler(Looper.getMainLooper()).post { native.invokeCompletionListener() }
        shadowOf(Looper.getMainLooper()).idle()
        player.setPitch(0.75f)
        assertFalse(player.isPlaying.value)
        assertEquals(State.PLAYBACK_COMPLETED, native.state)
        assertEquals(listOf(1f, 1.25f, 1.5f), native.speedChanges)
        player.destroy()
    }

    @Test
    fun `resume applies the deferred pitch then starts even while isPlaying still reports true`() {
        val player = player(AudioFalloff.Inverse(), volume = 1f)
        val mp = nativePlayer(player)
        val native = shadowOf(mp) as SpeedStartingPlayer
        shadowOf(Looper.getMainLooper()).idle()
        player.play()
        player.pause()
        native.reportedPlaying = true
        assertTrue(mp.isPlaying)
        player.setPitch(0.75f)
        assertFalse(native.isReallyPlaying)

        player.play()
        assertEquals(listOf(1f, 0.75f), native.speedsAtStart)
        assertTrue(native.isReallyPlaying)
        assertTrue(player.isPlaying.value)
        player.destroy()
    }

    @Test
    fun `a completion already queued when play replays the clip cannot cancel the replay`() {
        val player = player(AudioFalloff.Inverse(), volume = 1f)
        val mp = nativePlayer(player)
        val native = shadowOf(mp) as SpeedStartingPlayer
        val main = Looper.getMainLooper()
        player.play()
        shadowOf(main).idle()

        // Finish on the native side. Android looks up the listener when it delivers the
        // event on the main looper, even if another play() ran in the meantime.
        queueNativeCompletion(mp)
        player.play()
        assertTrue(native.isReallyPlaying)
        shadowOf(main).idle()
        assertTrue(player.isPlaying.value)

        player.stop()
        assertEquals(State.PAUSED, native.state)
        assertFalse(native.isReallyPlaying)
        assertFalse(player.isPlaying.value)
        player.destroy()
    }

    @Test
    fun `a completion queued inside the next start leaves the replay playing and pausable`() {
        val player = player(AudioFalloff.Inverse(), volume = 1f)
        val native = replayAsPreviousClipEnds(player)
        assertTrue(native.isReallyPlaying)
        assertTrue(player.isPlaying.value)
        player.setPitch(1.25f)
        assertEquals(1.25f, native.speedChanges.last(), 0f)

        player.pause()
        assertEquals(State.PAUSED, native.state)
        assertFalse(native.isReallyPlaying)
        player.destroy()
    }

    @Test
    fun `stop still pauses the replay if isPlaying lags during the old completion`() {
        val player = player(AudioFalloff.Inverse(), volume = 1f)
        val native = replayAsPreviousClipEnds(player, reportedPlayingOnDelivery = false)
        val main = shadowOf(Looper.getMainLooper())
        main.idleFor(Duration.ofMillis(100))
        assertTrue(native.isReallyPlaying)
        assertTrue(native.currentPositionRaw > 0)

        player.stop()
        main.idle()
        assertEquals(State.PAUSED, native.state)
        assertFalse(native.isReallyPlaying)
        assertEquals(0, native.currentPositionRaw)
        player.destroy()
    }

    @Test
    fun `a live pitch change reaches a replay that was still starting at completion delivery`() {
        val player = player(AudioFalloff.Inverse(), volume = 1f)
        val native = replayAsPreviousClipEnds(player, reportedPlayingOnDelivery = false)

        native.reportedPlaying = null
        player.setPitch(1.25f)
        assertTrue(player.isPlaying.value)
        assertEquals(1.25f, native.speedChanges.last(), 0f)
        player.destroy()
    }

    private fun replayAsPreviousClipEnds(
        player: SpatialAudioPlayer,
        reportedPlayingOnDelivery: Boolean? = null,
    ): SpeedStartingPlayer {
        val mp = nativePlayer(player)
        val native = shadowOf(mp) as SpeedStartingPlayer
        val main = shadowOf(Looper.getMainLooper())
        player.play()
        main.idle()
        // The old clip ends inside the second play(), just before the native restart.
        // Deliver only the notification after start() has returned.
        native.beforeNextStart = { queueNativeCompletion(mp) }
        player.play()
        native.reportedPlaying = reportedPlayingOnDelivery
        main.idle()
        return native
    }

    private fun queueNativeCompletion(mp: MediaPlayer) {
        val native = shadowOf(mp)
        native.doStop()
        native.state = State.PLAYBACK_COMPLETED
        Handler(Looper.getMainLooper()).post { native.onCompletionListener.onCompletion(mp) }
    }

    @Test
    fun `a cancelled or paused clip applies its latest speed only when played again`() {
        val player = player(AudioFalloff.Inverse(), volume = 0.8f)
        val native = shadowOf(nativePlayer(player)) as SpeedStartingPlayer
        player.play()
        player.setPitch(1.25f)
        player.stop()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(native.speedChanges.isEmpty())
        assertFalse(native.isReallyPlaying)

        player.play()
        player.setPitch(1.5f)
        player.pause()
        player.setPitch(0.75f)
        assertEquals(listOf(1.25f, 1.5f), native.speedChanges)
        assertFalse(native.isReallyPlaying)

        player.play()
        assertEquals(listOf(1.25f, 1.5f, 0.75f), native.speedChanges)
        assertTrue(native.isReallyPlaying)
        player.destroy()
    }

    @Test
    fun `seeking without duration metadata passes the requested position to the player`() {
        val player = player(AudioFalloff.Inverse(), volume = 1f, durationMs = 0)
        val looper = shadowOf(Looper.getMainLooper())
        looper.idle()
        player.seekTo(500L)
        looper.idleFor(Duration.ofMillis(100))
        assertEquals(500, nativePlayer(player).currentPosition)
        player.destroy()
    }

    @Test
    @Config(instrumentedPackages = ["com.google.android.filament"], shadows = [AudioSourceTest.AudioAssets::class])
    fun `a player is released if composition fails before effects are installed`() = runTest {
        val scope = SceneScope(
            FilamentWithoutJni.engine(), allocateWithoutJni(ModelLoader::class.java),
            allocateWithoutJni(MaterialLoader::class.java), allocateWithoutJni(EnvironmentLoader::class.java),
            mutableStateListOf()
        )
        val source = AudioSource(RuntimeEnvironment.getApplication(), "test.wav", 1000)
        lateinit var native: ShadowMediaPlayer
        ShadowMediaPlayer.setCreateListener { _, shadow -> native = shadow }
        val abandoned = IllegalStateException("abandoned")
        val failure = runCatching {
            HeadlessComposition(this) {
                scope.SpatialAudioNode(source) { throw abandoned }
            }
        }.exceptionOrNull()
        assertEquals(abandoned, failure)
        assertEquals(State.END, native.state)
    }

    private val players = mutableListOf<SpatialAudioPlayer>()

    private fun player(
        falloff: AudioFalloff = AudioFalloff.Inverse(),
        volume: Float = 1f,
        durationMs: Long = MEDIA_DURATION_MS.toLong(),
        handleAudioFocus: Boolean = false,
    ): SpatialAudioPlayer {
        val file = File.createTempFile("sceneview-spatial-audio", ".wav").apply {
            writeBytes(ByteArray(8))
            deleteOnExit()
        }
        return SpatialAudioPlayer(
            source = AudioSource(RuntimeEnvironment.getApplication(), "audio/test.wav", durationMs),
            audio = engine,
            initialFalloff = falloff,
            initialLoop = false,
            initialVolume = volume,
            initialPitch = 1f,
            handleAudioFocus = handleAudioFocus,
            openFd = {
                AssetFileDescriptor(
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY),
                    0,
                    file.length(),
                )
            },
        ).also { players += it }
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
