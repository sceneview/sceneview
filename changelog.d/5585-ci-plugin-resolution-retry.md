<!-- category: Tests -->
- **CI reruns a build step when a Gradle plugin cannot be resolved before any task ran.** It happened twice on 2026-12-09 with the Kotlin plugin, and both jobs passed on a plain rerun. A compilation or test failure is never rerun.
