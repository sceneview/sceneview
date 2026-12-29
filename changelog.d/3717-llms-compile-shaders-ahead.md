<!-- category: Docs -->
- **`llms.txt` explains `modelLoader.compileShadersAhead` ([#3717](https://github.com/sceneview/sceneview/issues/3717)).** By default the scene keeps drawing during a model swap and the new model is complete 0.2 to 0.85 s later. With `false` it comes sooner, but the picture freezes. Measured on four phones, in a debug build.
