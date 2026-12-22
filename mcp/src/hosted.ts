/**
 * `POST /mcp` on the hosted endpoint (`./worker.ts`): MCP 2026-07-28 with the
 * Skills extension, next to the handshake revisions it already served.
 *
 * Each request goes to one of two SDKs, chosen by the official predicate:
 *
 *   - no per-request `_meta` envelope (`initialize` and everything a client up
 *     to 2025-11-25 sends): `@modelcontextprotocol/sdk` 1.x, exactly as before;
 *   - the 2026-07-28 envelope: `createMcpHandler` of
 *     `@modelcontextprotocol/server` 2.x, which validates the headers, answers
 *     `server/discover` and serves the skills.
 *
 * Both sides call the same functions of `./server.ts`, so tools and resources
 * cannot differ between revisions.
 *
 * Only the Worker imports this file. The npm package ships neither it nor the
 * 2.x SDK: that would add 10 MB to every `npx sceneview-mcp` and require
 * Node 20, for a revision its stdio clients do not need.
 */

import { toNodeHandler } from "@modelcontextprotocol/node";
import { WebStandardStreamableHTTPServerTransport } from "@modelcontextprotocol/sdk/server/webStandardStreamableHttp.js";
import { SUPPORTED_PROTOCOL_VERSIONS } from "@modelcontextprotocol/sdk/types.js";
import {
  createMcpHandler,
  isLegacyRequest,
  McpServer,
  ResourceNotFoundError,
  type Tool,
} from "@modelcontextprotocol/server";
import {
  memorySkillFiles,
  SKILLS_EXTENSION_ID,
  type SkillCatalog,
  SkillsExtension,
} from "@modelcontextprotocol/server/ext/skills";
import {
  buildDiscoverResult,
  DISCOVER_TTL_MS,
  SERVER_CAPABILITIES,
  SERVER_INFO,
  SERVER_INSTRUCTIONS,
} from "./discover.js";
import { SKILL_FILES } from "./generated/skills.js";
import {
  callTool,
  createSceneViewServer,
  listResources,
  listTools,
  readResource,
} from "./server.js";

const MODERN_PROTOCOL_VERSION = "2026-07-28";

/**
 * Everything here changes only when the Worker is deployed. Five minutes keeps
 * a client from pairing an old manifest with a new file for long.
 */
const CACHE_HINT = { ttlMs: 300_000, cacheScope: "public" } as const;

/**
 * Digests, sizes and frontmatter are computed once, from the bytes served.
 * An invalid skill is left out with a warning rather than failing every request,
 * tools included; `hosted.test.ts` loads them in strict mode.
 *
 * The result is cached, not the promise: on Workers, a promise started by a
 * request that gets cancelled may never settle for the others.
 */
let catalog: SkillCatalog | undefined;
async function skills(): Promise<SkillCatalog> {
  catalog ??= await SkillsExtension.load(memorySkillFiles(SKILL_FILES), { cacheHint: CACHE_HINT });
  return catalog;
}

async function createModernServer(): Promise<McpServer> {
  const mcp = new McpServer(
    { ...SERVER_INFO },
    {
      // Nothing changes while the Worker runs. Said explicitly: the SDK defaults
      // to `listChanged: true`, and each `subscriptions/listen` would then hold
      // a stream open for a notification that never comes.
      capabilities: {
        ...SERVER_CAPABILITIES,
        tools: { listChanged: false },
        resources: { listChanged: false },
      },
      instructions: SERVER_INSTRUCTIONS,
      extensions: [await skills()],
      cacheHints: {
        "server/discover": { ttlMs: DISCOVER_TTL_MS, cacheScope: "public" },
        "resources/list": CACHE_HINT,
        "resources/templates/list": CACHE_HINT,
        "resources/read": CACHE_HINT,
        // The widget pointers depend on what the client declared.
        "tools/list": { ...CACHE_HINT, cacheScope: "private" },
      },
    }
  );
  for (const { uri, name, ...metadata } of listResources()) {
    mcp.registerResource(name, uri, metadata, async () => {
      const result = await readResource(uri);
      if (!result) throw new ResourceNotFoundError(uri);
      return result;
    });
  }
  const { server } = mcp;
  server.setRequestHandler("tools/list", async () => ({
    // Our `inputSchema` types are looser than the SDK's JSON types.
    tools: listTools("remote", server.getClientCapabilities()) as Tool[],
  }));
  server.setRequestHandler("tools/call", async (request) =>
    callTool("remote", request.params, server.getClientCapabilities())
  );
  return mcp;
}

const modern = createMcpHandler(createModernServer, {
  legacy: "reject",
  onerror: (error) => process.stderr.write(`[sceneview-mcp] /mcp: ${error.message}\n`),
});

/** `server/discover` sent without an envelope: still told about 2026-07-28. */
const discover = buildDiscoverResult({
  supportedVersions: [MODERN_PROTOCOL_VERSION, ...SUPPORTED_PROTOCOL_VERSIONS],
  extensions: { [SKILLS_EXTENSION_ID]: { directoryRead: true } },
});

/** The stateless serving of `./http.ts`, on a request whose body was already read. */
async function handleLegacy(request: Request): Promise<Response> {
  const server = createSceneViewServer({ surface: "remote", discover });
  const transport = new WebStandardStreamableHTTPServerTransport({
    sessionIdGenerator: undefined,
    enableJsonResponse: true,
  });
  try {
    await server.connect(transport);
    return await transport.handleRequest(request);
  } finally {
    // With JSON responses, the body is complete once the promise resolves.
    await server.close();
  }
}

/** Answers `POST /mcp` for `createRequestListener`. */
export const handleHostedMcp = toNodeHandler({
  fetch: async (request) =>
    (await isLegacyRequest(request)) ? handleLegacy(request) : modern.fetch(request),
});
