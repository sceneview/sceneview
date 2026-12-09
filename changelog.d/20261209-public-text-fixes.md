<!-- category: Docs -->
- **Public texts match what ships.** The MCP README no longer presents SwiftUI as a current target, describes the Claude Code plugin and the Gemini CLI extension as they are, documents `generate_scene`, `render_3d_preview` and `create_3d_artifact`, and shows the live CI badge instead of a hand-typed test count. `CONTRIBUTING.md` and the PR template name the `sceneview-contrib` plugin commands. The `sceneview-web` Quick Start uses the npm JavaScript API. Working drafts (`marketing/`, a design report, reference captures, a stray screenshot) leave the repository.

<!-- category: Fixed -->
- **MCP: the desktop setup guide points at `sceneview-compose`.** `get_platform_setup("desktop")` described a wireframe placeholder with no published artifact; it now shows the published `SceneViewer` composable, rendered by Filament. The remote endpoint's refusal for a withheld tool no longer claims the tool needs third-party credentials.
- **Maven metadata: valid SCM URLs, current descriptions and the `ARSceneView` name**, from the next release.
