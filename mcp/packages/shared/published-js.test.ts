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
 * Blocks over the main entry of `sceneview-web`, and blocks over its viewer (`sceneview-web/viewer`,
 * `sceneview-web/react`, or the global `SceneView` of `sceneview.js`), are type-checked against the
 * declarations of each. sceneview-web/npm/viewer/viewer.test.mjs holds the second to the source.
 */
const repo = fileURLToPath(new URL("../../../", import.meta.url));
const read = (path: string) => readFileSync(join(repo, path), "utf8");
const declarations = join(repo, "sceneview-web/sceneview-web.d.ts");
const viewerDeclarations = join(repo, "sceneview-web/npm/viewer/index.d.mts");
const reactDeclarations = join(repo, "sceneview-web/npm/viewer/react.d.mts");

interface Block {
  where: string;
  code: string;
  extension: "ts" | "tsx";
  api: "package" | "viewer";
}

const FENCE = /^## |^[ \t]*```(js|jsx|javascript|ts|tsx|typescript|html)\b[^\n]*\n([\s\S]*?)^[ \t]*```/gm;

function jsBlocks(where: string, markdown: string): Block[] {
  const blocks: Block[] = [];
  let first: Block["api"] | undefined; // What a new section goes back to.
  let api: Block["api"] = "package";
  for (const { 1: language, 2: body, index } of markdown.matchAll(FENCE)) {
    if (!language) {
      api = first ?? "package";
      continue;
    }
    const line = markdown.slice(0, index).split("\n").length;
    const scripts =
      language === "html"
        ? [...body.matchAll(/<script(?![^>]*\bsrc=)[^>]*>([\s\S]*?)<\/script>/g)].map((m) => m[1])
        : [body];
    for (const code of scripts) {
      // A block that names neither global goes on with the one before it.
      const viewer = /\bSceneView\s*\.\w|["']sceneview-web\/(?:viewer|react)["']/.test(code);
      const main = /\bsceneview\s*\.(?!dev\b)\w|["']sceneview-web["']/.test(code);
      if (viewer || main) {
        api = viewer ? "viewer" : "package";
        first ??= api;
      }
      if (viewer || main || /\b(?:sv|viewer)\.\w/.test(code)) {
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

/** What the published React blocks use of React: this package does not depend on it. */
const REACT = `
type Node = any;
export type ReactNode = Node;
export interface HTMLAttributes<T> { id?: string; className?: string; style?: Record<string, unknown>; }
export interface RefAttributes<T> { ref?: { current: T | null } | ((value: T | null) => void); }
export type ForwardRefExoticComponent<P> = (props: P) => Node;
export function useRef<T>(value: T | null): { current: T | null };
export function useState<T>(value: T): [T, (value: T) => void];
export function useEffect(effect: () => void | (() => void), dependencies?: unknown[]): void;
`;

describe("published JavaScript", () => {
  const dir = mkdtempSync(join(tmpdir(), "sceneview-js-"));
  afterAll(() => rmSync(dir, { recursive: true, force: true }));

  it("type-checks against the declarations that ship", async () => {
    const blocks = await publishedBlocks();
    for (const api of ["package", "viewer"]) {
      expect(blocks.filter((block) => block.api === api).length, api).toBeGreaterThan(10);
    }
    const files = blocks.map(({ code, extension, api }, i) => {
      const type = api === "package" ? 'import("sceneview-web").SceneViewer' : 'import("sceneview-web/viewer").SceneView';
      const global = api === "package" ? "" : 'declare const SceneView: typeof import("sceneview-web/viewer").default;';
      // A fragment may go on with the viewer of the block before it.
      const viewers = ["sv", "viewer"]
        .filter((name) => !new RegExp(`\\b(?:const|let|var)\\s+${name}\\b`).test(code))
        .map((name) => `declare const ${name}: ${type};`);
      const file = `${i}.${extension}`;
      // `import type { SceneView }` and the global cannot share a scope.
      const declared = [/import type .*\bSceneView\b/.test(code) ? "" : global, ...viewers].join(" ");
      writeFileSync(join(dir, file), `export {}; ${declared}\n${code}`);
      return file;
    });
    writeFileSync(join(dir, "react.d.ts"), REACT);
    writeFileSync(
      join(dir, "tsconfig.json"),
      JSON.stringify({
        compilerOptions: {
          noEmit: true,
          strict: false,
          target: "esnext",
          module: "esnext",
          moduleResolution: "bundler",
          jsx: "preserve",
          lib: ["esnext", "dom", "dom.iterable"],
          types: [],
          allowUmdGlobalAccess: true,
          paths: {
            "sceneview-web": [declarations],
            "sceneview-web/viewer": [viewerDeclarations],
            "sceneview-web/react": [reactDeclarations],
            react: [join(dir, "react.d.ts")],
          },
        },
        files: [declarations, viewerDeclarations, ...files],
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
      const wrong = /^(1\d{3}|2305|2307|2322|2339|2345|2353|2551|2554|2561|2724)$/.test(code);
      // An undeclared name is an error when it is called: a listing names its arguments freely.
      const name = /^(?:2304|2552)$/.test(code) && /'(\w+)'/.exec(message)?.[1];
      const called = name && new RegExp(`\\b${name}\\(`).test(source);
      const dom = /type '(HTML\w+|BlobPart|Element|Event\w*|Window[^']*)'/.test(message);
      return (wrong && !dom) || called ? [`${block.where} ${message}\n  ${source}`] : [];
    });
    expect(errors).toEqual([]);
  });
});
