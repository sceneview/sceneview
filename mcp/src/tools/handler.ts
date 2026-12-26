/**
 * Pure tool dispatcher for the SceneView MCP server.
 *
 * This module contains the full tool-handling logic extracted from
 * `mcp/src/index.ts`. It has no dependency on the MCP stdio transport — it
 * just takes a tool name + argument bag and returns a `ToolResult`. This
 * lets the same logic be consumed by both the stdio MCP server in
 * `../index.ts` and the Streamable HTTP server in `../server.ts`.
 *
 * Zero runtime behaviour change from 4.0.0: every tool returns exactly the
 * same content it did when the logic lived inside the stdio server's
 * `CallToolRequestSchema` handler.
 *
 * Filesystem note: we embed `llms.txt` via `../generated/llms-txt.ts` so
 * this module is safe to run in environments without a filesystem
 * (Cloudflare Workers). The generator script at
 * `mcp/scripts/generate-llms-txt.js` keeps that file in sync with the
 * canonical `llms.txt` at the repo root.
 */

import { ANIMATION_GUIDE, GESTURE_GUIDE, PERFORMANCE_TIPS } from "../advanced-guides.js";
import { analyzeProject, formatAnalysisReport } from "../analyze-project.js";
import {
  fetchAndroidDoc,
  formatAndroidDocsFetch,
  formatAndroidDocsSearch,
  searchAndroidDocs,
} from "../android-docs.js";
import { getApiSurface } from "../api-surface.js";
import {
  type ArtifactType,
  formatArtifactResponse,
  generateArtifact,
  validateArtifactInput,
} from "../artifact.js";
import {
  type AskedName,
  formerName,
  memberAnswer,
  otherLibrary,
  readNames,
} from "../asked-name.js";
import {
  autoDetectIssue,
  DEBUG_CATEGORIES,
  type DebugCategory,
  getDebugGuide,
} from "../debug-issue.js";
import {
  COLLISION_GUIDE,
  MATERIAL_GUIDE,
  MODEL_OPTIMIZATION_GUIDE,
  WEB_RENDERING_GUIDE,
} from "../extra-guides.js";
import { findSample, listSamples, unknownSample } from "../find-sample.js";
import { runGenerate3dModel } from "../generate-model-tool.js";
import { formatGeneratedScene, generateScene } from "../generate-scene.js";
import { LLMS_TXT } from "../generated/llms-txt.js";
import { IOS_NODE_TYPE_COUNT, LATEST_SCENEVIEW_RELEASE } from "../generated/version.js";
import {
  AR_SETUP_GUIDE,
  BEST_PRACTICES,
  PLATFORM_ROADMAP,
  TROUBLESHOOTING_GUIDE,
} from "../guides.js";
import { formatMigrationResult, migrateCode } from "../migrate-code.js";
import { MIGRATION_GUIDE } from "../migration.js";
import { showModelFile } from "../model-file.js";
import {
  androidSections,
  currentName,
  findMentions,
  findNodeSection,
  parseNodeSections,
} from "../node-reference.js";
import {
  getPlatformSetup,
  PLATFORM_IDS,
  type Platform,
  type SetupType,
} from "../platform-setup.js";
import { buildPreviewUrl, formatPreviewResponse, validatePreviewInput } from "../preview.js";
import { readOnceParameters } from "../read-once.js";
import { formatSearchResults, searchModels } from "../search-models.js";
import { buildSpatialAnswerSpec, spatialAnswerUrl } from "../spatial-answer-link.js";
import {
  completeSurface,
  packageAnswer,
  surfaceIndex,
  unknownPackage,
  withoutOlderOverloads,
} from "../surface-answer.js";
import {
  didYouMean,
  importsOf,
  isScopeMember,
  knownTypeNames,
  namesWith,
  signaturesOf,
} from "../symbols.js";
import { formatValidationReport, validateCode } from "../validator.js";
import { WEB_SETUP } from "../web-setup.js";
import {
  WIDGET_3D_VIEWER_URI,
  WIDGET_MODEL_ORIGINS,
  WIDGET_SHOW_IN_SPACE_URI,
  widgetCanLoad,
} from "../widgets.js";
import type { DispatchContext, ToolResult, ToolTextContent } from "./types.js";

// ─── Legal disclaimer (identical to index.ts 4.0.0) ─────────────────────

const DISCLAIMER =
  "\n\n---\n*Generated code suggestion. Review before use in production. See [TERMS.md](https://github.com/sceneview/sceneview/blob/main/mcp/TERMS.md).*";

function withDisclaimer<T extends ToolTextContent>(content: T[]): T[] {
  if (content.length === 0) return content;
  const last = content[content.length - 1];
  return [...content.slice(0, -1), { ...last, text: last.text + DISCLAIMER }];
}

// ─── llms.txt-derived state ──────────────────────────────────────────────────

/** Raw API docs markdown — exported for the `sceneview://api` resource. */
export const API_DOCS = LLMS_TXT;

const ANDROID_DOCS = androidSections(API_DOCS);

const MATERIAL3_REQUIREMENT =
  "Jetpack Compose Material 3 (`androidx.compose.material3:material3`); SceneView does not bring it.";

/** Parsed node-reference sections, shared across `get_node_reference` calls. */
const NODE_SECTIONS = parseNodeSections(API_DOCS);

/**
 * True when the caller is the local user of a stdio process, so the server's
 * disk is their own. A remote surface or an authenticated multi-user front end
 * must never read its host's files on a caller's behalf.
 */
function canReadLocalDisk(ctx: DispatchContext): boolean {
  return ctx.extras?.surface !== "remote" && !ctx.userId && !ctx.apiKeyId;
}

/**
 * What the reference says about `asked`: its section, or its signature and the places that show
 * it. `undefined` for a name that SceneView does not declare.
 */
function referenceOf(asked: string): string | undefined {
  // No declaration has these characters, and a pattern made of the name would not compile.
  if (/[()[\]{}*+?|\\^$]/.test(asked)) return undefined;
  const name = currentName(asked) ?? asked;
  const section = findNodeSection(NODE_SECTIONS, name);
  const lines = [`## \`${section?.name ?? name}\` — API Reference`, ``];
  if (name !== asked) lines.push(`\`${asked}\` is now \`${name}\`.`, ``);
  const imports = isScopeMember(section?.name ?? name) ? [] : importsOf(section?.name ?? name);
  if (imports.length === 1) lines.push(`Import: \`import ${imports[0]}\``, ``);

  const surface = getApiSurface({ name });
  const signature = surface.isError
    ? signaturesOf(name)
    : withoutOlderOverloads(surface.content[0].text);
  const declared = new RegExp(`\\b(?:fun|class|interface|object)\\s[^(\\n]*\\b${name}\\b`);
  if (signature && !declared.test(section?.content ?? "")) {
    lines.push("```kotlin", signature, "```", ``);
  }
  if (section) return [...lines, section.content].join("\n");

  const android = findMentions(ANDROID_DOCS, name);
  const mentions = android.length || signature ? android : findMentions(API_DOCS, name);
  if (!signature && !mentions.length && !imports.length) return undefined;
  lines.push(mentions.join("\n\n"));
  // "record" and "Light" are topics, not declarations: a member of some class has that name.
  const related = /^[A-Za-z][a-z]+$/.test(name) && !imports.length ? relatedNames(name) : "";
  return [...lines, ...(related ? [``, related] : [])].join("\n");
}

function relatedNames(word: string): string {
  const names = namesWith(word).filter((name) => name !== word);
  return names.length ? `Names with "${word}": ${names.map((n) => `\`${n}\``).join(", ")}.` : "";
}

/** An agent that asks for a missing name and gets no clear answer writes it anyway. */
function unknownName(name: string): string {
  const related = relatedNames(name);
  return [
    `No reference found for \`${name}\`: SceneView ${LATEST_SCENEVIEW_RELEASE} has no such declaration on Android.${related ? ` ${related}` : didYouMean(name, knownTypeNames())}`,
    `If it is not from ARCore, Filament, Compose or your own code, do not write it: it would not compile. Call \`get_api_surface\` without a name for what exists.`,
  ].join("\n\n");
}

/** The compact surface holds about half of the composables. The reference answers for the others. */
function outsideSurface(name: string, pkg: unknown): ToolResult {
  const current = currentName(name);
  const elsewhere = pkg || current ? getApiSurface({ name: current ?? name }) : undefined;
  if (elsewhere && !elsewhere.isError) {
    const why = current ? `${name} is now ${current}` : `Not in ${pkg}`;
    return { content: [{ type: "text", text: `// ${why}:\n${elsewhere.content[0].text}` }] };
  }
  const reference = referenceOf(name);
  return reference
    ? { content: [{ type: "text", text: reference }] }
    : { isError: true, content: [{ type: "text", text: unknownName(name) }] };
}

/** A type of ARCore or Filament, an API of 2.x, or a member: names that no composable answers for. */
function knownElsewhere(asked: AskedName): string | undefined {
  const { name, owner, pkg } = asked;
  if (owner) return memberAnswer(asked);
  if (pkg || currentName(name)) return undefined;
  return formerName(name) ?? otherLibrary(name);
}

/** What `get_api_surface` answers for one name. */
function surfaceOf(asked: AskedName, inPackage?: string): ToolResult {
  const { name } = asked;
  const pkg = inPackage ?? asked.pkg;
  const known = inPackage ? undefined : knownElsewhere(asked);
  if (known) return { content: [{ type: "text", text: known }] };
  const surface = getApiSurface({ name, package: pkg });
  if (surface.isError) return outsideSurface(name, pkg);
  const text = [completeSurface(name, surface.content[0].text, pkg)];
  // A signature alone cannot say it.
  const ignored = readOnceParameters(name);
  if (ignored) {
    text.push(
      `// Read once by ${name}, a later value is ignored: ${[...ignored].join(", ")}. Wrap the call in key(value) { } to rebuild it.`
    );
  }
  return { content: [{ type: "text", text: text.join("\n\n") }] };
}

/** The version, the import rules and what a node inherits are the same for every name. */
function withNotesOnce(text: string): string {
  const seen = new Set<string>();
  return text
    .split("\n")
    .filter((line) => !line.startsWith("//") || (!seen.has(line) && seen.add(line)))
    .join("\n")
    .replace(/\n{3,}/g, "\n\n");
}

/** One answer for every name in the question. It is an error only if no name was found. */
function inOneAnswer(question: string, answer: (asked: AskedName) => ToolResult): ToolResult {
  const names = readNames(question);
  const answers = (names.length ? names : [{ name: question }]).map((each) => answer(each));
  const text = answers.map((each) => each.content[0].text).join("\n\n");
  return {
    content: [{ type: "text", text: answers.length > 1 ? withNotesOnce(text) : text }],
    ...(answers.every((each) => each.isError) ? { isError: true } : {}),
  };
}

// ─── Public dispatch entrypoint ──────────────────────────────────────────────

/**
 * Run a SceneView MCP tool and return its MCP-formatted result.
 *
 * The caller is responsible for surface filtering (the remote transport
 * refuses the local-only tools of `surfaces.ts`) and rate limiting.
 *
 * This function performs NO auth — it is pure business logic.
 *
 * @param toolName  MCP tool name, e.g. `"get_sample"`.
 * @param args      Arguments bag from the MCP client. `undefined` and
 *                  `null` are both tolerated.
 * @param ctx       Optional context (user, request id, `extras.surface`).
 *                  `generate_3d_model` reads it to refuse `save_to_path`
 *                  on the shared remote surface, and `analyze_project`
 *                  to refuse scanning the host's disk there.
 */
export async function dispatchTool(
  toolName: string,
  args: Record<string, unknown> | undefined,
  ctx: DispatchContext = {}
): Promise<ToolResult> {
  switch (toolName) {
    // ── get_sample ────────────────────────────────────────────────────────────
    case "get_sample": {
      const sample = findSample(args?.scenario);
      if (!sample) {
        return {
          content: [{ type: "text", text: unknownSample(args?.scenario) }],
          isError: true,
        };
      }
      const isIos = sample.language === "swift";
      const isReact = sample.language === "tsx";
      const isWeb = isReact || sample.language === "html";
      const gradleDeps = [sample.dependency, ...(sample.extraDependencies ?? [])];
      const depBlock = isIos
        ? [
            `**SPM dependency:**`,
            `\`\`\`swift`,
            `.package(url: "${sample.spmDependency ?? sample.dependency}", exact: "4.68.0")`,
            `\`\`\``,
          ]
        : isWeb
          ? [
              isReact
                ? `**npm package:** \`${sample.dependency}\`, from version 4.83. Before it, see \`get_web_setup\`.`
                : `**No dependency:** the page loads the viewer. For React or a bundler, see \`get_web_setup\`.`,
            ]
          : [
              `**Gradle dependency:**`,
              `\`\`\`kotlin`,
              ...gradleDeps.map((dep) => `implementation("${dep}")`),
              `\`\`\``,
            ];
      const requirements = [...(sample.requirements ?? [])];
      if (
        /\bimport androidx\.compose\.material3\./.test(sample.code) &&
        !requirements.some((each) => each.includes("material3"))
      ) {
        requirements.push(MATERIAL3_REQUIREMENT);
      }
      if (requirements.length) {
        depBlock.push(``, `**Also needs:**`, ...requirements.map((r) => `- ${r}`));
      }
      const codeLang = sample.language ?? "kotlin";
      const codeLabel = isIos
        ? "**Swift (SwiftUI):**"
        : isWeb
          ? isReact
            ? "**React component:**"
            : "**HTML page:**"
          : "**Kotlin (Jetpack Compose):**";
      const metaLines: string[] = [];
      if (sample.compiledInCi) {
        metaLines.push(`**Status:** Compiled in CI against SceneView (\`:snippets-check\`).`);
      }
      if (sample.demoId) {
        metaLines.push(`**Demo:** \`${sample.demoId}\``);
      }
      if (sample.sourceUrl) {
        const recipeFile = `samples/recipes/${sample.recipeId ?? sample.id}.md`;
        metaLines.push(`**Source:** [${recipeFile}](${sample.sourceUrl})`);
      }
      metaLines.push(`**Tags:** ${sample.tags.join(", ")}`);
      if (!isIos && !isWeb) {
        metaLines.push(
          "Model paths under src/main/assets/ refer to files you must supply. Use search_models for reachable model URLs; rememberModelInstance accepts HTTPS directly."
        );
      }

      const sections = [
        `## ${sample.title}`,
        ``,
        ...metaLines,
        ``,
        ...depBlock,
        ``,
        codeLabel,
        `\`\`\`${codeLang}`,
        sample.code,
        `\`\`\``,
      ];

      if (sample.prompt) {
        sections.push(``, `**Prompt that generates this:**`, `> ${sample.prompt}`);
      }

      return {
        content: withDisclaimer([
          {
            type: "text",
            text: sections.join("\n"),
          },
        ]),
      };
    }

    // ── list_samples ──────────────────────────────────────────────────────────
    case "list_samples": {
      const tag = typeof args?.tag === "string" ? args.tag : undefined;
      return { content: withDisclaimer([{ type: "text", text: listSamples(tag) }]) };
    }

    case "get_api_surface": {
      const [name, pkg] = [args?.name ?? "", args?.package ?? ""];
      // The lookup says what is wrong with a number or a boolean.
      if (typeof name !== "string" || typeof pkg !== "string") return getApiSurface(args);
      if (name.trim()) return inOneAnswer(name, (each) => surfaceOf(each, pkg.trim() || undefined));
      if (!pkg.trim()) return { content: [{ type: "text", text: surfaceIndex() }] };
      const text = packageAnswer(pkg.trim());
      if (text) return { content: [{ type: "text", text }] };
      // `package: "io.github.sceneview.node.ModelNode"` is a question about the class.
      if (/\.[A-Z]\w*$/.test(pkg.trim())) return inOneAnswer(pkg, surfaceOf);
      return { isError: true, content: [{ type: "text", text: unknownPackage(pkg.trim()) }] };
    }

    // ── get_setup ─────────────────────────────────────────────────────────────
    case "get_setup": {
      const type = String(args?.type ?? args?.mode).toLowerCase();
      if (type === "3d" || type === "ar") {
        return {
          content: withDisclaimer([{ type: "text", text: getPlatformSetup("android", type) }]),
        };
      }
      return {
        content: [{ type: "text", text: `Unknown type "${args?.type}". Use "3d" or "ar".` }],
        isError: true,
      };
    }

    // ── validate_code ─────────────────────────────────────────────────────────
    case "validate_code": {
      const code = args?.code as string;
      if (!code || typeof code !== "string") {
        return {
          content: [{ type: "text", text: "Missing required parameter: `code`" }],
          isError: true,
        };
      }
      const issues = validateCode(code);
      const report = formatValidationReport(issues, code);
      return { content: withDisclaimer([{ type: "text", text: report }]) };
    }

    // ── get_migration_guide ───────────────────────────────────────────────────
    case "get_migration_guide": {
      return { content: withDisclaimer([{ type: "text", text: MIGRATION_GUIDE }]) };
    }

    // ── get_node_reference ────────────────────────────────────────────────────
    case "get_node_reference": {
      // Assistants send `name`, the parameter of `get_api_surface`.
      const nodeType = (args?.nodeType ?? args?.name) as string;
      if (!nodeType || typeof nodeType !== "string") {
        return {
          content: [{ type: "text", text: "Missing required parameter: `nodeType`" }],
          isError: true,
        };
      }

      // A section title of the documentation can hold several words.
      const section = findNodeSection(NODE_SECTIONS, nodeType.trim());
      const { content, isError } = section
        ? {
            content: [{ type: "text" as const, text: referenceOf(nodeType.trim()) ?? "" }],
            isError: false,
          }
        : inOneAnswer(nodeType, (asked) => {
            const known = knownElsewhere(asked);
            const reference = known ?? referenceOf(asked.name);
            return reference
              ? { content: [{ type: "text", text: reference }] }
              : { isError: true, content: [{ type: "text", text: unknownName(asked.name) }] };
          });
      return { content: withDisclaimer(content), ...(isError ? { isError } : {}) };
    }

    // ── get_platform_roadmap ────────────────────────────────────────────────
    case "get_platform_roadmap": {
      return { content: withDisclaimer([{ type: "text", text: PLATFORM_ROADMAP }]) };
    }

    // ── get_best_practices ───────────────────────────────────────────────────
    case "get_best_practices": {
      const category = (args?.category as string) || "all";
      const text = BEST_PRACTICES[category] ?? BEST_PRACTICES["all"];
      return { content: withDisclaimer([{ type: "text", text }]) };
    }

    // ── get_ar_setup ─────────────────────────────────────────────────────────
    case "get_ar_setup": {
      return { content: withDisclaimer([{ type: "text", text: AR_SETUP_GUIDE }]) };
    }

    // ── get_troubleshooting ──────────────────────────────────────────────────
    case "get_troubleshooting": {
      return { content: withDisclaimer([{ type: "text", text: TROUBLESHOOTING_GUIDE }]) };
    }

    // ── get_ios_setup ─────────────────────────────────────────────────────────
    case "get_ios_setup": {
      const iosType = args?.type as "3d" | "ar";
      if (iosType === "3d" || iosType === "ar") {
        return {
          content: withDisclaimer([{ type: "text", text: getPlatformSetup("ios", iosType) }]),
        };
      }
      return {
        content: [{ type: "text", text: `Unknown type "${iosType}". Use "3d" or "ar".` }],
        isError: true,
      };
    }

    // ── get_web_setup ────────────────────────────────────────────────────────
    case "get_web_setup": {
      return { content: withDisclaimer([{ type: "text", text: WEB_SETUP }]) };
    }

    // ── render_3d_preview ──────────────────────────────────────────────────
    case "render_3d_preview": {
      const modelUrl = args?.modelUrl as string | undefined;
      const usdzUrl = args?.usdzUrl as string | undefined;
      const title = args?.title as string | undefined;

      const validationError = validatePreviewInput(modelUrl, usdzUrl);
      if (validationError || !modelUrl) {
        return {
          content: [{ type: "text", text: `Error: ${validationError}` }],
          isError: true,
        };
      }

      const result = buildPreviewUrl({ modelUrl, usdzUrl, title });
      const text = formatPreviewResponse(result);

      return {
        content: withDisclaimer([{ type: "text", text }]),
        structuredContent: { ...result },
      };
    }

    // ── create_3d_artifact ───────────────────────────────────────────────────
    case "create_3d_artifact": {
      const artifactInput = {
        type: args?.type as ArtifactType,
        modelUrl: args?.modelUrl as string | undefined,
        title: args?.title as string | undefined,
        data: args?.data as any[] | undefined,
        options: args?.options as any | undefined,
        hotspots: args?.hotspots as any[] | undefined,
        shapes: args?.shapes as any[] | undefined,
      };

      const validationError = validateArtifactInput(artifactInput);
      if (validationError) {
        return {
          content: [{ type: "text", text: `Error: ${validationError}` }],
          isError: true,
        };
      }

      const result = generateArtifact(artifactInput);
      const text = formatArtifactResponse(result);
      return {
        content: withDisclaimer([{ type: "text", text }]),
        structuredContent: { ...result },
      };
    }

    // ── get_platform_setup ─────────────────────────────────────────────────
    case "get_platform_setup": {
      const platform = args?.platform as Platform;
      const setupType = args?.type as SetupType;
      if (!platform || !setupType) {
        return {
          content: [{ type: "text", text: "Missing required parameters: `platform` and `type`." }],
          isError: true,
        };
      }
      if (!PLATFORM_IDS.includes(platform) || (setupType !== "3d" && setupType !== "ar")) {
        return {
          content: [
            {
              type: "text",
              text: `Unknown setup: platform "${platform}", type "${setupType}". Platforms: ${PLATFORM_IDS.join(", ")}. Types: 3d, ar.`,
            },
          ],
          isError: true,
        };
      }
      const guide = getPlatformSetup(platform, setupType);
      return { content: withDisclaimer([{ type: "text", text: guide }]) };
    }

    // ── migrate_code ─────────────────────────────────────────────────────────
    case "migrate_code": {
      const code = args?.code as string;
      if (!code || typeof code !== "string") {
        return {
          content: [{ type: "text", text: "Missing required parameter: `code`." }],
          isError: true,
        };
      }
      const migrationResult = migrateCode(code);
      const migrationReport = formatMigrationResult(migrationResult);
      return { content: withDisclaimer([{ type: "text", text: migrationReport }]) };
    }

    // ── debug_issue ──────────────────────────────────────────────────────────
    case "debug_issue": {
      let category = args?.category as DebugCategory | undefined;
      const desc = args?.description as string | undefined;

      // "memory" is not a category, and the description may still say which one it is.
      const asked = category;
      if (asked && !DEBUG_CATEGORIES.includes(asked)) category = undefined;
      if (!category && desc) {
        category = autoDetectIssue(desc) ?? undefined;
      }
      if (!category) {
        return {
          content: [
            {
              type: "text",
              text: `${asked ? `Unknown category "${asked}". ` : ""}${desc ? "No category matches this description. Call again with the closest `category`." : "Please provide a `category` or `description`."}\n\nAvailable categories: ${DEBUG_CATEGORIES.join(", ")}`,
            },
          ],
          isError: true,
        };
      }

      const debugGuide = getDebugGuide(category);
      const prefix =
        desc && autoDetectIssue(desc) === category
          ? `> Auto-detected category: **${category}** from your description.\n\n`
          : "";
      return { content: withDisclaimer([{ type: "text", text: prefix + debugGuide }]) };
    }

    // ── generate_scene ───────────────────────────────────────────────────────
    case "generate_scene": {
      const sceneDesc = args?.description as string;
      if (!sceneDesc || typeof sceneDesc !== "string") {
        return {
          content: [{ type: "text", text: "Missing required parameter: `description`." }],
          isError: true,
        };
      }
      const sceneResult = generateScene(sceneDesc);
      const sceneReport = formatGeneratedScene(sceneResult);
      return { content: withDisclaimer([{ type: "text", text: sceneReport }]) };
    }

    // ── list_platforms ────────────────────────────────────────────────────────
    case "list_platforms": {
      // Maintained `version:` and `dependency:` fields use `LATEST_SCENEVIEW_RELEASE`
      // explicitly so each platform row renders the actually-current SDK
      // version. Pre-fix these were double-quoted strings with a literal
      // `${LATEST_SCENEVIEW_RELEASE}` substring that never interpolated —
      // users following list_platforms output saw the unresolved template
      // text. Backticks throughout = real interpolation. See #941 follow-up.
      const platforms = [
        {
          platform: "Android",
          renderer: "Filament",
          framework: "Jetpack Compose",
          status: "Stable",
          version: LATEST_SCENEVIEW_RELEASE,
          dependency: `io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}`,
          features: [
            "3D",
            "AR (ARCore)",
            "Model loading (GLB/glTF)",
            "Geometry nodes",
            "Physics",
            "Gestures",
          ],
        },
        {
          platform: "Android TV",
          renderer: "Filament",
          framework: "Compose TV",
          status: "Alpha",
          version: LATEST_SCENEVIEW_RELEASE,
          dependency: `io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}`,
          features: ["3D", "D-pad controls", "Auto-rotation", "Model loading"],
        },
        {
          platform: "Android XR",
          renderer: "Jetpack XR SceneCore",
          framework: "Compose XR",
          status: "Planned",
          version: "-",
          dependency: "-",
          features: ["Spatial computing", "Hand tracking", "Passthrough"],
        },
        {
          platform: "iOS",
          renderer: "RealityKit",
          framework: "SwiftUI",
          status: "End of life at 4.68.0",
          version: "4.68.0",
          dependency: "SceneViewSwift (SPM)",
          features: [
            "3D",
            "AR (ARKit)",
            `${IOS_NODE_TYPE_COUNT} node types`,
            "USDZ and glTF/GLB models",
          ],
        },
        {
          platform: "macOS",
          renderer: "RealityKit",
          framework: "SwiftUI",
          status: "End of life at 4.68.0",
          version: "4.68.0",
          dependency: "SceneViewSwift (SPM)",
          features: ["3D", "Orbit camera", "USDZ and glTF/GLB models"],
        },
        {
          platform: "visionOS",
          renderer: "RealityKit",
          framework: "SwiftUI",
          status: "End of life at 4.68.0",
          version: "4.68.0",
          dependency: "SceneViewSwift (SPM)",
          features: ["3D", "Immersive spaces", "USDZ and glTF/GLB models"],
        },
        {
          platform: "Web",
          renderer: "Filament.js (WASM)",
          framework: "JavaScript",
          status: "Alpha",
          version: LATEST_SCENEVIEW_RELEASE,
          dependency: "sceneview-web (npm)",
          features: ["3D", "GLB models", "Procedural shapes", "WebGL2", "No AR"],
        },
        {
          platform: "Desktop",
          renderer: "Filament",
          framework: "Compose Multiplatform",
          status: "Alpha",
          version: LATEST_SCENEVIEW_RELEASE,
          dependency: `io.github.sceneview:sceneview-compose:${LATEST_SCENEVIEW_RELEASE}`,
          features: ["One model viewer, `SceneViewer`", "Orbit camera", "No AR"],
        },
        {
          platform: "Flutter",
          renderer: "Filament / RealityKit",
          framework: "PlatformView",
          status: "End of life at 4.68.0",
          version: "4.68.0",
          dependency: "flutter_sceneview (4.68.0)",
          features: ["3D", "AR", "Android + iOS bridge"],
        },
        {
          platform: "React Native",
          renderer: "Filament / RealityKit",
          framework: "Fabric",
          status: "End of life at 4.68.0",
          version: "4.68.0",
          dependency: "@sceneview-sdk/react-native@4.68.0",
          features: ["3D", "AR", "Android + iOS bridge"],
        },
      ];

      const lines = [
        "## SceneView Supported Platforms\n",
        "| Platform | Renderer | Framework | Status | Version |",
        "|----------|----------|-----------|--------|---------|",
        ...platforms.map(
          (p) => `| ${p.platform} | ${p.renderer} | ${p.framework} | ${p.status} | ${p.version} |`
        ),
        "",
        "### Platform Details\n",
        ...platforms.map((p) =>
          [
            `**${p.platform}** (${p.status})`,
            `- Renderer: ${p.renderer}`,
            `- Framework: ${p.framework}`,
            `- Dependency: \`${p.dependency}\``,
            `- Features: ${p.features.join(", ")}`,
            "",
          ].join("\n")
        ),
        "### Architecture",
        "",
        "SceneView uses **native renderers per platform**: Filament on Android/Web/Desktop, RealityKit on Apple (iOS/macOS/visionOS).",
        "KMP `sceneview-core` shares logic (math, collision, geometry, animations) across all platforms.",
      ];

      return {
        content: withDisclaimer([{ type: "text", text: lines.join("\n") }]),
        structuredContent: { platforms },
      };
    }

    // ── get_animation_guide ─────────────────────────────────────────────────
    case "get_animation_guide": {
      return { content: withDisclaimer([{ type: "text", text: ANIMATION_GUIDE }]) };
    }

    // ── get_gesture_guide ────────────────────────────────────────────────────
    case "get_gesture_guide": {
      return { content: withDisclaimer([{ type: "text", text: GESTURE_GUIDE }]) };
    }

    // ── get_performance_tips ─────────────────────────────────────────────────
    case "get_performance_tips": {
      return { content: withDisclaimer([{ type: "text", text: PERFORMANCE_TIPS }]) };
    }

    // ── get_material_guide ───────────────────────────────────────────────────
    case "get_material_guide": {
      return { content: withDisclaimer([{ type: "text", text: MATERIAL_GUIDE }]) };
    }

    // ── get_collision_guide ──────────────────────────────────────────────────
    case "get_collision_guide": {
      return { content: withDisclaimer([{ type: "text", text: COLLISION_GUIDE }]) };
    }

    // ── get_model_optimization_guide ─────────────────────────────────────────
    case "get_model_optimization_guide": {
      return { content: withDisclaimer([{ type: "text", text: MODEL_OPTIMIZATION_GUIDE }]) };
    }

    // ── get_web_rendering_guide ──────────────────────────────────────────────
    case "get_web_rendering_guide": {
      return { content: withDisclaimer([{ type: "text", text: WEB_RENDERING_GUIDE }]) };
    }

    // ── search_models ────────────────────────────────────────────────────────
    case "search_models": {
      const query = args?.query as string | undefined;
      if (!query || typeof query !== "string" || query.trim().length === 0) {
        return {
          content: [
            {
              type: "text",
              text: "Missing required parameter: `query` must be a non-empty string.",
            },
          ],
          isError: true,
        };
      }
      const searchResult = await searchModels({
        query,
        category: args?.category as string | undefined,
        downloadable: args?.downloadable as boolean | undefined,
        maxResults: args?.maxResults as number | undefined,
      });
      const searchText = formatSearchResults(searchResult);
      return {
        content: withDisclaimer([{ type: "text", text: searchText }]),
        isError: searchResult.ok ? undefined : true,
      };
    }

    // ── generate_3d_model ────────────────────────────────────────────────────
    case "generate_3d_model": {
      const genResult = await runGenerate3dModel(args, ctx);
      return { ...genResult, content: withDisclaimer(genResult.content) };
    }

    // ── analyze_project ───────────────────────────────────────────────────────
    case "analyze_project": {
      // The scan reads the disk of the machine this process runs on. On a
      // shared remote surface that is the host, not the caller's project:
      // refuse before resolving anything, `path` given or not. The remote
      // server already withholds the tool (`surfaces.ts`); this guard keeps
      // the dispatcher safe for any other front end that calls it directly.
      if (!canReadLocalDisk(ctx)) {
        return {
          content: [
            {
              type: "text",
              text:
                "`analyze_project` is not available on this remote server: it scans a " +
                "project directory on the machine the server runs on, which here is the " +
                "host, not your computer. Run the package locally (`npx sceneview-mcp`) " +
                "to analyze your project. It is free.",
            },
          ],
          isError: true,
        };
      }
      const rawPath = args?.path;
      const analyzePath = typeof rawPath === "string" && rawPath.length > 0 ? rawPath : undefined;
      try {
        const analysis = await analyzeProject({ path: analyzePath });
        const report = formatAnalysisReport(analysis);
        return {
          content: withDisclaimer([{ type: "text", text: report }]),
          structuredContent: { migrationSize: analysis.migration.size },
        };
      } catch (err) {
        return {
          content: [
            {
              type: "text",
              text: `analyze_project failed: ${(err as Error).message}`,
            },
          ],
          isError: true,
        };
      }
    }

    // ── search_android_docs ──────────────────────────────────────────────────
    case "search_android_docs": {
      const query = args?.query as string | undefined;
      if (!query || typeof query !== "string" || query.trim().length === 0) {
        return {
          content: [
            {
              type: "text",
              text: "Missing required parameter: `query` must be a non-empty string.",
            },
          ],
          isError: true,
        };
      }
      const docsResult = await searchAndroidDocs(query);
      const text = formatAndroidDocsSearch(query, docsResult);
      return {
        content: withDisclaimer([{ type: "text", text }]),
        isError: docsResult.ok ? undefined : true,
      };
    }

    // ── fetch_android_doc ────────────────────────────────────────────────────
    case "fetch_android_doc": {
      const uri = args?.uri as string | undefined;
      if (!uri || typeof uri !== "string" || uri.trim().length === 0) {
        return {
          content: [
            {
              type: "text",
              text: "Missing required parameter: `uri` must be a non-empty `kb://...` string.",
            },
          ],
          isError: true,
        };
      }
      const docResult = await fetchAndroidDoc(uri);
      const text = formatAndroidDocsFetch(uri, docResult);
      return {
        content: withDisclaimer([{ type: "text", text }]),
        isError: docResult.ok ? undefined : true,
      };
    }

    case "show_in_space": {
      try {
        const spec = buildSpatialAnswerSpec({
          widthCm: args?.widthCm,
          heightCm: args?.heightCm,
          depthCm: args?.depthCm,
          label: args?.label,
          placement: args?.placement,
          dimensionSource: args?.dimensionSource,
        });
        const url = spatialAnswerUrl(spec);
        const sizeCm = [args!.widthCm, args!.heightCm, args!.depthCm];
        return {
          content: [
            {
              type: "text",
              text: `${spec.label}: ${sizeCm.join(" × ")} cm — ${url}\nOpens at real scale in the SceneView app on Android; without the app, the page shows the size.`,
            },
          ],
          structuredContent: {
            url,
            label: spec.label,
            sizeCm,
            placement: spec.placement,
            dimensionSource: spec.dimensionSource,
          },
          _meta: { ui: { resourceUri: WIDGET_SHOW_IN_SPACE_URI } },
        };
      } catch (error) {
        return {
          isError: true,
          content: [
            {
              type: "text",
              text: `show_in_space: ${error instanceof Error ? error.message : String(error)}`,
            },
          ],
        };
      }
    }

    // ── view_3d_model (MCP Apps widget) ──────────────────────────────────────
    //
    // Returns nothing the model must reason about beyond a one-line summary:
    // the payload lives in `structuredContent`, which the host hands to the
    // `ui://widget/3d-viewer.html` resource (see `../widgets.ts`). No
    // disclaimer here — nothing is generated, the viewer just loads a URL.
    case "view_3d_model": {
      const modelUrl = typeof args?.modelUrl === "string" ? args.modelUrl.trim() : "";
      if (!modelUrl) {
        return {
          content: [
            {
              type: "text",
              text: "view_3d_model requires a `modelUrl` argument (a public HTTPS URL to a .glb, .gltf or .3mf file).",
            },
          ],
          isError: true,
        };
      }
      const title =
        typeof args?.title === "string" && args.title.trim() ? args.title.trim() : "3D model";
      const autoRotate = args?.autoRotate !== false;
      const ar = args?.ar !== false;
      const alt = typeof args?.alt === "string" && args.alt.trim() ? args.alt.trim() : title;
      const posterUrl =
        typeof args?.posterUrl === "string" && args.posterUrl ? args.posterUrl : undefined;

      // The text block is for clients that do not render the widget: it
      // gives the assistant something to say about what was shown.
      if (!widgetCanLoad(modelUrl)) {
        const input = { modelUrl, title };
        const page = validatePreviewInput(modelUrl)
          ? ""
          : ` Give the user this page instead. It opens the file in a browser if its host allows other sites: ${buildPreviewUrl(input).previewUrl}`;
        return {
          content: [
            {
              type: "text",
              text: `Nothing is shown: the inline viewer may not load files from this address (${modelUrl}). It loads from: ${WIDGET_MODEL_ORIGINS.join(", ")}.${page}`,
            },
          ],
          isError: true,
        };
      }

      const summary = `Loading 3D viewer for ${title} (${modelUrl}).${
        ar ? " AR mode is available on supported mobile devices." : ""
      }`;

      return {
        content: [{ type: "text", text: summary }],
        // `posterUrl` is omitted rather than `undefined`: the outputSchema has
        // `additionalProperties: false` and hosts validate against it.
        structuredContent: {
          modelUrl,
          title,
          autoRotate,
          ar,
          alt,
          ...(posterUrl === undefined ? {} : { posterUrl }),
        },
        _meta: { ui: { resourceUri: WIDGET_3D_VIEWER_URI } },
      };
    }

    // ── view_3d_file, open_3d_file (a file of the user, read in the widget) ──
    case "view_3d_file":
    case "open_3d_file":
      return showModelFile(toolName, args);

    default:
      return {
        content: [{ type: "text", text: `Unknown tool: ${toolName}` }],
        isError: true,
      };
  }
}
