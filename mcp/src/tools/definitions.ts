/**
 * Tool definitions (schemas + descriptions) for the SceneView MCP server.
 *
 * This file intentionally contains NO handler code — only the static MCP
 * tool metadata. The runtime handlers live in `handler.ts`. Splitting them
 * lets the gateway list tools without pulling the (larger) handler tree and
 * keeps the stdio server's `ListToolsRequestSchema` response identical to
 * what it was before the refactor.
 */

import { DEBUG_CATEGORIES } from "../debug-issue.js";
import { PLATFORM_IDS } from "../platform-setup.js";
import { SAMPLE_IDS, SAMPLES } from "../samples.js";
import { WIDGET_3D_VIEWER_URI, WIDGET_SHOW_IN_SPACE_URI } from "../widgets.js";
import type { ToolDefinition } from "./types.js";

export const TOOL_DEFINITIONS: ToolDefinition[] = [
  {
    name: "get_sample",
    description:
      "Returns a complete, compilable Kotlin sample for a given SceneView scenario. Use this to get a working starting point before customising. Call `list_samples` first if you are unsure which scenario fits.",
    inputSchema: {
      type: "object",
      properties: {
        scenario: {
          type: "string",
          enum: SAMPLE_IDS,
          description: `The scenario to fetch:\n${SAMPLE_IDS.map((id) => `- "${id}": ${SAMPLES[id].description}`).join("\n")}`,
        },
      },
      required: ["scenario"],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Get code sample",
    },
  },
  {
    name: "list_samples",
    description:
      "Lists all available SceneView code samples with their IDs, descriptions, and tags. Use this to find the right sample before calling `get_sample`, or to show the user what SceneView can do.",
    inputSchema: {
      type: "object",
      properties: {
        tag: {
          type: "string",
          description:
            'Optional tag to filter by (e.g. "ar", "3d", "ios", "swift", "anchor", "geometry", "animation", "video", "lighting"). Omit to list all samples.',
        },
      },
      required: [],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "List code samples",
    },
  },
  {
    name: "get_api_surface",
    description:
      "Read exact Android Kotlin signatures from the published SDK before writing code. Includes Compose scopes, parameter names, defaults, imports and selected node constructors. Omit filters for the compact reference.",
    inputSchema: {
      type: "object",
      properties: {
        name: {
          type: ["string", "null"],
          description:
            "Exact declaration name, e.g. ModelNode or rememberModelInstance. Returns all overloads.",
        },
        package: {
          type: ["string", "null"],
          description: "Exact Kotlin package, e.g. io.github.sceneview for SceneScope members.",
        },
      },
      required: [],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Get Kotlin API signatures",
    },
  },
  {
    name: "get_setup",
    description:
      "Returns the Gradle dependency and AndroidManifest snippet required to use SceneView in an Android project.",
    inputSchema: {
      type: "object",
      properties: {
        type: {
          type: "string",
          enum: ["3d", "ar"],
          description: '"3d" for 3D-only scenes. "ar" for augmented reality (includes 3D).',
        },
      },
      required: ["type"],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Get Android setup",
    },
  },
  {
    name: "validate_code",
    description:
      "Checks a Kotlin or Swift SceneView snippet for common mistakes. For Kotlin: symbol existence against the real public API (unknown imports, made-up node types, nonexistent loader methods — with did-you-mean suggestions), threading violations, wrong destroy order, missing null-checks, LightNode trailing-lambda bug, deprecated 2.x APIs. For Swift: missing @MainActor, async/await patterns, missing imports, RealityKit mistakes. Language is auto-detected. Always call this before presenting generated SceneView code to the user.",
    inputSchema: {
      type: "object",
      properties: {
        code: {
          type: "string",
          description:
            "The Kotlin or Swift source code to validate (composable function, SwiftUI view, class, or file). Language is auto-detected.",
        },
      },
      required: ["code"],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Validate SceneView code",
    },
  },
  {
    name: "compile_kotlin_snippet",
    description:
      "Opt-in local stdio only. Compile one complete Kotlin file with imports against published SceneView 4.x. Runs the bundled Gradle project and may download dependencies. Returns pass/fail, snippet diagnostics, durationMs and SceneView symbols. On compiler errors, fix once, recompile with timeoutMs 60000 and compare symbols to keep the requested feature. If unavailable, use the static findings and disclose that compilation was unverified.",
    inputSchema: {
      type: "object",
      properties: {
        code: {
          type: "string",
          minLength: 1,
          maxLength: 64000,
          description: "Complete Kotlin source without Markdown fences.",
        },
        artifact: { type: "string", enum: ["sceneview", "arsceneview"], default: "sceneview" },
        version: {
          type: "string",
          description: "Exact 4.x.y release. Defaults to this MCP build's SceneView release.",
        },
        timeoutMs: { type: "integer", minimum: 1, maximum: 300000, default: 90000 },
      },
      required: ["code"],
      additionalProperties: false,
    },
    annotations: {
      readOnlyHint: false,
      openWorldHint: true,
      destructiveHint: false,
      title: "Compile a Kotlin snippet locally",
    },
  },
  {
    name: "get_migration_guide",
    description:
      "Returns the full SceneView 2.x → 3.0 migration guide. Use this when a user reports code that worked in 2.x but breaks in 3.0, or when helping someone upgrade.",
    inputSchema: {
      type: "object",
      properties: {},
      required: [],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Get migration guide",
    },
  },
  {
    name: "get_node_reference",
    description:
      "Returns the full API reference for a specific SceneView node type or composable — parameters, types, and a usage example — parsed directly from the official llms.txt. Use this when you need the exact signature or options for a node (e.g. ModelNode, LightNode, ARScene). If the requested type is not found, the response lists all available types.",
    inputSchema: {
      type: "object",
      properties: {
        nodeType: {
          type: "string",
          description:
            'The node type or composable name to look up, e.g. "ModelNode", "LightNode", "ARScene", "AnchorNode". Case-insensitive.',
        },
      },
      required: ["nodeType"],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Get node reference",
    },
  },
  {
    name: "get_platform_roadmap",
    description:
      "Returns the SceneView multi-platform roadmap — current Android support status, planned iOS/KMP/web targets, and timeline. Use this when the user asks about cross-platform support, iOS, Kotlin Multiplatform, or future plans.",
    inputSchema: {
      type: "object",
      properties: {},
      required: [],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Get platform roadmap",
    },
  },
  {
    name: "get_best_practices",
    description:
      "Returns SceneView performance and architecture best practices — memory management, model optimization, threading rules, Compose integration patterns, and common anti-patterns. Use this when the user asks about performance, optimization, best practices, or architecture.",
    inputSchema: {
      type: "object",
      properties: {
        category: {
          type: "string",
          enum: ["all", "performance", "architecture", "memory", "threading"],
          description:
            'Category to filter by. "all" returns everything. Defaults to "all" if omitted.',
        },
      },
      required: [],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Get best practices",
    },
  },
  {
    name: "get_ar_setup",
    description:
      "Returns detailed AR setup instructions — AndroidManifest permissions and features, Gradle dependencies, ARCore session configuration options (depth, light estimation, instant placement, plane detection, image tracking, cloud anchors), and a complete working AR starter template. More detailed than `get_setup` for AR-specific configuration.",
    inputSchema: {
      type: "object",
      properties: {},
      required: [],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Get AR setup",
    },
  },
  {
    name: "get_troubleshooting",
    description:
      "Returns the SceneView troubleshooting guide — common crashes (SIGABRT, model not showing), build failures, AR issues (drift, overexposure, image detection), and performance problems. Use this when a user reports something not working, a crash, or unexpected behavior.",
    inputSchema: {
      type: "object",
      properties: {},
      required: [],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Get troubleshooting guide",
    },
  },
  {
    name: "get_ios_setup",
    description:
      "Returns the complete iOS setup guide for SceneViewSwift — SPM dependency, Package.swift example, minimum platform versions, Info.plist entries for AR (camera permission), and basic SwiftUI integration code. Use this when a user wants to set up SceneView for iOS, macOS, or visionOS.",
    inputSchema: {
      type: "object",
      properties: {
        type: {
          type: "string",
          enum: ["3d", "ar"],
          description:
            '"3d" for 3D-only scenes. "ar" for augmented reality (requires iOS, not macOS/visionOS via this path).',
        },
      },
      required: ["type"],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Get iOS setup",
    },
  },
  {
    name: "get_web_setup",
    description:
      "Returns the complete Web setup guide for SceneView Web — npm install, Kotlin/JS Gradle config, HTML canvas setup, and basic Filament.js integration code. SceneView Web uses the same Filament rendering engine as Android, compiled to WebAssembly. Use this when a user wants to set up SceneView for browsers.",
    inputSchema: {
      type: "object",
      properties: {},
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Get web setup",
    },
  },
  {
    name: "render_3d_preview",
    description:
      "Generates an interactive 3D preview link. Accepts a model URL, a SceneView code snippet, or both. Returns a URL to sceneview.dev/preview that renders the model in the browser with orbit controls, AR support, and sharing. For model URLs: embeds a model-viewer link directly. For code snippets: shows the 3D preview with the code in a companion panel. Use this when you want to show a 3D model to the user — paste the link in your response and they can click to see it live.",
    inputSchema: {
      type: "object",
      properties: {
        modelUrl: {
          type: "string",
          description:
            "Public URL to a .glb or .gltf model file. Must be HTTPS and CORS-enabled. If omitted, a default model is used.",
        },
        codeSnippet: {
          type: "string",
          description:
            "SceneView code snippet (Kotlin or Swift) to display alongside the 3D preview in a companion panel. Useful when showing generated code together with a live preview.",
        },
        autoRotate: {
          type: "boolean",
          description: "Auto-rotate the model (default: true).",
        },
        ar: {
          type: "boolean",
          description: "Enable AR mode on supported devices (default: true).",
        },
        title: {
          type: "string",
          description: "Custom title shown above the preview.",
        },
      },
      required: [],
    },
    outputSchema: {
      type: "object",
      properties: {
        previewUrl: { type: "string" },
        modelUrl: { type: "string" },
        hasCode: { type: "boolean" },
        title: { type: "string" },
      },
      required: ["previewUrl", "modelUrl", "hasCode", "title"],
      additionalProperties: false,
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Render 3D preview",
    },
  },
  {
    name: "create_3d_artifact",
    description:
      'Generates a complete, self-contained HTML page with interactive 3D content that Claude can render as an artifact. Returns valid HTML using model-viewer (Google\'s web component for 3D). Use this when the user asks to "show", "preview", "visualize" 3D models, create 3D charts/dashboards, or view products in 360°. The HTML works standalone in any browser, supports AR on mobile, and includes orbit controls. Types: "model-viewer" for 3D model viewing, "chart-3d" for 3D data visualization (bar charts with perspective), "scene" for rich 3D scenes with lighting, "product-360" for product turntables with hotspot annotations.',
    inputSchema: {
      type: "object",
      properties: {
        type: {
          type: "string",
          enum: ["model-viewer", "chart-3d", "scene", "product-360", "geometry"],
          description:
            '"model-viewer": interactive 3D model viewer with orbit + AR. "chart-3d": 3D bar chart for data visualization. "scene": rich 3D scene with lighting. "product-360": product turntable with hotspot annotations. "geometry": procedural 3D shapes (cubes, spheres, cylinders, planes, lines) — Claude can DRAW in 3D! Use this when the user asks to draw, build, or visualize 3D shapes.',
        },
        modelUrl: {
          type: "string",
          description:
            "Public HTTPS URL to a .glb or .gltf model. If omitted, a default model is used. Not needed for chart-3d type.",
        },
        title: {
          type: "string",
          description: "Title displayed on the artifact. Defaults to a sensible name per type.",
        },
        data: {
          type: "array",
          items: {
            type: "object",
            properties: {
              label: { type: "string", description: "Data point label (e.g. 'Q1 2025')" },
              value: { type: "number", description: "Numeric value" },
              color: {
                type: "string",
                description: "Optional hex color (e.g. '#4285F4'). Auto-assigned if omitted.",
              },
            },
            required: ["label", "value"],
          },
          description:
            'Data array for chart-3d type. Each item has {label, value, color?}. Required for "chart-3d", ignored for other types.',
        },
        options: {
          type: "object",
          properties: {
            autoRotate: { type: "boolean", description: "Auto-rotate the model (default: true)" },
            ar: { type: "boolean", description: "Enable AR on mobile devices (default: true)" },
            backgroundColor: {
              type: "string",
              description: "Background color as hex (default: '#1a1a2e')",
            },
            cameraOrbit: {
              type: "string",
              description: "Camera orbit string (default: '0deg 75deg 105%')",
            },
          },
          description: "Visual options for the 3D artifact.",
        },
        hotspots: {
          type: "array",
          items: {
            type: "object",
            properties: {
              position: { type: "string", description: 'Hotspot 3D position, e.g. "0.5 1.2 0.3"' },
              normal: { type: "string", description: 'Hotspot surface normal, e.g. "0 1 0"' },
              label: { type: "string", description: "Hotspot label" },
              description: { type: "string", description: "Hotspot description" },
            },
            required: ["position", "normal", "label"],
          },
          description:
            "Annotation hotspots for product-360 type. Each has position, normal, label, and optional description.",
        },
        shapes: {
          type: "array",
          items: {
            type: "object",
            properties: {
              type: {
                type: "string",
                enum: ["cube", "sphere", "cylinder", "plane", "line"],
                description:
                  'Shape type: "cube", "sphere", "cylinder", "plane" (flat surface), or "line" (thin cylinder connecting points).',
              },
              position: {
                type: "array",
                items: { type: "number" },
                description: "Position [x, y, z] in world space. Y is up. Default: [0, 0, 0].",
              },
              scale: {
                type: "array",
                items: { type: "number" },
                description:
                  "Scale [x, y, z]. For cube: edge sizes. For sphere: diameters. For line: [length, thickness, thickness]. Default: [1, 1, 1].",
              },
              color: {
                type: "array",
                items: { type: "number" },
                description:
                  "Color [r, g, b] in 0-1 range. E.g. [1, 0, 0] for red, [0.2, 0.5, 1] for sky blue. Default: [0.8, 0.8, 0.8].",
              },
              metallic: {
                type: "number",
                description: "Metallic factor 0-1. 0 = plastic/matte, 1 = metal. Default: 0.",
              },
              roughness: {
                type: "number",
                description:
                  "Roughness factor 0-1. 0 = mirror/glossy, 1 = rough/matte. Default: 0.5.",
              },
            },
            required: ["type"],
          },
          description:
            'Array of procedural 3D shapes for "geometry" type. Each shape has type, position, scale, color, metallic, roughness. Required for "geometry" type. Example: [{type:"cube",position:[0,0.5,0],scale:[1,1,1],color:[1,0,0]},{type:"sphere",position:[0,1.8,0],scale:[0.6,0.6,0.6],color:[0,0,1]}]',
        },
      },
      required: ["type"],
    },
    outputSchema: {
      type: "object",
      properties: {
        html: { type: "string" },
        title: { type: "string" },
        type: {
          type: "string",
          enum: ["model-viewer", "chart-3d", "scene", "product-360", "geometry"],
        },
      },
      required: ["html", "title", "type"],
      additionalProperties: false,
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Create 3D artifact",
    },
  },
  {
    name: "get_platform_setup",
    description:
      "Returns the complete setup guide for any SceneView-supported platform: Android, iOS, Web, Flutter, React Native, Desktop, or Android TV. Includes dependencies, manifest/permissions, minimum SDK, and a working starter template. Replaces `get_setup`, `get_ios_setup`, and `get_web_setup` with a single unified tool. Use this when a user wants to set up SceneView on any platform.",
    inputSchema: {
      type: "object",
      properties: {
        platform: {
          type: "string",
          enum: PLATFORM_IDS,
          description: `Target platform:\n${PLATFORM_IDS.map((p) => `- "${p}"`).join("\n")}`,
        },
        type: {
          type: "string",
          enum: ["3d", "ar"],
          description:
            '"3d" for 3D-only scenes. "ar" for augmented reality. Some platforms only support 3D.',
        },
      },
      required: ["platform", "type"],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Get platform setup",
    },
  },
  {
    name: "migrate_code",
    description:
      "Automatically migrates SceneView 2.x Kotlin code to 3.x. Applies known renames (SceneView→Scene, ArSceneView→ARScene), replaces deprecated APIs (loadModelAsync→rememberModelInstance, Engine.create→rememberEngine), fixes LightNode trailing-lambda bug, removes Sceneform imports, and more. Returns the migrated code with a detailed changelog. Use this when a user has 2.x code that needs updating, or when you detect 2.x patterns in their code.",
    inputSchema: {
      type: "object",
      properties: {
        code: {
          type: "string",
          description:
            "The SceneView 2.x Kotlin code to migrate. Can be a snippet, a function, or a full file.",
        },
      },
      required: ["code"],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Migrate code",
    },
  },
  {
    name: "debug_issue",
    description:
      'Returns a targeted debugging guide for a specific SceneView issue. Categories: "model-not-showing" (invisible models), "ar-not-working" (AR camera/planes), "crash" (SIGABRT/native), "performance" (low FPS/memory), "build-error" (Gradle/dependency), "black-screen" (no rendering), "lighting" (dark/bright/shadows), "gestures" (touch/drag), "ios" (Swift/RealityKit). You can provide a category directly, or describe the problem and it will be auto-detected. Use this when a user reports something not working.',
    inputSchema: {
      type: "object",
      properties: {
        category: {
          type: "string",
          enum: DEBUG_CATEGORIES,
          description: `The issue category. If omitted, provide \`description\` for auto-detection.\n${DEBUG_CATEGORIES.map((c) => `- "${c}"`).join("\n")}`,
        },
        description: {
          type: "string",
          description:
            'Free-text description of the issue (e.g., "my model is not showing", "app crashes on destroy"). Used for auto-detection when category is omitted.',
        },
      },
      required: [],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Debug a SceneView issue",
    },
  },
  {
    name: "generate_scene",
    description:
      'Generates a complete, compilable SceneView{} or ARSceneView{} Kotlin composable from a natural language description. Parses 40+ object types (furniture, vehicles, animals, food, buildings, nature), quantities ("two chairs", "3 spheres"), environment (indoor/outdoor/dark), and mode (3D or AR). Returns working Kotlin code with proper engine setup, model loading, lighting, and ground plane. Use this when a user says "build me a scene with..." or describes a 3D scene they want to create.',
    inputSchema: {
      type: "object",
      properties: {
        description: {
          type: "string",
          description:
            'Natural language description of the desired 3D scene. Examples: "a room with a table and two chairs", "AR scene with a robot on the floor", "outdoor scene with three trees and a car", "dark room with a sphere and a cube", "a dog and a cat in a garden", "house with a fence and flowers".',
        },
      },
      required: ["description"],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Generate a scene",
    },
  },
  {
    name: "list_platforms",
    description:
      "Returns all platforms supported by SceneView with their renderer, framework, status, and version. Use this to answer questions about what platforms SceneView supports, or to show cross-platform capabilities.",
    inputSchema: {
      type: "object",
      properties: {},
      required: [],
    },
    outputSchema: {
      type: "object",
      properties: {
        platforms: {
          type: "array",
          items: {
            type: "object",
            properties: {
              platform: { type: "string" },
              renderer: { type: "string" },
              framework: { type: "string" },
              status: { type: "string" },
              version: { type: "string" },
              dependency: { type: "string" },
              features: { type: "array", items: { type: "string" } },
            },
            required: [
              "platform",
              "renderer",
              "framework",
              "status",
              "version",
              "dependency",
              "features",
            ],
            additionalProperties: false,
          },
        },
      },
      required: ["platforms"],
      additionalProperties: false,
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "List supported platforms",
    },
  },
  {
    name: "get_animation_guide",
    description:
      "Returns a comprehensive guide for animating 3D models in SceneView — playing embedded glTF animations, Spring physics animations (KMP core), Compose property animations (animateFloatAsState, InfiniteTransition), SmoothTransform for smooth following, and AR animated models. Includes compilable Kotlin code samples. Use this when a user asks about animation, motion, springs, smooth movement, or how to play model animations.",
    inputSchema: {
      type: "object",
      properties: {},
      required: [],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Get animation guide",
    },
  },
  {
    name: "get_gesture_guide",
    description:
      "Returns a comprehensive guide for adding gestures to 3D objects in SceneView — isEditable for one-line pinch-to-scale/drag-to-rotate/tap-to-select, custom onTouchEvent handlers, AR tap-to-place, drag-to-rotate with sensitivity, pinch-to-scale with limits, multi-model selection, and HitResultNode surface cursor. Includes compilable Kotlin code samples. Use this when a user asks about touch, gestures, interaction, drag, pinch, tap, or editing 3D objects.",
    inputSchema: {
      type: "object",
      properties: {},
      required: [],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Get gesture guide",
    },
  },
  {
    name: "get_performance_tips",
    description:
      "Returns a comprehensive performance optimization guide for SceneView — polygon budgets per device tier, LOD, texture compression (KTX2/Basis Universal), mesh compression (Draco/Meshopt), engine reuse, per-frame allocation avoidance, frustum culling, instancing, lighting optimization, post-processing costs, and profiling with Systrace and Android GPU Inspector. Includes code samples and CLI commands. Use this when a user asks about performance, optimization, FPS, memory, profiling, or slow rendering.",
    inputSchema: {
      type: "object",
      properties: {},
      required: [],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Get performance tips",
    },
  },
  {
    name: "get_material_guide",
    description:
      "Returns a comprehensive guide for PBR materials in SceneView — baseColor, metallic, roughness, reflectance, emissive, clearCoat, normal maps. Includes recipes for common materials (glass, chrome, gold, rubber, car paint), code samples for modifying materials on ModelNode, texture setup, and environment lighting requirements. Use this when a user asks about materials, textures, colors, shaders, appearance, or why their model looks wrong (flat, dark, too shiny).",
    inputSchema: {
      type: "object",
      properties: {},
      required: [],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Get material guide",
    },
  },
  {
    name: "get_collision_guide",
    description:
      "Returns a comprehensive guide for collision detection, hit testing, and physics in SceneView — node tapping (onSingleTapConfirmed), AR tap-to-place (frame.hitTest on a confirmed tap), ray-box/ray-sphere intersection (KMP core), bounding boxes, and basic rigid body physics. Use this when a user asks about tapping 3D objects, collision detection, physics simulation, ray casting, or hit testing.",
    inputSchema: {
      type: "object",
      properties: {},
      required: [],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Get collision guide",
    },
  },
  {
    name: "get_model_optimization_guide",
    description:
      "Returns a complete guide for optimizing 3D models for SceneView — polygon budgets per device tier, file size targets, Draco/Meshopt mesh compression, KTX2 texture compression, the recommended optimization pipeline (gltf-transform CLI), texture sizing rules, LOD strategies, and quick wins. Use this when a user asks about model optimization, file size, load times, polygon count, texture compression, or preparing models for mobile.",
    inputSchema: {
      type: "object",
      properties: {},
      required: [],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Get model optimization guide",
    },
  },
  {
    name: "get_web_rendering_guide",
    description:
      "Returns a comprehensive guide for SceneView Web (Filament.js WASM) — architecture, quick start (sceneview.js npm or Kotlin/JS), IBL environment lighting (critical for PBR quality), rendering quality settings (SSAO, bloom, TAA), camera exposure tuning, Filament.js vs model-viewer comparison, and web performance tips. Use this when a user asks about web 3D rendering, Filament.js, browser viewing, WebGL, or wants to display 3D models in a web page.",
    inputSchema: {
      type: "object",
      properties: {},
      required: [],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Get web rendering guide",
    },
  },
  {
    name: "search_models",
    description:
      'Searches Sketchfab for free 3D models matching a natural-language query and returns a shortlist with names, authors, licenses, thumbnails, triangle counts, and viewer/embed URLs. Use this BEFORE generating SceneView code when the user asks for a specific asset ("a red sports car", "a low-poly tree", "a sci-fi robot") — pick the best result, then load it with `rememberModelInstance(modelLoader, "models/your-file.glb")` or embed its viewer URL. Requires a free `SKETCHFAB_API_KEY` environment variable (BYOK — nothing is charged by SceneView). If the key is missing, the tool returns instructions for getting one at sketchfab.com/register.',
    inputSchema: {
      type: "object",
      properties: {
        query: {
          type: "string",
          description:
            'Free-text search query, e.g. "red sports car", "low-poly pine tree", "sci-fi robot".',
        },
        category: {
          type: "string",
          description:
            'Optional Sketchfab category slug to narrow results (e.g. "cars-vehicles", "animals-pets", "architecture", "furniture-home", "weapons-military").',
        },
        downloadable: {
          type: "boolean",
          description:
            "Restrict to downloadable models so you can actually load the asset. Default: true. Set to false to include view-only models.",
        },
        maxResults: {
          type: "number",
          description: "Maximum number of results to return. Clamped to [1, 10]. Default: 6.",
        },
      },
      required: ["query"],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: true,
      destructiveHint: false,
      title: "Search 3D models",
    },
  },
  {
    name: "generate_3d_model",
    description:
      'Generates a brand-new 3D model (GLB) at real-world scale — use this when `search_models` finds no suitable existing asset. Four modes, all free on SceneView\'s side (there is no paid tier and no SceneView-hosted generation API): (1) provider "parametric" — deterministic primitives (box, cylinder, cone, sphere, torus) from a structured `parts` list, built locally with NO API key and no network; pick it for furniture blockouts, props and placeholders whose dimensions are known ("a 1.2 × 0.75 × 0.6 m desk"). Passing `parts` without `provider` selects it. (2) "trellis" — Microsoft TRELLIS.2 on Runware, BYOK `RUNWARE_API_KEY` (my.runware.ai/keys), roughly $0.01-0.03 per model as of November 2026, ~40-90 s, text→3D renders a FLUX concept image first. (3) "tripo" — Tripo AI, BYOK `TRIPO_API_KEY` (platform.tripo3d.ai/api-keys), roughly $0.10-0.25 per fast and ~$0.41 per hd generation as of July 2026. (4) "meshy" — Meshy, BYOK `MESHY_API_KEY` (meshy.ai/developers/keys), 15 Meshy credits per fast (Meshy 6 Lite) and 30 per hd (Meshy 7.1 with Meshy 7 textures) generation as of November 2026, PBR textures. Provider generations are billed to the USER\'S own account. Without `provider` or `parts`, Tripo is used when `TRIPO_API_KEY` is set, otherwise TRELLIS.2 when `RUNWARE_API_KEY` is set, otherwise Meshy when `MESHY_API_KEY` is set; with no key the tool returns setup instructions. Output is in metres (glTF\'s unit): the result reports the model\'s size, and `targetSize` (e.g. { heightMeters: 0.75 }) rescales it uniformly so that dimension matches. `save_to_path` writes the GLB to an absolute local `.glb` path (local package only; the parent directory must exist; an existing file is never replaced unless `overwrite: true`). Without `save_to_path`, provider mode returns a temporary GLB download URL (Tripo: expires ~5 minutes; Meshy: kept 3 days) and parametric mode returns the GLB base64 in `structuredContent.glbBase64`. Load the result with `rememberModelInstance(modelLoader, ...)`.',
    inputSchema: {
      type: "object",
      properties: {
        provider: {
          type: "string",
          enum: ["parametric", "trellis", "tripo", "meshy"],
          description:
            '"parametric": deterministic primitives from `parts`, no key, no network. "trellis": Microsoft TRELLIS.2 on Runware (`RUNWARE_API_KEY`, a few US cents per model, image-faithful PBR mesh). "tripo": Tripo AI (`TRIPO_API_KEY`). "meshy": Meshy (`MESHY_API_KEY`, PBR-textured GLB). Omit to use "parametric" when `parts` is given, otherwise whichever key is configured (Tripo, then Runware, then Meshy).',
        },
        prompt: {
          type: "string",
          description:
            'Provider modes: text description of the model to generate (text→3D), e.g. "a low-poly cactus in a striped pot". Max 1024 characters (800 for Meshy). Provide exactly one of `prompt` or `imageUrl`.',
        },
        imageUrl: {
          type: "string",
          description:
            "Provider modes: public HTTPS URL of a source image to convert to 3D (image→3D). JPEG or PNG, max 20 MB. Provide exactly one of `prompt` or `imageUrl`.",
        },
        quality: {
          type: "string",
          enum: ["fast", "hd"],
          description:
            'Provider modes. "fast" (default): Tripo P1 low-poly (~25-30 s), TRELLIS.2 1024³ or Meshy 6 Lite — cheap, AR-ready. "hd": Tripo H3.1 quad topology (up to ~100 s), TRELLIS.2 1536³ or Meshy 7.1 — more detail, higher cost.',
        },
        parts: {
          type: "array",
          maxItems: 64,
          description:
            "Parametric mode: the primitives the model is assembled from (union by composition, one node per part; no boolean subtraction). Sizes and positions are in `units`; y is up; `position` is the centre of the part.",
          items: {
            type: "object",
            properties: {
              shape: { type: "string", enum: ["box", "cylinder", "cone", "sphere", "torus"] },
              name: { type: "string" },
              size: {
                type: "array",
                items: { type: "number" },
                minItems: 3,
                maxItems: 3,
                description: "box: [width (x), height (y), depth (z)].",
              },
              radius: {
                type: "number",
                description:
                  "cylinder / cone / sphere: radius. torus: ring radius (centre of the tube).",
              },
              radiusTop: {
                type: "number",
                description: "cylinder: top radius (defaults to `radius`; 0 = cone).",
              },
              height: { type: "number", description: "cylinder / cone: height along y." },
              tube: { type: "number", description: "torus: tube radius." },
              position: {
                type: "array",
                items: { type: "number" },
                minItems: 3,
                maxItems: 3,
                description: "[x, y, z] centre of the part.",
              },
              rotation: {
                type: "array",
                items: { type: "number" },
                minItems: 3,
                maxItems: 3,
                description: "Euler degrees [x, y, z], applied X then Y then Z.",
              },
              color: { type: "string", description: '"#rrggbb" base colour.' },
              metallic: { type: "number", minimum: 0, maximum: 1 },
              roughness: { type: "number", minimum: 0, maximum: 1 },
            },
            required: ["shape"],
          },
        },
        units: {
          type: "string",
          enum: ["m", "cm", "mm", "in", "ft"],
          description:
            'Parametric mode: unit of every size and position in `parts` (default "m"). The GLB is always written in metres.',
        },
        targetSize: {
          type: "object",
          description:
            "Optional real-world size: set exactly one key and the model is scaled uniformly so that dimension matches, in metres. Example: { heightMeters: 0.75 }.",
          properties: {
            heightMeters: { type: "number" },
            widthMeters: { type: "number" },
            depthMeters: { type: "number" },
            maxDimensionMeters: { type: "number" },
          },
        },
        save_to_path: {
          type: "string",
          description:
            "Optional absolute path of a `.glb` file to write the model to (local package only). The parent directory must already exist. Validated before any generation runs.",
        },
        overwrite: {
          type: "boolean",
          description:
            "Allow `save_to_path` to replace an existing regular file. Default false: an existing file is never touched.",
        },
      },
      required: [],
    },
    annotations: {
      readOnlyHint: false,
      openWorldHint: true,
      // `save_to_path` + `overwrite: true` can replace a local file.
      destructiveHint: true,
      title: "Generate a 3D model",
    },
  },
  {
    name: "analyze_project",
    description:
      "Scans a local SceneView project on the user's machine and returns a structured analysis: detected project type (Android, iOS, Web), extracted SceneView dependency version, whether it is outdated vs the latest known release, and any known anti-patterns found by reading source files (threading violations, LightNode trailing-lambda bug, deprecated 2.x APIs, Sceneform imports). Safe: scans at most 30 source files and 500 KB total, never writes to disk. Use this when a user asks 'is my project up to date?', 'what's wrong with my SceneView code?', or when you want a fast sanity check of a project before generating code for it.",
    inputSchema: {
      type: "object",
      properties: {
        path: {
          type: "string",
          description:
            "Absolute or relative path to the project root to scan. Defaults to the current working directory of the MCP server.",
        },
      },
      required: [],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: true,
      destructiveHint: false,
      title: "Analyze a project",
    },
  },
  {
    name: "search_android_docs",
    description:
      'Searches Google\'s stock Android documentation knowledge base (~4 800 entries: Jetpack Compose, Camera2, ARCore SDK, Kotlin APIs, platform guides) and returns matching entries with their `kb://...` URIs. Use this to cross-reference stock Android APIs with SceneView code — e.g. "how does LazyColumn paging work", "Camera2 capture session", "ARCore Config options". Then call `fetch_android_doc` with a returned URI to read the full entry. Requires Google\'s `android` CLI on the MCP host\'s PATH (an optional runtime dependency — sceneview-mcp works without it); if the CLI is absent the tool returns clear install instructions instead of crashing.',
    inputSchema: {
      type: "object",
      properties: {
        query: {
          type: "string",
          description:
            'Free-text search query, e.g. "LazyColumn paging", "Camera2 capture session", "ARCore anchors".',
        },
      },
      required: ["query"],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: true,
      destructiveHint: false,
      title: "Search Android docs",
    },
  },
  {
    name: "fetch_android_doc",
    description:
      "Fetches the full text of a single stock Android documentation entry by its knowledge-base URI (`kb://...`), as returned by `search_android_docs`. Use this after `search_android_docs` to read a complete guide or API reference. Requires Google's `android` CLI on the MCP host's PATH (an optional runtime dependency); if the CLI is absent the tool returns clear install instructions instead of crashing.",
    inputSchema: {
      type: "object",
      properties: {
        uri: {
          type: "string",
          description:
            'The knowledge-base URI to fetch, e.g. "kb://compose/lists/lazy-column". A bare path with no scheme is tolerated and normalised to kb://.',
        },
      },
      required: ["uri"],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: true,
      destructiveHint: false,
      title: "Fetch an Android doc",
    },
  },
  {
    name: "show_in_space",
    description:
      "Use when the user wants to see an object of given size in their room at real scale: furniture, a box, a parcel or a TV. Returns one link opening the Spatial answer in the SceneView Android app; without the app, the web page shows the size and offers the app. Represents the object's bounding box using the sizes the user said (dimensionSource: user) or the assistant estimated (estimated). No fit detection and no accuracy claim. Dimensions are width, height, depth in centimetres.",
    inputSchema: {
      type: "object",
      properties: {
        widthCm: {
          type: "number",
          exclusiveMinimum: 1,
          maximum: 1000,
          description:
            "Width in centimetres, left to right as you face the object (a desk's length).",
        },
        heightCm: {
          type: "number",
          exclusiveMinimum: 1,
          maximum: 1000,
          description: "Height in centimetres, from the floor or table up.",
        },
        depthCm: {
          type: "number",
          exclusiveMinimum: 1,
          maximum: 1000,
          description: "Depth in centimetres, front to back.",
        },
        label: {
          type: "string",
          maxLength: 60,
          description: 'Short name shown with the box, e.g. "Desk" or "55-inch TV".',
        },
        placement: {
          type: "string",
          enum: ["floor", "table"],
          default: "floor",
          description:
            "Where the object stands: on the floor (furniture) or on a table (a parcel, a speaker).",
        },
        dimensionSource: {
          type: "string",
          enum: ["user", "estimated"],
          default: "user",
          description:
            '"user" when the user gave the sizes, "estimated" when you estimated them (say so in your answer).',
        },
      },
      required: ["widthCm", "heightCm", "depthCm", "label"],
      additionalProperties: false,
    },
    outputSchema: {
      type: "object",
      properties: {
        url: { type: "string" },
        label: { type: "string" },
        sizeCm: { type: "array", items: { type: "number" }, minItems: 3, maxItems: 3 },
        placement: { type: "string", enum: ["floor", "table"] },
        dimensionSource: { type: "string", enum: ["user", "estimated"] },
      },
      required: ["url", "label", "sizeCm", "placement", "dimensionSource"],
      additionalProperties: false,
    },
    _meta: {
      ui: { resourceUri: WIDGET_SHOW_IN_SPACE_URI },
      "openai/outputTemplate": WIDGET_SHOW_IN_SPACE_URI,
      "openai/toolInvocation/invoking": "Drawing size preview",
      "openai/toolInvocation/invoked": "Size preview ready",
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "Show in space",
    },
  },
  {
    name: "view_3d_model",
    description:
      "Render an interactive 3D model viewer inline in the conversation. Pass a public GLB / GLTF / 3MF URL and the assistant will display it in a SceneView-branded widget with orbit controls, auto-rotate, and AR mode (where supported). Use this when the user asks to PREVIEW a 3D model, asks 'what does X look like in 3D?', after `search_models` to render the chosen result, or to show a `.3mf` you just produced for 3D printing — the widget converts 3MF to glTF in the browser, so a printable model is previewable without any download.",
    inputSchema: {
      type: "object",
      properties: {
        modelUrl: {
          type: "string",
          description:
            "Public HTTPS URL to a .glb, .gltf or .3mf 3D model file (`model/gltf-binary`, `model/gltf+json`, `model/3mf`). Must be CORS-enabled. Works with assets from sceneview.dev, model-viewer-textured CDN, Sketchfab download URLs, or any CORS-friendly host. A 3MF — what a 3D-print flow or a slicer produces — is converted to glTF inside the widget, in real-world units.",
        },
        title: {
          type: "string",
          description: "Optional title shown above the viewer (e.g. the model name).",
        },
        autoRotate: {
          type: "boolean",
          description: "Whether the model should slowly auto-rotate when idle. Default: true.",
        },
        ar: {
          type: "boolean",
          description:
            "Whether to show the 'Open in AR on your phone' action (a link that opens the model in the 3D AR Model Viewer app, plus a QR code on desktop). Only shown for https model URLs. Default: true.",
        },
        alt: {
          type: "string",
          description: "Accessibility text describing what the model represents.",
        },
        posterUrl: {
          type: "string",
          description: "Optional preview image URL shown while the model is loading.",
        },
      },
      required: ["modelUrl"],
    },
    outputSchema: {
      type: "object",
      properties: {
        modelUrl: { type: "string" },
        title: { type: "string" },
        autoRotate: { type: "boolean" },
        ar: { type: "boolean" },
        alt: { type: "string" },
        posterUrl: { type: "string" },
      },
      required: ["modelUrl", "title", "autoRotate", "ar", "alt"],
      additionalProperties: false,
    },
    annotations: {
      readOnlyHint: true,
      // The model URL is fetched by the user's browser inside the widget
      // iframe, not by this server. Still, the widget pulls a third-party
      // asset, so openWorldHint is true to be honest about it.
      openWorldHint: true,
      destructiveHint: false,
      title: "View 3D model",
    },
    // Widget binding on the DECLARATION: hosts decide from `tools/list` which
    // resource renders this tool's result. `ui.resourceUri` is the MCP Apps
    // key; the `openai/*` keys are the ChatGPT Apps SDK spellings.
    _meta: {
      ui: { resourceUri: WIDGET_3D_VIEWER_URI },
      "openai/outputTemplate": WIDGET_3D_VIEWER_URI,
      "openai/toolInvocation/invoking": "Rendering 3D model with SceneView",
      "openai/toolInvocation/invoked": "3D model rendered",
    },
  },
];
