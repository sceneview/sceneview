import { execFileSync } from "node:child_process";
import { mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { afterAll, describe, expect, it } from "vitest";
import { collectToolAnswers } from "./emit-tool-answers.js";

/**
 * The JavaScript we publish must call functions that exist.
 *
 * Blocks over the `sceneview-web` npm package are type-checked against the declarations it ships.
 * Blocks over the hand-written `sceneview.js` (global `SceneView`) have no declarations: their
 * method names are looked up in its source.
 */
const repo = fileURLToPath(new URL("../../../", import.meta.url));
const read = (path: string) => readFileSync(join(repo, path), "utf8");
const declarations = join(repo, "sceneview-web/sceneview-web.d.ts");

interface Block {
  where: string;
  code: string;
  extension: "ts" | "tsx";
  api: "package" | "sceneview.js";
}

const FENCE = /^## |^[ \t]*```(js|jsx|javascript|ts|tsx|typescript|html)\b[^\n]*\n([\s\S]*?)^[ \t]*```/gm;

function jsBlocks(where: string, markdown: string): Block[] {
  const blocks: Block[] = [];
  let api: Block["api"] = "package";
  for (const { 1: language, 2: body, index } of markdown.matchAll(FENCE)) {
    if (!language) {
      api = "package"; // A new section.
      continue;
    }
    const line = markdown.slice(0, index).split("\n").length;
    const scripts =
      language === "html"
        ? [...body.matchAll(/<script(?![^>]*\bsrc=)[^>]*>([\s\S]*?)<\/script>/g)].map((m) => m[1])
        : [body];
    for (const code of scripts) {
      // A block that names neither global goes on with the one before it.
      if (/\bSceneView\.\w/.test(code)) api = "sceneview.js";
      else if (/\bsceneview\.\w|["']sceneview-web["']/.test(code)) api = "package";
      if (/\b(sv|viewer|sceneview|SceneView)\.\w|["']sceneview-web["']/.test(code)) {
        const extension = language.endsWith("sx") ? "tsx" : "ts";
        blocks.push({ where: `${where}:${line}`, code, extension, api });
      }
    }
  }
  return blocks;
}

async function publishedBlocks(): Promise<Block[]> {
  const skill = "agents/sceneview-web";
  const docs = [
    "llms.txt",
    "sceneview-web/README.md",
    ...["3d-ar-library", "ai-agents", "free-3d-models", "migration", "quickstart-web", "web-ar-android"].map(
      (page) => `docs/docs/${page}.md`
    ),
    `${skill}/SKILL.md`,
    ...readdirSync(join(repo, skill, "references")).map((file) => `${skill}/references/${file}`),
  ];
  return [
    ...docs.flatMap((doc) => jsBlocks(doc, read(doc))),
    ...(await collectToolAnswers(["js", "html"])).flatMap(({ file, markdown }) => jsBlocks(file, markdown)),
  ];
}

describe("published JavaScript", () => {
  const dir = mkdtempSync(join(tmpdir(), "sceneview-js-"));
  afterAll(() => rmSync(dir, { recursive: true, force: true }));

  it("type-checks against the sceneview-web declarations", async () => {
    const blocks = (await publishedBlocks()).filter(({ api }) => api === "package");
    expect(blocks.length).toBeGreaterThan(10);
    const files = blocks.map(({ code, extension }, i) => {
      // A fragment may go on with the viewer of the block before it.
      const viewers = ["sv", "viewer"]
        .filter((name) => !new RegExp(`\\b(?:const|let|var)\\s+${name}\\b`).test(code))
        .map((name) => `declare const ${name}: import("sceneview-web").SceneViewer;`);
      const file = `${i}.${extension}`;
      writeFileSync(join(dir, file), `export {}; ${viewers.join(" ")}\n${code}`);
      return file;
    });
    writeFileSync(
      join(dir, "tsconfig.json"),
      JSON.stringify({
        compilerOptions: {
          noEmit: true,
          strict: false,
          target: "esnext",
          module: "esnext",
          moduleResolution: "bundler",
          lib: ["esnext", "dom"],
          types: [],
          allowUmdGlobalAccess: true,
          paths: { "sceneview-web": [declarations] },
        },
        files: [declarations, ...files],
      })
    );
    const tsc = fileURLToPath(new URL("../../node_modules/.bin/tsc", import.meta.url));
    let output = "";
    try {
      output = execFileSync(tsc, ["-p", dir, "--pretty", "false"], { encoding: "utf8" });
    } catch (error) {
      output = (error as { stdout: string }).stdout;
    }
    const errors = output.split("\n").flatMap((line) => {
      const [, file, row, code, message] =
        /(\d+)\.tsx?\((\d+),\d+\): error TS(\d+): (.*)$/.exec(line) ?? [];
      const block = blocks[Number(file)];
      if (!block) return [];
      const source = block.code.split("\n")[Number(row) - 2]?.trim() ?? "";
      // Wrong name, wrong number or type of arguments. DOM typing is not our subject.
      // 1xxx is a syntax error: the compiler then skips every other check, in every file.
      const wrong = /^(1\d{3}|2305|2339|2345|2551|2554|2724)$/.test(code);
      // An undeclared name is an error when it is called: a listing names its arguments freely.
      const name = /^(?:2304|2552)$/.test(code) && /'(\w+)'/.exec(message)?.[1];
      const called = name && new RegExp(`\\b${name}\\(`).test(source);
      const dom = /type '(HTML\w+|Element|Event\w*|Window[^']*)'/.test(message);
      return (wrong && !dom) || called ? [`${block.where} ${message}\n  ${source}`] : [];
    });
    expect(errors).toEqual([]);
  });

  it("calls methods that sceneview.js has", async () => {
    const source = read("website-static/js/sceneview.js");
    const body = source.slice(source.indexOf("class SceneViewInstance {"));
    const methods = new Set(
      [...body.matchAll(/^ {4}(?:async |get |set )?(\w+)\([^)]*\) \{/gm)].map((m) => m[1])
    );
    const entry = source.slice(source.indexOf("global.SceneView = {"));
    const statics = new Set([...entry.matchAll(/^ {4}(\w+):/gm)].map((m) => m[1]));
    expect(methods.size).toBeGreaterThan(40);
    expect(statics).toContain("modelViewer");

    const blocks = (await publishedBlocks()).filter(({ api }) => api === "sceneview.js");
    expect(blocks.length).toBeGreaterThan(5);
    const unknown = blocks.flatMap(({ where, code }) =>
      [...code.matchAll(/\b(SceneView|sv)\.(\w+)/g)]
        .filter(([, object, name]) => !(object === "sv" ? methods : statics).has(name))
        .map(([call]) => `${where} ${call}`)
    );
    expect(unknown).toEqual([]);
  });
});
