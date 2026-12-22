package io.github.sceneview.demo.demos

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import com.google.ar.core.Anchor
import com.google.ar.core.CountingVpsFuture
import com.google.ar.core.Future
import com.google.ar.core.FutureState
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import com.google.ar.core.VpsAvailability
import io.github.sceneview.demo.ai.AskStep
import io.github.sceneview.demo.demos.internal.AskSessionState
import io.github.sceneview.demo.demos.internal.CloudAnchorSessionState
import io.github.sceneview.demo.demos.internal.CloudRequestGeneration
import io.github.sceneview.demo.demos.internal.DropOutcome
import io.github.sceneview.demo.demos.internal.GeospatialAnchorMode
import io.github.sceneview.demo.demos.internal.GeospatialSessionState
import io.github.sceneview.demo.demos.internal.MeasureCandidateControl
import io.github.sceneview.demo.demos.internal.MeasureSessionState
import io.github.sceneview.demo.demos.internal.ObjectMeasureCandidate
import io.github.sceneview.math.Position
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.function.Consumer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DemoScreenExitTest {
    @get:Rule val compose = createComposeRule()
    private val session = CountingSession()

    /** The scene is composed after the demo's effects, so its disposal starts closing first. */
    private fun leaveScreen(beforeExit: () -> Unit = {}, effects: @Composable () -> Unit) {
        val visible = mutableStateOf(true)
        compose.setContent {
            if (visible.value) {
                effects()
                DisposableEffect(session) { onDispose(session::beginClose) }
            }
        }
        beforeExit()
        compose.runOnIdle { visible.value = false }
        compose.waitForIdle()
        assertTrue(session.closing)
    }

    @Test fun geospatialVpsLookupCancelsOnReplacementAndSkipsNativeCancelOnExit() {
        val state = GeospatialSessionState<CountingSession, Pose, GeospatialDrop>()
        state.arSession = session
        val latitude = mutableStateOf(1.0)
        val handler = Handler(Looper.getMainLooper())
        val closingWhenLookupEnded = mutableListOf<Boolean>()

        leaveScreen(beforeExit = {
            compose.runOnIdle {
                assertEquals(0, session.vpsLookups.single().cancelCalls)
                latitude.value = 2.0
            }
            compose.runOnIdle {
                assertEquals(listOf(1, 0), session.vpsLookups.map { it.cancelCalls })
            }
        }) {
            val cellLatitude = latitude.value
            LaunchedEffect(session, cellLatitude) {
                try {
                    session.awaitDemoVpsAvailability(cellLatitude, 0.0, state.requests, handler)
                } finally {
                    closingWhenLookupEnded += session.closing
                }
            }
            ForgetGeospatialSessionOnDispose(state)
        }

        assertEquals(listOf(false, true), closingWhenLookupEnded)
        assertEquals(listOf(1, 0), session.vpsLookups.map { it.cancelCalls })
    }

    @Test fun geospatialExitWithPendingResolvesIgnoresLateAnchors() {
        val state = GeospatialSessionState<CountingSession, Pose, GeospatialDrop>()
        state.arSession = session
        val requests = state.requests
        val generation = requests.current
        val drops = GeospatialAnchorMode.entries.map { mode ->
            GeospatialDrop(mode.ordinal, mode).apply {
                provisional = session.anchor()
                future = session.future()
            }
        }
        state.drops.addAll(drops)
        val result = session.anchor()
        leaveScreen { ForgetGeospatialSessionOnDispose(state) }
        assertTrue(state.drops.isEmpty())
        assertNull(state.arSession)
        drops.forEach { drop ->
            drop.settle(requests, generation, result, "SUCCESS")
            assertEquals(DropOutcome.Resolving, drop.outcome)
            assertNull(drop.resolvedAnchor)
        }
        assertFalse(requests.canRelease(generation))
        assertEquals(0, session.callsAfterClose)
    }

    @Test fun geospatialClearDuringSessionReleasesPendingAndLateResults() {
        val requests = CloudRequestGeneration()
        val generation = requests.current
        val drop = GeospatialDrop(0, GeospatialAnchorMode.Terrain).apply {
            provisional = session.anchor()
            future = session.future()
        }
        requests.invalidate()
        drop.release()
        drop.settle(requests, generation, session.anchor(), "SUCCESS")
        assertEquals(listOf("cancel", "detach", "detach"), session.calls)
        assertNull(drop.resolvedAnchor)
    }

    @Test fun geospatialResolveBeforeCompositionDetachesProvisionalThenClearDetachesResolved() {
        val requests = CloudRequestGeneration()
        val drop = GeospatialDrop(0, GeospatialAnchorMode.Rooftop).apply {
            provisional = session.anchor("detach provisional")
            future = session.future()
        }
        val result = session.anchor("detach resolved")
        drop.settle(requests, requests.current, result, "SUCCESS")
        assertEquals(listOf("detach provisional"), session.calls)
        assertSame(result, drop.resolvedAnchor)
        assertNull(drop.provisional)
        assertNull(drop.future)
        assertEquals(DropOutcome.Anchored, drop.outcome)
        drop.release()
        assertEquals(listOf("detach provisional", "detach resolved"), session.calls)
    }

    @Test fun cloudAnchorExitWithPendingRequestsAndResolvedAnchorMakesNoNativeCall() {
        val state = CloudAnchorSessionState<CountingSession, Anchor, Anchor, Future, Future>()
        val generation = state.requests.current
        state.arSession = session
        state.resolvedAnchor = session.anchor()
        state.hostFuture = session.future()
        state.resolveFuture = session.future()
        leaveScreen { ForgetCloudAnchorSessionOnDispose(state) }
        assertNull(state.resolvedAnchor)
        assertNull(state.hostFuture)
        assertNull(state.resolveFuture)
        // A result that still arrives is neither shown nor detached.
        assertFalse(state.requests.accepts(generation))
        assertFalse(state.requests.canRelease(generation))
        assertEquals(0, session.callsAfterClose)
    }

    @Test fun measureExitWithBoardAndObjectAnchorsDropsBothShutterCandidates() {
        val state = MeasureSessionState<Anchor, CountingSession>()
        state.session = session
        val corner = session.anchor()
        val endpoint = session.anchor()
        state.board = state.board.tap(corner, closesOutline = false)
        state.objectMeasure = state.objectMeasure.start().capture(endpoint) { Position() }
        val aim = MeasureCandidateControl<Anchor>().apply { update(corner) }
        val depth = ObjectMeasureCandidate<Anchor>().apply { update(endpoint, 100L) }
        assertSame(corner, state.board.allPoints.single())
        assertSame(endpoint, state.objectMeasure.endpoints.single())

        // The shutter reads its candidate when the queued click is delivered.
        val addPoint = { aim.current?.pose }
        val captureEndpoint = { depth.consume(101L)?.pose }
        leaveScreen { ForgetMeasureSessionOnDispose(state, aim, depth) }
        addPoint()
        captureEndpoint()
        assertTrue(state.board.allPoints.isEmpty())
        assertTrue(state.objectMeasure.endpoints.isEmpty())
        assertNull(state.session)
        assertEquals(0, session.callsAfterClose)
    }

    @Test fun pointAndAskExitWithPanelAndPropDropsLateTapAndAnswer() {
        lateinit var state: AskSessionState<Anchor, Anchor, Anchor>
        val panel = session.anchor()
        val prop = session.anchor()
        lateinit var lateTap: () -> Unit
        lateinit var lateAnswer: (AskStep) -> Unit
        val delivered = mutableListOf<AskStep>()
        leaveScreen {
            state = rememberAskSessionState()
            DisposableEffect(state) {
                state.latestFrame = panel
                state.panels += panel
                state.pendingPanel = panel
                state.placedProps += prop
                lateTap = { state.latestFrame?.pose }
                lateAnswer = state.answerHandler(state.generation) { delivered += it }
                lateAnswer(AskStep.Thinking)
                onDispose {}
            }
        }
        // Delayed gestures read latestFrame. Streamed answers capture the panel and generation.
        lateTap()
        lateAnswer(AskStep.Answered("A chair", streaming = false))
        assertEquals(listOf(AskStep.Thinking), delivered)
        assertNull(state.pendingPanel)
        assertTrue(state.panels.isEmpty())
        assertTrue(state.placedProps.isEmpty())
        assertEquals(0, session.callsAfterClose)
    }

    private class CountingSession : Session() {
        var closing = false
            private set
        val calls = mutableListOf<String>()
        val vpsLookups = mutableListOf<CountingVpsFuture>()
        var callsAfterClose = 0
            private set

        fun beginClose() { closing = true }

        override fun checkVpsAvailabilityAsync(
            latitude: Double,
            longitude: Double,
            callback: Consumer<VpsAvailability>?,
        ) = CountingVpsFuture(this).also { vpsLookups.add(it) }

        private fun record(call: String) {
            calls += call
            if (closing) callsAfterClose++
        }

        fun anchor(detachEvent: String = "detach"): Anchor = object : Anchor() {
            override fun equals(other: Any?) = this === other
            override fun hashCode() = System.identityHashCode(this)
            override fun detach() = record(detachEvent)
            override fun getTrackingState(): TrackingState {
                record("trackingState")
                return TrackingState.TRACKING
            }
            override fun getPose(): Pose {
                record("pose")
                return Pose.IDENTITY
            }
        }

        fun future(): Future = object : Future {
            override fun cancel(): Boolean {
                record("cancel")
                return true
            }
            override fun getState(): FutureState {
                record("futureState")
                return FutureState.PENDING
            }
        }
    }
}
