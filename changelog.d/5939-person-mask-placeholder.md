<!-- category: Fixed -->
- **People occlusion could hide every virtual object until the first person mask arrived ([#5939](https://github.com/sceneview/sceneview/pull/5939)).** `ARCameraStream` bound a mask texture that was never written, so its content depended on the GPU. It now starts as "no person".
