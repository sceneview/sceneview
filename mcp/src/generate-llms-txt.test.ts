import { spawnSync } from "node:child_process";
import {
  copyFileSync,
  existsSync,
  mkdirSync,
  mkdtempSync,
  readFileSync,
  rmSync,
  writeFileSync,
} from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { findNodeSection, parseNodeSections } from "./node-reference.js";

const generator = new URL("../scripts/generate-llms-txt.js", import.meta.url);
const writer = new URL("../scripts/write-if-changed.js", import.meta.url);
const compact = "# SceneView\n\nSee [BillboardNode](llms-full.txt#billboardnode).\n";

describe("generate-llms-txt", () => {
  let root: string;
  let script: string;
  let output: string;

  beforeEach(() => {
    root = mkdtempSync(join(tmpdir(), "sceneview-llms-"));
    script = join(root, "mcp/scripts/generate-llms-txt.js");
    output = join(root, "mcp/src/generated/llms-txt.ts");
    mkdirSync(dirname(script), { recursive: true });
    writeFileSync(join(root, "mcp/package.json"), '{"type":"module"}');
    copyFileSync(generator, script);
    copyFileSync(writer, join(root, "mcp/scripts/write-if-changed.js"));
  });

  afterEach(() => rmSync(root, { recursive: true, force: true }));

  function writeFullReference(path: string) {
    const section = [
      "### BillboardNode — always-facing-camera sprite",
      "```kotlin",
      "BillboardNode(bitmap = image, cameraPositionProvider = { cameraNode.worldPosition })",
      "```",
      `Source: ${path}`,
    ].join("\n");
    writeFileSync(join(root, path), `# SceneView\n\n${section}\n\n### ModelNode\n`);
    return section;
  }

  function generate(override = "") {
    return spawnSync(process.execPath, [script], {
      env: { ...process.env, SCENEVIEW_LLMS_TXT: override },
      encoding: "utf8",
    });
  }

  function expectBillboardSection(section: string, override?: string) {
    const result = generate(override);
    expect(result.status, result.stderr).toBe(0);
    const literal = /^export const LLMS_TXT = (.+);$/m.exec(readFileSync(output, "utf8"));
    expect(literal).not.toBeNull();
    const sections = parseNodeSections(JSON.parse(literal![1]));
    expect(findNodeSection(sections, "BillboardNode")?.content).toBe(section);
  }

  it.each(["llms.txt", "llms-full.txt", "mcp/llms.txt", "mcp/llms-full.txt"])(
    "embeds %s when it is the only source",
    (path) => {
      expectBillboardSection(writeFullReference(path));
    }
  );

  it.each(["llms-full.txt", "mcp/llms-full.txt"])("prefers %s to legacy files", (path) => {
    writeFullReference("llms.txt");
    writeFullReference("mcp/llms.txt");
    expectBillboardSection(writeFullReference(path));
  });

  it("prefers the explicit override to the renamed reference", () => {
    writeFullReference("llms-full.txt");
    expectBillboardSection(writeFullReference("override.txt"), join(root, "override.txt"));
  });

  it("skips a compact override and a compact copy under the preferred name", () => {
    const docs = join(root, "docs/docs");
    mkdirSync(docs, { recursive: true });
    const decoy = join(docs, "llms-full.txt");
    writeFileSync(decoy, compact);
    copyFileSync(decoy, join(root, "llms-full.txt"));
    expectBillboardSection(writeFullReference("llms.txt"), decoy);
  });

  it("fails when only the compact index is available", () => {
    writeFileSync(join(root, "llms.txt"), compact);
    const result = generate();
    expect(result.status).toBe(1);
    expect(result.stderr).toContain("full reference");
    expect(existsSync(output)).toBe(false);
  });
});
