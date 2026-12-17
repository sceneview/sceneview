import { describe, expect, it } from "vitest";
import {
  argumentVariants,
  collectKotlinTemplates,
  extractKotlinFiles,
  VERTICAL_PACKAGES,
  withPackage,
} from "./kotlin-templates.js";

// These tests guard the extractor that feeds the `MCP templates compile`
// workflow (#4441). If it silently returned nothing, or cut files short, the
// compile step would go green on an empty or truncated source set — the same
// blind spot that let 5,763 compiler errors pile up before #4425.

const collection = await collectKotlinTemplates();

/** Tools whose answers carry no Android Kotlin at all: catalogues, validators, Python/HTML/prose. */
const TOOLS_WITHOUT_KOTLIN = new Set([
  "automotive/list_car_models",
  "automotive/validate_automotive_code",
  "gaming/list_game_models",
  "gaming/validate_game_code",
  "healthcare/list_medical_models",
  "healthcare/validate_medical_code",
  "interior/list_furniture_models",
  "interior/validate_interior_code",
  "rerun/generate_python_sidecar",
  "rerun/embed_web_viewer",
  "rerun/explain_concept",
]);

describe("extractKotlinFiles", () => {
  it("keeps complete files and drops Gradle dependency blocks", () => {
    const markdown = [
      "```kotlin",
      'implementation("io.github.sceneview:sceneview:4.80.0")',
      "```",
      "```kotlin",
      "package com.example",
      "",
      "import androidx.compose.runtime.Composable",
      "```",
    ].join("\n");
    expect(extractKotlinFiles(markdown)).toEqual([
      "package com.example\n\nimport androidx.compose.runtime.Composable\n",
    ]);
  });

  it("does not stop at a fence nested in KDoc", () => {
    const markdown = [
      "```kotlin",
      "package com.example",
      "/**",
      " *    ```kotlin",
      ' *    implementation("x:y:1")',
      " *    ```",
      " */",
      "fun after() = Unit",
      "```",
    ].join("\n");
    const [file] = extractKotlinFiles(markdown);
    expect(file).toContain("fun after() = Unit");
  });

  it("ignores Swift, Python and HTML fences", () => {
    const markdown = ["```swift", "import SceneViewSwift", "```", "```python", "import rerun", "```"].join("\n");
    expect(extractKotlinFiles(markdown)).toEqual([]);
  });
});

describe("withPackage", () => {
  it("replaces the package line in place so line numbers survive", () => {
    const source = "package com.example.demo\n\nimport a.B\n";
    expect(withPackage(source, "x.y")).toBe("package x.y\n\nimport a.B\n");
  });

  it("inserts a package before the first import when there is none", () => {
    expect(withPackage("import a.B\n\nfun f() = Unit\n", "x.y")).toBe(
      "package x.y\n\nimport a.B\n\nfun f() = Unit\n",
    );
  });
});

describe("argumentVariants", () => {
  const schema = {
    properties: {
      kind: { type: "string", enum: ["a", "b"] },
      parts: { type: "array", items: { type: "string", enum: ["x", "y"] } },
      shadows: { type: "boolean" },
      colorHex: { type: "string" },
      ar: { type: "boolean" },
    },
    required: ["kind"],
  };
  const variants = argumentVariants(schema);

  it("covers every enum value, array item and boolean, in 3D and AR", () => {
    for (const ar of [false, true]) {
      for (const kind of ["a", "b"]) expect(variants).toContainEqual({ kind, ar });
      expect(variants).toContainEqual({ kind: "a", ar, parts: ["x"] });
      expect(variants).toContainEqual({ kind: "a", ar, parts: ["y"] });
      expect(variants).toContainEqual({ kind: "a", ar, shadows: false });
      expect(variants).toContainEqual({
        kind: "a",
        ar,
        parts: ["x", "y"],
        shadows: true,
        colorHex: "#4A90D9",
      });
    }
  });

  it("is free of duplicates", () => {
    const keys = variants.map((v) => JSON.stringify(Object.entries(v).sort()));
    expect(new Set(keys).size).toBe(keys.length);
  });
});

describe("collectKotlinTemplates", () => {
  it("collects Kotlin from every code-generating tool of every vertical package", () => {
    const allTools = Object.entries(VERTICAL_PACKAGES).flatMap(([vertical, module]) =>
      module.TOOL_DEFINITIONS.map((tool) => `${vertical}/${tool.name}`),
    );
    const expected = allTools.filter((tool) => !TOOLS_WITHOUT_KOTLIN.has(tool));
    // A tool listed here that now emits Kotlin, or a new tool that emits none,
    // both mean this list — and the compile coverage — needs a look.
    expect(collection.toolsWithoutKotlin.sort()).toEqual([...TOOLS_WITHOUT_KOTLIN].sort());
    const covered = new Set(collection.templates.map((t) => `${t.vertical}/${t.tool}`));
    expect([...covered].sort()).toEqual(expected.sort());
  });

  it("compiles both the 3D and the AR answer of every tool that has an ar flag", () => {
    for (const [vertical, module] of Object.entries(VERTICAL_PACKAGES)) {
      for (const tool of module.TOOL_DEFINITIONS) {
        if (!("ar" in (tool.inputSchema.properties ?? {}))) continue;
        const modes = new Set(
          collection.templates
            .filter((t) => t.vertical === vertical && t.tool === tool.name)
            .map((t) => t.args.ar),
        );
        expect(modes, `${vertical}/${tool.name}`).toEqual(new Set([false, true]));
      }
    }
  });

  it("gives every answer its own Kotlin package and every file a unique name", () => {
    const files = collection.templates.map((t) => `${t.id}_${t.fileIndex}`);
    expect(new Set(files).size).toBe(files.length);
    for (const template of collection.templates) {
      expect(template.kotlinPackage).toBe(`io.github.sceneview.mcptemplates.${template.id}`);
      expect(template.source).toMatch(new RegExp(`^package ${template.kotlinPackage.replace(/\./g, "\\.")}$`, "m"));
      expect(template.source.match(/^package /gm)).toHaveLength(1);
      expect(template.source).toMatch(/^import io\.github\.sceneview\./m);
    }
  });

  it("keeps whole files, not the first half of a template with a fenced KDoc example", () => {
    // medical-imaging documents its DICOM pipeline with a ```kotlin example in KDoc.
    const imaging = collection.templates.filter((t) => t.tool === "get_medical_imaging");
    expect(imaging.length).toBeGreaterThan(0);
    for (const template of imaging) expect(template.source).toContain("SceneView(");
  });

  it("stays in the range #4425 compiled by hand", () => {
    // #4425's one-off proof compiled 621 variants. Far fewer means variants
    // stopped being enumerated; far more makes the CI compile slow for no gain.
    expect(collection.templates.length).toBeGreaterThan(400);
    expect(collection.templates.length).toBeLessThan(1500);
  });
});
