<!-- category: Performance -->
- **Android can skip PNG compression when loading WebP textures.** On Android 8.1 and later, SceneView can pass eligible textures to Filament as lossless, uncompressed PNGs. The 33 MiB budget per load fits two 2048×2048 RGBA textures. The third and subsequent textures of that size use compressed PNGs at full resolution. Concurrent loads share a 66 MiB limit.
