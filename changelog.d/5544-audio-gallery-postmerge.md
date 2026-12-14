<!-- category: Fixed -->
- **Android spatial audio applies pitch changes as soon as playback starts.** A pitch change during preparation or while paused takes effect on the next play. A replay can still be paused or stopped when the previous clip's completion arrives late.
- **Demo app: The gallery reuses completed files when retrying an interrupted download.** Retry opens the cached model again if the viewer runs out of memory and downloads a fresh copy if the model files appear damaged. If the model requires an unsupported glTF extension, the viewer names it and offers Back to gallery.
