package io.github.sceneview.demo

import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarVisuals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When an SDK or corner scene card holds the scaffold's snackbar host back (#5135).
 *
 * Removing the host while a message was on screen cut it with no exit animation, then showed it
 * again with a full timer once the card left: coaching that flapped made it blink, and TalkBack
 * read it again on every return.
 */
class DemoSnackbarDeferralTest {

    private val reset = FakeSnackbar("Demo reset — ready to try again")

    @Test
    fun noCard_neverDefers() {
        assertFalse(demoSnackbarDeferred(cardUp = false, current = reset, onScreen = null))
        assertFalse(demoSnackbarDeferred(cardUp = false, current = reset, onScreen = reset))
        assertFalse(demoSnackbarDeferred(cardUp = false, current = null, onScreen = null))
    }

    @Test
    fun aMessageArrivingUnderACard_waits() {
        assertTrue(demoSnackbarDeferred(cardUp = true, current = reset, onScreen = null))
    }

    @Test
    fun aMessageAlreadyOnScreen_keepsItsHostWhenACardComesUp() {
        assertFalse(demoSnackbarDeferred(cardUp = true, current = reset, onScreen = reset))
    }

    @Test
    fun theNextMessage_waitsEvenIfThePreviousOneWasOnScreen() {
        val photo = FakeSnackbar("Photo saved")
        assertTrue(demoSnackbarDeferred(cardUp = true, current = photo, onScreen = reset))
    }

    @Test
    fun anEqualButDistinctMessage_isNotTheOneOnScreen() {
        // "Demo reset" raised twice carries equal visuals; only the very instance shown with the
        // host present may keep it.
        val again = FakeSnackbar(reset.visuals.message)
        assertTrue(demoSnackbarDeferred(cardUp = true, current = again, onScreen = reset))
    }

    @Test
    fun nothingToShow_underACard_keepsTheHostOut() {
        assertTrue(demoSnackbarDeferred(cardUp = true, current = null, onScreen = reset))
    }

    private class FakeSnackbar(message: String) : SnackbarData {
        override val visuals: SnackbarVisuals = Visuals(message)
        override fun performAction() = Unit
        override fun dismiss() = Unit
    }

    private data class Visuals(override val message: String) : SnackbarVisuals {
        override val actionLabel: String? = null
        override val withDismissAction: Boolean = false
        override val duration: SnackbarDuration = SnackbarDuration.Short
    }
}
