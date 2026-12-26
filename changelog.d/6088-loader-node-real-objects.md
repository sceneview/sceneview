<!-- category: Tests -->
- **Loader and node tests run the real classes ([#6088](https://github.com/sceneview/sceneview/pull/6088)).** Destroying a material or environment loader, the state of a node and its identical transform writes were tested through reflection or copies. They now run on the real objects, and the loader tests share one GLB writer and one set of waiting helpers.
