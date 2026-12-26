package io.github.sceneview.demo.demos.internal

import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Collects and animates concurrently, including pauses between network deltas. Invoke from
 * the demo's main-thread coroutine after placement; cancellation stops both jobs. Returns
 * a terminal failure for the screen to present, or null on success (including fallback).
 * [onFailure] sees every failure, including one the offline fallback then answered.
 */
internal suspend fun playAskStream(
    provider: StreamingAnswerProvider,
    question: String,
    context: AskContext,
    onFrame: (Handwriting, Float) -> Unit,
    nextFrameNanos: suspend () -> Long = { withFrameNanos { it } },
    liveContext: AskLiveContext? = null,
    onFailure: (AnswerChunk.Failed) -> Unit = {},
): String? = coroutineScope {
    val ink = AskStreamingInk()
    var elapsed = 0f
    var handwriting = ink.snapshot()
    val started = nextFrameNanos()
    val receiver = launch {
        val asked = liveContext ?: AskLiveContext(distanceAheadMeters = context.distanceAheadMeters)
        provider.stream(question, asked).collect { chunk ->
            // Seen even when the fallback then answers, which clears the terminal failure.
            if (chunk is AnswerChunk.Failed) onFailure(chunk)
            handwriting = ink.accept(chunk, elapsed)
            onFrame(handwriting, elapsed)
        }
    }
    while (receiver.isActive || elapsed < handwriting.totalSeconds) {
        elapsed = (nextFrameNanos() - started) / 1_000_000_000f
        onFrame(handwriting, elapsed)
    }
    receiver.join()
    ink.failureReason
}
