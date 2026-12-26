---
title: Privacy Policy — SceneView
description: "Where the SceneView privacy policy lives: the SDK collects nothing; the SceneView Demo app uses Firebase analytics, crash reports and optional notifications, with an opt-out in Settings."
---

# Privacy Policy

The full, current privacy policy is published at
**[sceneview.dev/privacy.html](https://sceneview.dev/privacy.html)**. It is the
only version the app stores link to; this page is a summary.

- **SceneView SDK** — collects nothing. The library has no analytics or crash-reporting
  dependency and no server of its own. An app built with SceneView is covered by that app's
  own privacy policy. To measure your own app, see
  [Measure your AR funnel](recipes/measure-ar-funnel.md).
- **SceneView Demo app** (Android and iOS) — uses Google Firebase: Analytics for usage
  events, Crashlytics for crash reports, and Cloud Messaging for notifications you allow.
  No accounts, no ads, no advertising identifier, no cross-app tracking. Analytics and
  crash reporting can be switched off in the app's Settings; notifications in Settings or
  through the system permission. On Android, the Cloud Anchors and Geospatial demos rely on
  Google ARCore cloud services, which process camera and location data to power those
  sessions.
- **This website** — Google Analytics 4 page-view analytics, skipped entirely when the
  browser sends Do Not Track or Global Privacy Control.
- **SceneView MCP server** (`sceneview-mcp`) — sends anonymous usage events: the MCP client
  name and version, the server version, tool names, whether a tool had an answer and its rounded
  size, a random install ID and a bot-likelihood score. No prompts, code or tool arguments. On by default and off in CI; set
  `SCENEVIEW_TELEMETRY=0` to turn it off. Details: [privacy policy](https://sceneview.dev/privacy.html#mcp).
- **Hosted MCP server** (`mcp.sceneview.dev`) — no account and no telemetry. A tool call is used
  to answer, then discarded. Details: [privacy policy](https://sceneview.dev/privacy.html#mcp-hosted).

Contact: [hello@sceneview.dev](mailto:hello@sceneview.dev) or
[GitHub issues](https://github.com/sceneview/sceneview/issues).
