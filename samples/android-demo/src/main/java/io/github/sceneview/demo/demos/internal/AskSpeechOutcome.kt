package io.github.sceneview.demo.demos.internal

import android.speech.SpeechRecognizer

/** What one listening round of Ask in AR comes to, once the recognizer is done with it. */
internal sealed interface AskSpeechOutcome {
    /** A question to answer. */
    data class Heard(val question: String) : AskSpeechOutcome {
        override fun toString(): String = "Heard(questionLength=${question.length})"
    }

    /** The phone listened and heard no words: say so, and offer to type. */
    data object NotHeard : AskSpeechOutcome

    /** Listening itself failed (network, audio, a busy recognizer): offer to type instead. */
    data object VoiceUnavailable : AskSpeechOutcome

    /** The on-device recognizer cannot take this language: listen again through the network one. */
    data object RetryOnline : AskSpeechOutcome

    companion object {
        /**
         * A round that ended with results. Google's recognizer can close a round with an empty
         * final list after it streamed words as partials; those words are the question.
         */
        fun ofResults(final: String?, lastPartial: String): AskSpeechOutcome {
            val text = final?.trim().orEmpty().ifEmpty { lastPartial.trim() }
            return if (text.isEmpty()) NotHeard else Heard(text)
        }

        /**
         * A round that ended with [error], one of `SpeechRecognizer.ERROR_*`.
         *
         * Words already shown as partials are kept whatever the error: the user saw them and
         * expects an answer. [offline] is true while the round preferred the on-device
         * recognizer; a language it has no model for is retried once without that preference.
         */
        fun ofError(error: Int, lastPartial: String, offline: Boolean): AskSpeechOutcome {
            val heard = lastPartial.trim()
            if (heard.isNotEmpty()) return Heard(heard)
            return when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                -> NotHeard

                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                SpeechRecognizer.ERROR_SERVER,
                SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
                -> if (offline) RetryOnline else VoiceUnavailable

                else -> VoiceUnavailable
            }
        }
    }
}
