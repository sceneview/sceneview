<!-- category: Changed -->
- **A shorter Android sample, with the same screens ([#6143](https://github.com/sceneview/sceneview/pull/6143)).** About 7,500 lines less: each repeated piece of interface, geometry and file writing exists once, `DemoHelpers.kt` is five files named after what they do, and code no screen could reach is gone. In Ask in AR, TalkBack now reads the whole scripted answer.
- **Shorter camera paths, frame plan and shadow options in the library ([#6143](https://github.com/sceneview/sceneview/pull/6143)).** Same API, same results.
<!-- category: Fixed -->
- **A camera glide always ends ([#6143](https://github.com/sceneview/sceneview/pull/6143)).** After a frame step that was not a number, the glide from a camera move back to the user's hand never finished, and the scene kept drawing.
<!-- category: Removed -->
- **The sources of four archived MCP packages leave the repository ([#6143](https://github.com/sceneview/sceneview/pull/6143)).** `gaming-3d-mcp`, `interior-design-3d-mcp`, `automotive-3d-mcp` and `healthcare-3d-mcp` have had no npm release since April 2026. The versions on npm still install; `sceneview-mcp` and `rerun-3d-mcp` do not change.
