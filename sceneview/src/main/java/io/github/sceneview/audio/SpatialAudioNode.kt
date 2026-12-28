package io.github.sceneview.audio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import dev.romainguy.kotlin.math.length
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.BindPlayback
import io.github.sceneview.LocalAudioEngine
import io.github.sceneview.LocalAudioLifecycle
import io.github.sceneview.NodeScope
import io.github.sceneview.SceneScope
import io.github.sceneview.math.Position
import io.github.sceneview.node.Node
import io.github.sceneview.releaseOnExit

/**
 * Positional 3D audio source attached to the scene graph.
 *
 * Acts like any other [io.github.sceneview.node.Node]: it sits at [position] in world
 * space and is removed from the audio engine when the composition leaves the tree.
 *
 * **Pass an animated [position] as Compose state**, for example from a `withFrameNanos` loop. The sound
 * follows the parameter, read at every recomposition, not the world transform of the node: moving the node
 * or its parent from `Node.onFrame` does **not** move the sound.
 *
 * Each node plays through its own [android.media.MediaPlayer], so two nodes never disturb each other, even
 * with the same [AudioSource]. The gain and the left / right pan follow the listener: no HRTF and no head
 * tracking, on every supported API level. A `Spatializer` backend (API 33+) is planned in #1900.
 *
 * Each scene listens from its camera. Use [AudioListener] to listen from another point.
 * Playback pauses when the scene stops and resumes on start unless paused, stopped or finished.
 *
 * ```kotlin
 * SceneView {
 *     rememberAudioSource("audio/bell.wav")?.let { SpatialAudioNode(it, loop = true) }
 * }
 * ```
 *
 * @param source     The audio asset to play (obtain via [rememberAudioSource]). Safe to
 *                   share across several [SpatialAudioNode]s — each builds its own player.
 * @param position   World-space source position. Pass it as Compose state if it is
 *                   animated (see the note above).
 * @param falloff    Distance-attenuation curve. Defaults to
 *                   [AudioFalloff.Inverse] which is the physically-realistic choice.
 * @param loop       Whether the asset loops at end. Default `false`.
 * @param autoPlay   Play when first composed on a started screen. Default `true`.
 * @param volume     Base linear gain in `[0f, 1f]` multiplied with the falloff curve.
 *                   Default `1f`.
 * @param pitch      Playback pitch and speed multiplier, clamped to `[0.5f, 2f]`. Defaults to `1f`.
 * @param handleAudioFocus Whether the sound takes over from the user's music, for a soundtrack or a voice.
 *                   By default it plays over the music, like the sound of a game. With `true`,
 *                   it asks for Android's audio focus, shared by every node that does. The music
 *                   stops. A call pauses the sound, which plays again after it unless you pause
 *                   it meanwhile. Unplugged headphones, or music started elsewhere, pause it
 *                   until [AudioController.play]. Like [source], a new value restarts the sound.
 * @param apply      Imperative configuration on the underlying [AudioController]. Use it
 *                   to capture a reference for play / pause from outside the tree.
 * @param content    Optional child nodes — declared in a [NodeScope] like any other node.
 */
@Composable
fun SceneScope.SpatialAudioNode(
    source: AudioSource,
    position: Position = Position(x = 0f),
    falloff: AudioFalloff = AudioFalloff.Inverse(refDistance = 1f, maxDistance = 100f),
    loop: Boolean = false,
    autoPlay: Boolean = true,
    volume: Float = 1f,
    pitch: Float = 1f,
    handleAudioFocus: Boolean = false,
    apply: AudioController.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null,
) = SpatialAudioNode(source, position, falloff, loop, autoPlay, volume, pitch, handleAudioFocus, true, apply, content)

/** Pass `pauseOnStop = false` to manage playback across screen stops yourself. */
@Composable
fun SceneScope.SpatialAudioNode(
    source: AudioSource,
    position: Position = Position(x = 0f),
    falloff: AudioFalloff = AudioFalloff.Inverse(refDistance = 1f, maxDistance = 100f),
    loop: Boolean = false,
    autoPlay: Boolean = true,
    volume: Float = 1f,
    pitch: Float = 1f,
    handleAudioFocus: Boolean = false,
    pauseOnStop: Boolean,
    apply: AudioController.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null,
) {
    val audio = LocalAudioEngine.current ?: remember { SpatialAudioEngine() }
    val lifecycle = if (pauseOnStop) LocalAudioLifecycle.current else null
    // Only carries the children: the sound follows the `position` parameter, not this node.
    Node(position = position) {
        val player = remember(audio, source, handleAudioFocus) {
            SpatialAudioPlayer(
                source = source,
                audio = audio,
                initialFalloff = falloff,
                initialLoop = loop,
                initialVolume = volume,
                initialPitch = pitch,
                handleAudioFocus = handleAudioFocus,
            )
        }.releaseOnExit { it.destroy() }

        player.BindPlayback(lifecycle)
        SideEffect { apply(player) }

        SideEffect {
            player.falloff = falloff
            player.setLoop(loop)
            player.setBaseVolume(volume)
            player.setPitch(pitch)
            player.sourcePosition = position
        }

        DisposableEffect(player) {
            audio.register(player)
            if (autoPlay) player.play()
            onDispose {} // releaseOnExit unregisters and destroys the player, even on abandonment.
        }

        content?.let { it() }
    }
}

/** Binary-compatibility shim: a library compiled before `handleAudioFocus` keeps linking. */
@Deprecated(
    "Binary-compatibility overload. Use the SpatialAudioNode overload that takes `handleAudioFocus`.",
    level = DeprecationLevel.HIDDEN,
)
@Composable
fun SceneScope.SpatialAudioNode(
    source: AudioSource,
    position: Position = Position(x = 0f),
    falloff: AudioFalloff = AudioFalloff.Inverse(refDistance = 1f, maxDistance = 100f),
    loop: Boolean = false,
    autoPlay: Boolean = true,
    volume: Float = 1f,
    pitch: Float = 1f,
    apply: AudioController.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null,
) = SpatialAudioNode(source, position, falloff, loop, autoPlay, volume, pitch, false, apply, content)

/** Follow a node instead of this scene's camera. Removing the listener restores the camera. */
@Composable
fun SceneScope.AudioListener(source: AudioListenerSource = AudioListenerSource.Camera) {
    BindListener(anchor = (source as? AudioListenerSource.Anchor)?.node)
}

/** Listen at a world [position] and turn with the camera, for example at the center of an orbit. */
@Composable
fun SceneScope.AudioListener(position: Position) {
    BindListener(position = position)
}

@Composable
private fun BindListener(anchor: Node? = null, position: Position? = null) {
    val audio = LocalAudioEngine.current
    DisposableEffect(audio, anchor, position) {
        audio?.follow(anchor, position)
        onDispose { audio?.follow() }
    }
}

/**
 * Manually sets the world pose for every scene currently on screen.
 * This overrides camera tracking until [AudioListener] changes or the scene goes away.
 * Prefer [AudioListener] for a scene of its own.
 */
fun setSpatialAudioListenerPose(
    position: Position,
    forward: Position,
    up: Position,
) {
    val direction = if (length(forward) > 1e-4f) normalize(forward) else Position(z = -1f)
    SpatialAudioEngine.setManualPose(position, rightFromForwardUp(direction, up))
}
