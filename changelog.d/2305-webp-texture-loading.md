<!-- category: Performance -->
- **Android loads WebP textures without recompressing each one.** SceneView hands embedded textures directly to Filament as separate lossless PNGs. On Android 8.1 and later, up to 33 MiB per model can skip PNG compression. Larger sets keep their original resolution and use compressed PNGs for the remaining textures.
