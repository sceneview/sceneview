# Hosted 3D generation API (api.sceneview.dev) — a possible separate product

Status: **idea, not planned work.** Nothing in this document is scheduled, built or deployed.
It exists so the question "should SceneView host 3D generation?" has a written answer to
point at, and so that answer stays apart from `sceneview-mcp`.

## What `sceneview-mcp` does today, and keeps doing

`sceneview-mcp` is free and stays free. Its `generate_3d_model` tool has three modes:

- **parametric**: deterministic primitives built locally, no key, no network;
- **trellis** / **tripo**: the user's own Runware or Tripo key (BYOK), billed by that provider.

There is no paid tier, no `SCENEVIEW_API_KEY`, and no call from the MCP package to any
SceneView-hosted generation service. The package tests (`surfaces.test.ts`,
`tool-count-claims.test.ts`) enforce the "no paid tier" part. **A hosted API, if it ever
exists, is not wired into `sceneview-mcp`**, not even as an optional backend. Any client that
wants it would call it directly, as it would call Tripo or Runware.

## The idea

A small HTTPS API at `api.sceneview.dev` for apps that want a GLB without managing provider
keys themselves, for example a mobile app that cannot ship a provider key in its binary:

```
POST /v1/models        { prompt | imageUrl | parts, targetSize?, quality? }  -> { jobId }
GET  /v1/models/{id}   -> { status, glbUrl?, dimensions (metres), scaleFactor, cost }
```

What it would add over calling a provider directly:

- one contract over several providers (TRELLIS.2, Tripo, the parametric builder), with fallback
  when one is down or paused;
- real-world scale on the server: the same `targetSize` normalisation the MCP tool does, with
  dimensions in metres in every response;
- durable storage: a GLB URL that does not expire after five minutes;
- per-account quotas and spending caps, so a leaked app token cannot run up a bill.

## Why it would be a separate product

- **Different economics.** Provider calls cost money on every request. A hosted API has to bill
  someone (accounts, payment, refunds, fraud), which a free developer tool should not carry.
- **Different risk.** It holds provider keys and user content, needs abuse handling and
  moderation of prompts and outputs, and has uptime obligations. None of that belongs in a
  package people run with `npx`.
- **Different audience.** MCP users are developers in an editor who can paste their own key.
  A hosted API serves shipped apps and their end users.

## Open questions, to answer before any work starts

1. Is there demand from apps (not MCP users) that BYOK cannot serve? Measure first.
2. Pricing that covers provider cost, storage and abuse, or no product.
3. Content policy and moderation for prompts and generated meshes.
4. Retention: how long generated GLBs are stored, and who can read them.

Until these have answers, the BYOK and parametric modes of `generate_3d_model` are the whole
story for SceneView 3D generation.
