<!-- category: Changed -->
<!-- breaking -->
- **What to check when you upgrade from 4.83 ([migration guide](https://sceneview.dev/docs/migration/)).** `ModelNode` takes `onPartTap` before `apply` ([#4386](https://github.com/sceneview/sceneview/issues/4386)): a call that passes `apply` by position must name it, and a `ModelNode` subclass can no longer declare its own `parts` or `onPartTap`. The `ImageNode` composable follows a new `size`, `center` or `normal`, and `VideoNode` a new `size`: in 4.83 only their first values counted ([#6102](https://github.com/sceneview/sceneview/issues/6102)).
