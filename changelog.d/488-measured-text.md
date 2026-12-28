<!-- category: Changed -->
<!-- breaking -->
- **Android Compose labels fit their text.** `TextNode("Hello", height = 0.1f, color = Color.Red)` faces the camera unless given a `rotation`. Remove pixel `fontSize`, use `height` and optional `maxWidth` in meters for the old quad dimensions and convert ARGB with `color = Color(textColor)` and `backgroundColor = Color(argb)`. Use `rotation = Rotation(0f)` to keep a label fixed to its parent.
