<!-- category: Added -->
- **Android scenes can adapt to slow frames ([#6060](https://github.com/sceneview/sceneview/pull/6060)).** Pass `RenderQuality.Adaptive` to one `SceneView` or provide it through `LocalRenderQuality`. Moving scenes can lower resolution and simplify shading. On-demand scenes restore full detail at rest. The default stays the same. Add an `Adaptive` branch to exhaustive `when` expressions over `RenderQuality`.

<!-- category: Changed -->
- **Demo app: detail adjusts during motion.** On slower phones, demos such as Rolling balls and Camera gestures can reduce detail while you move. Lighting starts with MSAA off and follows your switches once you change them.
