<!-- category: Added -->
- **`RenderQuality.Adaptive`: the default look, kept fluid on a weak phone ([#6060](https://github.com/sceneview/sceneview/pull/6060)).** A scene that costs more than 33 ms per frame is drawn at a lower resolution while it moves, then with simpler shadows and no SSAO if that is not enough. At rest, and on a phone that keeps up, it looks exactly like `RenderQuality.Default`. An option you set yourself on the `View` is never touched. Pass it to one `SceneView`, or to all of them with the new `LocalRenderQuality`. A `when` over `RenderQuality` without an `else` needs one more branch.

<!-- category: Performance -->
- **Demo app: demos adapt to phones with a small graphics chip.** Rolling balls, Lighting, Camera gestures and others drop some detail while they move when the phone cannot keep up, and come back sharp when they stop.
