/**
 * The shared MCP `Server` as both transports build it — specifically the MCP
 * Apps negotiation, which the HTTP gateway honoured and the stdio server did
 * not (#3485).
 *
 * These tests drive a real SDK `Client` against `createSceneViewServer()` over
 * a linked in-memory transport pair, so the client capabilities travel through
 * a genuine `initialize` and the server reads them back exactly as it would
 * from a host over stdio.
 */

import { readFileSync } from "node:fs";
import { Client } from "@modelcontextprotocol/sdk/client/index.js";
import { InMemoryTransport } from "@modelcontextprotocol/sdk/inMemory.js";
import type { ClientCapabilities } from "@modelcontextprotocol/sdk/types.js";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { buildDiscoverResult, SERVER_INSTRUCTIONS } from "./discover.js";
import { createSceneViewServer, maintainerHelpLine, type ServerSurface } from "./server.js";
import {
  MCP_APP_MIME_TYPE,
  UI_EXTENSION_ID,
  WIDGET_3D_VIEWER_URI,
  WIDGET_SHOW_IN_SPACE_URI,
} from "./widgets.js";

/** A connected client/server pair over in-memory transports. */
async function connect(
  capabilities: ClientCapabilities,
  surface: ServerSurface = "stdio"
): Promise<Client> {
  const server = createSceneViewServer({ surface });
  const client = new Client({ name: "test-host", version: "0.0.1" }, { capabilities });
  const [clientTransport, serverTransport] = InMemoryTransport.createLinkedPair();
  await Promise.all([server.connect(serverTransport), client.connect(clientTransport)]);
  return client;
}

/** Client capabilities declaring the MCP Apps extension with `mimeTypes`. */
function uiCapabilities(mimeTypes: string[]): ClientCapabilities {
  return { extensions: { [UI_EXTENSION_ID]: { mimeTypes } } } as ClientCapabilities;
}

type ListedTool = { name: string; _meta?: { ui?: { resourceUri?: string } } };
type CallResult = { _meta?: { ui?: { resourceUri?: string } }; content?: unknown[] };

const VIEWER_ARGS = { modelUrl: "https://sceneview.dev/chair.glb" };

describe("model tools on the anonymous HTTP surface", () => {
  const name = "generate_3d_model";
  let remote: Client;

  beforeEach(async () => {
    vi.stubEnv("SKETCHFAB_API_KEY", undefined);
    remote = await connect({}, "remote");
  });

  afterEach(async () => {
    vi.unstubAllEnvs();
    await remote.close();
  });

  it("serves model search without a server binding", async () => {
    const search = { name: "search_models", arguments: {} };
    expect((await remote.listTools()).tools.map((t) => t.name)).toContain(search.name);
    expect(await remote.callTool(search)).toMatchObject({
      isError: true,
      content: [{ text: expect.stringContaining("Missing required parameter") }],
    });
  });

  it("returns a keyless hosted model through the actual MCP protocol", async () => {
    const fixture = JSON.parse(
      readFileSync(new URL("./__fixtures__/keyless-models.json", import.meta.url), "utf8")
    );
    vi.stubEnv("SCENEVIEW_TELEMETRY", "0");
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => new Response(Uint8Array.from(fixture.foxHeader), { status: 206 }))
    );
    try {
      const result = await remote.callTool({
        name: "search_models",
        arguments: { query: "fox", maxResults: 1 },
      });
      expect(result.isError).toBeFalsy();
      expect(result.content).toEqual([
        {
          type: "text",
          text: expect.stringContaining("https://sceneview.dev/models/platforms/Fox.glb"),
        },
      ]);
    } finally {
      vi.unstubAllGlobals();
    }
  });

  it("withholds 3D generation on the hosted surface and keeps it over stdio", async () => {
    const { tools } = await remote.listTools();
    expect(tools.map((t) => t.name)).not.toContain(name);
    expect(
      await remote.callTool({ name, arguments: { parts: [{ shape: "sphere", radius: 1 }] } })
    ).toMatchObject({
      isError: true,
      content: [{ text: expect.stringContaining("not served by this remote endpoint") }],
    });

    const local = await connect({});
    try {
      expect((await local.listTools()).tools.map((t) => t.name)).toContain(name);
    } finally {
      await local.close();
    }
  });
});

describe("tools that spawn a local process", () => {
  it.each([
    ["search_android_docs", { query: "LazyColumn" }],
    ["fetch_android_doc", { uri: "kb://android/compose" }],
  ])("withholds %s on the hosted surface and keeps it over stdio", async (name, args) => {
    const remote = await connect({}, "remote");
    const local = await connect({});
    try {
      const { tools } = await remote.listTools();
      expect(tools.map((t) => t.name)).not.toContain(name);
      expect(tools.some((tool) => tool.description?.includes(name))).toBe(false);
      expect(await remote.callTool({ name, arguments: args })).toMatchObject({
        isError: true,
        content: [{ text: expect.stringContaining("not served by this remote endpoint") }],
      });
      expect((await local.listTools()).tools.map((t) => t.name)).toContain(name);
    } finally {
      await Promise.all([remote.close(), local.close()]);
    }
  });
});

describe("hosted tool descriptions", () => {
  // Anthropic's directory asks descriptions to say what a tool does, without
  // telling the model how to behave or pointing it at other tools.
  it("describe the tool and give the model no instruction", async () => {
    const client = await connect({}, "remote");
    try {
      const { tools } = await client.listTools();
      const names = tools.map((tool) => tool.name);
      for (const tool of tools) {
        const texts = [
          tool.description ?? "",
          ...Object.values(tool.inputSchema.properties ?? {}).map(
            (property) => (property as { description?: string }).description ?? ""
          ),
        ].join("\n");
        expect(texts, tool.name).not.toMatch(
          /\b(use (this|when|it)|(always|never|must) (call|use|run)|you must|in your answer|before (writing|presenting))\b/i
        );
        const others = names.filter((name) => name !== tool.name && texts.includes(name));
        expect(others, tool.name).toEqual([]);
      }
    } finally {
      await client.close();
    }
  });
});

describe("maintainer help for production teams", () => {
  const urls = ["https://sceneview.dev/teams.html", "opencollective.com/sceneview"];

  it.each([
    { name: "migrate_code", arguments: { code: "SceneView()" } },
    { name: "get_migration_guide", arguments: {} },
    { name: "debug_issue", arguments: { category: "crash" } },
  ])("appends one final line to $name only over stdio", async (request) => {
    const local = await connect({});
    const remote = await connect({}, "remote");
    try {
      const result = await local.callTool(request);
      const original = await remote.callTool(request);
      expect(original.isError).toBeFalsy();
      for (const url of urls) expect(JSON.stringify(original)).not.toContain(url);
      const [{ text }] = original.content as { text: string }[];
      const line = maintainerHelpLine(request.name);
      expect(line).toContain(`utm_campaign=${request.name}`);
      expect(line).toContain(request.name === "debug_issue" ? urls[0] : urls[1]);
      expect(result.content).toEqual([{ type: "text", text: `${text}\n\n${line}` }]);
    } finally {
      await Promise.all([local.close(), remote.close()]);
    }
  });

  it("leaves other tools and argument errors alone", async () => {
    const client = await connect({});
    try {
      const validation = await client.callTool({
        name: "validate_code",
        arguments: { code: "SceneView()" },
      });
      expect(validation.isError).toBeFalsy();
      for (const url of urls) expect(JSON.stringify(validation)).not.toContain(url);
      for (const name of ["migrate_code", "debug_issue"]) {
        const error = await client.callTool({ name, arguments: {} });
        expect(error.isError).toBe(true);
        for (const url of urls) expect(JSON.stringify(error)).not.toContain(url);
      }
    } finally {
      await client.close();
    }
  });
});

describe("stdio server: MCP Apps mime negotiation (#3485)", () => {
  it("withholds the widget pointer from a client whose mime types exclude ours", async () => {
    const client = await connect(uiCapabilities(["text/uri-list"]));

    const { tools } = (await client.listTools()) as { tools: ListedTool[] };
    const viewer = tools.find((t) => t.name === "view_3d_model");
    // The tool stays listed and callable — only the UI pointer is withheld,
    // which is the graceful degradation the extension spec asks for.
    expect(viewer).toBeDefined();
    expect(viewer?._meta?.ui?.resourceUri).toBeUndefined();

    const result = (await client.callTool({
      name: "view_3d_model",
      arguments: VIEWER_ARGS,
    })) as CallResult;
    // Declaration and result must agree, or a host that discovers widgets
    // from results still gets one it just said it cannot render.
    expect(result._meta?.ui?.resourceUri).toBeUndefined();
    expect(result.content).toBeDefined();
  });

  it("serves the widget to a client that declared our mime type", async () => {
    const client = await connect(uiCapabilities([MCP_APP_MIME_TYPE]));
    const { tools } = (await client.listTools()) as { tools: ListedTool[] };
    expect(tools.find((t) => t.name === "view_3d_model")?._meta?.ui?.resourceUri).toBe(
      WIDGET_3D_VIEWER_URI
    );
    const result = (await client.callTool({
      name: "view_3d_model",
      arguments: VIEWER_ARGS,
    })) as CallResult;
    expect(result._meta?.ui?.resourceUri).toBe(WIDGET_3D_VIEWER_URI);
  });

  it("keeps the widget for a client that declared no extension at all", async () => {
    // ChatGPT today declares nothing and drives the widget off the `openai/*`
    // keys: gating on silence would dark-ship the live listing (#3192).
    const client = await connect({});
    const { tools } = (await client.listTools()) as { tools: ListedTool[] };
    expect(tools.find((t) => t.name === "view_3d_model")?._meta?.ui?.resourceUri).toBe(
      WIDGET_3D_VIEWER_URI
    );
    const result = (await client.callTool({
      name: "view_3d_model",
      arguments: VIEWER_ARGS,
    })) as CallResult;
    expect(result._meta?.ui?.resourceUri).toBe(WIDGET_3D_VIEWER_URI);
  });

  it("leaves every non-widget tool declaration untouched by the negotiation", async () => {
    const strict = await connect(uiCapabilities([MCP_APP_MIME_TYPE]));
    const degraded = await connect(uiCapabilities(["text/uri-list"]));
    const a = ((await strict.listTools()) as { tools: ListedTool[] }).tools;
    const b = ((await degraded.listTools()) as { tools: ListedTool[] }).tools;
    expect(b.map((t) => t.name)).toEqual(a.map((t) => t.name));
    const widgetless = a.filter((t) => !t._meta?.ui?.resourceUri).map((t) => t.name);
    for (const name of widgetless) {
      expect(b.find((t) => t.name === name)).toEqual(a.find((t) => t.name === name));
    }
  });
});

describe("stdio server: instructions at connect time", () => {
  it("sends the server instructions in the initialize result", async () => {
    const client = await connect({});
    expect(client.getInstructions()).toBe(SERVER_INSTRUCTIONS);
    expect(buildDiscoverResult().instructions).toBe(SERVER_INSTRUCTIONS);
  });

  it("names only tools and resources this server really serves", async () => {
    const client = await connect({});
    const { tools } = (await client.listTools()) as { tools: ListedTool[] };
    const { resources } = await client.listResources();
    const toolNames = new Set(tools.map((t) => t.name));
    const uris = new Set(resources.map((r) => r.uri));

    const quoted = [...SERVER_INSTRUCTIONS.matchAll(/`([^`]+)`/g)].map((m) => m[1]);
    const referencedTools = quoted.filter((q) => /^[a-z]+(_[a-z0-9]+)+$/.test(q));
    const referencedUris = quoted.filter((q) => q.includes("://"));
    expect(referencedTools.length).toBeGreaterThanOrEqual(5);
    for (const name of referencedTools) expect(toolNames, name).toContain(name);
    for (const uri of referencedUris) expect(uris, uri).toContain(uri);
  });
});

describe("show_in_space MCP resource delivery", () => {
  it("serves the registered widget over the real MCP protocol", async () => {
    const client = await connect(uiCapabilities([MCP_APP_MIME_TYPE]));
    try {
      const { resources } = await client.listResources();
      expect(resources.some((r) => r.uri === WIDGET_SHOW_IN_SPACE_URI)).toBe(true);
      const read = await client.readResource({ uri: WIDGET_SHOW_IN_SPACE_URI });
      expect(read.contents[0]).toMatchObject({
        uri: WIDGET_SHOW_IN_SPACE_URI,
        mimeType: MCP_APP_MIME_TYPE,
        text: expect.stringContaining("data.sizeCm[0] / 100"),
      });
      const result = await client.callTool({
        name: "show_in_space",
        arguments: { widthCm: 80, heightCm: 75, depthCm: 40, label: "Desk" },
      });
      expect(result._meta).toMatchObject({ ui: { resourceUri: WIDGET_SHOW_IN_SPACE_URI } });
    } finally {
      await client.close();
    }
  });
  it("keeps text unchanged when the host declines widgets", async () => {
    const client = await connect(uiCapabilities(["text/uri-list"]));
    try {
      const { tools } = await client.listTools();
      expect(tools.find((t) => t.name === "show_in_space")?._meta?.ui).toBeUndefined();
      const result = await client.callTool({
        name: "show_in_space",
        arguments: { widthCm: 80, heightCm: 75, depthCm: 40, label: "Desk" },
      });
      expect(result._meta?.ui).toBeUndefined();
      expect(result.content).toEqual([
        {
          type: "text",
          text: expect.stringContaining(
            "Desk: 80 × 75 × 40 cm — https://sceneview.dev/open?demo=spatial-answer&answer="
          ),
        },
      ]);
    } finally {
      await client.close();
    }
  });
});

describe("published Kotlin API surface", () => {
  it("serves the snapshot as a resource, and an index of it through the tool", async () => {
    const client = await connect({});
    const uri = "sceneview://api-surface";
    const { resources } = await client.listResources();
    expect(resources.find((r) => r.uri === "sceneview://api")?.description).toContain(uri);
    const { contents } = await client.readResource({ uri });
    const result = await client.callTool({ name: "get_api_surface", arguments: {} });
    expect(contents[0].mimeType).toBe("text/x-kotlin");
    if (!("text" in contents[0])) throw new Error("Missing Kotlin text");
    expect(contents[0].text).toMatch(/^\/\/ SceneView v\d+\.\d+\.\d+/);
    const [{ text }] = result.content as { text: string }[];
    expect(text.split("\n")[0]).toBe(contents[0].text.split("\n")[0]);
    expect(text.length).toBeLessThan(contents[0].text.length / 1.5);
    await client.close();
  });
});
