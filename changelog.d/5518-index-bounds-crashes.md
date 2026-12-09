<!-- category: Fixed -->
- **Preserve sparse glTF indices on Apple platforms.** Index patches stay in `UInt32` without floating-point rounding; malformed index types and out-of-range vertex references throw a loading error instead of trapping.
- **Ignore out-of-range animation indices on Android and Apple platforms.** Negative indices follow the existing no-op contract. Apple playback registries discard invalid controllers before tracking new playback and skip them during pause/resume.
