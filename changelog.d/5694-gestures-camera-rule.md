<!-- category: Changed -->
- Double tap now toggles between a close-up and the initial framing instead of zooming x2 each time; two-finger tap no longer zooms out. Set `doubleTapPolicy = DoubleTapPolicy.ZoomByFactor` to keep the previous behavior.
- Zoom bounds now default to 0.20–6.0 times the initial camera distance, including double-tap targets.
- Home and seed poses are taken verbatim. User orbit deltas default to 5–85 degrees above the horizon, extended to include home pitch. Set `orbitPitchLimit = OrbitPitchLimit.FreeOrbit` for -85–85 degrees.
- Default pinch inertia, including `FovZoomCameraManipulator`, now has a 0.25 s time constant; orbit and pan retain 0.35 s.
- Close-up/home transitions restore the distance, pivot and orbit angles over 450 ms with `CubicBezier(0.22, 1.0, 0.36, 1.0)` and jump when system animations are disabled. The optional `doubleTapHitTest` hook supplies a close-up pivot; `modelBoundingRadius` supplies the subject radius when known.
- External native manipulator moves are reflected in the visible pose; `resetHome()` adopts its current look-at as the new pose and home.
- `DEFAULT_DOUBLE_TAP_ZOOM_DURATION_SECONDS` remains 0.3 s for legacy consumers; `DEFAULT_CLOSE_UP_HOME_DURATION_SECONDS` is 0.45 s.
- Close-ups within the home tolerance still toggle back home. External native pans preserve orbit radius, stationary camera frames reuse primitive look-at buffers, and disabling system animations also skips transitions on Android 7.0 and 7.1.
