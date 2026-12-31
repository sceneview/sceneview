import { describe, expect, it } from "vitest";
import {
  argumentVariants,
  collectKotlinTemplates,
  extractKotlinFiles,
  withPackage,
} from "./kotlin-templates.js";
import { TOOL_DEFINITIONS } from "../rerun/src/tools.js";

// These tests guard the extractor that feeds the `MCP templates compile` workflow. If it
// silently returned nothing, or cut files short, the compile step would go green on an
// empty or truncated source set.

const collection = await collectKotlinTemplates();

/** Tools whose answers carry no Android Kotlin at all: Python, HTML, prose. */
const TOOLS_WITHOUT_KOTLIN = ["embed_web_viewer", "explain_concept", "generate_python_sidecar"];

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
      host: { type: "string" },
    },
    required: ["kind"],
  };
  const variants = argumentVariants(schema);

  it("covers every enum value, array item and boolean", () => {
    for (const kind of ["a", "b"]) expect(variants).toContainEqual({ kind });
    expect(variants).toContainEqual({ kind: "a", parts: ["x"] });
    expect(variants).toContainEqual({ kind: "a", parts: ["y"] });
    expect(variants).toContainEqual({ kind: "a", shadows: false });
    expect(variants).toContainEqual({
      kind: "a",
      parts: ["x", "y"],
      shadows: true,
      host: "192.168.1.10",
    });
  });

  it("is free of duplicates", () => {
    const keys = variants.map((v) => JSON.stringify(Object.entries(v).sort()));
    expect(new Set(keys).size).toBe(keys.length);
  });
});

describe("collectKotlinTemplates", () => {
  it("collects Kotlin from every code-generating tool", () => {
    // A tool listed above that now emits Kotlin, or a new tool that emits none,
    // both mean that list, and the compile coverage, needs a look.
    expect(collection.toolsWithoutKotlin.sort()).toEqual(TOOLS_WITHOUT_KOTLIN);
    expect([...new Set(collection.templates.map((t) => t.tool))].sort()).toEqual(
      TOOL_DEFINITIONS.map((tool) => tool.name)
        .filter((name) => !TOOLS_WITHOUT_KOTLIN.includes(name))
        .sort(),
    );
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
});
