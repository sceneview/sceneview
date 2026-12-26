<!-- category: Fixed -->
- **A push sets off a `PhysicsBody` at rest ([#6102](https://github.com/sceneview/sceneview/issues/6102)).** Writing a `velocity` other than zero wakes a body that sleeps, and asks its idle scene for a frame. It was ignored. `PhysicsNode` still reads `linearVelocity` once, so recomposing it never relaunches a body.
