/**
 * Truthfulness guard for the tool count `mcpize.yaml` advertises.
 *
 * The manifest's counts drifted repeatedly ("26 free", "35 Pro", "30 free")
 * because they were edited by hand and re-counted by eye. The claim is now
 * derived programmatically from the registry the server actually runs.
 *
 * The hosted stdio bridge omits the local project scan and Kotlin compiler.
 */

import { readFileSync } from "node:fs";
import * as path from "node:path";
import { fileURLToPath } from "node:url";
import { Client } from "@modelcontextprotocol/sdk/client/index.js";
import { StdioClientTransport } from "@modelcontextprotocol/sdk/client/stdio.js";
import { describe, expect, it } from "vitest";
import { getLocalOnlyToolNames } from "./surfaces.js";
import { TOOL_DEFINITIONS } from "./tools/index.js";

const here = path.dirname(fileURLToPath(import.meta.url));
const mcpizeYaml = readFileSync(path.join(here, "..", "mcpize.yaml"), "utf8");

const localNames = new Set(TOOL_DEFINITIONS.map((t) => t.name));

describe("mcpize.yaml hosted stdio bridge", () => {
  it("deploys the compiled hosted stdio entry", () => {
    expect(mcpizeYaml).toMatch(/^entry: dist\/mcpize-stdio\.js$/m);
    expect(mcpizeYaml).toMatch(
      /^startCommand:\n {2}type: stdio\n {2}command: node dist\/mcpize-stdio\.js$/m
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
      const expected = [...localNames].filter(
        (name) => !["analyze_project", "compile_kotlin_snippet"].includes(name)
      );
      expect(tools.map((tool) => tool.name)).toEqual(expected);
      const counts = [...mcpizeYaml.matchAll(/(\d+)\s+free\s+tools/g)];
      expect(counts.length).toBeGreaterThan(0);
      for (const [, count] of counts) expect(Number(count)).toBe(tools.length);

      const compiler = await client.callTool({ name: "compile_kotlin_snippet", arguments: {} });
      expect(compiler.isError).toBe(true);
      expect(JSON.stringify(compiler.content)).toContain("not available on this remote server");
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
