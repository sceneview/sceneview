<!-- category: Added -->
<!-- breaking -->
- **A lighter touch on a heavy Android scene ([#6160](https://github.com/sceneview/sceneview/pull/6160)).** With `SceneView(renderQuality = RenderQuality.Adaptive)`, a slow drag can make the next one start at a lower resolution. Lift your finger and the picture sharpens again. The preset and `LocalRenderQuality` are experimental. The default stays the same. If a `when` lists every `RenderQuality`, add `Adaptive`.
