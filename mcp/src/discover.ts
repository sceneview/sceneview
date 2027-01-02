/**
 * `server/discover` — handshake-free discovery (MCP 2026-07-28).
 *
 * The 2026-07-28 revision introduced `server/discover`: one request a client
 * MAY send **before** `initialize`, with no session and no negotiated version,
 * which answers "who are you, what can you do, and which protocol revisions
 * can you actually serve?". It is a `CacheableResult`, so the answer carries
 * its own cache hints (`ttlMs`, `cacheScope`) and must stay stable inside that
 * TTL.
 *
 * Two servers answer it (issue #3349):
 *
 *  - **The npm package** (stdio and `--http`) is built on
 *    `@modelcontextprotocol/sdk` 1.x, which tops out at 2025-11-25. It does not
 *    serve 2026-07-28, so `supportedVersions` is read from the SDK rather than
 *    written down: it advertises what the handshake will really settle on.
 *    Answering is still useful: a newer client learns in one round trip which
 *    revision to speak, where `-32601 Method not found` tells it nothing.
 *
 *  - **The hosted endpoint** (`./hosted.ts`) does serve 2026-07-28. There, the
 *    2.x SDK builds the answer; the result below covers only a request sent
 *    without the envelope that revision requires, and lists both eras.
 */

import { RequestSchema, SUPPORTED_PROTOCOL_VERSIONS } from "@modelcontextprotocol/sdk/types.js";
import { z } from "zod";
import { PACKAGE_VERSION } from "./generated/version.js";
import { UI_EXTENSION_ID, uiExtensionSettings } from "./widgets.js";

/** JSON-RPC method name defined by MCP 2026-07-28. */
export const DISCOVER_METHOD = "server/discover";

/**
 * Zod schema for the incoming request, in the shape the SDK's
 * `setRequestHandler` expects (a `method` literal it can route on).
 */
export const DiscoverRequestSchema = RequestSchema.extend({
  method: z.literal(DISCOVER_METHOD),
});

/**
 * Server capabilities, declared once and shared between the `Server`
 * constructor and `server/discover` so the two can never drift apart.
 *
 * `extensions` carries the MCP Apps declaration (#3192). The server has shipped
 * the widget resource, its `text/html;profile=mcp-app` mime type and the
 * `_meta.ui.resourceUri` pointers on tool declarations for several releases —
 * but never named the extension, so a host that follows the negotiation rules
 * had nothing to switch on. The extension *framework* is versioned into
 * 2026-07-28, yet the `ext-apps` spec advertises the very same capability over
 * `protocolVersion: "2024-11-05"` in its own example: a party declares what it
 * supports, and a peer that does not know the key ignores it. So this is
 * additive on every revision we serve, and does not wait on an SDK bump.
 */
export const SERVER_CAPABILITIES = {
  resources: {},
  tools: {},
  extensions: { [UI_EXTENSION_ID]: uiExtensionSettings() },
} as const;

/**
 * Server identity, likewise shared with the `Server` constructor. `name` is the
 * stable identifier; `title` is what a person reads, for instance when ChatGPT
 * asks whether this server may open a file.
 */
export const SERVER_INFO = {
  name: "sceneview-mcp",
  title: "SceneView",
  version: PACKAGE_VERSION,
} as const;

/**
 * How long a client may cache the discover answer. It is fixed at build time,
 * but the hosted endpoint can be redeployed or rolled back: a client that still
 * holds an answer naming a revision the server no longer speaks gets a 400 on
 * every request. Five minutes bounds that.
 */
export const DISCOVER_TTL_MS = 300_000;

/**
 * Natural-language guidance, mirrored from the package description. Kept short
 * on purpose: per the spec it should not duplicate tool descriptions.
 */
/**
 * What an agent should know before its first tool call. Sent in two places from
 * this one string: the `initialize` result (`server.ts`, which most hosts put in
 * the model's context at connect time) and `server/discover` below. Before this
 * was wired into `initialize`, hosts that read server instructions got nothing.
 * Keep it short: hosts place it in every conversation.
 */
export const SERVER_INSTRUCTIONS = [
  "SceneView MCP: the SceneView 3D & AR SDK (Android Jetpack Compose + Filament + ARCore, and the web) as tools and resources, so you write SceneView code that compiles on the first try.",
  "Before writing SceneView code:",
  '1. Look up Android Kotlin names with `get_api_surface`: signature, members and import, for several names at once (`"ModelNode, AnchorNode"`). `get_node_reference` adds usage and examples. Use `migrate_code` for 2.x or Sceneform code.',
  "2. Start a new Android app with `get_setup`; use `get_sample` for screens and `search_models` for reachable model files (no key needed).",
  "3. Run `validate_code` on any Kotlin you show, and fix what it reports before answering.",
  "Rules that break apps when missed: load models with `rememberModelInstance(modelLoader, path)` inside composables. Filament calls (`modelLoader.createModel*`, `materialLoader.*`) must run on the main thread, never from a background coroutine.",
  "For a runtime error or a blank scene, call `debug_issue` or `get_troubleshooting`, and read `sceneview://known-issues`.",
].join("\n");

const DISCOVER_INSTRUCTIONS = SERVER_INSTRUCTIONS;

export interface DiscoverResult {
  // The SDK types a request handler's return as an open JSON-RPC result, so the
  // index signature is what lets this shape be returned from one directly.
  [key: string]: unknown;
  resultType: "complete";
  ttlMs: number;
  cacheScope: "public" | "private";
  supportedVersions: string[];
  capabilities: Record<string, unknown>;
  serverInfo: { name: string; version: string };
  instructions: string;
}

/**
 * Builds the `DiscoverResult`.
 *
 * Every field is derived from a build-time constant, which is what makes the
 * result stable across calls inside its TTL — a requirement, since a client
 * that caches for `ttlMs` would otherwise be handed a moving target.
 *
 * `cacheScope` is `"public"`: nothing here is user-specific. The payload is
 * identical whether or not a Pro API key is configured (the key only affects
 * how individual tool *calls* are routed, never identity or capabilities), so
 * a shared proxy may serve one cached copy to everyone.
 *
 * `hosted` is what `./hosted.ts` serves on top of the npm package.
 */
export function buildDiscoverResult(
  hosted: { supportedVersions?: string[]; extensions?: Record<string, object> } = {}
): DiscoverResult {
  return {
    resultType: "complete",
    ttlMs: DISCOVER_TTL_MS,
    cacheScope: "public",
    // Copied so a caller mutating the array cannot corrupt the SDK's constant
    // — and so two successive calls stay `deepEqual` rather than aliased.
    supportedVersions: [...(hosted.supportedVersions ?? SUPPORTED_PROTOCOL_VERSIONS)],
    capabilities: {
      ...SERVER_CAPABILITIES,
      extensions: { ...SERVER_CAPABILITIES.extensions, ...hosted.extensions },
    },
    serverInfo: { ...SERVER_INFO },
    instructions: DISCOVER_INSTRUCTIONS,
  };
}
