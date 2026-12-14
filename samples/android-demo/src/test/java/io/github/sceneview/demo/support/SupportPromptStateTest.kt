package io.github.sceneview.demo.support

import androidx.test.core.app.ApplicationProvider
import io.github.sceneview.demo.support.SupportPrompt.MIN_INTERVAL_MILLIS
import io.github.sceneview.demo.support.SupportPrompt.VALUE_MOMENT_MIN_SECONDS
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** [SupportPrompt]'s stored half: the session count, the shown date, the moment of value. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SupportPromptStateTest {

    private val now = 1_800_000_000_000L

    @Before
    fun freshInstall() {
        SupportPrompt.resetForTest(ApplicationProvider.getApplicationContext())
    }

    private fun sessions(count: Int) = repeat(count) { SupportPrompt.onSessionStart() }

    private fun valueMoment() = SupportPrompt.onSampleUsed(VALUE_MOMENT_MIN_SECONDS)

    @Test
    fun `onSessionStart counts cold starts up to the third`() {
        sessions(2)
        valueMoment()
        assertFalse(SupportPrompt.maybeShow(canShow = true, play = null, now = now))
        assertTrue("the moment waits for the third session", SupportPrompt.valueMoment)

        sessions(1)
        assertTrue(SupportPrompt.maybeShow(canShow = true, play = null, now = now))
    }

    @Test
    fun `a short sample is not a moment of value`() {
        sessions(3)
        SupportPrompt.onSampleUsed(VALUE_MOMENT_MIN_SECONDS - 1)
        assertFalse(SupportPrompt.maybeShow(canShow = true, play = null, now = now))
    }

    @Test
    fun `maybeShow consumes the moment and shows`() {
        sessions(3)
        SupportPrompt.onArPlacement()
        assertTrue(SupportPrompt.maybeShow(canShow = true, play = null, now = now))
        assertTrue(SupportPrompt.isShown)
        assertFalse("the moment is spent once shown", SupportPrompt.valueMoment)
    }

    @Test
    fun `maybeShow keeps the moment while the caller can't show`() {
        sessions(3)
        valueMoment()
        assertFalse(SupportPrompt.maybeShow(canShow = false, play = null, now = now))
        assertFalse(SupportPrompt.isShown)
        assertTrue(SupportPrompt.valueMoment)
    }

    @Test
    fun `a Play ask waits for a priced offer without spending the moment or starting the cooldown`() {
        sessions(SupportPrompt.MIN_SESSIONS)
        valueMoment()
        val ready = PlayDonationState(SupportBilling.Availability.Ready, mapOf("support_small" to "$2.99"))
        for (play in listOf(
            ready.copy(availability = SupportBilling.Availability.Connecting),
            ready.copy(availability = SupportBilling.Availability.Unavailable),
            ready.copy(prices = emptyMap()),
            ready.copy(prices = mapOf("support_small" to " ")),
        )) {
            assertFalse(SupportPrompt.maybeShow(canShow = true, play = play, now = now))
            assertFalse(SupportPrompt.isShown)
            assertTrue(SupportPrompt.valueMoment)
        }
        assertTrue(SupportPrompt.maybeShow(canShow = true, play = ready, now = now))
    }

    @Test
    fun `maybeShow records the date, so the next ask waits fourteen days`() {
        sessions(3)
        valueMoment()
        assertTrue(SupportPrompt.maybeShow(canShow = true, play = null, now = now))
        SupportPrompt.dismiss()

        valueMoment()
        assertFalse(SupportPrompt.maybeShow(canShow = true, play = null, now = now + MIN_INTERVAL_MILLIS - 1))
        assertTrue(SupportPrompt.maybeShow(canShow = true, play = null, now = now + MIN_INTERVAL_MILLIS))
    }

    @Test
    fun `optOut is stored`() {
        sessions(3)
        valueMoment()
        assertTrue(SupportPrompt.maybeShow(canShow = true, play = null, now = now))
        SupportPrompt.optOut()

        valueMoment()
        assertFalse(SupportPrompt.maybeShow(canShow = true, play = null, now = now + 10 * MIN_INTERVAL_MILLIS))
    }
}
