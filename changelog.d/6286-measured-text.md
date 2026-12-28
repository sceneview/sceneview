<!-- category: Changed -->
<!-- breaking -->
- **A label fits its text and faces you (Android) ([#6286](https://github.com/sceneview/sceneview/pull/6286)).** `TextNode("Hello")` measures its text, is 10 cm tall and turns to the camera; it used to be a fixed 60 × 20 cm panel. Write `TextNode("Hello", height = 0.15f, color = Color.Red)`: `height`, and `maxWidth` if you need one, replace `fontSize`, `heightMeters` and `widthMeters`, and colors are Compose colors, `Color(argb)` for an old value. Any `rotation`, even `Rotation(0f)`, keeps the label fixed to its parent.
