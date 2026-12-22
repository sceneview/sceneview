/**
 * Writes what `sceneview-mcp` answers to an agent, one Markdown file per answer,
 * so `:snippets-check` compiles every Kotlin block in it against the library.
 *
 *   out=$(mktemp -d)
 *   (cd mcp && npx tsx packages/shared/emit-tool-answers.ts --out "$out/answers")
 *   ./gradlew :snippets-check:compileDebugKotlin -PmcpAnswersDir="$out/answers"
 *
 * It goes through the public `TOOL_DEFINITIONS` + `dispatchTool`, so a new tool,
 * sample or enum value is covered without editing this file. Tools that reach the
 * network or the disk are skipped, and so is `get_node_reference`: it quotes
 * llms.txt, which `:snippets-check` already compiles.
 */

import { mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { join, resolve } from "node:path";
import { dispatchTool } from "../../src/tools/handler.js";
import { migrateCode } from "../../src/migrate-code.js";
import { TOOL_DEFINITIONS } from "../../src/tools/definitions.js";
import { argumentVariants, type InputSchema } from "./kotlin-templates.js";

const SKIPPED = new Set(["get_node_reference", "validate_code"]);

/**
 * SceneView 2.x files that AI agents wrote and that `:sceneview` and `:arsceneview` compile as
 * tests. What `migrate_code` makes of them must compile too.
 */
function agentAnswersToMigrate(): string[] {
  return ["sceneview", "arsceneview"]
    .flatMap((module) => {
      const folder = new URL(
        `../../../${module}/src/test/java/io/github/sceneview/agentcompat/`,
        import.meta.url
      );
      return readdirSync(folder, { recursive: true })
        .map(String)
        .filter((file) => file.endsWith(".kt"))
        .sort()
        .map((file) => readFileSync(new URL(file, folder), "utf8"));
    })
    // A block that starts with its package compiles with its own imports only.
    .map((code) => code.slice(code.search(/^package /m)))
    .filter((code) => migrateCode(code).changes.length > 0);
}

/** Free-form arguments: one call per value. */
const FREE_FORM: Readonly<Record<string, Record<string, unknown>[]>> = {
  generate_scene: [
    "a room with a table, two chairs and a lamp",
    "a solar system with a sun and three planets",
    "an AR app that places a robot on the floor",
    "a red cube and a blue sphere on a floor with a light",
    "a car showroom with environment lighting",
    "a text label above a cylinder",
    "an animated character walking",
    "two spinning cubes and a bottle on a desk at night",
    "AR scene with two robots next to a ball",
  ].map((description) => ({ description })),
  migrate_code: [
    {
      code: [
        "@Composable",
        "fun Viewer() {",
        "    val engine = rememberEngine()",
        "    val modelLoader = rememberModelLoader(engine)",
        "    val model = rememberModelInstance(modelLoader, \"models/chair.glb\")",
        "    Scene(engine = engine, modelLoader = modelLoader) {",
        "        LightNode(type = LightManager.Type.DIRECTIONAL) {",
        "            intensity(100_000f)",
        "        }",
        "        model?.let { ModelNode(modelInstance = it) }",
        "    }",
        "}",
      ].join("\n"),
    },
    ...agentAnswersToMigrate().map((code) => ({ code })),
  ],
};

export interface ToolAnswer {
  file: string;
  markdown: string;
}

/** Answers that carry a block in one of `languages`. */
export async function collectToolAnswers(languages = ["kotlin"]): Promise<ToolAnswer[]> {
  const answers: ToolAnswer[] = [];
  for (const tool of TOOL_DEFINITIONS) {
    if (SKIPPED.has(tool.name) || tool.annotations?.openWorldHint !== false) continue;
    const seen = new Set<string>();
    const variants =
      FREE_FORM[tool.name] ?? argumentVariants(tool.inputSchema as unknown as InputSchema);
    for (const args of variants) {
      const result = await dispatchTool(tool.name, args);
      if (result.isError) continue;
      const markdown = result.content.map((part) => ("text" in part ? part.text : "")).join("\n");
      if (!languages.some((name) => markdown.includes(`\`\`\`${name}`)) || seen.has(markdown)) continue;
      seen.add(markdown);
      const label = Object.values(args).map((value) => String(value)).join("_");
      const suffix = FREE_FORM[tool.name] ? String(seen.size) : label;
      const file = `${tool.name}_${suffix}`.replace(/[^A-Za-z0-9]+/g, "_").replace(/_$/, "");
      answers.push({ file: `${file}.md`, markdown });
    }
  }
  return answers;
}

const outFlag = process.argv.indexOf("--out");
if (outFlag >= 0) {
  const outDir = resolve(process.argv[outFlag + 1]);
  const answers = await collectToolAnswers();
  if (answers.length < 40) {
    console.error(`Only ${answers.length} answers carry Kotlin: the collector is broken.`);
    process.exit(1);
  }
  rmSync(outDir, { recursive: true, force: true });
  mkdirSync(outDir, { recursive: true });
  for (const { file, markdown } of answers) writeFileSync(join(outDir, file), markdown);
  console.log(`Wrote ${answers.length} answers to ${outDir}`);
}
