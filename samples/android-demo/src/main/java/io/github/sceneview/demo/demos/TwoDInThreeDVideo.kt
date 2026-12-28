package io.github.sceneview.demo.demos

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.media.MediaPlayer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.MediaPlayerState
import io.github.sceneview.demo.SceneViewColors
import io.github.sceneview.demo.demos.internal.StreamPhase
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.rememberMediaPlayer
import io.github.sceneview.sample.LifecycleAwareLaunchedEffect
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * The clip Media plays: sixteen seconds of Big Buck Bunny, © 2008 Blender Foundation
 * (www.bigbuckbunny.org), CC BY 3.0, cut to 720p without sound. It is read from the project's
 * `assets-v1` release, never bundled: `assets/CREDITS.md` and the demo's settings sheet credit it.
 */
internal const val MEDIA_VIDEO_URL =
    "https://github.com/sceneview/sceneview/releases/download/assets-v1/big_buck_bunny_excerpt_720p.mp4"

/** Play/pause and QA deterministic first-frame seek state for the streamed video panel. */
@Stable
internal class PanelsVideoController(qa: Boolean) {
    var playing by mutableStateOf(!qa)
    var attached by mutableStateOf(false)
    var seekFinished by mutableStateOf(!qa)
    var seekFallback by mutableStateOf(false)

    fun isFrameSettled(qa: Boolean, phase: StreamPhase): Boolean =
        !qa || phase == StreamPhase.Failed || seekFinished || seekFallback

    fun toggle() {
        playing = !playing
    }
}

/**
 * Binds [video] to a Compose-lifecycle playback loop and handles headless QA seeking so screenshots
 * capture a deterministic frame without stalling offline builds.
 */
@Composable
internal fun rememberPanelsVideoController(
    qa: Boolean,
    video: StreamedVideo,
    recenterGeneration: Int,
    requestRender: () -> Unit,
): PanelsVideoController {
    val controller = remember(qa) { PanelsVideoController(qa) }
    val player = video.player
    val failed = video.phase == StreamPhase.Failed
    val pictured = remember { booleanArrayOf(false) }

    LaunchedEffect(player, controller.attached) {
        if (player != null && controller.attached && qa && video.phase == StreamPhase.Ready) {
            player.setOnSeekCompleteListener {
                controller.seekFinished = true
                requestRender()
            }
            val refused = runCatching { player.seekTo(QA_FRAME_MILLIS) }.isFailure
            if (!refused) delay(SEEK_TIMEOUT_MILLIS)
            val streamFailed = video.phase == StreamPhase.Failed
            if ((refused || !controller.seekFinished) && !streamFailed) controller.seekFallback = true
            if (controller.seekFallback && !streamFailed) controller.playing = true
            player.setOnSeekCompleteListener(null)
        }
    }
    LaunchedEffect(recenterGeneration, player, controller.attached, controller.playing, failed) {
        if (recenterGeneration > 0 && player != null && controller.attached && !controller.playing && !failed) {
            runCatching { player.seekTo(player.currentPosition) }
            requestRender()
        }
    }
    LifecycleAwareLaunchedEffect(player, controller.attached, controller.playing, failed) {
        if (player == null || !controller.attached || failed) return@LifecycleAwareLaunchedEffect
        try {
            runCatching {
                if (controller.playing) player.start()
                else if (player.isPlaying) player.pause()
                else if (!qa && !pictured[0]) player.seekTo(0)
                pictured[0] = true
            }.onFailure { video.fail() }
            requestRender()
            awaitCancellation()
        } finally {
            runCatching { if (player.isPlaying) player.pause() }
        }
    }
    return controller
}

/** A muted, looping [MediaPlayer] reading a URL, and where its stream stands. */
@Stable
internal class StreamedVideo {
    /** Null until the stream is prepared; `rememberMediaPlayer` releases it with the screen. */
    var player: MediaPlayer? by mutableStateOf(null)
        private set

    var phase by mutableStateOf(StreamPhase.Loading)
        private set

    /** Prepared in time: muted, then shown. A stream already given up on stays given up on. */
    fun ready(prepared: MediaPlayer) {
        if (phase != StreamPhase.Loading) return
        if (runCatching { prepared.setVolume(0f, 0f) }.isFailure) return fail()
        player = prepared
        phase = StreamPhase.Ready
    }

    /** The stream broke, or a call on its player threw: nothing plays from here on. */
    fun fail() {
        phase = StreamPhase.Failed
    }
}

/**
 * Streams [url] through the player of `rememberMediaPlayer`, looping and not started: the library
 * prepares it off the main thread and says when the stream cannot be read, this screen's play
 * button starts it. The player is handed to a `VideoNode` only once [StreamedVideo.phase] is
 * [StreamPhase.Ready]. No network, a broken stream or [PREPARE_TIMEOUT_MILLIS] without an answer
 * all end in [StreamPhase.Failed].
 */
@OptIn(ExperimentalSceneViewApi::class)
@Composable
internal fun rememberStreamedVideo(url: String): StreamedVideo {
    val video = remember(url) { StreamedVideo() }
    val state = rememberMediaPlayer(fileLocation = url, isLooping = true, autoPlay = false)
    LaunchedEffect(video, state) {
        when (state) {
            is MediaPlayerState.Ready -> video.ready(state.player)
            is MediaPlayerState.Failed -> video.fail()
            MediaPlayerState.Preparing -> Unit
        }
    }
    // The player has no deadline of its own: a server that never answers must not load for ever.
    LaunchedEffect(video) {
        delay(PREPARE_TIMEOUT_MILLIS)
        if (video.phase == StreamPhase.Loading) video.fail()
    }
    return video
}

/**
 * What a video screen shows while it has no picture: [title], and under it the [detail] that says
 * what to do about it. A dark screen with light text in both themes, like a screen that is off.
 */
@Composable
internal fun rememberVideoStatusStill(title: String, detail: String?, widthOverHeight: Float): Bitmap {
    val density = LocalDensity.current
    val typography = MaterialTheme.typography
    val height = with(density) { (SceneViewTokens.Space.x4l + SceneViewTokens.Space.xl).roundToPx() }
    val margin = with(density) { SceneViewTokens.Space.lg.toPx() }
    val gap = with(density) { SceneViewTokens.Space.sm.toPx() }
    val titleSize = with(density) { typography.titleMedium.fontSize.toPx() }
    val detailSize = with(density) { typography.bodySmall.fontSize.toPx() }
    return remember(title, detail, widthOverHeight, height, margin, gap, titleSize, detailSize) {
        val width = (height * widthOverHeight).roundToInt()
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
            val canvas = Canvas(bitmap)
            canvas.drawColor(SceneViewColors.SurfaceDim.toArgb())
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = SceneViewColors.SurfaceLight.toArgb()
                textAlign = Paint.Align.CENTER
            }
            // A line wider than the screen shrinks to fit it: it is never cut.
            fun fit(text: String, size: Float, typeface: Typeface) {
                paint.typeface = typeface
                paint.textSize = size
                val measured = paint.measureText(text)
                val room = width - 2 * margin
                if (measured > room) paint.textSize = size * room / measured
            }
            fit(title, titleSize, Typeface.DEFAULT_BOLD)
            val titleMetrics = paint.fontMetrics
            val titleHeight = titleMetrics.descent - titleMetrics.ascent
            val block = if (detail == null) titleHeight else titleHeight + gap + detailSize
            val top = (height - block) / 2f
            canvas.drawText(title, width / 2f, top - titleMetrics.ascent, paint)
            if (detail != null) {
                fit(detail, detailSize, Typeface.DEFAULT)
                canvas.drawText(detail, width / 2f, top + titleHeight + gap - paint.fontMetrics.ascent, paint)
            }
        }
    }
}

private const val PREPARE_TIMEOUT_MILLIS = 15_000L
private const val QA_FRAME_MILLIS = 1_000
private const val SEEK_TIMEOUT_MILLIS = 3_000L
