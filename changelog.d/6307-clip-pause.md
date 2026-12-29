<!-- category: Fixed -->
- **Android model animations resume where you paused them.** Changing speed or direction keeps the current pose, and stopping the last paused clip updates the framing and ground shadow. With `ModelAnimationState`, `progress` now goes down while a clip plays backward. One `PlayingAnimation` still drives several clips or models at once, each on its own length.
