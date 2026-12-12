package io.github.sceneview.demo.telemetry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The notification pre-prompt's frequency rules: when it may show, and when never again. */
class PushPromptPolicyTest {

    private class MemoryStore : PushPromptStore {
        override var homeReturns = 0
        override var openedDemoIds = emptySet<String>()
        override var timesShown = 0
        override var snoozedUntil = 0L
        override var settled = false
    }

    private var now = 1_000_000L
    private val store = MemoryStore()
    private val policy = PushPromptPolicy(store) { now }

    private fun returnFromDemo(
        demoId: String,
        eligible: Boolean = true,
        sessionAvailable: Boolean = true,
    ): Boolean {
        policy.onDemoOpened(demoId)
        return policy.onReturnedHome(eligible, sessionAvailable)
    }

    @Test
    fun `waits for the third return even after two demos have been opened`() {
        assertFalse(returnFromDemo("cosmos"))
        assertFalse(returnFromDemo("materials"))
        assertTrue(returnFromDemo("cosmos"))
    }

    @Test
    fun `three returns from the same demo are insufficient`() {
        repeat(3) { assertFalse(returnFromDemo("cosmos")) }
        assertEquals(3, store.homeReturns)
        assertTrue(returnFromDemo("materials"))
    }

    @Test
    fun `opening a second demo is enough for diversity but does not count as a return`() {
        policy.onDemoOpened("materials")
        val nextSession = PushPromptPolicy(store) { now }
        nextSession.onDemoOpened("cosmos")
        assertEquals(0, store.homeReturns)
        repeat(2) { assertFalse(nextSession.onReturnedHome(eligible = true)) }
        assertTrue(nextSession.onReturnedHome(eligible = true))
    }

    @Test
    fun `never when push is ineligible`() {
        assertFalse(returnFromDemo("cosmos", eligible = false))
        repeat(4) { assertFalse(returnFromDemo("materials", eligible = false)) }
    }

    @Test
    fun `not now hides it for seven days`() {
        returnFromDemo("cosmos")
        repeat(2) { returnFromDemo("materials") }
        policy.onShown()
        policy.onLater()
        assertFalse(returnFromDemo("cosmos"))
        now += PushPromptPolicy.SNOOZE_MILLIS - 1
        assertFalse(returnFromDemo("cosmos"))
        now += 1
        assertTrue(returnFromDemo("cosmos"))
    }

    @Test
    fun `not now starts the returns over - an expired snooze alone never shows it`() {
        // A dismissal starts the return count over even if the store already had enough.
        store.homeReturns = 5
        store.openedDemoIds = setOf("cosmos", "materials")
        policy.onLater()
        assertEquals(0, store.homeReturns)
        now += PushPromptPolicy.SNOOZE_MILLIS
        repeat(2) { assertFalse(returnFromDemo("cosmos")) }
        assertTrue(returnFromDemo("cosmos"))
    }

    @Test
    fun `showing resets the return count`() {
        returnFromDemo("cosmos")
        repeat(2) { returnFromDemo("materials") }
        policy.onShown()
        assertEquals(0, store.homeReturns)
        policy.onLater()
        now += PushPromptPolicy.SNOOZE_MILLIS
        assertFalse(returnFromDemo("cosmos"))
    }

    @Test
    fun `shown at most three times, then never again`() {
        repeat(PushPromptPolicy.MAX_SHOWS) {
            assertFalse(returnFromDemo("cosmos"))
            assertFalse(returnFromDemo("materials"))
            assertTrue(returnFromDemo("cosmos"))
            policy.onShown()
            policy.onLater()
            now += PushPromptPolicy.SNOOZE_MILLIS
        }
        now += PushPromptPolicy.SNOOZE_MILLIS * 10
        repeat(10) { assertFalse(returnFromDemo("cosmos")) }
    }

    @Test
    fun `an answer at the system dialog settles it for good`() {
        returnFromDemo("cosmos")
        repeat(2) { returnFromDemo("materials") }
        policy.onShown()
        policy.onAnswered()
        repeat(10) { assertFalse(returnFromDemo("cosmos")) }
    }

    @Test
    fun `unanswered telemetry no longer blocks the normal return threshold`() {
        assertFalse(TelemetryConsent.collectionAllowed(ConsentState.Unknown, inZone = true))
        assertFalse(returnFromDemo("cosmos"))
        assertFalse(returnFromDemo("materials"))
        assertTrue(returnFromDemo("cosmos"))
    }

    @Test
    fun `returns during another ask count toward the next quiet session`() {
        assertFalse(returnFromDemo("cosmos", sessionAvailable = false))
        assertFalse(returnFromDemo("materials", sessionAvailable = false))
        assertTrue(returnFromDemo("cosmos"))
    }

    @Test
    fun `another ask blocks the prompt for the whole session`() {
        assertFalse(returnFromDemo("cosmos", sessionAvailable = false))
        repeat(4) { assertFalse(returnFromDemo("materials", sessionAvailable = false)) }
    }

    @Test
    fun `outside the zone the return threshold is unchanged`() {
        assertTrue(TelemetryConsent.collectionAllowed(ConsentState.Unknown, inZone = false))
        assertFalse(returnFromDemo("cosmos"))
        assertFalse(returnFromDemo("materials"))
        assertTrue(returnFromDemo("cosmos"))
    }
}
