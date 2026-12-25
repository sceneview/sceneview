<!-- category: Fixed -->
- **Core geometry and file readers.** `generateExtrude()` along a straight path no longer gives NaN vertices, `lookAt(eye, target)` aims at the target wherever the eye is, and a corrupt PLY file throws `PlyParseException` instead of exhausting the memory of the app ([#6036](https://github.com/sceneview/sceneview/pull/6036)).
