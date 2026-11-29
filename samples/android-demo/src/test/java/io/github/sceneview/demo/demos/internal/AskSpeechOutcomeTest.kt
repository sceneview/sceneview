package io.github.sceneview.demo.demos.internal

import android.speech.SpeechRecognizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * How Ask in AR reads the end of a listening round. On a Pixel, Google's recognizer ran its
 * network and on-device passes side by side, closed the round with an empty network result and
 * `ERROR_NO_MATCH`, and only then delivered the on-device words: every spoken question read
 * "Didn't catch that".
 */
class AskSpeechOutcomeTest {

    @Test
    fun `logged speech outcomes omit final and partial questions`() {
        val sentinel = "Private sentinel question 7c41"
        val outcomes = listOf(
            AskSpeechOutcome.ofResults(sentinel, lastPartial = ""),
            AskSpeechOutcome.ofResults(null, lastPartial = sentinel),
            AskSpeechOutcome.ofError(SpeechRecognizer.ERROR_NO_MATCH, sentinel, offline = true),
        )
        for (outcome in outcomes) {
            val logged = "$outcome"
            assertFalse("Speech outcome exposed the question", logged.contains(sentinel))
            assertEquals("Heard(questionLength=${sentinel.length})", logged)
        }
    }

    @Test
    fun `a final result is the question`() {
        assertEquals(
            AskSpeechOutcome.Heard("Where should I hang a picture?"),
            AskSpeechOutcome.ofResults(" Where should I hang a picture? ", lastPartial = "Where should"),
        )
    }

    @Test
    fun `an empty final falls back to the words already shown`() {
        assertEquals(
            AskSpeechOutcome.Heard("What should I cook tonight"),
            AskSpeechOutcome.ofResults("", lastPartial = "What should I cook tonight"),
        )
        assertEquals(
            AskSpeechOutcome.Heard("What should I cook tonight"),
            AskSpeechOutcome.ofResults(null, lastPartial = "What should I cook tonight"),
        )
    }

    @Test
    fun `nothing at all is not heard`() {
        assertEquals(AskSpeechOutcome.NotHeard, AskSpeechOutcome.ofResults("  ", lastPartial = ""))
    }

    @Test
    fun `no match after partials keeps the partials`() {
        assertEquals(
            AskSpeechOutcome.Heard("Does a sofa fit here"),
            AskSpeechOutcome.ofError(SpeechRecognizer.ERROR_NO_MATCH, "Does a sofa fit here", offline = true),
        )
        assertEquals(
            AskSpeechOutcome.Heard("Does a sofa fit"),
            AskSpeechOutcome.ofError(SpeechRecognizer.ERROR_NETWORK, "Does a sofa fit", offline = false),
        )
    }

    @Test
    fun `silence is not heard`() {
        listOf(SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT).forEach {
            assertEquals(AskSpeechOutcome.NotHeard, AskSpeechOutcome.ofError(it, "", offline = true))
        }
    }

    @Test
    fun `a language with no on-device model retries online once`() {
        listOf(
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
            SpeechRecognizer.ERROR_SERVER,
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
        ).forEach {
            assertEquals(AskSpeechOutcome.RetryOnline, AskSpeechOutcome.ofError(it, "", offline = true))
            assertEquals(AskSpeechOutcome.VoiceUnavailable, AskSpeechOutcome.ofError(it, "", offline = false))
        }
    }

    @Test
    fun `a broken recognizer offers typing`() {
        listOf(
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_AUDIO,
            SpeechRecognizer.ERROR_CLIENT,
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS,
        ).forEach {
            assertEquals(AskSpeechOutcome.VoiceUnavailable, AskSpeechOutcome.ofError(it, "", offline = true))
        }
    }
}
