package io.github.sceneview.audio

import android.content.Context
import android.content.Intent
import android.content.res.AssetFileDescriptor
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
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
        SpatialAudioEngine.resetForTest()
        ShadowMediaPlayer.resetStaticState()
    }

    private val app get() = RuntimeEnvironment.getApplication()
    private val audio get() = shadowOf(app.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
    private val focus get() = checkNotNull(audio.lastAudioFocusRequest) { "Playback never requested focus" }
    private val noisy = Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
    private val receivers get() = shadowOf(app).getReceiversForIntent(noisy)

    private fun assertReleased(listener: AudioManager.OnAudioFocusChangeListener = focus.listener) {
        assertSame(listener, audio.lastAbandonedAudioFocusListener)
        assertTrue(receivers.isEmpty())
    }

    @Test
    @Config(sdk = [24, 26, 36])
    fun `one request from the first prepared start to the last player leaving`() {
        val first = player()
        val second = player()
        first.play()
        assertNull(audio.lastAudioFocusRequest)
        shadowOf(Looper.getMainLooper()).idle()

        val request = focus
        assertEquals(AudioManager.AUDIOFOCUS_GAIN, request.durationHint)
        assertEquals(AudioManager.STREAM_MUSIC, request.streamType)
        if (Build.VERSION.SDK_INT >= 26) {
            assertEquals(shadowOf(nativePlayer(first)).audioAttributes, request.audioFocusRequest.audioAttributes)
        }
        first.play()
        second.play()
        assertSame(request, focus)
        assertEquals(1, receivers.size)
        first.pause()
        assertNull(audio.lastAbandonedAudioFocusListener)
        second.destroy()
        assertReleased(request.listener)
        if (Build.VERSION.SDK_INT >= 26) {
            assertSame(request.audioFocusRequest, audio.lastAbandonedAudioFocusRequest)
        }
        first.destroy()
    }

    @Test
    fun `denied focus prevents even the implicit start at pitch change and play can retry`() {
        val player = player()
        val native = shadowOf(nativePlayer(player)) as SpeedStartingPlayer
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        player.play()
        shadowOf(Looper.getMainLooper()).idle()
        player.setPitch(1.5f)
        assertTrue(native.speedChanges.isEmpty())
        assertFalse(native.isReallyPlaying)
        assertFalse(player.isPlaying.value)
        assertReleased()

        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        player.play()
        assertEquals(listOf(1.5f), native.speedChanges)
        assertTrue(native.isReallyPlaying)
        player.destroy()
    }

    @Test
    fun `a failed start silences the implicit start and gives back focus`() {
        val player = player()
        val native = shadowOf(nativePlayer(player)) as SpeedStartingPlayer
        native.beforeNextStart = { error("start failed") }
        player.play()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(native.isReallyPlaying)
        assertFalse(player.isPlaying.value)
        assertReleased()
        player.destroy()
    }

    @Test
    fun `only interrupted sounds resume and permanent loss cancels a pending resume`() {
        val bell = player()
        val stopped = player()
        val idle = player()
        bell.play()
        stopped.play()
        shadowOf(Looper.getMainLooper()).idle()
        val listener = focus.listener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        bell.setPitch(0.75f)
        idle.play()
        assertFalse(idle.isPlaying.value)
        assertFalse(bell.isPlaying.value)
        assertFalse(shadowOf(nativePlayer(bell)).isReallyPlaying)
        stopped.stop()
        assertNull(audio.lastAbandonedAudioFocusListener)
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertTrue(shadowOf(nativePlayer(bell)).isReallyPlaying)
        assertFalse(stopped.isPlaying.value)
        assertFalse(idle.isPlaying.value)

        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertFalse(bell.isPlaying.value)
        assertReleased(listener)
        bell.play()
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        assertTrue("a callback from the previous request is stale", bell.isPlaying.value)
        focus.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        assertFalse(shadowOf(nativePlayer(bell)).isReallyPlaying)
        assertReleased()
        bell.destroy()
        stopped.destroy()
        idle.destroy()
    }

    @Test
    fun `ducking scales both channels as the source moves and a second sound starts`() {
        val first = player(volume = 0.8f)
        val second = player()
        val native = shadowOf(nativePlayer(first))
        first.play()
        shadowOf(Looper.getMainLooper()).idle()
        val listener = focus.listener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        assertEquals(0.08f, native.leftVolume, 1e-4f)
        first.sourcePosition = Position(x = 2f)
        first.setBaseVolume(0.6f)
        assertEquals(0f, native.leftVolume, 1e-4f)
        assertEquals(0.06f, native.rightVolume, 1e-4f)
        second.play()
        val other = shadowOf(nativePlayer(second)) as SpeedStartingPlayer
        assertEquals(0.1f, other.gainAtSpeedChange.first, 1e-4f)
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertEquals(0.3f, native.rightVolume, 1e-4f)
        assertEquals(0.5f, other.leftVolume, 1e-4f)
        first.destroy()
        second.destroy()
    }

    @Test
    fun `unplugging during a call cancels the resume and unregisters the receiver`() {
        val player = player()
        player.play()
        shadowOf(Looper.getMainLooper()).idle()
        val listener = focus.listener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        app.sendBroadcast(noisy)
        shadowOf(Looper.getMainLooper()).idle()
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertFalse(player.isPlaying.value)
        assertReleased(listener)
        player.destroy()
    }

    @Test
    fun `unplugging pauses a playing loop and cancels a second sound awaiting preparation`() {
        val loop = player()
        loop.setLoop(true)
        loop.play()
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        val pending = player()
        SpatialAudioEngine.register(pending)
        pending.play()
        receivers.single().onReceive(app, noisy)
        main.idle()
        assertFalse(shadowOf(nativePlayer(loop)).isReallyPlaying)
        assertFalse(shadowOf(nativePlayer(pending)).isReallyPlaying)
        assertReleased()
        loop.destroy()
        pending.destroy()
    }

    @Test
    fun `completion and error each give back focus without waiting for disposal`() {
        val player = player()
        player.play()
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        val first = focus.listener
        main.idleFor(Duration.ofMillis(MEDIA_DURATION_MS.toLong()))
        assertReleased(first)
        player.play()
        val second = focus.listener
        shadowOf(nativePlayer(player)).invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, 0)
        assertReleased(second)
        player.destroy()
    }

    @Test
    @Config(instrumentedPackages = ["com.google.android.filament"], shadows = [AudioSourceTest.AudioAssets::class])
    fun `an ambience shares the unplug receiver but never takes or keeps focus`() = runTest {
        val source = AudioSource(app, "test.wav", 1000)
        val scene = sceneScope()
        lateinit var ambience: AudioController
        val composition = HeadlessComposition(this) {
            scene.SpatialAudioNode(source, mixWithOthers = true, apply = { ambience = this })
        }
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        assertTrue(ambience.isPlaying.value)
        assertNull(audio.lastAudioFocusRequest)
        val bell = player()
        bell.play()
        main.idle()
        val request = focus
        bell.pause()
        assertSame(request.listener, audio.lastAbandonedAudioFocusListener)
        assertTrue(ambience.isPlaying.value)
        assertEquals(1, receivers.size)
        app.sendBroadcast(noisy)
        main.idle()
        assertFalse(ambience.isPlaying.value)
        assertTrue(receivers.isEmpty())
        bell.destroy()
        composition.dispose()
    }

    @Test
    fun `a source started before it is prepared plays at its spatial gain without a new listener pose`() {
        val listener = Position(x = 0f)
        val right = Position(x = 1f)
        SpatialAudioEngine.setListenerPose(listener, right)
        val falloff = AudioFalloff.Inverse()
        val sourcePosition = Position(x = 3f)
        val player = player(falloff, volume = 0.8f)
        player.sourcePosition = sourcePosition

        // What `SpatialAudioNode` does with `autoPlay = true`.
        SpatialAudioEngine.register(player)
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
        SpatialAudioEngine.register(player)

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
        assertEquals(1, receivers.size)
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
        val scope = sceneScope()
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

    private fun sceneScope() = SceneScope(
        FilamentWithoutJni.engine(), allocateWithoutJni(ModelLoader::class.java),
        allocateWithoutJni(MaterialLoader::class.java), allocateWithoutJni(EnvironmentLoader::class.java),
        mutableStateListOf()
    )

    private fun player(
        falloff: AudioFalloff = AudioFalloff.Inverse(),
        volume: Float = 1f,
        durationMs: Long = MEDIA_DURATION_MS.toLong(),
    ): SpatialAudioPlayer {
        val file = File.createTempFile("sceneview-spatial-audio", ".wav").apply {
            writeBytes(ByteArray(8))
            deleteOnExit()
        }
        return SpatialAudioPlayer(
            source = AudioSource(RuntimeEnvironment.getApplication(), "audio/test.wav", durationMs),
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
