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

  it("imports the preset and its providers from the Android package", () => {
    const code = withKotlinImports(
      block(
        "@OptIn(ExperimentalSceneViewApi::class)",
        "@Composable",
        "fun Screen() {",
        "    CompositionLocalProvider(LocalRenderQuality provides RenderQuality.Adaptive,",
        "        LocalAdaptiveSavings provides AdaptiveSavings(resolutionScale = 0.5f)) { SceneView { } }",
        "}"
      )
    );
    expect(code).toContain("import androidx.compose.runtime.CompositionLocalProvider");
    for (const name of [
      "RenderQuality",
      "LocalRenderQuality",
      "AdaptiveSavings",
      "LocalAdaptiveSavings",
    ]) {
      expect(code).toContain(`import io.github.sceneview.${name}`);
    }
  });

  it("imports a thumbnail but leaves the debug overlay on the scene scope", () => {
    const code = withKotlinImports(
      block(
        "@Composable",
        "fun Screen() {",
        '    ModelThumbnail("models/chair.glb", "Chair")',
        "    SceneView { DebugOverlay { stats: DebugStats -> Text(stats.fps.toString()) } }",
        "}"
      )
    );
    expect(code).toContain("import io.github.sceneview.snapshot.ModelThumbnail");
    expect(code).toContain("import io.github.sceneview.utils.DebugStats");
    expect(code).not.toMatch(/import .*DebugOverlay/);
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

  it("adds nothing that a wildcard brings, nor the anchor extension to a tap that has it", () => {
    const own = block(
      "import androidx.compose.runtime.*",
      "import com.google.ar.core.Anchor",
      "import io.github.sceneview.ar.ARSceneView",
      "",
      "@Composable",
      "fun Place() {",
      "    var anchor by remember { mutableStateOf<Anchor?>(null) }",
      "    ARSceneView(onTap = { hit -> hit.createAnchorOrNull()?.let { anchor = it } }) { }",
      "}"
    );
    expect(withKotlinImports(own)).toBe(own);
    const planeTap = own.replace("onTap = { hit ->", "onPlaneTap = { hit, _ ->");
    expect(withKotlinImports(planeTap)).toContain(
      "import io.github.sceneview.ar.arcore.createAnchorOrNull"
    );
  });

  it("leaves a finished file and an excerpt alone", () => {
    const file = block("package com.example", "", "@Composable", "fun Screen() { SceneView { } }");
    const excerpt = block("SceneView { }");
    expect(withKotlinImports(file + excerpt)).toBe(file + excerpt);
  });
});
