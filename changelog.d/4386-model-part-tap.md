<!-- category: Added -->
- **`onPartTap` tells which part of a model was tapped, and `ModelPart` changes it
  ([#4386](https://github.com/sceneview/sceneview/issues/4386)).** In
  `ModelNode(modelInstance = chair, onPartTap = { hit -> selected = hit.part })`, `hit.part` is
  the piece of the glTF model drawn under the finger: the seat, not only the chair. It is found on the
  triangles of the model, where the node and its animation have them, and `hit.worldPosition` is the
  point touched. `part.setColor(Color.Red)` recolors that part only, `part.copyMaterialInstance()` gives it a
  material of its own for anything else, `part.reset()` undoes. The parts that share its glTF material
  and the other instances of the model keep theirs. `ModelNode.parts` lists them all, and
  `CollisionSystem.nearestPart` gives the same `ModelPartHit` for a ray.
- **An app that asks for no part pays nothing for it.** The file of a model is read again in the
  background when its `onPartTap` is set, or when a tap or a `nearestPart` that looks for a part may be on
  it. Its triangles are then kept until it is destroyed: about 1.3 MB of Java heap for 100,000, at most
  24 MB for all those of the app. While it is read, the whole file is in the Java heap once more, one model
  at a time. A tap that comes first is answered once the models under the finger are
  read, at most 2 seconds later. Past that limit, past a million triangles in one model, when it is
  compressed with Draco or meshopt, or when two different pieces of it have the same box and no name of
  their own, the parts of a model are told by their boxes, and `ModelPartHit.isExact` is `false`.
- **`ModelLoader.keepPartTriangles` is for a model that cannot be read again**: one created from a
  `Buffer`, or whose buffers your own `resourceResolver` reads. It also tells two unnamed pieces with the
  same box apart. The log names it when a part of such a model is asked for.
- **Demo app: "Select objects" has a toaster that answers part by part.** Tap its body, its lever or
  a letter of its name to color it, and again to undo.
