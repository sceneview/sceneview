<!-- category: Fixed -->
- **MCP vertical packages no longer commit a stale `dist/` ([#5621](https://github.com/sceneview/sceneview/pull/5621)).** The committed `gaming`, `interior` and `rerun` builds still generated SceneView 4.76.0 snippets; `dist/` is now built only by `prepare` (npm install and publish), part of #4441.
