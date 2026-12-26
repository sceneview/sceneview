<!-- category: Added -->
- **`onPartTap` tells which part of a model was tapped, and `ModelPart` changes it
  ([#4386](https://github.com/sceneview/sceneview/issues/4386)).** In
  `ModelNode(modelInstance = chair, onPartTap = { part -> selected = part })`, `part` is the piece of
  the glTF model drawn under the finger: the seat, not only the chair. It is found on the triangles of
  the model, where the node and its animation have them. `part.setColor(Color.Red)` recolors that part
  only, `part.materialInstance` is a material of its own for anything else, `part.reset()` undoes. The
  parts that share its glTF material and the other instances of the model keep theirs.
  `ModelNode.parts` lists them all, and `HitResult.part` gives the one a hit test met. A model
  compressed with Draco or meshopt, or of more than a million triangles, is told by the box of each
  part.
- **Demo app: "Select objects" has a toaster that answers part by part.** Tap its body, its lever or
  a letter of its name to color it, and again to undo.
