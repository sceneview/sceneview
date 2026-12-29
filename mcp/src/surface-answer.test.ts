import { describe, expect, it } from "vitest";
import { API_SURFACE } from "./generated/api-surface.js";
import { packageAnswer, surfaceIndex, withoutOlderOverloads } from "./surface-answer.js";
import { choiceForms, choicesOf, packageNames, publicNames } from "./symbols.js";
import { dispatchTool } from "./tools/index.js";

describe("surfaceIndex", () => {
  // Codex cuts a tool answer at 10,000 tokens, Claude Code at 50,000 characters, and a signature
  // holds about three characters per token.
  it("fits in what the clients keep of an answer", () => {
    expect(surfaceIndex().length).toBeLessThan(27_000);
  });

  it("names everything public", () => {
    const words = new Set(surfaceIndex().match(/\w+/g));
    const missing = publicNames().flatMap(([, names]) => names.filter((name) => !words.has(name)));
    expect(missing).toEqual([]);
    for (const name of ["ModelNode", "AnchorNode", "CubeNode"]) expect(words.has(name)).toBe(true);
  });

  it("places annotations inside a model and keeps them out of the scene root", async () => {
    const index = surfaceIndex();
    expect(index).toMatch(/Inside ModelNode .*Hotspot/);
    expect(index).not.toMatch(/Scene block, no import: .*Hotspot/);
    const answer = await dispatchTool("get_api_surface", { name: "Hotspot" });
    expect(answer.content[0].text).toContain("ModelScope");
    expect(answer.content[0].text).toMatch(/fun Hotspot\(\s*position:\s*Position/);
  });

  it("holds the signatures a first screen needs, 3D and AR", () => {
    for (const declaration of [
      "@Composable fun SceneView(",
      "@Composable fun ModelNode(",
      "@Composable fun rememberModelInstance(",
      "@Composable fun ARSceneView(",
      "@Composable fun AnchorNode(",
      "@Composable fun AutoPlacementScene(",
    ]) {
      expect(surfaceIndex()).toContain(declaration);
    }
  });
});

describe("withoutOlderOverloads", () => {
  it("keeps one ARSceneView, with all its parameters", async () => {
    const { content } = await dispatchTool("get_api_surface", { name: "ARSceneView" });
    expect(content[0].text.match(/fun ARSceneView\(/g)).toHaveLength(1);
    expect(content[0].text).toContain("planeDepthOcclusion");
  });

  it("keeps the overloads that differ", async () => {
    const text = async (name: string) =>
      (await dispatchTool("get_api_surface", { name })).content[0].text;
    // `unit` has no default: the shorter one is not the same call.
    expect(
      (await text("rememberModelInstance")).match(/fun rememberModelInstance\(/g)
    ).toHaveLength(3);
    expect((await text("AutoPlacementModel")).match(/\.AutoPlacementModel\(/g)).toHaveLength(2);
  });

  it("reads commas and defaults inside types", () => {
    const older = "fun f(a:Map<String,Int>,b:()->Unit={ g(1,2) })";
    const newer = "fun f(a:Map<String,Int>,b:()->Unit={ g(1,2) },c:Int=0)";
    const required = "fun f(a:Map<String,Int>,b:()->Unit={ g(1,2) },c:Int)";
    expect(withoutOlderOverloads(`${older}\n${newer}`)).toBe(newer);
    expect(withoutOlderOverloads(`${older}\n${required}`)).toBe(`${older}\n${required}`);
  });
});

describe("choices", () => {
  it("shows each file signature and the failure payload alongside the release snapshot", async () => {
    const text = async (name: string) =>
      (await dispatchTool("get_api_surface", { name })).content[0].text;
    expect(await text("ModelNode")).toMatch(
      /fun ModelNode\(fileLocation:String,.*animationName:.*onPartTap:.*apply:.*onState:.*content:/
    );
    expect(await text("SplatNode")).toContain("SplatNode(fileLocation:String");
    expect((await text("ModelNode")).match(/fun ModelNode\(.*content:.*ModelScope/g)).toHaveLength(
      2
    );
    expect(await text("SplatNode")).toContain("SplatNode(cloud, centerOrigin = Position(0f))");
    expect(await text("ModelNode")).toContain("is AssetLoadState.Failed");
    expect(await text("AutoPlacementScene")).toContain("Automatic sizing (null)");
    expect(await text("AutoPlacementScene")).toMatch(
      /fun AutoPlacementScene\(fileLocation:String,.*onState:.*content:.*ModelScope/
    );
    expect(await text("AssetLoadState")).toContain("class Failed(val error:Throwable)");
    expect(choiceForms("AssetLoadState").sort()).toEqual([
      "AssetLoadState.Available",
      "AssetLoadState.Failed(error:Throwable)",
      "AssetLoadState.Loading",
    ]);
  });

  it("lists what an enum or a sealed type offers", () => {
    expect(choicesOf("SurfaceType")).toEqual(["Surface", "TextureSurface"]);
    expect(choicesOf("PlacementSize").sort()).toEqual(["FitInto", "RealWorld"]);
    expect(choicesOf("ModelNode")).toEqual([]);
  });

  it("shows which ones to call", () => {
    expect(choiceForms("PlacementSize").sort()).toEqual([
      "PlacementSize.FitInto(meters:Float)",
      "PlacementSize.RealWorld",
    ]);
    expect(choiceForms("FrameRatePolicy")).toContain(
      "FrameRatePolicy.Continuous(maxFps:Int?=null)"
    );
    expect(choiceForms("ARSessionFailure")).toContain("ARSessionFailure.ApkTooOld(…)");
  });

  it("adds them to the declaration that takes them", async () => {
    const { content } = await dispatchTool("get_api_surface", { name: "SceneView" });
    expect(content[0].text).toContain(
      "// SurfaceType: SurfaceType.Surface, SurfaceType.TextureSurface"
    );
  });
});

describe("packageAnswer", () => {
  it("answers for every package, in the size of an answer", () => {
    for (const pkg of packageNames()) {
      const text = packageAnswer(pkg);
      expect(text, pkg).toContain(`package ${pkg}`);
      expect((text ?? "").length, pkg).toBeLessThan(32_000);
    }
  });

  it("holds the packages that the snapshot leaves out", () => {
    expect(API_SURFACE).not.toContain("package io.github.sceneview.material");
    expect(packageAnswer("io.github.sceneview.material")).toContain(
      "fun MaterialInstance.setBaseColorFactor(value:Color)"
    );
    expect(packageAnswer("import io.github.sceneview.material.*")).toContain("setRoughnessFactor");
  });
});
