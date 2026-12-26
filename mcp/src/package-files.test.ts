/**
 * What `npx sceneview-mcp` downloads: one file that needs nothing else.
 *
 * A server with a missing module crashes at start, and nobody can tell us: it has sent no event
 * yet. A server with dependencies starts after npm has fetched them, too late for some clients.
 */
import { execFileSync, spawnSync } from "node:child_process";
import { copyFileSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { afterAll, beforeAll, describe, expect, it } from "vitest";

const MCP_ROOT = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const packageJson = JSON.parse(readFileSync(join(MCP_ROOT, "package.json"), "utf8"));

describe("the npm package", () => {
  let files: { path: string; size: number }[];
  let alone: string;

  // `npm pack` runs `prepare`, even with `--ignore-scripts`: the bundle is built here.
  beforeAll(() => {
    const stdout = execFileSync("npm", ["pack", "--dry-run", "--json", "--ignore-scripts"], {
      cwd: MCP_ROOT,
      encoding: "utf8",
      stdio: ["ignore", "pipe", "inherit"],
    });
    files = JSON.parse(stdout)[0].files;
    alone = mkdtempSync(join(tmpdir(), "sceneview-mcp-alone-"));
    writeFileSync(join(alone, "package.json"), '{ "type": "module" }');
    copyFileSync(join(MCP_ROOT, packageJson.bin["sceneview-mcp"]), join(alone, "sceneview-mcp.js"));
  }, 120_000);

  afterAll(() => {
    if (alone) rmSync(alone, { recursive: true, force: true });
  });

  it("holds the server, its licenses and what the README links to", () => {
    expect(files.map(({ path }) => path).sort()).toEqual([
      "LICENSE",
      "PRIVACY.md",
      "README.md",
      "TERMS.md",
      "dist/THIRD_PARTY_LICENSES.txt",
      "dist/sceneview-mcp.js",
      "package.json",
    ]);
  });

  it("asks npm for nothing else", () => {
    expect(packageJson.dependencies).toBeUndefined();
    expect(packageJson.optionalDependencies).toBeUndefined();
    expect(packageJson.peerDependencies).toBeUndefined();
  });

  it("answers from an empty folder, with every tool", () => {
    const send = (message: object) => JSON.stringify({ jsonrpc: "2.0", ...message });
    const { stdout, stderr } = spawnSync(process.execPath, ["sceneview-mcp.js"], {
      cwd: alone,
      encoding: "utf8",
      env: { ...process.env, SCENEVIEW_TELEMETRY: "0" },
      timeout: 20_000,
      input: `${[
        send({
          id: 1,
          method: "initialize",
          params: {
            protocolVersion: "2025-06-18",
            capabilities: {},
            clientInfo: { name: "package-files", version: "1" },
          },
        }),
        send({ method: "notifications/initialized" }),
        send({ id: 2, method: "tools/list" }),
        send({
          id: 3,
          method: "tools/call",
          params: { name: "get_setup", arguments: { type: "ar" } },
        }),
      ].join("\n")}\n`,
    });
    const answers = new Map(
      stdout
        .trim()
        .split("\n")
        .map((line) => JSON.parse(line))
        .map((message) => [message.id, message.result])
    );
    expect(answers.get(1)?.serverInfo.version, stderr).toBe(packageJson.version);
    expect(answers.get(2).tools.length).toBeGreaterThan(30);
    expect(answers.get(3).content[0].text).toContain("arsceneview");
  }, 30_000);

  it("names the license of each package it contains", () => {
    const licenses = readFileSync(join(MCP_ROOT, "dist/THIRD_PARTY_LICENSES.txt"), "utf8");
    const names = [...licenses.matchAll(/^((?:@[\w-]+\/)?[\w-]+) \d[\w.-]* \((.+)\)$/gm)];
    expect(names.map(([, name]) => name)).toEqual(
      expect.arrayContaining(["@modelcontextprotocol/sdk", "ajv", "zod"])
    );
    for (const [, name, license] of names) {
      expect(license, name).toMatch(/^(?:MIT|ISC|BSD-[23]-Clause|Apache-2\.0)$/);
    }
  });
});
