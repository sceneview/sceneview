<!-- category: Fixed -->
- **iOS Rerun bridge:** reuse waiting connections, isolate socket generations and finish pending save/share callbacks exactly once on disconnect, failure, EOF or ACK timeout. Late callbacks cannot affect a reconnected session.
- **iOS depth visualization:** rotate sensor depth for the presenting window in all four interface orientations, then apply one centred aspect-fill crop over the camera.
