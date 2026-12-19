<!-- category: Fixed -->
- **Leaving a screen with an online video could freeze the app.** `rememberMediaPlayer` released its player on the main thread, where `MediaPlayer.release()` waits for a pending network read. The release now runs on its own thread.
- **Demo app: leaving Shared anchors or Portrait focus is safe.** Both screens called ARCore after its session had started to close, which can crash the app.
- **Demo app: Move works in Camera & object controls.** With Move on, one finger now slides the scooter across the floor.
