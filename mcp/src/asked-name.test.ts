/** Every way an assistant writes a name must reach the declaration it means. */
import { describe, expect, it } from "vitest";
import { formerName, memberAnswer, otherLibrary, readNames } from "./asked-name.js";
import { API_SURFACE } from "./generated/api-surface.js";
import { importsOf, isScopeMember, knownTypeNames } from "./symbols.js";
import { dispatchTool } from "./tools/index.js";

const ask = async (name: string) => {
  const { content, isError } = await dispatchTool("get_api_surface", { name });
  return { text: content[0].text, isError };
};

describe("readNames", () => {
  it.each([
    "ModelNode",
    "`ModelNode`",
    "ModelNode()",
    "ModelNode(modelInstance = instance)",
    "modelnode",
    "Model Node",
    "ModelNode class",
    "signature of ModelNode",
    "SceneScope.ModelNode",
    "ModelNodeImpl",
    "ModelNode(",
    "ModelNode(modelInstance = f(x), ",
    "what is ModelNode?",
  ])("reads %s as ModelNode", (text) => {
    expect(readNames(text)).toEqual([{ name: "ModelNode" }]);
  });

  it("keeps the package of a full path, short or not", () => {
    const expected = [{ name: "ModelNode", pkg: "io.github.sceneview.node" }];
    expect(readNames("io.github.sceneview.node.ModelNode")).toEqual(expected);
    expect(readNames("import io.github.sceneview.node.ModelNode")).toEqual(expected);
    expect(readNames("node.ModelNode")).toEqual(expected);
    // Two packages end with `.node`: the one that declares the name.
    expect(readNames("node.AnchorNode")).toEqual([
      { name: "AnchorNode", pkg: "io.github.sceneview.ar.node" },
    ]);
  });

  it("reads several names, once each", () => {
    expect(readNames("ModelNode, AnchorNode; `rememberEngine()`, ModelNode")).toEqual([
      { name: "ModelNode" },
      { name: "AnchorNode" },
      { name: "rememberEngine" },
    ]);
  });

  it("tells a member from a name", () => {
    expect(readNames("ModelNode.playAnimation()")).toEqual([
      { owner: "ModelNode", name: "playAnimation" },
    ]);
    expect(readNames("Config.DepthMode")).toEqual([{ owner: "Config", name: "DepthMode" }]);
  });

  it("returns a topic or an invented name as written", () => {
    expect(readNames("record")).toEqual([{ name: "record" }]);
    expect(readNames("light")).toEqual([{ name: "light" }]);
    expect(readNames("ModellNode")).toEqual([{ name: "ModellNode" }]);
  });
});

describe("types of the other libraries", () => {
  it.each([
    ["Anchor", "com.google.ar.core.Anchor"],
    ["Frame", "com.google.ar.core.Frame"],
    ["Plane", "com.google.ar.core.Plane"],
    ["HitResult", "com.google.ar.core.HitResult"],
    ["Material", "com.google.android.filament.Material"],
    ["Quaternion", "dev.romainguy.kotlin.math.Quaternion"],
  ])("%s comes with the import that compiles, before any homonym", async (name, fqn) => {
    const { text, isError } = await ask(name);
    expect(isError).toBeFalsy();
    expect(/^import (\S+)/m.exec(text)?.[1]).toBe(fqn);
  });

  it("names both cameras", async () => {
    const { text } = await ask("Camera");
    expect(text).toContain("import com.google.ar.core.Camera // ARCore");
    expect(text).toContain("import com.google.android.filament.Camera // Filament");
  });

  // An assistant imported the collision `Quaternion` that this tool gave it, and did not compile.
  it("says that the collision Quaternion is another type, and still serves it by its full name", async () => {
    expect((await ask("Quaternion")).text).toContain(
      "a different type of that name: io.github.sceneview.collision.Quaternion"
    );
    const own = await ask("io.github.sceneview.collision.Quaternion");
    expect(own.text).toContain("fun lookRotation(");
  });

  it("adds what SceneView declares on the type", async () => {
    expect((await ask("Anchor")).text).toContain("fun HitResult.createAnchorOrNull():Anchor?");
    expect((await ask("Frame")).text).toContain("fun Frame.getUpdatedPlanes()");
  });

  it("leaves the names of SceneView alone", () => {
    for (const name of ["Position", "Color", "ModelInstance", "Node", "SceneView", "ModelNode"]) {
      expect(otherLibrary(name), name).toBeUndefined();
    }
  });

  it("covers what the signatures import", () => {
    const imported = [...API_SURFACE.matchAll(/^import (com\.google\.ar\.core\.([A-Z]\w*))$/gm)];
    expect(imported.length).toBeGreaterThan(10);
    for (const [, fqn, name] of imported) expect(otherLibrary(name), name).toContain(fqn);
  });
});

describe("names of the older APIs", () => {
  it.each([
    "ArFragment",
    "ArModelNode",
    "ArNode",
    "ModelRenderable",
    "PlacementNode",
    "TransformableNode",
    "ViewRenderable",
    "loadModelGlbAsync",
  ])("%s comes with what replaces it", async (name) => {
    const { text, isError } = await ask(name);
    expect(isError).toBeFalsy();
    expect(text).toContain("does not compile on 4.x");
    expect(text).toContain("// Now: ");
    // What it recommends exists.
    const known = knownTypeNames();
    for (const [, called] of text.matchAll(/\b([A-Z]\w*(?:Node|View|Scene|Model))\b(?=\(| \{)/g)) {
      expect(known.has(called), called).toBe(true);
    }
    for (const [, helper] of text.matchAll(/\b(remember\w+)\(/g)) {
      expect(importsOf(helper).length, helper).toBeGreaterThan(0);
    }
  });

  it("does not call a current name old", () => {
    for (const name of [...knownTypeNames()].filter(isScopeMember)) {
      expect(formerName(name), name).toBeUndefined();
    }
  });
});

describe("members", () => {
  it("answers a member with its class, inherited or not", () => {
    expect(memberAnswer({ owner: "ModelNode", name: "playAnimation" })).toContain(
      "class ModelNode {\n  fun playAnimation(animationIndex:Int,"
    );
    expect(memberAnswer({ owner: "ModelNode", name: "requestRender" })).toContain(
      "class Node {\n  fun requestRender()"
    );
  });

  it("says that a member does not exist, and lists those that do", () => {
    const answer = memberAnswer({ owner: "ModelNode", name: "playAnimations" });
    expect(answer).toContain("ModelNode has no `playAnimations`. Did you mean `playAnimation`");
    expect(answer).toContain("fun stopAnimation(");
  });

  it("answers a class of the compact surface with its members", async () => {
    // Both used to be one empty line: `class AutoPlacementState`.
    expect((await ask("AutoPlacementState")).text).toContain("fun resetPlacement(");
    expect((await ask("AutoPlacementResult")).text).toContain("val planeOrNull:Plane?");
    const { text } = await ask("ModelNode");
    expect(text).toContain("@Composable fun ModelNode(modelInstance:ModelInstance,");
    expect(text).toContain("  fun playAnimation(animationName:String,");
    expect(text).toMatch(/^\/\/ From Node: .*\bisEditable\b.*\brequestRender\b/m);
  });

  it("shows no deprecated or internal member", async () => {
    for (const name of ["Node", "ModelNode", "AnchorNode", "AutoPlacementState"]) {
      expect((await ask(name)).text, name).not.toMatch(/@Deprecated|@RestrictTo/);
    }
  });
});

it("never says that a public name does not exist when it comes with its package", async () => {
  const wrong: string[] = [];
  for (const type of knownTypeNames()) {
    for (const fqn of importsOf(type)) if ((await ask(fqn)).isError) wrong.push(fqn);
  }
  expect(wrong).toEqual([]);
}, 60_000);

describe("callback and instance lookups", () => {
  it.each([
    ["onTap", "hit.node?.name to hit.worldPosition"],
    ["ARSceneView.onTap", "hit.createAnchorOrNull()"],
    ["ARSceneView.onPlaneTap", "Plane.Type.HORIZONTAL_UPWARD_FACING"],
    ["ARSceneView.onTapOnPlane", "ARSceneView(onPlaneTap = { hit, plane ->"],
    ["ARSceneView.planeDetection", "planeFindingMode = Config.PlaneFindingMode.HORIZONTAL"],
    ["ModelInstance.variantCount", "instance.materialVariantNames.size"],
    ["ModelInstance.getVariantName", "instance.materialVariantNames[index]"],
    ["ModelInstance.applyVariant", "instance.applyMaterialVariant(index)"],
    ["ModelNode.apply", "apply = { isScaleEditable = false }"],
  ])("answers %s with a call", async (name, example) => {
    const { text, isError } = await ask(name);
    expect(isError).toBeFalsy();
    expect(text).toContain(example);
  });
});
