<!-- category: Added -->
- **`onPartTap` tells which part of a model was tapped, and `ModelPart` changes it
  ([#4386](https://github.com/sceneview/sceneview/issues/4386)).** In
  `ModelNode(modelInstance = chair, onPartTap = { part, worldPosition -> selected = part })`, `part` is
  the piece of the glTF model drawn under the finger: the seat, not only the chair. It is found on the
  triangles of the model, where the node and its animation have them, and `worldPosition` is the point
  touched. `part.setColor(Color.Red)` recolors that part only, `part.copyMaterialInstance()` gives it a
  material of its own for anything else, `part.reset()` undoes. The parts that share its glTF material
  and the other instances of the model keep theirs. `ModelNode.parts` lists them all, and
  `CollisionSystem.nearestPart` gives the one a ray meets and the point it meets, as a `ModelPartHit`.
- **Every loaded model now keeps its triangles in Java memory, for `onPartTap`: about 1.3 MB for
  100,000, and at most 24 MB for all the models of the app.** Past that, past a million triangles in one
  model, or when it is compressed with Draco or meshopt, the parts of a model are told by their boxes.
- **Demo app: "Select objects" has a toaster that answers part by part.** Tap its body, its lever or
  a letter of its name to color it, and again to undo.
