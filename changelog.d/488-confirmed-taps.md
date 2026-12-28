<!-- category: Added -->
- **Tap a model or place one on a plane (Android).** `SceneView(onTap = { hit -> … })` and
  `ARSceneView(onTap = { hit -> … })` report the node, pixel and world position of a confirmed
  single tap. In AR, `hit.createAnchorOrNull()` anchors a tracked plane only when no touchable
  node blocks it. Use `onTapOnPlane = { hit, plane -> … }` to filter by plane type.
  If you passed every argument positionally, name the final `content = …` argument.
