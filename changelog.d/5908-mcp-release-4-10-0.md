<!-- category: Changed -->
- **`sceneview-mcp` 4.10.0 released to npm**: `get_sample` serves the 16 compiled recipes of `samples/recipes` (code that CI builds against the current SDK), in place of 8 hand-written samples; every sample id still works, and recipe aliases such as `ar-tap-to-place` are accepted. `validate_code` no longer flags `rememberMainLightNode(engine) { … }` (#5907).
