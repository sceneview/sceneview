<!-- category: Performance -->
- **A scanned room is finished into its 3D model in less time and memory in the demo app ([#6053](https://github.com/sceneview/sceneview/pull/6053)).** The finish no longer walks the whole surface for each wall and floor it flattens, nor computes shading normals nothing reads. The model is the same, to the byte.
