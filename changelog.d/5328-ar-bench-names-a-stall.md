<!-- category: Tests -->
- **The AR replay bench says where a frozen app is blocked.** Android ends a test app that does not answer for 5 seconds and leaves no trace. The bench now logs the main thread's stack. It replays once only when the block is inside ARCore's own pause, which takes seconds on the CI emulator and milliseconds on a phone. Any other block stays red.
