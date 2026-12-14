<!-- category: Tests -->
- **Build: Google Maven is asked before Maven Central ([#5328](https://github.com/sceneview/sceneview/issues/5328)).** `settings.gradle` lists Google Maven first, filtered to the `androidx`, `com.android` and `com.google` groups, so a 429 from Maven Central no longer fails a build on an artifact that only Google hosts (nightly of 2026-12-07, `androidx.test.ext:junit`).
