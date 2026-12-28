<!-- category: Fixed -->
- **Idle Android scenes stop asking for frames.** A paused or hidden model lets the scene sleep unless a moving clip can still drive a camera or light. A hidden model catches up on the first visible frame. The first `Hotspot` added at rest appears immediately.
- **Android scenes resume drawing after a surface or renderer change.** Both 3D and AR wait for a surface once pending resources are released. A new lifecycle owner controls rendering immediately.
- **Switching to `animationName = "Walk"` stops the other automatic clips.** Clips started separately by the app keep playing.
- **Retrying a model download fetches fresh bytes after a parse failure.** An HTML error page served with HTTP 200 no longer blocks retries.
