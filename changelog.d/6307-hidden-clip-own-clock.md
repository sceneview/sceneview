<!-- category: Fixed -->
- **Changing the speed of a hidden Android model no longer freezes clips started on a separate app clock.** Pass the same time base to `PlayingAnimation(startTime = …)` and `onFrame`. `playAnimation()` and `autoAnimate` still use `System.nanoTime()`.
