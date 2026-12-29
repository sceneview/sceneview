<!-- category: Added -->
- **The size of an animated model as it opens, on Android ([#6010](https://github.com/sceneview/sceneview/issues/6010)).** `modelLoader.firstFrameBounds("models/train.glb")`, in a coroutine, gives the box of a model on the first frame of its animation, for files whose parts lie anywhere at rest. Sizing, framing and collision still read the rest pose.
