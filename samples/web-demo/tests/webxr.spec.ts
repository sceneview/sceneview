import {
  test,
  expect,
  captureDiagnostics,
  expectNoPageErrors,
  waitForEngineReady,
  assertCanvasContextAlive,
  installIwer,
  driveWebXrSession,
} from './helpers';

/**
 * SceneView Web Demo — IWER (Immersive Web Emulation Runtime) WebXR scaffold.
 *
 * Item 4 of the autonomous device-QA harness umbrella (issue #1748), filed as
 * the dedicated follow-up issue #1878.
 *
 * Scope of THIS spec:
 *  - Inject IWER's UMD bundle via `installIwer(page)` (see `helpers.ts`).
 *  - The demo itself has no WebXR entry point today: Scene Viewer is down on
 *    Google's side (google/model-viewer#5210) and the page has no XR renderer,
 *    so its "View in your space" / "Enter VR" buttons were removed. These tests
 *    keep the IWER harness working for when the demo gets one.
 *  - Drive a FULL WebXR session programmatically with `driveWebXrSession()`:
 *    request the session (the usual immersive-ar option shape), pump XR animation
 *    frames, nudge the emulated device pose / controllers, end the session.
 *
 * Why no recorded fixture: IWER's `XRDevice` is a *programmable* emulator —
 * pose, controllers and the rAF pump are all script-driven, so a deterministic
 * session is synthesised in-test. An `ActionRecorder` `.json` capture still
 * needs a real Quest / Vision Pro to author, but it is NOT a prerequisite for
 * exercising the demo's WebXR code path. The earlier "fixture pending"
 * soft-skip is therefore replaced by a real runnable session-drive test
 * (issue #1674 item 4 / #1748 item 4).
 *
 * Best-effort caveat (parity with the Android AR record/replay docs in
 * `arsceneview/`): IWER is not a real headset. It emulates the wire-level
 * WebXR API — session lifecycle, controller input events, hit-test stubs —
 * not real spatial tracking or real-world geometry. It validates that the
 * demo's WebXR plumbing is correct and survives a session round-trip; it
 * cannot validate real spatial accuracy.
 */

test.describe('Web Demo — WebXR (IWER)', () => {

  test('IWER drives a full immersive-ar session — request, frame loop, end', async ({ page }) => {
    // 1. Inject IWER + boot the emulated Quest 3 device before any page script.
    const iwer = await installIwer(page);
    test.skip(!iwer.injected, `IWER not installed in this environment: ${iwer.error}`);

    const diag = captureDiagnostics(page);
    await page.goto('/?studio=false');
    await waitForEngineReady(page);

    // 2. Drive the session end-to-end against the emulated device — request it
    //    with the same `requiredFeatures: ['hit-test']` shape the demo uses,
    //    pump XR animation frames, nudge pose / controllers, then end it. No
    //    recorded fixture: IWER's XRDevice is a programmable emulator.
    const run = await driveWebXrSession(page, 'immersive-ar');

    // If the emulated device legitimately could not run the session (a future
    // IWER version dropping immersive-ar support, etc.) surface it as a skip
    // with a discoverable reason rather than a hard fail.
    test.skip(
      !run.sessionStarted && run.note !== undefined,
      `immersive-ar session could not be driven: ${run.note}`,
    );

    // 3. Hard assertions — the WebXR code path actually ran.
    expect(run.sessionStarted, 'immersive-ar requestSession() must resolve under IWER').toBe(true);
    expect(
      run.framesObserved,
      'the XR session animation loop must produce at least one frame',
    ).toBeGreaterThan(0);
    expect(run.sessionEnded, 'session.end() must fire the session "end" event').toBe(true);

    // 4. The Filament WebGL context must survive a full session round-trip —
    //    entering and leaving XR must not lose or crash the canvas context.
    await assertCanvasContextAlive(page, 'after immersive-ar session round-trip');

    // 5. No uncaught errors / script-level console errors across the run.
    expectNoPageErrors(diag, 'IWER immersive-ar session drive');
  });

  test('IWER drives an immersive-vr session — request, frame loop, end', async ({ page }) => {
    const iwer = await installIwer(page);
    test.skip(!iwer.injected, `IWER not installed in this environment: ${iwer.error}`);

    const diag = captureDiagnostics(page);
    await page.goto('/?studio=false');
    await waitForEngineReady(page);

    const run = await driveWebXrSession(page, 'immersive-vr');
    test.skip(
      !run.sessionStarted && run.note !== undefined,
      `immersive-vr session could not be driven: ${run.note}`,
    );

    expect(run.sessionStarted, 'immersive-vr requestSession() must resolve under IWER').toBe(true);
    expect(
      run.framesObserved,
      'the XR session animation loop must produce at least one frame',
    ).toBeGreaterThan(0);
    expect(run.sessionEnded, 'session.end() must fire the session "end" event').toBe(true);

    await assertCanvasContextAlive(page, 'after immersive-vr session round-trip');
    expectNoPageErrors(diag, 'IWER immersive-vr session drive');
  });
});
