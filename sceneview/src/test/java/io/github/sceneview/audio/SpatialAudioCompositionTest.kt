package io.github.sceneview.audio

import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import io.github.sceneview.LocalAudioEngine
import io.github.sceneview.LocalAudioLifecycle
import io.github.sceneview.SceneScope
import io.github.sceneview.SplatNodeSizeTest
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.ModelNodeAfterDestroyTest.Companion.allocateWithoutJni
import io.github.sceneview.node.Node
import io.github.sceneview.testing.HeadlessComposition
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowMediaPlayer

@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(
    sdk = [34],
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [AudioSourceTest.AudioAssets::class, SplatNodeSizeTest.KeptTransforms::class],
)
class SpatialAudioCompositionTest {
    private val engine = FilamentWithoutJni.engine()
    private val scope = SceneScope(
        engine, allocateWithoutJni(ModelLoader::class.java), allocateWithoutJni(MaterialLoader::class.java),
        allocateWithoutJni(EnvironmentLoader::class.java), mutableStateListOf(),
    )
    private val audio = SpatialAudioEngine()
    // A LifecycleRegistry holds its owner weakly: kept here, no collection can end a test early.
    private val owners = mutableListOf<LifecycleOwner>()

    private fun owner(): LifecycleOwnerWithRegistry = LifecycleOwnerWithRegistry().also { owners += it }

    private class LifecycleOwnerWithRegistry : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
    }

    @After fun reset() {
        SpatialAudioEngine.resetManualPoseForTest()
        ShadowMediaPlayer.resetStaticState()
    }

    @Test
    fun onlyTheStartedScenePlaysAndAnExplicitPauseSurvivesItsReturn() = runTest {
        ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(1_000, 0) }
        val source = AudioSource(RuntimeEnvironment.getApplication(), "test.wav", 1_000L)
        val first = owner().lifecycle.apply { currentState = Lifecycle.State.CREATED }
        val second = owner().lifecycle.apply { currentState = Lifecycle.State.STARTED }
        var lifecycle by mutableStateOf(first)
        lateinit var bell: AudioController
        lateinit var background: AudioController
        lateinit var silent: AudioController
        val composition = HeadlessComposition(this) {
            CompositionLocalProvider(LocalAudioLifecycle provides lifecycle, LocalAudioEngine provides audio) {
                scope.SpatialAudioNode(source, loop = true, apply = { bell = this })
                scope.SpatialAudioNode(source, pauseOnStop = false, apply = { background = this })
                scope.SpatialAudioNode(source, autoPlay = false, apply = { silent = this })
            }
        }
        try {
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(bell.isPlaying.value)
            assertTrue(background.isPlaying.value)
            first.currentState = Lifecycle.State.STARTED
            assertTrue(bell.isPlaying.value)
            first.currentState = Lifecycle.State.CREATED
            assertFalse(bell.isPlaying.value)
            lifecycle = second
            composition.frame()
            assertEquals(0, first.observerCount)
            assertTrue(bell.isPlaying.value)
            bell.pause()
            second.currentState = Lifecycle.State.CREATED
            second.currentState = Lifecycle.State.STARTED
            assertFalse(bell.isPlaying.value)
            assertFalse(silent.isPlaying.value)
        } finally {
            composition.dispose()
        }
        assertFalse(background.isPlaying.value)
        assertEquals(0, audio.registeredPlayerCount)
        assertEquals(0, second.observerCount)
    }

    @Test
    fun aBellOneMeterInFrontOfTheCameraCrossesBothStereoChannels() = runTest {
        ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(1_000, 0) }
        lateinit var bell: ShadowMediaPlayer
        ShadowMediaPlayer.setCreateListener { _, shadow -> bell = shadow }
        val source = AudioSource(RuntimeEnvironment.getApplication(), "test.wav", 1_000L)
        val lifecycle = owner().lifecycle.apply { currentState = Lifecycle.State.STARTED }
        audio.camera = Node(engine, 1).apply { position = Position(z = 1f) }
        var x by mutableStateOf(-1f)
        val composition = HeadlessComposition(this) {
            CompositionLocalProvider(LocalAudioLifecycle provides lifecycle, LocalAudioEngine provides audio) {
                scope.SpatialAudioNode(source, position = Position(x = x), loop = true)
            }
        }
        try {
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(bell.isReallyPlaying)
            assertTrue(bell.leftVolume > 3f * bell.rightVolume && bell.rightVolume > 0f)
            x = 0f
            composition.frame()
            assertEquals(bell.leftVolume, bell.rightVolume, 1e-4f)
            x = 1f
            composition.frame()
            assertTrue(bell.rightVolume > 3f * bell.leftVolume && bell.leftVolume > 0f)
        } finally {
            composition.dispose()
        }
    }

    @Test
    fun listeningFollowsTheCurrentCameraOrAnchorAndStaysLocalToTheScene() = runTest {
        val camera = Node(engine, 1).apply { position = Position(z = 2f) }
        val other = Node(engine, 2).apply { position = Position(x = 3f) }
        val neighbor = SpatialAudioEngine().apply { this.camera = other }
        val here = Ears()
        val there = Ears()
        audio.camera = camera
        audio.register(here)
        neighbor.register(there)
        val figure = Node(engine, 3).apply { position = Position(y = -0.18f) }
        val head = Node(engine, 4).apply {
            parent = figure
            position = Position(y = 0.30f)
        }
        var anchored by mutableStateOf(false)
        val composition = HeadlessComposition(this) {
            CompositionLocalProvider(LocalAudioEngine provides audio) {
                if (anchored) scope.AudioListener(AudioListenerSource.Anchor(head))
            }
        }
        try {
            assertEquals(camera.position, here.position)
            anchored = true
            composition.frame()
            assertEquals(0.12f, here.position.y, 1e-4f)
            figure.rotation = Rotation(y = 180f)
            figure.position = Position(x = -3f)
            audio.updateListener()
            assertEquals(Position(x = -3f, y = 0.30f), here.position)
            assertEquals(-1f, here.right.x, 1e-4f)
            assertEquals(other.position, there.position)
            assertEquals(1f, there.right.x, 1e-4f)
            anchored = false
            composition.frame()
            assertEquals(camera.position, here.position)
            audio.camera = other
            assertEquals(other.position, here.position)
            audio.follow(anchor = camera)
            assertEquals(camera.position, here.position)
            setSpatialAudioListenerPose(Position(y = 7f), Position(z = -1f), Position(y = 1f))
            camera.position = Position(x = 9f)
            audio.updateListener()
            assertEquals(7f, here.position.y, 0f)
            audio.follow()
            assertEquals(other.position, here.position)
        } finally {
            composition.dispose()
            audio.unregister(here)
            neighbor.unregister(there)
            audio.camera = null
            neighbor.camera = null
        }
    }

    @Test
    fun aPoseSetBeforeNavigationReachesTheFirstSampleUntilThisSceneChoosesAListener() = runTest {
        val pose = Position(x = 4f)
        setSpatialAudioListenerPose(pose, Position(x = 1f), Position(y = 1f))
        val scene = SpatialAudioEngine()
        val camera = Node(engine, 1).apply { position = Position(z = 2f) }
        val ears = Ears()
        scene.camera = camera
        scene.register(ears)
        try {
            assertEquals(pose, ears.position)
            assertEquals(1f, ears.right.z, 1e-4f)
            scene.updateListener()
            assertEquals(pose, ears.position)
            val composition = HeadlessComposition(this) {
                CompositionLocalProvider(LocalAudioEngine provides scene) {
                    scope.AudioListener()
                }
            }
            try {
                assertEquals(camera.position, ears.position)
                scene.unregister(ears)
                scene.camera = null
                scene.camera = camera
                scene.register(ears)
                assertEquals(camera.position, ears.position)
                setSpatialAudioListenerPose(pose, Position(x = 1f), Position(y = 1f))
                assertEquals("a later global call still wins", pose, ears.position)
            } finally {
                composition.dispose()
            }
        } finally {
            scene.unregister(ears)
            scene.camera = null
        }
    }

    @Test
    fun aManualPoseCanPrecedeTheFirstLoadedAsset() {
        val ears = Ears()
        audio.camera = Node(engine, 1)
        try {
            setSpatialAudioListenerPose(Position(x = 4f), Position(z = -1f), Position(y = 1f))
            audio.register(ears)
            assertEquals(Position(x = 4f), ears.position)
        } finally {
            audio.unregister(ears)
            audio.camera = null
        }
    }

    private class Ears : AudioListenerTarget {
        lateinit var position: Position
        lateinit var right: Position
        override fun updateFromListener(listenerPosition: Position, listenerRight: Position) {
            position = listenerPosition
            right = listenerRight
        }
    }
}
