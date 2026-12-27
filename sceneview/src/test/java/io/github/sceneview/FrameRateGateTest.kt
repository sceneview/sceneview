package io.github.sceneview

import androidx.compose.runtime.snapshots.Snapshot
import com.google.android.filament.View
import io.github.sceneview.loaders.ModelLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The arithmetic of render-on-demand, with no Filament and no device.
 *
 * [FrameRateGate] is the whole of the default's behaviour: everything else in the change is wiring
 * that calls `requestRender()` or reports an active state. What is worth pinning here is not that
 * the gate says "yes" when something moved — that is one line — but the three properties that are
 * invisible in a diff and expensive on a device:
 *
 *  - it starts **dirty**, so a brand-new swap chain is never left blank;
 *  - it owes a **run** of frames after the last change, not one, because Filament finalises texture
 *    uploads and compiles material variants from inside the frame loop;
 *  - the run restarts on every change, so a gesture never gets a partial budget.
 */
class FrameRateGateTest {

    /** What one settle run cost, driven by a virtual panel: see [settleRun]. */
    private data class SettleRun(val frames: Int, val elapsedNanos: Long)

    /**
     * Runs the gate exactly as the render loop does — ask, present, mark — on a panel whose vsyncs
     * are [periodNanos] apart, starting from a change, until it settles.
     *
     * The clock is the loop's `withFrameNanos` timestamp, which is the only clock the gate reads:
     * no `Thread.sleep`, no wall clock, and every refresh rate reachable from a JVM test.
     */
    private fun settleRun(periodNanos: Long, gate: FrameRateGate = FrameRateGate()): SettleRun {
        val start = 1_000_000_000L
        var now = start
        var frames = 0
        while (now - start < 10_000_000_000L) {
            if (gate.shouldRender(active = false, frameTimeNanos = now)) {
                frames++
                gate.didRender(now)
            }
            if (gate.isSettled) return SettleRun(frames, now - start)
            now += periodNanos
        }
        return SettleRun(frames, -1L)
    }

    @Test
    fun startsDirtySoANewSwapChainIsNeverLeftBlank() {
        val gate = FrameRateGate()

        assertTrue(
            "a swap chain holds no pixels of its own: a gate that started settled would present " +
                "nothing into a brand-new surface and the view would be black (or transparent " +
                "with isOpaque = false) until something unrelated woke it (#3109)",
            gate.isDirty
        )
        assertTrue(gate.shouldRender(active = false, frameTimeNanos = 1_000_000_000L))
    }

    @Test
    fun owesHalfASecondOfFramesAfterTheLastChange() {
        val run = settleRun(vsyncPeriodNanos(60f))

        assertTrue(
            "the settle tail is what makes 'stops drawing' mean 'stops drawing the finished " +
                "picture': the first frame after a change is routinely not it — the Materials " +
                "demo needs ~4 presented frames over 6.3 s before the ToyCar's clearcoat " +
                "variants are warm, and a one-frame gate would freeze on the untextured one. It " +
                "lasted ${run.elapsedNanos} ns",
            run.elapsedNanos in SETTLE_DURATION_NANOS until SETTLE_DURATION_NANOS +
                vsyncPeriodNanos(60f)
        )
    }

    @Test
    fun theSettleTailLastsTheSameTimeAtEveryRefreshRate() {
        // The regression this pins: the budget used to be 30 *frames*, so the faster the panel the
        // shorter the tail — half a second at 60 Hz, a quarter of a second at 120 Hz, an eighth on
        // the 240 Hz panels that exist. Filament's texture uploads and material-variant compiles do
        // not get faster because the display refreshes faster, so the newest devices got the
        // thinnest safety margin, which is exactly backwards.
        val at60 = settleRun(vsyncPeriodNanos(60f))
        val at120 = settleRun(vsyncPeriodNanos(120f))

        assertTrue(
            "120 Hz tail lasted ${at120.elapsedNanos} ns, expected ~$SETTLE_DURATION_NANOS",
            at120.elapsedNanos in SETTLE_DURATION_NANOS until SETTLE_DURATION_NANOS +
                vsyncPeriodNanos(120f)
        )
        assertTrue(
            "the same wall-clock tail on a panel with twice the vsyncs means about twice the " +
                "frames: ${at120.frames} at 120 Hz against ${at60.frames} at 60 Hz",
            at120.frames > at60.frames * 3 / 2
        )
    }

    @Test
    fun aSlowCadenceSettlesOnTheClockRatherThanOnAFrameCount() {
        // A scene capped at 5 fps presents a frame every 200 ms. Counted in frames, the tail would
        // have been 30 × 200 ms = six seconds of rendering after the last change — on the one
        // policy whose whole point is to draw as little as possible.
        val run = settleRun(periodNanos = 200_000_000L)

        assertEquals("four presented frames, not thirty", 4, run.frames)
        assertEquals(600_000_000L, run.elapsedNanos)
    }

    @Test
    fun aGpuSlowerThanTheWindowStillGetsARunOfFramesAfterAChange() {
        // #3982, measured on emulator-5554: while a model's materials link, Filament accepts one
        // frame every ~1.5 s and refuses the ticks in between. The window's deadline has long
        // passed when the first frame after a change is presented. Closing on it parked the scene
        // on that one frame, and the demo's loading cover, which waits for a second one, stayed up
        // over a finished model (or a black viewport) until a touch woke the loop.
        val gate = FrameRateGate()
        val vsync = 10_000_000L // a round tick, so the accepted ones fall on exact multiples
        val acceptEvery = 1_500_000_000L
        val start = 1_000_000_000L
        var now = start
        var presented = 0
        while (!gate.isSettled && now - start < 10_000_000_000L) {
            if (gate.shouldRender(active = false, frameTimeNanos = now) &&
                (now - start) % acceptEvery == 0L
            ) {
                presented++
                gate.didRender(now)
            }
            now += vsync
        }

        assertTrue("the gate must settle eventually", gate.isSettled)
        assertEquals(
            "a change owes a run of presented frames, not the first one that happens to land " +
                "after the deadline",
            SETTLE_MIN_PRESENTED_FRAMES,
            presented
        )
    }

    @Test
    fun aChangeRearmsTheFrameFloorToo() {
        val gate = FrameRateGate()
        val slow = 2_000_000_000L
        var now = 1_000_000_000L
        gate.shouldRender(active = false, frameTimeNanos = now)
        gate.didRender(now)
        now += slow
        gate.requestRender()
        // Armed on a tick Filament refused: nothing presented.
        assertTrue(gate.shouldRender(active = false, frameTimeNanos = now))
        now += slow
        gate.shouldRender(active = false, frameTimeNanos = now)
        gate.didRender(now)
        assertFalse(
            "the frame presented before the change must not count towards the run after it",
            gate.isSettled
        )
        now += slow
        gate.shouldRender(active = false, frameTimeNanos = now)
        gate.didRender(now)
        assertTrue(gate.isSettled)
    }

    @Test
    fun anActiveSceneNeverSettles() {
        val gate = FrameRateGate()
        val vsync = vsyncPeriodNanos(60f)
        var now = 1_000_000_000L

        repeat(300) {
            assertTrue(
                "a finger on the screen, a playing animation or a decoding video must hold full " +
                    "cadence for as long as it lasts, not for one settle budget",
                gate.shouldRender(active = true, frameTimeNanos = now)
            )
            gate.didRender(now)
            assertFalse(gate.isSettled)
            now += vsync
        }
    }

    @Test
    fun aChangeMidSettleRestartsTheWholeRun() {
        val gate = FrameRateGate()
        val vsync = vsyncPeriodNanos(60f)
        var now = 1_000_000_000L

        // Burn the tail down to its last frame, then change something on that very frame.
        while (now - 1_000_000_000L < SETTLE_DURATION_NANOS - vsync) {
            gate.shouldRender(active = false, frameTimeNanos = now)
            gate.didRender(now)
            now += vsync
        }
        assertFalse("precondition: still inside the first run", gate.isSettled)
        gate.requestRender()

        val restartedAt = now
        while (!gate.isSettled) {
            if (gate.shouldRender(active = false, frameTimeNanos = now)) gate.didRender(now)
            if (gate.isSettled) break
            now += vsync
        }
        val restarted = now - restartedAt

        assertTrue(
            "a change arriving on the last frame of a settle run must buy a full run, not the " +
                "few milliseconds left over — otherwise the tail a change gets depends on when it " +
                "landed. It got $restarted ns",
            restarted >= SETTLE_DURATION_NANOS
        )
    }

    @Test
    fun requestRenderWritesSnapshotStateOnlyOnTheTransition() {
        val gate = FrameRateGate()
        gate.shouldRender(active = false, frameTimeNanos = 1_000_000_000L)   // clears dirty
        assertFalse(gate.isDirty)

        var writes = 0
        val snapshot = Snapshot.takeMutableSnapshot(writeObserver = { writes++ })
        try {
            snapshot.enter { repeat(50) { gate.requestRender() } }
            snapshot.apply().check()
        } finally {
            snapshot.dispose()
        }

        assertEquals(
            "requestRender is called from the touch dispatcher and from every Node transform " +
                "write, so it runs many times per frame on a moving scene. Writing snapshot state " +
                "on each one would invalidate derived state and wake the recomposer at exactly " +
                "the rate this change exists to remove.",
            1,
            writes
        )
    }

    // ── RenderInvalidator ────────────────────────────────────────────────────────────────────────

    @Test
    fun anInvalidatorReplaysTheRequestItReceivedBeforeAttach() {
        val invalidator = RenderInvalidator()
        val gate = FrameRateGate()
        gate.shouldRender(active = false, frameTimeNanos = 1_000_000_000L)
        assertFalse(gate.isDirty)

        // A caller that edits a material in the same composition pass that creates the scene.
        invalidator.requestRender()
        invalidator.attach(gate)

        assertTrue(
            "dropping a request made before attach would make the escape hatch quietly racy: it " +
                "would work or not depending on composition order",
            gate.isDirty
        )
    }

    @Test
    fun aDetachedInvalidatorStopsReachingTheOldGate() {
        val invalidator = RenderInvalidator()
        val gate = FrameRateGate()
        invalidator.attach(gate)
        gate.shouldRender(active = false, frameTimeNanos = 1_000_000_000L)

        invalidator.detach(gate)
        invalidator.requestRender()

        assertFalse("a disposed scene must not be kept awake by a surviving caller", gate.isDirty)
    }

    // ── A frame on screen (#3717) ────────────────────────────────────────────────────────────────

    @Test
    fun aViewIsOnScreenAtItsSecondFrame() {
        val gate = FrameRateGate()
        val invalidator = RenderInvalidator().apply { attach(gate) }
        assertFalse(invalidator.hasPresented)

        gate.didRender(frameTimeNanos = 1_000_000_000L)
        assertFalse(
            "the first frame is only handed to Filament: the scene's own programs can keep it " +
                "off the screen for a second, and a model loaded meanwhile must not wait",
            invalidator.hasPresented
        )

        gate.didRender(frameTimeNanos = 1_016_000_000L)
        assertTrue(invalidator.hasPresented)
    }

    @Test
    fun anotherViewOnTheSameGateHasDrawnNothing() {
        val gate = FrameRateGate()
        val first = Any()
        gate.presentsWith(first)
        repeat(2) { gate.didRender(frameTimeNanos = 1_000_000_000L + it) }
        assertTrue(gate.hasPresented)

        gate.presentsWith(first)
        assertTrue("the same view attached again keeps its frames", gate.hasPresented)

        // ARSceneView keeps its gate when its view is replaced.
        gate.presentsWith(Any())
        assertFalse(gate.hasPresented)
    }

    @Test
    fun aDetachedInvalidatorHasNothingOnScreen() {
        val gate = FrameRateGate()
        val invalidator = RenderInvalidator().apply { attach(gate) }
        repeat(2) { gate.didRender(frameTimeNanos = 1_000_000_000L + it) }
        assertTrue(invalidator.hasPresented)

        invalidator.detach(gate)

        assertFalse(invalidator.hasPresented)
        assertNull("a disposed view must not be compiled for", invalidator.view)
    }

    // ── The screen a model is for (#3717) ────────────────────────────────────────────────────────

    /** A screen: its view on its own gate, given [loader], having drawn [frames] frames. */
    private fun screen(loader: ModelLoader, frames: Int): Pair<FrameRateGate, RenderInvalidator> {
        val gate = FrameRateGate()
        val invalidator = RenderInvalidator().apply { attach(gate, withoutJni<View>(), loader) }
        repeat(frames) { gate.didRender(frameTimeNanos = 1_000_000_000L + it) }
        return gate to invalidator
    }

    @Test
    fun aScreenStillComposedDoesNotMakeTheFirstModelOfAnotherScreenWait() {
        // The engine is shared by default: a screen left composed (a navigation transition, two
        // panes) and the one being opened are both among its views.
        val engine = InvalidatorRegistry<String>()
        val loaderA = withoutJni<ModelLoader>()
        val loaderB = withoutJni<ModelLoader>()
        val (_, screenA) = screen(loaderA, frames = 2)
        val (_, screenB) = screen(loaderB, frames = 0)
        engine.register("engine", screenA)
        engine.register("engine", screenB)

        assertTrue(
            "B has drawn nothing: its first model must be handed out at once, whatever A shows",
            engine.registered("engine").onScreenFor(loaderB).isEmpty()
        )
        assertEquals(
            "A model A's loader loads still finds A on screen, and only A",
            listOf(screenA), engine.registered("engine").onScreenFor(loaderA)
        )
    }

    @Test
    fun twoScreensGivenTheSameLoaderBothCount() {
        val engine = InvalidatorRegistry<String>()
        val loader = withoutJni<ModelLoader>()
        val (_, first) = screen(loader, frames = 2)
        val (_, second) = screen(loader, frames = 2)
        engine.register("engine", first)
        engine.register("engine", second)

        assertEquals(listOf(first, second), engine.registered("engine").onScreenFor(loader))
    }

    @Test
    fun aPausedScreenHasToDrawAgainToCount() {
        val loader = withoutJni<ModelLoader>()
        val (gate, invalidator) = screen(loader, frames = 2)
        assertEquals(listOf(invalidator), listOf(invalidator).onScreenFor(loader))

        gate.restartPresenting()
        assertTrue(listOf(invalidator).onScreenFor(loader).isEmpty())

        repeat(2) { gate.didRender(frameTimeNanos = 2_000_000_000L + it) }
        assertEquals(listOf(invalidator), listOf(invalidator).onScreenFor(loader))
    }

    @Test
    fun aViewDetachedAndAttachedAgainHasDrawnNothing() {
        // What ARSceneView does when its host pauses.
        val loader = withoutJni<ModelLoader>()
        val view = withoutJni<View>()
        val gate = FrameRateGate()
        val invalidator = RenderInvalidator().apply { attach(gate, view, loader) }
        repeat(2) { gate.didRender(frameTimeNanos = 1_000_000_000L + it) }
        assertTrue(invalidator.hasPresented)

        invalidator.detach(gate)
        assertNull("a disposed view must not keep its loader", invalidator.modelLoader)
        invalidator.attach(gate, view, loader)

        assertFalse(invalidator.hasPresented)
    }

    // ── Scene → invalidator registry (#3723) ─────────────────────────────────────────────────────

    /** A view as the registry sees it: its invalidator wired to its own gate, parked. */
    private fun parkedView(): Pair<RenderInvalidator, FrameRateGate> {
        val gate = FrameRateGate()
        gate.shouldRender(active = false, frameTimeNanos = 1_000_000_000L)
        return RenderInvalidator().also { it.attach(gate) } to gate
    }

    @Test
    fun twoViewsOnOneSceneAreBothWokenByOneInvalidation() {
        val registry = InvalidatorRegistry<Any>()
        val scene = Any()
        val (first, firstGate) = parkedView()
        val (second, secondGate) = parkedView()
        registry.register(scene, first)
        registry.register(scene, second)

        registry.requestRender(scene)

        assertTrue(
            "the first view to register was overwritten: a node change on a shared scene would " +
                "freeze it under OnDemand while the second view drew frames for nothing",
            firstGate.isDirty
        )
        assertTrue(secondGate.isDirty)
    }

    @Test
    fun unregisteringOneViewKeepsTheOtherWaking() {
        val registry = InvalidatorRegistry<Any>()
        val scene = Any()
        val (leaving, leavingGate) = parkedView()
        val (staying, stayingGate) = parkedView()
        registry.register(scene, leaving)
        registry.register(scene, staying)

        registry.unregister(scene, leaving)
        registry.requestRender(scene)

        assertTrue(
            "the view that left composition took the shared entry with it: the surviving view " +
                "stopped waking on node changes",
            stayingGate.isDirty
        )
        assertFalse("a view that left must no longer be requested", leavingGate.isDirty)
        assertEquals(listOf(staying), registry.registered(scene))
    }

    @Test
    fun registeringTheSameInvalidatorTwiceKeepsOneEntry() {
        val registry = InvalidatorRegistry<Any>()
        val scene = Any()
        val (view, _) = parkedView()
        registry.register(scene, view)
        registry.register(scene, view)

        assertEquals(1, registry.registered(scene).size)
        registry.unregister(scene, view)
        assertTrue(registry.registered(scene).isEmpty())
        assertNull(registry.latest(scene))
    }

    @Test
    fun unregisterAllStillClearsTheScene() {
        val registry = InvalidatorRegistry<Any>()
        val scene = Any()
        registry.register(scene, parkedView().first)
        registry.register(scene, parkedView().first)

        registry.unregisterAll(scene)

        assertTrue(registry.registered(scene).isEmpty())
    }

    @Test
    fun anUnknownSceneIsANoOp() {
        val registry = InvalidatorRegistry<Any>()
        registry.requestRender(Any())
        registry.unregister(Any(), RenderInvalidator())
        assertNull(registry.latest(Any()))
    }

    // ── Pull sources ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun everyPullSourceAloneKeepsTheSceneActive() {
        val none = BooleanArray(8)
        assertFalse(
            isSceneFrameActive(none[0], none[1], none[2], none[3], none[4], none[5], none[6], none[7])
        )
        repeat(none.size) { i ->
            val one = none.copyOf().also { it[i] = true }
            assertTrue(
                "pull source #$i must alone be enough to hold the cadence: each one is a state " +
                    "that lasts many frames and sends no event of its own",
                isSceneFrameActive(one[0], one[1], one[2], one[3], one[4], one[5], one[6], one[7])
            )
        }
    }

    // ── Cadence vote ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun theVoteAsksForTheDisplayMaximumWhileSomethingMovesAndRestsAfter() {
        assertEquals(
            "max cadence during the gesture and the animation",
            120f,
            frameRateVote(FrameRatePolicy.OnDemand(), active = true, maxRefreshRate = 120f),
            0f
        )
        assertEquals(
            "rest afterwards: 0 means 'no preference', which is what lets a variable refresh rate " +
                "panel drop to its idle mode — it is not a request for zero frames",
            0f,
            frameRateVote(FrameRatePolicy.OnDemand(), active = false, maxRefreshRate = 120f),
            0f
        )
        assertEquals(
            120f,
            frameRateVote(FrameRatePolicy.Continuous(), active = false, maxRefreshRate = 120f),
            0f
        )
        assertEquals(
            "an unknown display gets no vote rather than a guessed number it may not support",
            0f,
            frameRateVote(FrameRatePolicy.Continuous(), active = true, maxRefreshRate = null),
            0f
        )
    }

    @Test
    fun theVoteCarriesTheCapOnEitherMode() {
        assertEquals(
            "a Continuous scene capped at 30 asks the panel for 30, not for its maximum: a " +
                "variable refresh rate panel held at 120 to serve frames the cap forbids is the " +
                "exact power draw the cap exists to avoid",
            30f,
            frameRateVote(FrameRatePolicy.Continuous(maxFps = 30), active = false, 120f),
            0f
        )
        assertEquals(
            "an on-demand scene that woke up is drawing, and it is drawing at its cap",
            30f,
            frameRateVote(FrameRatePolicy.OnDemand(maxFps = 30), active = true, 120f),
            0f
        )
        assertEquals(
            "an on-demand scene at rest still withdraws the vote, cap or no cap",
            0f,
            frameRateVote(FrameRatePolicy.OnDemand(maxFps = 30), active = false, 120f),
            0f
        )
    }

    // ── The maxFps cap, on a display that is not 60 Hz ────────────────────────────────────────
    //
    // #3108 blocker 4. The slack used to be `8_000_000L`, "half a 60 Hz vsync", and every test ran
    // at 60 Hz. On a 120 Hz panel that constant is larger than a whole vsync (8.33 ms), so every
    // vsync cleared the deadline and the cap capped nothing. The emulator is locked at 60 Hz, so
    // this is the only instrument that reaches the 90 and 120 Hz cases; the on-device figures are
    // still owed to a Pixel 9.

    private fun presentedInOneSecond(fps: Int, refreshRate: Float) =
        presentedInOneSecond(FrameRatePolicy.Continuous(maxFps = fps), refreshRate)

    @Test
    fun aCapIsNeverExceededOnA120HzPanel() {
        // The regression this pins: with the old constant slack this read 120.
        val presented = presentedInOneSecond(fps = 90, refreshRate = 120f)
        assertTrue(
            "maxFps = 90 must never present faster than 90 on a 120 Hz panel — it read $presented",
            presented <= 90
        )
        assertEquals(
            "90 is not reachable on 120 Hz vsyncs; of the two reachable neighbours only 60 " +
                "honours \"never faster than fps\"",
            60,
            presented
        )
    }

    @Test
    fun aCapIsNeverExceededOnA90HzPanel() {
        val presented = presentedInOneSecond(fps = 60, refreshRate = 90f)
        assertTrue(
            "maxFps = 60 must never present faster than 60 on a 90 Hz panel — it read $presented",
            presented <= 60
        )
        assertEquals("one frame every two vsyncs of 90 Hz", 45, presented)
    }

    @Test
    fun a30HzCapHoldsAtBoth60And120Hz() {
        assertEquals("30 divides 60 exactly", 30, presentedInOneSecond(fps = 30, refreshRate = 60f))
        assertEquals(
            "30 divides 120 exactly too — one frame every fourth vsync",
            30,
            presentedInOneSecond(fps = 30, refreshRate = 120f)
        )
    }

    @Test
    fun aCapAtOrAboveTheRefreshRatePresentsEveryVsync() {
        assertEquals(
            "maxFps = 60 on a 60 Hz panel is every vsync, not every other one",
            60,
            presentedInOneSecond(fps = 60, refreshRate = 60f)
        )
        assertEquals(
            "asking for more than the panel can give presents every vsync, never more",
            60,
            presentedInOneSecond(fps = 120, refreshRate = 60f)
        )
    }

    @Test
    fun aPanelThatIsReally59Point94HzStillMeetsA30FpsCap() {
        // Two vsyncs of 59.94 Hz measure 33.37 ms against a 33.33 ms request: a strict `ceil`
        // would round those up to three vsyncs and deliver 20 fps from a 30 fps cap.
        val presented = presentedInOneSecond(fps = 30, refreshRate = 59.94f)
        assertTrue("expected ~30 frames, got $presented", presented in 29..30)
    }

    @Test
    fun anUnknownDisplayFallsBackToAStrictDeadline() {
        assertEquals(0L, vsyncPeriodNanos(null))
        assertEquals(0L, vsyncPeriodNanos(0f))
        // No phase lock available, so the deadline is compared as asked.
        assertTrue(shouldPresentAtCap(30, 1_000_000_000L + 33_400_000L, 1_000_000_000L, 0L))
        assertFalse(shouldPresentAtCap(30, 1_000_000_000L + 33_000_000L, 1_000_000_000L, 0L))
    }

    @Test
    fun theFirstFrameIsNeverHeldBackByACap() {
        assertTrue(shouldPresentAtCap(1, 0L, 0L, vsyncPeriodNanos(60f)))
    }

    @Test
    fun aCapNeverVotesAboveWhatThePanelCanDo() {
        assertEquals(
            "a 240 fps cap on a 120 Hz panel votes 120, not a number the panel cannot honour",
            120f,
            frameRateVote(FrameRatePolicy.Continuous(maxFps = 240), active = true, 120f),
            0f
        )
        assertEquals(
            120f,
            frameRateVote(FrameRatePolicy.OnDemand(maxFps = 240), active = true, 120f),
            0f
        )
    }

    // ── The cap and the mode, composed ───────────────────────────────────────────────────────────
    //
    // The two questions are independent — *when* may a frame be drawn, and *how fast at most* — and
    // the old three-case shape (OnDemand | Continuous | Capped(fps)) could not express their
    // product: asking for a cap silently meant "and draw every frame, forever", so the one
    // combination a battery-conscious caller actually wants — render on demand, and even then never
    // faster than N — was unreachable. These pin the product itself, on [shouldPresentFrame], which
    // is the whole of `SceneView`'s per-frame decision.

    /** Frames presented over one virtual second of [refreshRate] vsyncs, gate always saying yes. */
    private fun presentedInOneSecond(policy: FrameRatePolicy, refreshRate: Float): Int {
        val vsync = vsyncPeriodNanos(refreshRate)
        // Not 0, which means "no frame presented yet" to the cap.
        val base = 1_000_000_000L
        var last = 0L
        var presented = 0
        for (i in 0 until refreshRate.toInt()) {
            val now = base + i * vsync
            if (shouldPresentFrame(policy, now, last, vsync) { true }) {
                presented++
                last = now
            }
        }
        return presented
    }

    @Test
    fun aCapAppliesToAnOnDemandSceneThatWokeUp() {
        assertEquals(
            "a scene that renders on demand and is currently being dragged must still honour its " +
                "cap: 30 fps on a 60 Hz panel is every other vsync",
            30,
            presentedInOneSecond(FrameRatePolicy.OnDemand(maxFps = 30), refreshRate = 60f)
        )
        assertEquals(
            "the same cap on the same scene drawn unconditionally",
            30,
            presentedInOneSecond(FrameRatePolicy.Continuous(maxFps = 30), refreshRate = 60f)
        )
    }

    @Test
    fun anUncappedPolicyPresentsOnEveryVsyncInEitherMode() {
        assertEquals(60, presentedInOneSecond(FrameRatePolicy.OnDemand(), refreshRate = 60f))
        assertEquals(120, presentedInOneSecond(FrameRatePolicy.Continuous(), refreshRate = 120f))
    }

    @Test
    fun aCappedTickNeverConsumesTheGatesInvalidation() {
        // The gate's read is *consuming*: it clears the dirty flag and re-arms the settle window.
        // So the cap has to be asked first. Asked the other way round, a change landing between two
        // capped ticks would be spent on a frame that is never drawn, and the screen would keep
        // showing the old picture until something else invalidated — a dropped frame turning into a
        // stale one, which is the "frozen image" family this whole change is trying to close.
        var pendingChange = true
        var gateReads = 0
        val vsync = vsyncPeriodNanos(60f)
        val lastPresent = 1_000_000_000L

        val presented = shouldPresentFrame(
            policy = FrameRatePolicy.OnDemand(maxFps = 30),
            frameTimeNanos = lastPresent + vsync,   // one vsync too early for a 30 fps cap
            lastPresentNanos = lastPresent,
            vsyncPeriodNanos = vsync
        ) {
            gateReads++
            pendingChange.also { pendingChange = false }
        }

        assertFalse("the cap forbids this tick", presented)
        assertEquals("the gate must not even be asked on a tick the cap forbids", 0, gateReads)
        assertTrue(
            "the invalidation must survive to the first tick the cap allows",
            pendingChange
        )
    }

    // --- The `isLoading` pull source -------------------------------------------------------------
    //
    // Measured on emulator-5554 before the fix: the `materials` and `debug-overlay` demos presented
    // 60 frames/s at rest with ZERO `requestRender()` calls, because `isLoading` was
    // `modelLoader.progress < 1f` and Filament's `asyncGetLoadProgress()` reports 0 — not 1 — for a
    // loader that was never asked to load anything. Neither screen loads a glTF file.

    @Test
    fun aSceneThatNeverStartedAnAsyncLoadIsNotLoading() {
        assertFalse(
            "a loader that was never asked for an async load reports progress 0, which the old " +
                "`progress < 1f` read as \"still loading\" for the lifetime of the view — every " +
                "procedural scene held at full cadence with a correct picture on screen",
            isAsyncLoadPending(loadStarted = false, progress = 0f)
        )
    }

    @Test
    fun aLoadInFlightKeepsTheSceneActive() {
        assertTrue(
            "texture finalisation happens inside the frame loop: parking here renders untextured",
            isAsyncLoadPending(loadStarted = true, progress = 0f)
        )
        assertTrue(isAsyncLoadPending(loadStarted = true, progress = 0.4f))
    }

    @Test
    fun aFinishedLoadStopsKeepingTheSceneActive() {
        assertFalse(isAsyncLoadPending(loadStarted = true, progress = 1f))
    }
}

/** A native type the registry only compares by identity. */
private inline fun <reified T> withoutJni(): T {
    val unsafeClass = Class.forName("sun.misc.Unsafe")
    val unsafe = unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
    return unsafeClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, T::class.java) as T
}
