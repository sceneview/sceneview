<!-- category: Changed -->
- **Build: the Gradle daemon heap is 3 GB instead of 4.** A cold recompile of `sceneview`, `arsceneview` and the Android demo, with the Kotlin compiler inside the daemon, took 80 s at 3 GB against 84 s at 4 GB on a 16 GB Mac (two runs each, December 7), and the daemon peaked at 2.8 to 3.1 GB instead of 3.1. Jobs that need more still override it.
