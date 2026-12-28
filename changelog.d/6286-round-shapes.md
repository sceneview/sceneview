<!-- category: Changed -->
- **Round shapes stay round up close (Android) ([#6286](https://github.com/sceneview/sceneview/pull/6286)).** The sphere, cylinder, cone and torus composables take more sides as they grow on screen, up to 96, and fewer when they are small. Give a count to keep it: `CylinderNode(sideCount = 6)` is still a hexagon.
