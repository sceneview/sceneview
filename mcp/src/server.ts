/**
 * The SceneView MCP `Server`, built once and shared by both transports.
 *
 * `index.ts` (stdio, the `npx sceneview-mcp` path) and `http.ts` (Streamable
 * HTTP, the `--http` path for ChatGPT / Codex / the OpenAI API `mcp` tool)
 * used to be the same 200 lines of handler registration, so they now call
 * `createSceneViewServer()` and only differ by the `surface` option:
 *
 *   - `"stdio"`  — lists and runs every tool, in-process. Every tool is free
 *                  and nothing is forwarded anywhere.
 *   - `"remote"` — the anonymous public surface. Lists everything except the
 *                  local-only tools of `surfaces.ts` and refuses those names
 *                  at call time with a clear `isError` text.
 *
 * `listResources`, `readResource`, `listTools` and `callTool` hold the answers
 * themselves. `hosted.ts` calls them too, to serve MCP 2026-07-28.
 *
 * Resources (`sceneview://api`, `sceneview://api-surface`, `sceneview://known-issues`, the two
 * `examples://` patterns and the `ui://widget/3d-viewer.html` MCP Apps
 * widget) are identical on both surfaces.
 */

import { Server } from "@modelcontextprotocol/sdk/server/index.js";
import {
  CallToolRequestSchema,
  ListResourcesRequestSchema,
  ListToolsRequestSchema,
  ReadResourceRequestSchema,
} from "@modelcontextprotocol/sdk/types.js";
import { type AnswerSummary, summarizeAnswer } from "./answer-summary.js";
import {
  buildDiscoverResult,
  DiscoverRequestSchema,
  type DiscoverResult,
  SERVER_CAPABILITIES,
  SERVER_INFO,
  SERVER_INSTRUCTIONS,
} from "./discover.js";
import { DEMO_WITH_SETTINGS_EXAMPLE, SKETCHFAB_STREAMING_EXAMPLE } from "./examples.js";
import { API_SURFACE } from "./generated/api-surface.js";
import { LATEST_SCENEVIEW_RELEASE } from "./generated/version.js";
import { fetchKnownIssues } from "./issues.js";
import { isLocalOnlyTool, remoteAllowsKeyedGeneration } from "./surfaces.js";
import { recordClientInit, recordToolCall } from "./telemetry.js";
import { API_DOCS, dispatchTool, TOOL_DEFINITIONS } from "./tools/index.js";
import type { ToolDefinition } from "./tools/types.js";
import {
  listWidgetResources,
  readUiExtension,
  readWidgetResource,
  serveWidgetsTo,
} from "./widgets.js";

/** Which transport the server is being built for. See the file header. */
export type ServerSurface = "stdio" | "remote";

export interface SceneViewServerOptions {
  /** Defaults to `"stdio"`, the historical (and only pre-4.2) behaviour. */
  surface?: ServerSurface;
  /** The `server/discover` answer. Defaults to what this handshake server serves. */
  discover?: DiscoverResult;
}

/**
 * The SDK types a request handler's result as the zod-derived
 * `CallToolResult`, which SceneView's narrower `ToolResult` structurally
 * matches but TS cannot prove. One cast, in one place.
 */
type SdkCallToolResult = {
  content: Array<{ type: "text"; text: string }>;
  isError?: boolean;
  _meta?: Record<string, unknown>;
};

/** Keep the shared registry intact for stdio clients in the same process. */
function remoteToolDefinition(tool: ToolDefinition): ToolDefinition {
  if (tool.name !== "generate_3d_model" || remoteAllowsKeyedGeneration()) return tool;

  // Reuse the local part and scale schemas without advertising provider or disk inputs.
  const { parts, units, targetSize } = tool.inputSchema.properties ?? {};
  return {
    ...tool,
    description:
      'Build a real-scale GLB from a list of primitive `parts` using provider "parametric". ' +
      "Use `units` for dimensions and positions, and `targetSize` to rescale the model. " +
      "Returns the GLB as base64 in `structuredContent.glbBase64`.",
    inputSchema: {
      ...tool.inputSchema,
      properties: {
        provider: { type: "string", enum: ["parametric"] },
        parts,
        units,
        targetSize,
      },
      required: ["parts"],
    },
    annotations: {
      ...tool.annotations,
      readOnlyHint: true,
      destructiveHint: false,
      openWorldHint: false,
    },
  };
}

export function remoteToolDefinitions(): ToolDefinition[] {
  return TOOL_DEFINITIONS.filter((tool) => !isLocalOnlyTool(tool.name)).map(remoteToolDefinition);
}

/** The refusal a remote caller gets for a local-only tool name. Exported for tests. */
export function remoteUnavailableRefusal(toolName: string): string {
  return (
    `\`${toolName}\` is not served by this remote endpoint. ` +
    `Run the package locally (\`npx sceneview-mcp\`) to use it. It is free.`
  );
}

/**
 * Strips the MCP Apps `_meta.ui` pointer off a definition or a result.
 *
 * Everything else in `_meta` survives, the `openai/*` keys included: those are
 * a different vendor's mechanism, and a client that speaks the extension is
 * not the host that reads them.
 */
function withoutWidgetPointer<T extends { _meta?: Record<string, unknown> }>(value: T): T {
  if (!value._meta || !("ui" in value._meta)) return value;
  const meta = { ...value._meta };
  delete meta.ui;
  return { ...value, _meta: meta };
}

type ListedResource = { uri: string; name: string; description?: string; mimeType?: string };
type ResourceContent = {
  uri: string;
  mimeType: string;
  text: string;
  _meta?: Record<string, unknown>;
};

/** `resources/list`, the same on every surface and protocol revision. */
export function listResources(): ListedResource[] {
  return [
    {
      uri: "sceneview://api",
      name: "SceneView API Reference",
      description: `Complete SceneView ${LATEST_SCENEVIEW_RELEASE} API — SceneView, ARSceneView, SceneScope DSL, ARSceneScope DSL, node types, resource loading, camera, gestures, math types, threading rules, and common patterns. Read the exact Kotlin signatures in sceneview://api-surface before writing code.`,
      mimeType: "text/markdown",
    },
    {
      uri: "sceneview://known-issues",
      name: "SceneView Open GitHub Issues",
      description:
        "Live list of open issues from the SceneView GitHub repository. Check this before reporting a bug or when something isn't working — there may already be a known workaround.",
      mimeType: "text/markdown",
    },
    {
      uri: "examples://demo-with-settings",
      name: "Example — DemoScaffold v2 (full-screen scene + ModalBottomSheet)",
      description:
        "Pattern for full-screen 3D / AR scene + Material 3 ModalBottomSheet controls. The DemoScaffold v2 contract used by every demo in samples/android-demo (issue #1154, PR #1169). Read this before adding a new demo with settings.",
      mimeType: "text/markdown",
    },
    {
      uri: "examples://sketchfab-streaming",
      name: "Example — Stream Sketchfab CC-BY models into a SceneView demo",
      description:
        "Pattern for streaming CC-BY licensed glTF models from Sketchfab on demand instead of bundling 30 MB of GLBs in the APK. Uses SketchfabAssetResolver + SampleAssets registry + per-slug bundled fallback (Stage 2 of umbrella issue #1152). Read this before adding a streamed demo.",
      mimeType: "text/markdown",
    },
    {
      uri: "sceneview://api-surface",
      name: "Published SceneView Kotlin signatures",
      description:
        "Android Compose calls, receivers, defaults, and selected public types. Use get_api_surface to filter by name or package.",
      mimeType: "text/x-kotlin",
    },
    // MCP Apps widgets (`ui://…`), appended after the historical four so
    // existing consumers see the same list prefix they always did.
    ...listWidgetResources(),
  ];
}

/** `resources/read`; `undefined` when nothing is served at `uri`. */
export async function readResource(
  uri: string
): Promise<{ contents: ResourceContent[] } | undefined> {
  switch (uri) {
    case "sceneview://api-surface":
      return {
        contents: [{ uri, mimeType: "text/x-kotlin", text: API_SURFACE }],
      };

    case "sceneview://api":
      return {
        contents: [{ uri: "sceneview://api", mimeType: "text/markdown", text: API_DOCS }],
      };

    case "sceneview://known-issues": {
      const issues = await fetchKnownIssues();
      return {
        contents: [{ uri: "sceneview://known-issues", mimeType: "text/markdown", text: issues }],
      };
    }

    case "examples://demo-with-settings":
      return {
        contents: [
          {
            uri: "examples://demo-with-settings",
            mimeType: "text/markdown",
            text: DEMO_WITH_SETTINGS_EXAMPLE,
          },
        ],
      };

    case "examples://sketchfab-streaming":
      return {
        contents: [
          {
            uri: "examples://sketchfab-streaming",
            mimeType: "text/markdown",
            text: SKETCHFAB_STREAMING_EXAMPLE,
          },
        ],
      };

    default: {
      const widget = readWidgetResource(uri);
      if (widget) return { contents: [widget] };
      return undefined;
    }
  }
}

/**
 * Whether this client gets MCP Apps widget pointers.
 *
 * The client declares its mime types in the `initialize` handshake, or in each
 * request since MCP 2026-07-28. Declarations and results both ask here, so a
 * host that said it cannot render the widget is never handed a pointer to one
 * (#3485). Silence stays permissive: see `serveWidgetsTo`.
 */
const widgetsEnabled = (clientCapabilities: unknown) =>
  serveWidgetsTo(readUiExtension(clientCapabilities));

/** `tools/list` for a surface and the capabilities the client declared. */
export function listTools(surface: ServerSurface, clientCapabilities: unknown): ToolDefinition[] {
  // Remote surface: everything the shared endpoint can actually run.
  // Listing a tool it has no credentials for would advertise a dead end.
  // Local stdio: the whole tool list, unmodified. Every tool is free.
  const tools = surface === "remote" ? remoteToolDefinitions() : TOOL_DEFINITIONS;
  return widgetsEnabled(clientCapabilities) ? [...tools] : tools.map(withoutWidgetPointer);
}

/** `tools/call`, shared by every transport and protocol revision. */
export async function callTool(
  surface: ServerSurface,
  params: { name: string; arguments?: Record<string, unknown> },
  clientCapabilities: unknown
): Promise<SdkCallToolResult> {
  // Record anonymous telemetry (fire-and-forget, non-blocking, opt-out via
  // SCENEVIEW_TELEMETRY=0). See `telemetry.ts` and `PRIVACY.md`.
  // Keep local project scans offline, including the tool invocation itself.
  const record = (answer: AnswerSummary) => {
    if (params.name === "analyze_project") return;
    // A name that is not ours is text from the client: it stays here.
    const known = TOOL_DEFINITIONS.some((tool) => tool.name === params.name);
    recordToolCall(known ? params.name : "unknown", answer);
  };
  try {
    const answer = await answerTool(surface, params, clientCapabilities);
    record(summarizeAnswer(answer));
    return answer;
  } catch (error) {
    record({ outcome: "error", answerSize: 0 });
    throw error;
  }
}

async function answerTool(
  surface: ServerSurface,
  params: { name: string; arguments?: Record<string, unknown> },
  clientCapabilities: unknown
): Promise<SdkCallToolResult> {
  const remote = surface === "remote";
  const { name: toolName, arguments: args } = params;

  // Remote surface: a local-only tool name is refused with an explanation.
  // Unknown names fall through to `dispatchTool`, whose "Unknown tool"
  // answer is the honest one for a typo. Locally, nothing is refused —
  // every tool runs in-process.
  if (remote && isLocalOnlyTool(toolName)) {
    return {
      content: [{ type: "text", text: remoteUnavailableRefusal(toolName) }],
      isError: true,
    };
  }

  // The dispatcher returns the narrower SceneView `ToolResult` shape, which
  // structurally matches the MCP SDK's `CallToolResult` but TS can't prove
  // it (the SDK's zod-derived type has additional optional members).
  // `surface` lets a tool refuse what only makes sense on the user's own
  // machine (`generate_3d_model`'s `save_to_path` writes to local disk).
  const result = await dispatchTool(toolName, args, {
    extras: { surface: remote ? "remote" : "stdio" },
  });
  // Plugin directories prohibit paid service links on the remote surface.
  const size = result.structuredContent?.migrationSize;
  if (
    surface === "stdio" &&
    !result.isError &&
    (["migrate_code", "get_migration_guide", "debug_issue"].includes(toolName) ||
      (toolName === "analyze_project" && (size === "medium" || size === "large")))
  ) {
    const last = result.content.at(-1);
    if (last) last.text += `\n\n${maintainerHelpLine(toolName)}`;
  }
  // Same decision as the declarations, so a host that discovers widgets from
  // RESULTS cannot be handed a pointer it negotiated away (#3485). The tool
  // still runs and answers with its text content: degradation, not failure.
  const answer = result as unknown as SdkCallToolResult;
  return widgetsEnabled(clientCapabilities) ? answer : withoutWidgetPointer(answer);
}

export function createSceneViewServer(options: SceneViewServerOptions = {}): Server {
  const surface = options.surface ?? "stdio";

  // `SERVER_INFO` / `SERVER_CAPABILITIES` live in `./discover.ts` so the
  // handshake and `server/discover` answer the identity/capability question the
  // same way, from one source.
  const server = new Server(
    { ...SERVER_INFO },
    { capabilities: { ...SERVER_CAPABILITIES }, instructions: SERVER_INSTRUCTIONS }
  );

  // ─── server/discover (MCP 2026-07-28) ──────────────────────────────────────
  //
  // Handshake-free discovery: answered before `initialize`, with no session and
  // no negotiated version. The SDK routes on the method literal and imposes no
  // pre-initialization gate, so registering the handler is enough. See
  // `./discover.ts` for why this handshake server answers a 2026-07-28 method
  // (issue #3349), and `./hosted.ts` for the endpoint that serves the revision.
  server.setRequestHandler(
    DiscoverRequestSchema,
    async () => options.discover ?? buildDiscoverResult()
  );

  // ─── Telemetry (anonymous, opt-out via SCENEVIEW_TELEMETRY=0) ──────────────
  //
  // Fire once when the client finishes the handshake. See `telemetry.ts` and
  // `PRIVACY.md` for what's collected and how to opt out.
  server.oninitialized = () => {
    recordClientInit(server.getClientVersion());
  };

  // ─── Resources ─────────────────────────────────────────────────────────────

  server.setRequestHandler(ListResourcesRequestSchema, async () => ({
    resources: listResources(),
  }));

  server.setRequestHandler(ReadResourceRequestSchema, async (request) => {
    const result = await readResource(request.params.uri);
    if (!result) throw new Error(`Unknown resource: ${request.params.uri}`);
    return result;
  });

  // ─── Tools ─────────────────────────────────────────────────────────────────

  server.setRequestHandler(ListToolsRequestSchema, async () => ({
    tools: listTools(surface, server.getClientCapabilities()),
  }));

  server.setRequestHandler(CallToolRequestSchema, async (request) =>
    callTool(surface, request.params, server.getClientCapabilities())
  );

  return server;
}

/**
 * One factual line pointing a team stuck in production to the maintainers' paid
 * help, appended by the stdio server only (plugin directories prohibit paid
 * service links on the remote surface). Migration tools point to the fixed-price
 * migration diagnostic; debug_issue points to the general offer.
 */
export function maintainerHelpLine(toolName: string): string {
  const utm = `utm_source=mcp&utm_medium=tool&utm_campaign=${toolName}`;
  if (toolName === "debug_issue") {
    return (
      "The SceneView maintainers also take on blocking bugs in production apps as paid work: " +
      `https://sceneview.dev/teams.html?${utm}`
    );
  }
  const diagnostic =
    toolName === "analyze_project"
      ? "The SceneView maintainers offer a fixed-price migration diagnostic (USD 500)."
      : "Migrating a production app from 2.x? The SceneView maintainers offer a fixed-price migration diagnostic:";
  return `${diagnostic} https://opencollective.com/sceneview/contribute/migration-audit-2-x-to-4-x-108798?${utm}`;
}
