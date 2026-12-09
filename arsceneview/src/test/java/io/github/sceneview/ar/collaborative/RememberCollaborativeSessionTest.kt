package io.github.sceneview.ar.collaborative

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * [rememberCollaborativeSession] rebuilds its session when `displayName` or `poseRateHz`
 * changes. The transport is not the session's: it must survive that rebuild.
 *
 * ## The regression this pins
 *
 * One effect, keyed on the session, both stopped the session and closed the transport. A new
 * name therefore closed the transport the next session was handed — and a closed
 * `NearbyCollaborativeTransport` has dropped its connections and stays closed.
 *
 * The transport here is a spy around a loopback one, with a second member on the hub, so
 * "still usable" is checked in both directions and synchronously — the loopback delivers on
 * the caller's thread, so nothing waits on the session's own coroutines.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RememberCollaborativeSessionTest {

    /** `createComposeRule()` launches a bare `ComponentActivity`; the library declares none. */
    @get:Rule(order = 0)
    val registerActivity = object : ExternalResource() {
        override fun before() {
            val context = RuntimeEnvironment.getApplication()
            shadowOf(context.packageManager).addActivityIfNotPresent(
                ComponentName(context.packageName, ComponentActivity::class.java.name),
            )
        }
    }

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    /** Counts closes and live subscriptions; everything else goes to the real transport. */
    private class SpyTransport(
        private val delegate: CollaborativeTransport,
    ) : CollaborativeTransport {
        val closeCount = AtomicInteger()
        val subscriptions = AtomicInteger()
        val delivered = AtomicInteger()

        /** Live subscriptions at the first close: zero means the session stopped first. */
        @Volatile var subscriptionsAtClose = -1

        override val localPeerId: String get() = delegate.localPeerId
        override val peers: StateFlow<Set<String>> get() = delegate.peers

        override fun send(message: ByteArray) = delegate.send(message)

        override fun incoming(
            handler: (peerId: String, message: ByteArray) -> Unit,
        ): AutoCloseable {
            val handle = delegate.incoming { peerId, message ->
                delivered.incrementAndGet()
                handler(peerId, message)
            }
            subscriptions.incrementAndGet()
            return AutoCloseable {
                subscriptions.decrementAndGet()
                handle.close()
            }
        }

        override fun close() {
            if (closeCount.getAndIncrement() == 0) subscriptionsAtClose = subscriptions.get()
            delegate.close()
        }
    }

    private val hub = LoopbackCollaborativeTransport.LoopbackHub()
    private val spy = SpyTransport(hub.join("me"))
    private val peer = hub.join("peer")
    private val peerInbox = CopyOnWriteArrayList<String>().also { inbox ->
        peer.incoming { _, bytes -> inbox.add(String(bytes)) }
    }
    private var probes = 0

    private var shown by mutableStateOf(true)
    private var transport: CollaborativeTransport by mutableStateOf<CollaborativeTransport>(spy)
    private var displayName by mutableStateOf("Alice")
    private var poseRateHz by mutableStateOf(10)
    private var closeTransportOnDispose by mutableStateOf(true)
    private var session: CollaborativeSession? = null

    private fun setContent() {
        composeRule.setContent {
            if (shown) {
                session = rememberCollaborativeSession(
                    transport = transport,
                    displayName = displayName,
                    poseRateHz = poseRateHz,
                    closeTransportOnDispose = closeTransportOnDispose,
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun currentSession(): CollaborativeSession {
        composeRule.waitForIdle()
        return session!!
    }

    /** A line out through [via] reaches the peer, and a line from the peer reaches the session. */
    private fun assertMessagesFlow(via: SpyTransport = spy) {
        val probe = "probe-${probes++}"
        via.send(probe.toByteArray())
        assertTrue("outbound line lost: the transport is closed", probe in peerInbox)

        val before = via.delivered.get()
        peer.send(CollaborativeWireFormat.hello("peer", "Bob").toByteArray())
        assertEquals(
            "inbound line lost: the session is not subscribed",
            before + 1,
            via.delivered.get(),
        )
    }

    @Test
    fun newNameThenNewRate_keepTheTransportOpen_andLeavingClosesItOnce() {
        setContent()
        val first = currentSession()
        assertTrue(first.isStarted)
        assertMessagesFlow()

        displayName = "Alicia"
        val second = currentSession()
        assertNotSame(first, second)
        assertFalse(first.isStarted)
        assertTrue(second.isStarted)
        assertEquals(0, spy.closeCount.get())
        assertEquals(1, spy.subscriptions.get())
        assertMessagesFlow()

        poseRateHz = 30
        val third = currentSession()
        assertNotSame(second, third)
        assertFalse(second.isStarted)
        assertTrue(third.isStarted)
        assertEquals(0, spy.closeCount.get())
        assertEquals(1, spy.subscriptions.get())
        assertEquals(2, hub.peerCount)
        assertMessagesFlow()

        shown = false
        composeRule.waitForIdle()
        assertFalse(third.isStarted)
        assertEquals(1, spy.closeCount.get())
        assertEquals(
            "the transport was closed before the session stopped",
            0,
            spy.subscriptionsAtClose,
        )
        assertEquals(1, hub.peerCount)
    }

    @Test
    fun unchangedInputs_keepTheSameSession() {
        setContent()
        val first = currentSession()

        closeTransportOnDispose = false
        assertSame(first, currentSession())
        assertTrue(first.isStarted)
        assertEquals(0, spy.closeCount.get())
    }

    @Test
    fun closeTransportOnDisposeFalse_neverClosesTheTransport() {
        closeTransportOnDispose = false
        setContent()

        displayName = "Alicia"
        currentSession()
        poseRateHz = 30
        val last = currentSession()
        assertEquals(0, spy.closeCount.get())
        assertMessagesFlow()

        shown = false
        composeRule.waitForIdle()
        assertFalse(last.isStarted)
        assertEquals(0, spy.closeCount.get())
        assertEquals(0, spy.subscriptions.get())
        assertEquals(2, hub.peerCount)
    }

    @Test
    fun closeTransportOnDispose_isReadWhenLeaving() {
        setContent()
        currentSession()

        closeTransportOnDispose = false
        composeRule.waitForIdle()
        shown = false
        composeRule.waitForIdle()

        assertEquals(0, spy.closeCount.get())
    }

    @Test
    fun swappingTransportAndOwnershipTogether_closesOnlyTheOwnedTransport() {
        closeTransportOnDispose = false
        setContent()
        val owned = SpyTransport(hub.join("owned"))

        composeRule.runOnIdle {
            transport = owned
            closeTransportOnDispose = true
        }
        composeRule.runOnIdle {
            assertEquals(0, spy.closeCount.get())
            assertEquals(0, owned.closeCount.get())
            transport = spy
            closeTransportOnDispose = false
        }
        composeRule.waitForIdle()

        assertEquals(1, owned.closeCount.get())
        assertEquals(0, owned.subscriptionsAtClose)
        assertMessagesFlow()
    }

    @Test
    fun anotherTransport_closesTheFormerOnce_afterItsSessionStopped() {
        setContent()
        val first = currentSession()

        val other = SpyTransport(hub.join("me-again"))
        transport = other
        val second = currentSession()

        assertNotSame(first, second)
        assertFalse(first.isStarted)
        assertTrue(second.isStarted)
        assertEquals(1, spy.closeCount.get())
        assertEquals(0, spy.subscriptionsAtClose)
        assertEquals(0, other.closeCount.get())
        assertMessagesFlow(via = other)

        shown = false
        composeRule.waitForIdle()
        assertEquals(1, spy.closeCount.get())
        assertEquals(1, other.closeCount.get())
        assertEquals(0, other.subscriptionsAtClose)
    }
}
