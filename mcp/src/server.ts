/**
 * The SceneView MCP server, shared by every transport. `surface` decides the tools: "stdio" serves
 * all of them, "remote" all but the local-only tools of `surfaces.ts`, which it refuses by name.
 *
 * `hosted.ts` calls `listResources`, `readResource`, `listTools` and `callTool` directly, to serve
 * MCP 2026-07-28.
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
import { LLMS_TXT } from "./generated/llms-txt.js";
import { LATEST_SCENEVIEW_RELEASE } from "./generated/version.js";
import { fetchKnownIssues } from "./issues.js";
import { isLocalOnlyTool } from "./surfaces.js";
import { recordClientInit, recordToolCall } from "./telemetry.js";
import { dispatchTool, TOOL_DEFINITIONS } from "./tools/index.js";
import type { ServerSurface, ToolDefinition, ToolResult } from "./tools/types.js";
import {
  listWidgetResources,
  readUiExtension,
  readWidgetResource,
  serveWidgetsTo,
} from "./widgets.js";

export type { ServerSurface };

export interface SceneViewServerOptions {
  /** Defaults to "stdio". */
  surface?: ServerSurface;
  /** The `server/discover` answer. Defaults to what this handshake server serves. */
  discover?: DiscoverResult;
}

export function remoteToolDefinitions(): ToolDefinition[] {
  return TOOL_DEFINITIONS.filter((tool) => !isLocalOnlyTool(tool.name));
}

/** What a remote caller of a local-only tool reads. */
export function remoteUnavailableRefusal(toolName: string): string {
  return (
    `\`${toolName}\` is not served by this remote endpoint. ` +
    "Run the package locally (`npx sceneview-mcp`) to use it. It is free."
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

const RESOURCES = [
  {
    uri: "sceneview://api",
    name: "SceneView API Reference",
    description: `Complete SceneView ${LATEST_SCENEVIEW_RELEASE} API — SceneView, ARSceneView, SceneScope DSL, ARSceneScope DSL, node types, resource loading, camera, gestures, math types, threading rules, and common patterns. Read the exact Kotlin signatures in sceneview://api-surface before writing code.`,
    mimeType: "text/markdown",
    read: () => LLMS_TXT,
  },
  {
    uri: "sceneview://known-issues",
    name: "SceneView Open GitHub Issues",
    description:
      "Live list of open issues from the SceneView GitHub repository. Check this before reporting a bug or when something isn't working — there may already be a known workaround.",
    mimeType: "text/markdown",
    read: fetchKnownIssues,
  },
  {
    uri: "examples://demo-with-settings",
    name: "Example — DemoScaffold v2 (full-screen scene + ModalBottomSheet)",
    description:
      "Pattern for full-screen 3D / AR scene + Material 3 ModalBottomSheet controls. The DemoScaffold v2 contract used by every demo in samples/android-demo (issue #1154, PR #1169). Read this before adding a new demo with settings.",
    mimeType: "text/markdown",
    read: () => DEMO_WITH_SETTINGS_EXAMPLE,
  },
  {
    uri: "examples://sketchfab-streaming",
    name: "Example — Stream Sketchfab CC-BY models into a SceneView demo",
    description:
      "Pattern for streaming CC-BY licensed glTF models from Sketchfab on demand instead of bundling 30 MB of GLBs in the APK. Uses SketchfabAssetResolver + SampleAssets registry + per-slug bundled fallback (Stage 2 of umbrella issue #1152). Read this before adding a streamed demo.",
    mimeType: "text/markdown",
    read: () => SKETCHFAB_STREAMING_EXAMPLE,
  },
  {
    uri: "sceneview://api-surface",
    name: "Published SceneView Kotlin signatures",
    description:
      "Android Compose calls, receivers, defaults, and selected public types. Use get_api_surface to filter by name or package.",
    mimeType: "text/x-kotlin",
    read: () => API_SURFACE,
  },
];

/** `resources/list`, the same on every surface and protocol revision. */
export function listResources(): ListedResource[] {
  return [...RESOURCES.map(({ read, ...listed }) => listed), ...listWidgetResources()];
}

/** `resources/read`; `undefined` when nothing is served at `uri`. */
export async function readResource(
  uri: string
): Promise<{ contents: ResourceContent[] } | undefined> {
  const resource = RESOURCES.find((each) => each.uri === uri);
  if (resource) {
    return { contents: [{ uri, mimeType: resource.mimeType, text: await resource.read() }] };
  }
  const widget = readWidgetResource(uri);
  return widget ? { contents: [widget] } : undefined;
}

/**
 * Whether this client gets widget pointers. Declarations and results both ask here, so a host that
 * said it cannot render the widget is never handed a pointer to it.
 */
const widgetsEnabled = (clientCapabilities: unknown) =>
  serveWidgetsTo(readUiExtension(clientCapabilities));

/** `tools/list` for a surface and the capabilities the client declared. */
export function listTools(surface: ServerSurface, clientCapabilities: unknown): ToolDefinition[] {
  const tools = surface === "remote" ? remoteToolDefinitions() : TOOL_DEFINITIONS;
  return widgetsEnabled(clientCapabilities) ? [...tools] : tools.map(withoutWidgetPointer);
}

/** `tools/call`, shared by every transport and protocol revision. */
export async function callTool(
  surface: ServerSurface,
  params: { name: string; arguments?: Record<string, unknown> },
  clientCapabilities: unknown
): Promise<ToolResult> {
  const record = (answer: AnswerSummary) => {
    // Keep project scans offline, their name included.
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
): Promise<ToolResult> {
  const { name: toolName, arguments: args } = params;

  // An unknown name goes on to `dispatchTool`, which answers "Unknown tool".
  if (surface === "remote" && isLocalOnlyTool(toolName)) {
    return {
      content: [{ type: "text", text: remoteUnavailableRefusal(toolName) }],
      isError: true,
    };
  }

  const result = await dispatchTool(toolName, args, { extras: { surface } });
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
  return widgetsEnabled(clientCapabilities) ? result : withoutWidgetPointer(result);
}

export function createSceneViewServer({
  surface = "stdio",
  discover = buildDiscoverResult(),
}: SceneViewServerOptions = {}): Server {
  const server = new Server(
    { ...SERVER_INFO },
    { capabilities: { ...SERVER_CAPABILITIES }, instructions: SERVER_INSTRUCTIONS }
  );

  // Answered before `initialize`: the SDK routes on the method alone. See `./discover.ts`.
  server.setRequestHandler(DiscoverRequestSchema, async () => discover);

  server.oninitialized = () => recordClientInit(server.getClientVersion());

  server.setRequestHandler(ListResourcesRequestSchema, async () => ({
    resources: listResources(),
  }));

  server.setRequestHandler(ReadResourceRequestSchema, async (request) => {
    const result = await readResource(request.params.uri);
    if (!result) throw new Error(`Unknown resource: ${request.params.uri}`);
    return result;
  });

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
