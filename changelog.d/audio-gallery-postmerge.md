<!-- category: Fixed -->
- **Android spatial audio applies pitch changes as soon as playback starts.** A pitch change during preparation or while paused takes effect on the next play. A replay can still be paused or stopped when the previous clip's completion arrives late.
- **The demo gallery reuses completed files when retrying an interrupted download.** If the viewer cannot decode a downloaded model, Retry fetches a fresh copy of the whole model. If the model requires an unsupported glTF extension, the viewer names it and offers Back to gallery.
