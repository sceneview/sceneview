package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.common.DemoStrings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal sealed interface AnswerChunk {
    data class Text(val delta: String) : AnswerChunk {
        override fun toString(): String = "Text(deltaLength=${delta.length})"
    }

    data class Done(val doodle: Doodle, val emphasis: String) : AnswerChunk {
        override fun toString(): String = "Done(doodle=$doodle, emphasisLength=${emphasis.length})"
    }

    /**
     * @param code The proxy's stable machine code, when it sends one: [BUDGET_EXHAUSTED] or
     *             [BUDGET_UNAVAILABLE] once the shared daily or monthly ceiling is hit.
     * @param retryAfterSeconds How long the proxy asks the phone to wait (a 429), when it says.
     */
    data class Failed(val reason: String, val code: String? = null, val retryAfterSeconds: Long? = null) : AnswerChunk {
        /** The live service is out of questions for now; the offline answer still plays. */
        val budget: Boolean get() = code == BUDGET_EXHAUSTED || code == BUDGET_UNAVAILABLE

        override fun toString(): String = "Failed(code=$code)"

        companion object {
            const val BUDGET_EXHAUSTED = "budget_exhausted"
            const val BUDGET_UNAVAILABLE = "budget_unavailable"
        }
    }
}

internal fun interface StreamingAnswerProvider {
    fun stream(question: String, context: AskLiveContext): Flow<AnswerChunk>

    /** Default providers have no upload; the proxy signals only after writing its body. */
    fun streamAfterUpload(
        question: String,
        context: AskLiveContext,
        onBodyWritten: () -> Unit,
    ): Flow<AnswerChunk> = flow {
        onBodyWritten()
        emitAll(stream(question, context))
    }
}

/** Keeps the offline/default answer on exactly the same rendering path as a live answer. */
internal class ScriptedStreamingAnswerProvider(private val strings: DemoStrings) : StreamingAnswerProvider {
    override fun stream(question: String, context: AskLiveContext): Flow<AnswerChunk> = flow {
        val answer = ScriptedAnswerProvider.answer(question, AskContext(context.distanceAheadMeters), strings)
        val words = answer.text.split(Regex("\\s+")).filter(String::isNotEmpty)
        words.forEachIndexed { index, word ->
            if (index > 0) delay(WORD_DELAY_MILLIS)
            emit(AnswerChunk.Text(word + if (index < words.lastIndex) " " else ""))
        }
        val emphasis = Regex("\\*([^*]+)\\*").find(answer.text)?.groupValues?.get(1).orEmpty()
        emit(AnswerChunk.Done(answer.doodle, emphasis))
    }

    private companion object {
        const val WORD_DELAY_MILLIS = 180L
    }
}

/**
 * Waits at most [STARTUP_TIMEOUT_MILLIS] after upload for nonempty text. A failure before any text, or
 * during that initial window, switches to the script. A later failure terminates the reply.
 *
 * Failed ends an attempt; Text after Failed begins a replacement answer. Renderers must
 * clear the old ink on that transition (see [AskStreamingInk]), never concatenate replies.
 * Parent cancellation always propagates and never starts the script.
 */
internal class FallbackStreamingAnswerProvider(
    private val primary: StreamingAnswerProvider,
    private val fallback: StreamingAnswerProvider,
    private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000L },
) : StreamingAnswerProvider {
    override fun stream(question: String, context: AskLiveContext): Flow<AnswerChunk> = flow {
        var useFallback = false
        coroutineScope {
            val events = Channel<StartupEvent>(Channel.BUFFERED)
            var started: Long? = null
            val producer = launch {
                try {
                    primary.streamAfterUpload(question, context, onBodyWritten = {
                        events.trySend(StartupEvent.Uploaded(nowMillis()))
                    }).collect { events.send(StartupEvent.Chunk(it)) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    events.send(StartupEvent.Chunk(AnswerChunk.Failed("Live answer unavailable")))
                } finally {
                    events.close()
                }
            }
            var hasText = false
            try {
                while (true) {
                    val event = if (hasText || started == null) {
                        events.receiveCatching().getOrNull()
                    } else {
                        val remaining = STARTUP_TIMEOUT_MILLIS - (nowMillis() - checkNotNull(started))
                        if (remaining <= 0) null else withTimeoutOrNull(remaining) {
                            events.receiveCatching().getOrNull()
                        }
                    } ?: StartupEvent.Chunk(AnswerChunk.Failed("Live answer timed out or ended early"))
                    if (event is StartupEvent.Uploaded) {
                        if (started == null) started = event.atMillis
                        continue
                    }
                    val chunk = (event as StartupEvent.Chunk).value
                    when (chunk) {
                        is AnswerChunk.Text -> if (chunk.delta.isNotEmpty()) {
                            hasText = true
                            emit(chunk)
                        }
                        is AnswerChunk.Done -> {
                            if (hasText) emit(chunk) else {
                                emit(AnswerChunk.Failed("Live answer was empty"))
                                useFallback = true
                            }
                            break
                        }
                        is AnswerChunk.Failed -> {
                            emit(chunk)
                            useFallback = !isAskQuotaFailure(chunk.reason) &&
                                (!hasText || (started?.let { nowMillis() - it } ?: 0L) <= STARTUP_TIMEOUT_MILLIS)
                            break
                        }
                    }
                }
            } finally {
                producer.cancelAndJoin()
                events.cancel()
            }
        }
        if (useFallback) emitAll(fallback.stream(question, context))
    }

    private companion object {
        const val STARTUP_TIMEOUT_MILLIS = 2_500L
    }
}

/** Upload timing is transport metadata and never reaches handwriting renderers. */
private sealed interface StartupEvent {
    data class Uploaded(val atMillis: Long) : StartupEvent
    data class Chunk(val value: AnswerChunk) : StartupEvent
}
