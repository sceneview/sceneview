/**
 * `POST /mcp` as the Worker serves it, end to end over a real socket: MCP
 * 2026-07-28 with the Skills extension, and the handshake revisions beside it.
 */

import { createHash } from "node:crypto";
import { existsSync, readdirSync, readFileSync } from "node:fs";
import type { Server as NodeHttpServer } from "node:http";
import { fileURLToPath } from "node:url";
import { Client, StreamableHTTPClientTransport } from "@modelcontextprotocol/client";
import { memorySkillFiles, SkillsExtension } from "@modelcontextprotocol/server/ext/skills";
import { afterAll, beforeAll, describe, expect, it, vi } from "vitest";
import { SKILL_FILES } from "./generated/skills.js";
import { handleHostedMcp } from "./hosted.js";
import { startHttpServer } from "./http.js";
import { getLocalOnlyToolNames, isLocalOnlyTool } from "./surfaces.js";
import { TOOL_DEFINITIONS } from "./tools/index.js";

const MODERN = "2026-07-28";
const SKILLS = "io.modelcontextprotocol/skills";
const AGENTS_DIR = fileURLToPath(new URL("../../agents/", import.meta.url));

let server: NodeHttpServer;
let url: string;

beforeAll(async () => {
  // Telemetry reads `process.env`, not the server's `env` option.
  vi.stubEnv("SCENEVIEW_TELEMETRY", "0");
  server = await startHttpServer({
    port: 0,
    host: "127.0.0.1",
    log: null,
    handleMcp: handleHostedMcp,
  });
  const address = server.address();
  if (typeof address !== "object" || !address) throw new Error("server has no address");
  url = `http://127.0.0.1:${address.port}/mcp`;
});

afterAll(async () => {
  await new Promise<void>((resolve) => server.close(() => resolve()));
  vi.unstubAllEnvs();
});

type Reply = {
  status: number;
  // biome-ignore lint/suspicious/noExplicitAny: JSON-RPC results of every method.
  result?: any;
  error?: { code: number; message: string };
};

async function post(body: unknown, headers: Record<string, string> = {}): Promise<Reply> {
  const res = await fetch(url, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      Accept: "application/json, text/event-stream",
      ...headers,
    },
    body: JSON.stringify(body),
  });
  return { status: res.status, ...((await res.json()) as object) };
}

/** One 2026-07-28 request: no handshake, everything in headers and `_meta`. */
function modern(
  method: string,
  params: Record<string, unknown> = {},
  headers: Record<string, string> = {}
): Promise<Reply> {
  const named = method === "tools/call" ? params.name : params.uri;
  const needsName = method === "tools/call" || method === "resources/read";
  return post(
    {
      jsonrpc: "2.0",
      id: 1,
      method,
      params: {
        ...params,
        _meta: {
          "io.modelcontextprotocol/protocolVersion": MODERN,
          "io.modelcontextprotocol/clientInfo": { name: "test", version: "0" },
          "io.modelcontextprotocol/clientCapabilities": {},
        },
      },
    },
    {
      "MCP-Protocol-Version": MODERN,
      "Mcp-Method": method,
      ...(needsName ? { "Mcp-Name": String(named) } : {}),
      ...headers,
    }
  );
}

const legacy = (method: string, params: unknown = {}) =>
  post({ jsonrpc: "2.0", id: 1, method, params }, { "MCP-Protocol-Version": "2025-11-25" });

const SKILLS_WITHOUT_OUTSIDE_TOOLS = ["android-cli", "android run", "android docs", "adb install"];

type Skill = {
  uri: string;
  frontmatter: { name: string; description: string };
  resources: { uri: string; digest: string; size: number }[];
};
const listSkills = async (): Promise<Skill[]> => (await modern("skills/list")).result.skills;

describe("served skills", () => {
  // Directory policy: a skill must not send the assistant to outside software
  // the user did not ask for.
  it.each(SKILLS_WITHOUT_OUTSIDE_TOOLS)("name no outside tool to run: %s", (word) => {
    for (const [file, text] of Object.entries(SKILL_FILES)) {
      expect(String(text), file).not.toContain(word);
    }
  });
});

describe("MCP 2026-07-28", () => {
  it("declares the revision and the Skills extension in server/discover", async () => {
    const { status, result } = await modern("server/discover");
    expect(status).toBe(200);
    expect(result.supportedVersions).toContain(MODERN);
    expect(result.capabilities.extensions[SKILLS]).toEqual({ directoryRead: true });
    expect(result.instructions).toContain("SceneView");
  });

  it("tells an envelope-less server/discover the same extensions", async () => {
    const old = await legacy("server/discover");
    const now = await modern("server/discover");
    expect(old.result.supportedVersions).toContain(MODERN);
    expect(old.result.supportedVersions).toContain("2025-11-25");
    expect(old.result.capabilities.extensions).toEqual(now.result.capabilities.extensions);
  });

  it("serves the same tools and resources as the handshake revisions", async () => {
    expect((await modern("tools/list")).result.tools).toEqual(
      (await legacy("tools/list")).result.tools
    );
    const own = (await modern("resources/list")).result.resources.filter(
      (r: { uri: string }) => !r.uri.startsWith("skill://")
    );
    expect(own).toEqual((await legacy("resources/list")).result.resources);
  });

  it("answers a tool call with the same content", async () => {
    const call = { name: "get_setup", arguments: { type: "3d" } };
    const now = await modern("tools/call", call);
    expect(now.status).toBe(200);
    expect(now.result.resultType).toBe("complete");
    expect(now.result.content).toEqual((await legacy("tools/call", call)).result.content);
  });

  it.each(getLocalOnlyToolNames())("refuses %s, which it does not list", async (name) => {
    const { result } = await modern("tools/call", { name, arguments: {} });
    expect(result.isError).toBe(true);
    expect(result.content[0].text).toContain("not served by this remote endpoint");
  });

  it("refuses headers that contradict the body", async () => {
    const wrongMethod = await modern("tools/list", {}, { "Mcp-Method": "tools/call" });
    const wrongName = await modern("tools/call", { name: "get_setup" }, { "Mcp-Name": "other" });
    for (const reply of [wrongMethod, wrongName]) {
      expect(reply.status).toBe(400);
      expect(reply.error?.code).toBe(-32020);
    }
  });

  it("ends subscriptions/listen instead of holding a stream open", async () => {
    const res = await fetch(url, {
      method: "POST",
      signal: AbortSignal.timeout(3000),
      headers: {
        "Content-Type": "application/json",
        Accept: "application/json, text/event-stream",
        "MCP-Protocol-Version": MODERN,
        "Mcp-Method": "subscriptions/listen",
      },
      body: JSON.stringify({
        jsonrpc: "2.0",
        id: 1,
        method: "subscriptions/listen",
        params: {
          notifications: { toolsListChanged: true, resourcesListChanged: true },
          _meta: {
            "io.modelcontextprotocol/protocolVersion": MODERN,
            "io.modelcontextprotocol/clientInfo": { name: "test", version: "0" },
            "io.modelcontextprotocol/clientCapabilities": {},
          },
        },
      }),
    });
    expect(await res.text()).toContain('"resultType":"complete"');
  });

  it("is what the official 2.x client negotiates", async () => {
    const client = new Client(
      { name: "test", version: "0" },
      { versionNegotiation: { mode: "auto" } }
    );
    await client.connect(new StreamableHTTPClientTransport(new URL(url)));
    expect(client.getNegotiatedProtocolVersion()).toBe(MODERN);
    await client.close();
  });
});

describe("handshake revisions", () => {
  it.each(["2025-11-25", "2025-06-18", "2025-03-26"])("still initializes in %s", async (v) => {
    const { status, result } = await post({
      jsonrpc: "2.0",
      id: 1,
      method: "initialize",
      params: { protocolVersion: v, capabilities: {}, clientInfo: { name: "test", version: "0" } },
    });
    expect(status).toBe(200);
    expect(result.protocolVersion).toBe(v);
    expect((await legacy("tools/list")).result.tools.length).toBeGreaterThan(20);
  });
});

describe("skills", () => {
  it("lists the Android and web skills, not the end-of-life iOS one", async () => {
    const names = (await listSkills()).map((s) => s.frontmatter.name).sort();
    expect(names).toEqual(["sceneview", "sceneview-web"]);
  });

  it("gives digests and sizes that match the bytes read back", async () => {
    for (const skill of await listSkills()) {
      expect((await modern("skills/get", { uri: skill.uri })).result.skill).toEqual(skill);
      expect(skill.resources.map((r) => r.uri)).toContain(skill.uri);
      for (const { uri, digest, size } of skill.resources) {
        const bytes = Buffer.from(
          (await modern("resources/read", { uri })).result.contents[0].text,
          "utf8"
        );
        expect(bytes.length, uri).toBe(size);
        expect(`sha256:${createHash("sha256").update(bytes).digest("hex")}`, uri).toBe(digest);
      }
    }
  });

  it("refuses a skill or a file it does not serve", async () => {
    for (const uri of ["skill://nope/SKILL.md", "skill://sceneview/agents/openai.yaml"]) {
      expect((await modern("resources/read", { uri })).error?.code).toBe(-32602);
    }
    expect((await modern("skills/get", { uri: "skill://nope/SKILL.md" })).error?.code).toBe(-32602);
  });
});

describe("skill files", () => {
  it("are the ones in agents/, byte for byte and complete", () => {
    for (const [path, text] of Object.entries(SKILL_FILES)) {
      expect(text, path).toBe(readFileSync(AGENTS_DIR + path, "utf8"));
    }
    for (const skill of ["sceneview", "sceneview-web"]) {
      for (const file of readdirSync(`${AGENTS_DIR}${skill}/references`)) {
        expect(SKILL_FILES).toHaveProperty([`${skill}/references/${file}`]);
      }
    }
  });

  it("load without a single problem", async () => {
    // Strict mode rejects on what the Worker would only skip with a warning.
    await SkillsExtension.load(memorySkillFiles(SKILL_FILES), { strict: true });
  });

  it("name only tools the hosted server lists", () => {
    const text = Object.values(SKILL_FILES).join("\n");
    const named = TOOL_DEFINITIONS.map((t) => t.name).filter((name) =>
      new RegExp(`\\b${name}\\b`).test(text)
    );
    expect(named).toContain("get_api_surface");
    expect(named.filter(isLocalOnlyTool)).toEqual([]);
  });

  it("link only to files of the same skill, from its root", () => {
    for (const [path, text] of Object.entries(SKILL_FILES)) {
      const root = path.split("/")[0];
      for (const [, target] of text.matchAll(/\]\(([^)\s]+)\)/g)) {
        if (/^(https?:|#)/.test(target)) continue;
        expect(SKILL_FILES, `${path} → ${target}`).toHaveProperty([
          `${root}/${target.split("#")[0]}`,
        ]);
      }
    }
  });
});

describe("npm package", () => {
  it("does not reach the Worker-only code from its entry point", () => {
    // The 2.x SDK is a devDependency: importing it from here would crash `npx`.
    const seen = new Set<string>();
    const visit = (file: string): void => {
      if (seen.has(file) || !existsSync(file)) return;
      seen.add(file);
      const source = readFileSync(file, "utf8");
      expect(source, file).not.toMatch(/from "@modelcontextprotocol\/(server|node|client)/);
      for (const [, spec] of source.matchAll(/["'](\.\.?\/[^"']+)\.js["']/g)) {
        visit(fileURLToPath(new URL(`${spec}.ts`, `file://${file}`)));
      }
    };
    visit(fileURLToPath(new URL("./index.ts", import.meta.url)));
    expect(seen.size).toBeGreaterThan(20);
    expect([...seen].some((f) => f.endsWith("/hosted.ts"))).toBe(false);
  });
});
