<!-- category: Changed -->
<!-- breaking -->
- **Android HTTP loading ([#5815](https://github.com/sceneview/sceneview/issues/5815)).** SceneView now uses `HttpURLConnection` and no longer depends on Fuel. This removes the missing Result 3.1.0 metadata warning for consumers.
  Migration: Remove `FileLoader.fuelManager` configuration or set `FileLoader.httpFetcher` to a `FileLoader.HttpFetcher` that uses your HTTP client.
