<!-- category: Tests -->
- **Fewer tests around the scene and the render loop, same protection ([#6086](https://github.com/sceneview/sceneview/pull/6086)).** Tests that never ran the SDK or repeated another one are gone. 123 lines of the library were broken one at a time: every break that a test caught before is still caught.
