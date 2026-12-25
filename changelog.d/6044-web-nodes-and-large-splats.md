<!-- category: Fixed -->
- **Web: large splat clouds are complete ([#6044](https://github.com/sceneview/sceneview/pull/6044)).** Clouds above 32,767 splats lost some of them, because Filament draws at most 32,767 instances per renderable.
- **Web: `Node(engine)` works without an entity ([#6044](https://github.com/sceneview/sceneview/pull/6044)).** The default value of the nine public node constructors always threw.
