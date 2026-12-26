<!-- category: Fixed -->
- **Web viewers pause when you scroll past them or switch tabs.** The camera and animations resume where they left off. Off-screen snapshots, canvas recordings and `onFrame` callbacks still work.
- **Changing the lighting on the web releases the old textures.** `setEnvironment` and `setEnvironmentWithSkybox` free the cubemaps they replace. Removing a light with `removeNode` switches it off immediately.
