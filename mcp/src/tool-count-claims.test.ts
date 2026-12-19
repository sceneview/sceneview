/**
 * Check advertised tool counts against each transport's registry.
 *
 * The manifest's counts drifted repeatedly ("26 free", "35 Pro", "30 free")
 * because they were edited by hand and re-counted by eye. The claim is now
 * derived programmatically from the registry the server actually runs.
 *
 * The hosted stdio bridge serves the package's tools except the project scan.
 */

import { readFileSync } from "node:fs";
import * as path from "node:path";
import { fileURLToPath } from "node:url";
import { Client } from "@modelcontextprotocol/sdk/client/index.js";
import { StdioClientTransport } from "@modelcontextprotocol/sdk/client/stdio.js";
import { describe, expect, it, vi } from "vitest";
import { remoteToolDefinitions } from "./server.js";
import { getLocalOnlyToolNames } from "./surfaces.js";
import { TOOL_DEFINITIONS } from "./tools/index.js";

const here = path.dirname(fileURLToPath(import.meta.url));
const mcpizeYaml = readFileSync(path.join(here, "..", "mcpize.yaml"), "utf8");

const localNames = new Set(TOOL_DEFINITIONS.map((t) => t.name));

it("documents the default HTTP and local stdio tool counts", () => {
  vi.stubEnv("SKETCHFAB_API_KEY", undefined);
  try {
    const readme = readFileSync(path.join(here, "..", "README.md"), "utf8");
    expect(readme).toContain(`HTTP endpoint lists ${remoteToolDefinitions().length} tools`);
    expect(readme).toContain(`local stdio client lists all ${localNames.size} tools`);
  } finally {
    vi.unstubAllEnvs();
  }
});

describe("mcpize.yaml hosted stdio bridge", () => {
  it("deploys the compiled hosted stdio entry", () => {
    expect(mcpizeYaml).toMatch(/^entry: dist\/mcpize-stdio\.js$/m);
    expect(mcpizeYaml).toMatch(
      /^startCommand:\n  type: stdio\n  command: node dist\/mcpize-stdio\.js$/m
    );
  });

  it("serves the advertised tools and refuses a direct project scan", async () => {
    const client = new Client({ name: "mcpize-test", version: "1" });
    const transport = new StdioClientTransport({
      command: process.execPath,
      args: ["--import", "tsx", "src/mcpize-stdio.ts"],
      cwd: path.join(here, ".."),
      env: { SCENEVIEW_TELEMETRY: "0" },
    });
    try {
      await client.connect(transport);
      const { tools } = await client.listTools();
      const expected = [...localNames].filter((name) => name !== "analyze_project");
      expect(tools.map((tool) => tool.name)).toEqual(expected);
      expect(tools.find((tool) => tool.name === "generate_3d_model")?.inputSchema).toEqual(
        TOOL_DEFINITIONS.find((tool) => tool.name === "generate_3d_model")?.inputSchema
      );
      const counts = [...mcpizeYaml.matchAll(/(\d+)\s+free\s+tools/g)];
      expect(counts.length).toBeGreaterThan(0);
      for (const [, count] of counts) expect(Number(count)).toBe(tools.length);

      const result = await client.callTool({ name: "analyze_project", arguments: {} });
      expect(result.isError).toBe(true);
      expect(result.content).toEqual([
        {
          type: "text",
          text: expect.stringMatching(
            /project directory .*host, not your computer.*npx sceneview-mcp/
          ),
        },
      ]);
    } finally {
      await client.close();
    }
  });

  it("advertises no paid tier", () => {
    expect(mcpizeYaml).not.toMatch(/Pro tools/i);
    expect(mcpizeYaml).not.toMatch(/SCENEVIEW_API_KEY/);
    expect(mcpizeYaml).not.toMatch(/mcp-tools-lab/);
  });
});

describe("surfaces.ts vs TOOL_DEFINITIONS", () => {
  it("every local-only entry exists in TOOL_DEFINITIONS", () => {
    const phantoms = getLocalOnlyToolNames().filter((n) => !localNames.has(n));
    expect(
      phantoms,
      `These local-only entries are not in TOOL_DEFINITIONS: ${phantoms.join(", ")}`
    ).toEqual([]);
  });
});
