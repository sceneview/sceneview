<!-- category: Fixed -->
- **Android phones joining a shared AR room together can recover missing objects if another phone leaves ([#4435](https://github.com/sceneview/sceneview/issues/4435)).** The remaining phones resend the anchor ID, placements and removals they learned from that phone. A phone that reconnects during the transfer can catch up on edits it missed.
