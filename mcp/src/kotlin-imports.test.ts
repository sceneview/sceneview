import { describe, expect, it } from "vitest";
import { withKotlinImports } from "./kotlin-imports.js";

const block = (...lines: string[]) => ["```kotlin", ...lines, "```", ""].join("\n");

describe("withKotlinImports", () => {
  it("adds what a block with a few imports still lacks", () => {
    expect(
      withKotlinImports(
        block(
          "import android.util.Log",
          "",
          "@Composable",
          "fun Screen() {",
          "    SceneView { }",
          "}"
        )
      )
    ).toBe(
      block(
        "import android.util.Log",
        "import androidx.compose.runtime.Composable",
        "import io.github.sceneview.SceneView",
        "",
        "@Composable",
        "fun Screen() {",
        "    SceneView { }",
        "}"
      )
    );
  });

  it("keeps the block's own choice for a name", () => {
    const own = block(
      "import android.graphics.Color // not the one of Compose",
      "import androidx.compose.runtime.Composable",
      "",
      "@Composable",
      "fun Tint(color: Color) { }"
    );
    expect(withKotlinImports(own)).toBe(own);
  });

  it("leaves a finished file and an excerpt alone", () => {
    const file = block("package com.example", "", "@Composable", "fun Screen() { SceneView { } }");
    const excerpt = block("SceneView { }");
    expect(withKotlinImports(file + excerpt)).toBe(file + excerpt);
  });
});
