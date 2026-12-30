/**
 * Runs a tool and returns its MCP result. `llms.txt` is compiled in, so this also runs without a
 * filesystem (Cloudflare Worker).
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
  callExample,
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
import type { Sample } from "../samples.js";
import { formatSearchResults, searchModels } from "../search-models.js";
import { composableOverloads } from "../signatures.js";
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
  MODEL_UNITS,
  WIDGET_3D_VIEWER_URI,
  WIDGET_MODEL_ORIGINS,
  WIDGET_SHOW_IN_SPACE_URI,
  widgetCanLoad,
} from "../widgets.js";
import { type DispatchContext, isLocalCaller, type ToolResult } from "./types.js";

const DISCLAIMER =
  "\n\n---\n*Generated code suggestion. Review before use in production. See [TERMS.md](https://github.com/sceneview/sceneview/blob/main/mcp/TERMS.md).*";

const plain = (text: string): ToolResult => ({ content: [{ type: "text", text }] });
const failure = (text: string): ToolResult => ({ ...plain(text), isError: true });
const answer = (text: string): ToolResult => plain(text + DISCLAIMER);

const ANDROID_DOCS = androidSections(LLMS_TXT);
const NODE_SECTIONS = parseNodeSections(LLMS_TXT);

const MATERIAL3_REQUIREMENT =
  "Jetpack Compose Material 3 (`androidx.compose.material3:material3`); SceneView does not bring it.";

/** Tools that answer with one text, whatever the arguments. A Map: "constructor" is no tool. */
const GUIDES = new Map([
  ["get_animation_guide", ANIMATION_GUIDE],
  ["get_ar_setup", AR_SETUP_GUIDE],
  ["get_collision_guide", COLLISION_GUIDE],
  ["get_gesture_guide", GESTURE_GUIDE],
  ["get_material_guide", MATERIAL_GUIDE],
  ["get_migration_guide", MIGRATION_GUIDE],
  ["get_model_optimization_guide", MODEL_OPTIMIZATION_GUIDE],
  ["get_performance_tips", PERFORMANCE_TIPS],
  ["get_platform_roadmap", PLATFORM_ROADMAP],
  ["get_troubleshooting", TROUBLESHOOTING_GUIDE],
  ["get_web_rendering_guide", WEB_RENDERING_GUIDE],
  ["get_web_setup", WEB_SETUP],
]);

// The enum choices come from the working tree, while a compact signature can be from an older release.
function adaptiveNote(signature: string): string[] {
  if (!/\b(RenderQuality|AdaptiveSavings)\b/.test(signature)) return [];
  return [
    "// Android 4.89+ with @OptIn(ExperimentalSceneViewApi::class). SceneView can inherit RenderQuality.Adaptive from LocalRenderQuality. ARSceneView ignores the provider and never adapts.",
  ];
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
  const heading = section?.name ?? name;
  const lines = [`## \`${heading}\` — API Reference`, ``];
  if (name !== asked) lines.push(`\`${asked}\` is now \`${name}\`.`, ``);
  const imports = isScopeMember(heading) ? [] : importsOf(heading);
  if (imports.length === 1) lines.push(`Import: \`import ${imports[0]}\``, ``);

  const surface = getApiSurface({ name });
  const signature = surface.isError
    ? signaturesOf(name)
    : withoutOlderOverloads(surface.content[0].text);
  const declared = new RegExp(`\\b(?:fun|class|interface|object)\\s[^(\\n]*\\b${name}\\b`);
  if (signature && !declared.test(section?.content ?? "")) {
    lines.push("```kotlin", signature, ...adaptiveNote(signature), "```", ``);
  }
  if (section) {
    lines.push(section.content);
    // The color and custom-material overloads share one guide across all shapes.
    const parameters = composableOverloads(heading)
      ?.flat()
      .map((p) => p.name);
    if (parameters?.includes("color") && parameters.includes("materialInstance")) {
      const guide = findNodeSection(NODE_SECTIONS, "Colored shapes");
      if (guide) lines.push("", guide.content);
    }
    return lines.join("\n");
  }

  const android = findMentions(ANDROID_DOCS, name);
  const mentions = android.length || signature ? android : findMentions(LLMS_TXT, name);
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
    return plain(`// ${why}:\n${elsewhere.content[0].text}`);
  }
  const reference = referenceOf(name);
  return reference ? plain(reference) : failure(unknownName(name));
}

/** A type of ARCore or Filament, an API of 2.x, or a member: names that no composable answers for. */
function knownElsewhere(asked: AskedName): string | undefined {
  const { name, owner, pkg } = asked;
  const example = callExample(asked);
  if (example) return example;
  if (owner) return memberAnswer(asked);
  if (pkg || currentName(name)) return undefined;
  return formerName(name) ?? otherLibrary(name);
}

/** What `get_api_surface` answers for one name. */
function surfaceOf(asked: AskedName, inPackage?: string): ToolResult {
  const { name } = asked;
  const pkg = inPackage ?? asked.pkg;
  const known = inPackage ? undefined : knownElsewhere(asked);
  if (known) return plain(known);
  const surface = getApiSurface({ name, package: pkg });
  if (surface.isError) return outsideSurface(name, pkg);
  const declaration = completeSurface(name, surface.content[0].text, pkg);
  const text = [declaration, ...adaptiveNote(declaration)];
  // A signature alone cannot say it.
  const ignored = readOnceParameters(name);
  if (ignored) {
    text.push(
      `// Read once by ${name}, a later value is ignored: ${[...ignored].join(", ")}. Wrap the call in key(value) { } to rebuild it.`
    );
  }
  return plain(text.join("\n\n"));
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

const CODE_LABELS = {
  kotlin: "**Kotlin (Jetpack Compose):**",
  swift: "**Swift (SwiftUI):**",
  tsx: "**React component:**",
  html: "**HTML page:**",
};

function dependencyLines(sample: Sample): string[] {
  switch (sample.language) {
    case "swift":
      return [
        `**SPM dependency:**`,
        `\`\`\`swift`,
        `.package(url: "${sample.spmDependency ?? sample.dependency}", exact: "4.68.0")`,
        `\`\`\``,
      ];
    case "tsx":
      return [
        `**npm package:** \`${sample.dependency}\`, from version 4.83. Before it, see \`get_web_setup\`.`,
      ];
    case "html":
      return [
        `**No dependency:** the page loads the viewer. For React or a bundler, see \`get_web_setup\`.`,
      ];
    default:
      return [
        `**Gradle dependency:**`,
        `\`\`\`kotlin`,
        ...[sample.dependency, ...(sample.extraDependencies ?? [])].map(
          (dep) => `implementation("${dep}")`
        ),
        `\`\`\``,
      ];
  }
}

const PLATFORMS = [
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
    features: ["3D", "AR (ARKit)", `${IOS_NODE_TYPE_COUNT} node types`, "USDZ and glTF/GLB models"],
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

/** Runs `toolName`. The caller has already refused what its surface does not serve. */
export async function dispatchTool(
  toolName: string,
  args: Record<string, unknown> | undefined,
  ctx: DispatchContext = {}
): Promise<ToolResult> {
  const guide = GUIDES.get(toolName);
  if (guide) return answer(guide);

  switch (toolName) {
    case "get_sample": {
      const sample = findSample(args?.scenario);
      if (!sample) {
        return failure(unknownSample(args?.scenario));
      }
      const language = sample.language ?? "kotlin";
      const meta: string[] = [];
      if (sample.compiledInCi) {
        meta.push(`**Status:** Compiled in CI against SceneView (\`:snippets-check\`).`);
      }
      if (sample.demoId) meta.push(`**Demo:** \`${sample.demoId}\``);
      if (sample.sourceUrl) {
        meta.push(
          `**Source:** [samples/recipes/${sample.recipeId ?? sample.id}.md](${sample.sourceUrl})`
        );
      }
      meta.push(`**Tags:** ${sample.tags.join(", ")}`);
      if (language === "kotlin") {
        meta.push(
          "Model paths under src/main/assets/ refer to files you must supply. Use search_models for reachable model URLs. From 4.88, ModelNode(url) accepts HTTPS directly."
        );
      }
      const lines = [`## ${sample.title}`, "", ...meta, "", ...dependencyLines(sample)];
      const requirements = [...(sample.requirements ?? [])];
      if (
        /\bimport androidx\.compose\.material3\./.test(sample.code) &&
        !requirements.some((each) => each.includes("material3"))
      ) {
        requirements.push(MATERIAL3_REQUIREMENT);
      }
      if (requirements.length) {
        lines.push("", "**Also needs:**", ...requirements.map((r) => `- ${r}`));
      }
      lines.push("", CODE_LABELS[language], `\`\`\`${language}`, sample.code, "```");
      if (sample.prompt) {
        lines.push("", "**Prompt that generates this:**", `> ${sample.prompt}`);
      }
      return answer(lines.join("\n"));
    }

    case "list_samples": {
      return answer(listSamples(typeof args?.tag === "string" ? args.tag : undefined));
    }

    case "get_api_surface": {
      const [name, pkg] = [args?.name ?? "", args?.package ?? ""];
      // The lookup says what is wrong with a number or a boolean.
      if (typeof name !== "string" || typeof pkg !== "string") return getApiSurface(args);
      if (name.trim()) return inOneAnswer(name, (each) => surfaceOf(each, pkg.trim() || undefined));
      if (!pkg.trim()) return plain(surfaceIndex());
      const text = packageAnswer(pkg.trim());
      if (text) return plain(text);
      // `package: "io.github.sceneview.node.ModelNode"` is a question about the class.
      if (/\.[A-Z]\w*$/.test(pkg.trim())) return inOneAnswer(pkg, surfaceOf);
      return failure(unknownPackage(pkg.trim()));
    }

    case "get_setup": {
      const type = String(args?.type ?? args?.mode).toLowerCase();
      return type === "3d" || type === "ar"
        ? answer(getPlatformSetup("android", type))
        : failure(`Unknown type "${args?.type}". Use "3d" or "ar".`);
    }

    case "get_ios_setup": {
      const type = args?.type;
      return type === "3d" || type === "ar"
        ? answer(getPlatformSetup("ios", type))
        : failure(`Unknown type "${type}". Use "3d" or "ar".`);
    }

    case "validate_code": {
      const code = args?.code as string;
      if (!code || typeof code !== "string") {
        return failure("Missing required parameter: `code`");
      }
      return answer(formatValidationReport(validateCode(code), code));
    }

    case "get_node_reference": {
      // Assistants send `name`, the parameter of `get_api_surface`.
      const nodeType = (args?.nodeType ?? args?.name) as string;
      if (!nodeType || typeof nodeType !== "string") {
        return failure("Missing required parameter: `nodeType`");
      }

      // A section title of the documentation can hold several words.
      if (findNodeSection(NODE_SECTIONS, nodeType.trim())) {
        return answer(referenceOf(nodeType.trim()) ?? "");
      }
      const { content, isError } = inOneAnswer(nodeType, (asked) => {
        const reference = knownElsewhere(asked) ?? referenceOf(asked.name);
        return reference ? plain(reference) : failure(unknownName(asked.name));
      });
      return { ...answer(content[0].text), ...(isError ? { isError } : {}) };
    }

    case "get_best_practices": {
      const category = (args?.category as string) || "all";
      return answer(BEST_PRACTICES[category] ?? BEST_PRACTICES.all);
    }

    case "render_3d_preview": {
      const modelUrl = args?.modelUrl as string | undefined;
      const usdzUrl = args?.usdzUrl as string | undefined;
      const title = args?.title as string | undefined;

      const validationError = validatePreviewInput(modelUrl, usdzUrl);
      if (validationError || !modelUrl) {
        return failure(`Error: ${validationError}`);
      }

      const result = buildPreviewUrl({ modelUrl, usdzUrl, title });
      return { ...answer(formatPreviewResponse(result)), structuredContent: { ...result } };
    }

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
        return failure(`Error: ${validationError}`);
      }

      const result = generateArtifact(artifactInput);
      return { ...answer(formatArtifactResponse(result)), structuredContent: { ...result } };
    }

    case "get_platform_setup": {
      const platform = args?.platform as Platform;
      const setupType = args?.type as SetupType;
      if (!platform || !setupType) {
        return failure("Missing required parameters: `platform` and `type`.");
      }
      if (!PLATFORM_IDS.includes(platform) || (setupType !== "3d" && setupType !== "ar")) {
        return failure(
          `Unknown setup: platform "${platform}", type "${setupType}". Platforms: ${PLATFORM_IDS.join(", ")}. Types: 3d, ar.`
        );
      }
      return answer(getPlatformSetup(platform, setupType));
    }

    case "migrate_code": {
      const code = args?.code as string;
      if (!code || typeof code !== "string") {
        return failure("Missing required parameter: `code`.");
      }
      return answer(formatMigrationResult(migrateCode(code)));
    }

    case "debug_issue": {
      const desc = args?.description as string | undefined;
      const asked = args?.category as DebugCategory | undefined;
      const detected = desc ? autoDetectIssue(desc) : null;
      // "memory" is not a category, and the description may still say which one it is.
      const category = asked && DEBUG_CATEGORIES.includes(asked) ? asked : detected;
      if (!category) {
        return failure(
          `${asked ? `Unknown category "${asked}". ` : ""}${desc ? "No category matches this description. Call again with the closest `category`." : "Please provide a `category` or `description`."}\n\nAvailable categories: ${DEBUG_CATEGORIES.join(", ")}`
        );
      }
      const prefix =
        category === detected
          ? `> Auto-detected category: **${category}** from your description.\n\n`
          : "";
      return answer(prefix + getDebugGuide(category));
    }

    case "generate_scene": {
      const sceneDesc = args?.description as string;
      if (!sceneDesc || typeof sceneDesc !== "string") {
        return failure("Missing required parameter: `description`.");
      }
      return answer(formatGeneratedScene(generateScene(sceneDesc)));
    }

    case "list_platforms": {
      const lines = [
        "## SceneView Supported Platforms\n",
        "| Platform | Renderer | Framework | Status | Version |",
        "|----------|----------|-----------|--------|---------|",
        ...PLATFORMS.map(
          (p) => `| ${p.platform} | ${p.renderer} | ${p.framework} | ${p.status} | ${p.version} |`
        ),
        "",
        "### Platform Details\n",
        ...PLATFORMS.map((p) =>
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
        ...answer(lines.join("\n")),
        structuredContent: { platforms: structuredClone(PLATFORMS) },
      };
    }

    case "search_models": {
      const query = args?.query as string | undefined;
      if (!query || typeof query !== "string" || query.trim().length === 0) {
        return failure("Missing required parameter: `query` must be a non-empty string.");
      }
      const searchResult = await searchModels({
        query,
        category: args?.category as string | undefined,
        downloadable: args?.downloadable as boolean | undefined,
        maxResults: args?.maxResults as number | undefined,
      });
      return {
        ...answer(formatSearchResults(searchResult)),
        isError: searchResult.ok ? undefined : true,
      };
    }

    case "generate_3d_model": {
      const result = await runGenerate3dModel(args, ctx);
      return { ...result, ...answer(result.content[0].text) };
    }

    case "analyze_project": {
      // The scan reads this machine's disk. MCPize lets the call through to here, where the disk is
      // the host's.
      if (!isLocalCaller(ctx)) {
        return failure(
          "`analyze_project` is not available on this remote server: it scans a " +
            "project directory on the machine the server runs on, which here is the " +
            "host, not your computer. Run the package locally (`npx sceneview-mcp`) " +
            "to analyze your project. It is free."
        );
      }
      const rawPath = args?.path;
      const analyzePath = typeof rawPath === "string" && rawPath.length > 0 ? rawPath : undefined;
      try {
        const analysis = await analyzeProject({ path: analyzePath });
        return {
          ...answer(formatAnalysisReport(analysis)),
          structuredContent: { migrationSize: analysis.migration.size },
        };
      } catch (err) {
        return failure(`analyze_project failed: ${(err as Error).message}`);
      }
    }

    case "search_android_docs": {
      const query = args?.query as string | undefined;
      if (!query || typeof query !== "string" || query.trim().length === 0) {
        return failure("Missing required parameter: `query` must be a non-empty string.");
      }
      const result = await searchAndroidDocs(query);
      return {
        ...answer(formatAndroidDocsSearch(query, result)),
        isError: result.ok ? undefined : true,
      };
    }

    case "fetch_android_doc": {
      const uri = args?.uri as string | undefined;
      if (!uri || typeof uri !== "string" || uri.trim().length === 0) {
        return failure("Missing required parameter: `uri` must be a non-empty `kb://...` string.");
      }
      const result = await fetchAndroidDoc(uri);
      return {
        ...answer(formatAndroidDocsFetch(uri, result)),
        isError: result.ok ? undefined : true,
      };
    }

    case "show_in_space": {
      try {
        const { widthCm, heightCm, depthCm, label, placement, dimensionSource } = args ?? {};
        const spec = buildSpatialAnswerSpec({
          widthCm,
          heightCm,
          depthCm,
          label,
          placement,
          dimensionSource,
        });
        const url = spatialAnswerUrl(spec);
        const sizeCm = [widthCm, heightCm, depthCm];
        return {
          ...plain(
            `${spec.label}: ${sizeCm.join(" × ")} cm — ${url}\nOpens at real scale in the SceneView app on Android; without the app, the page shows the size.`
          ),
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
        return failure(`show_in_space: ${error instanceof Error ? error.message : String(error)}`);
      }
    }

    // No disclaimer: nothing is generated, the widget loads the URL in `structuredContent`.
    case "view_3d_model": {
      const text = (value: unknown) => (typeof value === "string" ? value.trim() : "");
      const modelUrl = text(args?.modelUrl);
      if (!modelUrl) {
        return failure(
          "view_3d_model requires a public HTTPS modelUrl for a GLB, glTF, 3MF, STL, OBJ or PLY mesh."
        );
      }
      const unit = args?.unit;
      if (unit !== undefined && (typeof unit !== "string" || !MODEL_UNITS.includes(unit))) {
        return failure("Unknown model unit. Use mm, cm, m or in.");
      }
      const title = text(args?.title) || "3D model";
      const ar = args?.ar !== false;
      if (!widgetCanLoad(modelUrl)) {
        const truncated = modelUrl.length > 120;
        const address = truncated ? `${modelUrl.slice(0, 120)}…` : modelUrl;
        const page =
          truncated || validatePreviewInput(modelUrl)
            ? ""
            : ` Give the user this page instead. It opens the file in a browser if its host allows other sites: ${buildPreviewUrl({ modelUrl, title }).previewUrl}`;
        return failure(
          `The inline viewer cannot load this address (${address}). It accepts URLs from ${WIDGET_MODEL_ORIGINS.join(", ")}.${page}`
        );
      }
      return {
        // For the clients that do not render the widget.
        ...plain(
          `Loading 3D viewer for ${title} (${modelUrl}).${ar ? " AR mode is available on supported mobile devices." : ""}`
        ),
        structuredContent: {
          modelUrl,
          ...(unit ? { unit } : {}),
          title,
          autoRotate: args?.autoRotate !== false,
          ar,
          alt: text(args?.alt) || title,
          // Left out rather than `undefined`: hosts validate against the output schema.
          ...(typeof args?.posterUrl === "string" && args.posterUrl
            ? { posterUrl: args.posterUrl }
            : {}),
        },
        _meta: { ui: { resourceUri: WIDGET_3D_VIEWER_URI } },
      };
    }

    case "view_3d_file":
    case "open_3d_file":
      return showModelFile(toolName, args);

    default:
      return failure(`Unknown tool: ${toolName}`);
  }
}
