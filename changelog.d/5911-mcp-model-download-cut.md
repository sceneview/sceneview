<!-- category: Fixed -->
- **MCP: `generate_3d_model` keeps the model's URL when its download is cut ([#5911](https://github.com/sceneview/sceneview/pull/5911)).** With `save_to_path` or `targetSize`, a connection lost while the generated GLB was downloading failed the whole call, and the URL of a model that may already have cost credits was lost. The answer now reports the cut and gives the URL.
