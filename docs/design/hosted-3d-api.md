# Hosted 3D generation API (api.sceneview.dev) — a possible separate product

The proposed application API at `api.sceneview.dev` is an idea for a separate product.

## Generation in the MCP package

`generate_3d_model` builds parametric models in the MCP process. In the local stdio package, it can also submit a prompt or image URL to Tripo or Runware using the caller's own key, or to the limited maintainer-funded service at `ar.sceneview.dev/v4/mcp/generate`. The free service ships with admissions closed. [MCP generation and recovery](../../mcp/README.md#start-and-resume-an-ai-generation).

The proposal below concerns a separate service for applications at `api.sceneview.dev`.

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

These questions remain open for the proposed application API.
