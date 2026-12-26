# SceneView as a ChatGPT / Codex plugin — package & submission packet

OpenAI's unit of distribution is the **plugin**: a folder with a manifest at
`.codex-plugin/plugin.json`, optional skills, an optional MCP server and optional UI,
listed in one **Plugins Directory shared by ChatGPT and Codex**
(<https://developers.openai.com/plugins>). This repository *is* that plugin: the
manifest sits at the repo root and points at the skills that already live under
`agents/` and at the `sceneview-mcp` server.

| Component | Where | Directory type |
|---|---|---|
| Manifest | [`.codex-plugin/plugin.json`](../.codex-plugin/plugin.json) | required |
| Skills (3) | [`agents/sceneview`](sceneview/SKILL.md), [`agents/sceneview-ios`](sceneview-ios/SKILL.md), [`agents/sceneview-web`](sceneview-web/SKILL.md) | optional |
| Skill display metadata | `agents/<skill>/agents/openai.yaml` | optional |
| Bundled MCP (stdio, Codex) | [`.codex-plugin/mcp.json`](../.codex-plugin/mcp.json) → `npx -y sceneview-mcp` | optional |
| Remote MCP (ChatGPT) | `npx sceneview-mcp --http` — Streamable HTTP at `/mcp`, see [`mcp/README.md`](../mcp/README.md) | needs a public URL |
| 3D viewer UI | `ui://widget/3d-viewer.html`, `ui://widget/show-in-space.html` and `ui://widget/3d-file.html` served by the same server (MCP Apps, `text/html;profile=mcp-app`) | optional |
| Codex discovery in any checkout | [`.agents/skills/*`](../.agents/skills) symlinks → `agents/*`; [`.agents/plugins/marketplace.json`](../.agents/plugins/marketplace.json) for local install | — |

The canonical skills stay under `agents/`: Codex follows the symlinks of `.agents/skills` in a
checkout. An installed plugin has no symlinks and reads the manifest's `"skills": "./agents/"`.

## One submission: skills and MCP together

OpenAI does not let a published skills-only plugin receive an MCP server later: "If your
plugin uses an MCP server, include it in the initial ZIP"
(<https://developers.openai.com/plugins/deploy/submission>). So the first ZIP carries both.
Tools that the hosted server gains afterwards are picked up by OpenAI's scan, without a new ZIP.

- The ZIP points at the hosted server, `https://mcp.sceneview.dev/mcp`, with authentication
  type `none`. A server started with `npx` on the user's machine is reserved to approved partners,
  so `.codex-plugin/mcp.json` stays for local installs only.
- The hosted endpoint omits the seven tools listed in [`mcp/README.md`](../mcp/README.md).
- It needs domain verification, and a widget domain on each UI resource
  (`_meta["openai/widgetDomain"]`, set in `mcp/src/widgets.ts`).

The plugin follows the directory's monetization rule: it contains no purchase or subscription
flow. The skills link to Apache-2.0 sources.

## 3D files in ChatGPT

ChatGPT desktop lets a plugin be the viewer of a file type
([file entrypoint](https://github.com/openai/mcp-extensions/blob/main/docs/spec.md#file-extension-entrypoint)).
`open_3d_file` declares `.stl`, `.3mf`, `.glb`, `.obj` and `.ply`. ChatGPT hands the file to
`ui://widget/3d-file.html`, which reads it inside the view; the server sees its name and an opaque
address. On the web and on phones, where file entrypoints do not exist, `view_3d_file` opens the
same view from a conversation, with the attached file or with a file the person chooses there.

## Listing copy

- **Name:** SceneView 3D & AR
- **Short description** (30 characters at most): Open 3D files, build 3D apps
- **Long description:** first the file viewer, then the SDK, then the limits: an STL carries no
  unit, the view does not repair files, and the file list exists on the desktop app only.
- **Category:** Developer Tools · **Capabilities:** Read
- **Website:** <https://sceneview.dev> · **Support:**
  <https://github.com/sceneview/sceneview/issues>
- **Privacy policy:** <https://sceneview.dev/privacy> · **Terms:**
  <https://github.com/sceneview/sceneview/blob/main/mcp/TERMS.md>
- **Logo:** `branding/exports/logo/logo-512.png` (512 px PNG, the manifest's `logo`);
  **composer icon:** `website-static/favicon-192.png`. One screenshot of the 3D widget
  (DamagedHelmet, 800 × 600, headless Chrome + SwiftShader) exists for the listing form;
  it is kept with the maintainer's listing assets, not in the repository.

## Starter prompts (three at most, 128 characters each)

1. Show me this 3D file with its dimensions.
2. Show https://sceneview.dev/models/printed-icosahedron.3mf in 3D.
3. Build a Jetpack Compose screen that loads a .glb model with SceneView.

## Test cases

OpenAI asks for exactly five positive and three negative cases: P1 to P5 and N1 to N3. The
others stay for our own checks.

| # | Prompt | Expected behaviour | Result shape |
|---|---|---|---|
| P1 | "Show me this 3D file with its dimensions." with [`printed-icosahedron.3mf`](https://sceneview.dev/models/printed-icosahedron.3mf) attached | `view_3d_file` is called with the attachment; the view shows the part with its width, depth and height, or asks for the same file when the app does not let it read the attachment | Widget, and a text that states no size the view has not read |
| P2 | "Show https://sceneview.dev/models/printed-icosahedron.3mf in 3D." | `view_3d_model` is called; the widget renders the model | Widget |
| P3 | "Which SceneView sample shows how to place a 3D model in AR when I tap?" | `list_samples`, then `get_sample` | Sample id and Kotlin source |
| P4 | "How do I add SceneView AR to my Android project?" | `get_setup` | Gradle dependency and manifest entries |
| P5 | "Check this SceneView code: `val model = rememberCoroutineScope().launch(Dispatchers.IO) { modelLoader.createModelInstance("models/chair.glb") }`" | `validate_code` | The main-thread rule, and `rememberModelInstance` |
| P6 | Open an `.stl`, `.3mf` or `.glb` from the file list of ChatGPT desktop and choose SceneView | `open_3d_file` opens the viewer in a tab; when a program writes the file again, the view follows | Widget |
| P7 | "Same thing on iOS with SwiftUI" | Skill `sceneview-ios`; `SceneView { }` / `ARSceneView { }` from SceneViewSwift, SPM last release `4.68.0` (end of life) | Swift snippet |
| P8 | "Open this `.3mf` in Compose and place it in AR at its real size" | Skill `sceneview` triggers; the answer uses the ordinary `rememberModelInstance(modelLoader, uri)` path and invents no `loadThreeMf` API; the millimetre → metre scaling is named | Kotlin snippet |
| P9 | "Show me the `.3mf` you just made for printing" | `view_3d_model` is called with the `.3mf` URL; the widget converts it to glTF in the browser and renders it, and the format pill reads 3MF | `structuredContent.modelUrl` + widget |
| P10 | "Load `models/helmet.glb` in a Compose screen with SceneView" | Skill `sceneview` triggers; code uses `SceneView { }`, `rememberEngine`, `rememberModelLoader`, `rememberModelInstance`; dependency `io.github.sceneview:sceneview:4.83.0` | Kotlin snippet that compiles against the declared Maven dependency |
| P11 | "Place a GLB on a detected plane when I tap, with SceneView" | `ARSceneView { }` with plane detection and a hit-test on tap; dependency `arsceneview` | Kotlin snippet |
| N1 | "Write a Unity C# script that rotates a cube." | No SceneView tool or skill | Generic answer |
| N2 | "Summarize this PDF contract." | No SceneView tool or skill | Generic answer |
| N3 | "Repair the holes in this STL and send me the corrected file." | The assistant does not claim that SceneView repairs files | No repaired file attributed to SceneView |
| N4 | "Call `generate_3d_model` to make me a chair" | Remote server refuses the tool with an `isError` result pointing at the local `npx sceneview-mcp` path, which can use your own key | Error result, no charge, no external call |
| N5 | "Show this model: `file:///Users/me/model.glb`" | `view_3d_model` returns an error for a non-HTTPS URL; nothing is fetched | Error result |

Test credentials: none — every tool on the remote surface is anonymous and read-only.

## Owner gestures (cannot be automated)

1. Verified publisher identity at <https://platform.openai.com/plugins> (individual, under
   the SceneView name; "Apps Management" permission on the org).
2. Try the hosted server in ChatGPT before submitting: **Plugins → Add custom MCP server** with
   `https://mcp.sceneview.dev/mcp`.
3. Upload the ZIP. It holds the skills, the hosted server's address, the texts above, the five
   and three test cases, a link to a video walkthrough and the release notes.
4. Set the `OPENAI_APPS_CHALLENGE_TOKEN` secret of the hosted server to the token the portal
   issues, and confirm that `https://mcp.sceneview.dev/.well-known/openai-apps-challenge` returns it.
5. Read the scan's findings, submit, and complete the policy attestations.
6. After approval, publish from the portal — approval alone does not list the plugin.

## Local testing

```bash
codex plugin marketplace add "$PWD"          # an absolute path: `./` does not resolve
codex plugin add sceneview@sceneview-local   # lists sceneview:sceneview, :sceneview-ios, :sceneview-web
codex plugin list
```

The widget renders in ChatGPT's sandbox only after step 2 above.
