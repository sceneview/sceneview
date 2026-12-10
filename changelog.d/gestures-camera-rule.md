<!-- category: Changed -->
- Double tap now toggles between a close-up and the initial framing instead of zooming x2 each time; two-finger tap no longer zooms out. Set `doubleTapPolicy = DoubleTapPolicy.ZoomByFactor` to keep the previous behaviour.
- Zoom bounds now default to 0.20–6.0 times the initial camera distance, including double-tap targets.
- Orbit pitch now defaults to 5–85 degrees above the horizon. Set `orbitPitchLimit = OrbitPitchLimit.FreeOrbit` for -85–85 degrees.
- Default pinch inertia now has a 0.25 s time constant; orbit and pan retain 0.35 s.
- Close-up/home transitions restore the distance, pivot and orbit angles over 450 ms with `CubicBezier(0.22, 1.0, 0.36, 1.0)` and jump when system animations are disabled. The optional `doubleTapHitTest` hook supplies a close-up pivot; `modelBoundingRadius` supplies the subject radius when known.
