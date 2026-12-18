<!-- category: Fixed -->
- AR depth meshes, point clouds, planes, face meshes, and Streetscape meshes now keep only the latest update waiting for Filament, preventing buffer uploads from accumulating when rendering stalls. Face poses continue to update while a mesh upload waits. ([#4428](https://github.com/sceneview/sceneview/issues/4428))
