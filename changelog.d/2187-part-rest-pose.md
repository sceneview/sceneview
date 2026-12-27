<!-- category: Fixed -->
- **Turning a glTF part keeps it in place on Android.** A door you turn with `door.rotation = Rotation(y = 90f)` keeps its position and scale. The local properties of each node in `modelNode.nodes` reflect the pose in the file and follow the model's animation.
