<!-- category: Fixed -->
- **Leaving a screen with an online video could freeze the app ([#5944](https://github.com/sceneview/sceneview/pull/5944)).** `rememberMediaPlayer` released its player on the main thread, where `MediaPlayer.release()` waits for a pending network read. The release now runs on its own thread, so the player can still hold its decoder for a moment after the screen is gone.
- **Demo app: leaving Shared anchors or Portrait focus is safe ([#5944](https://github.com/sceneview/sceneview/pull/5944)).** Both screens called ARCore after its session had started to close, which can crash the app.
- **Demo app: Move works in Camera & object controls ([#5944](https://github.com/sceneview/sceneview/pull/5944)).** With Move on, one finger now slides the scooter across the floor.
