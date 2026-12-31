import { describe, expect, it } from "vitest";
import { formatGeneratedScene, generateScene } from "./generate-scene.js";
import { LATEST_SCENEVIEW_RELEASE } from "./generated/version.js";

describe("generateScene", () => {
  it("generates a scene with a table and two chairs", () => {
    const result = generateScene("a room with a table and two chairs");
    expect(result.code).toContain("SceneView(");
    expect(result.code).not.toContain("rememberEngine()");
    expect(result.code).toContain("CubeNode("); // table
    expect(result.code).toContain("models/chair.glb"); // chairs are ModelNode
    expect(result.code).not.toContain("scaleToUnits");
    expect(result.elements.length).toBeGreaterThanOrEqual(3); // table + 2 chairs + light + ground
    expect(result.isAR).toBe(false);
  });

  it("generates AR scene when description mentions AR", () => {
    const result = generateScene("AR scene with a chair placed in real world");
    expect(result.code).toContain('AutoPlacementScene("models/chair.glb")');
    expect(result.code).not.toContain("LightManager");
    expect(result.isAR).toBe(true);
    expect(result.dependencies[0]).toContain("arsceneview");
    expect(result.notes.join("\n")).toContain('get_sample("ar-model-viewer")');
  });

  it.each([
    "a red car",
    "a dark garden",
    "a solar system with three planets",
    "a star on a marble floor",
  ])("does not read AR inside another word: %s", (description) => {
    expect(generateScene(description).isAR).toBe(false);
  });

  it("leaves label sizing and camera facing to TextNode", () => {
    const { code } = generateScene("a cube with a text label");
    expect(code).toContain("TextNode(");
    expect(code).not.toMatch(/fontSize|textColor|widthMeters|heightMeters/);
  });

  it("does not read text or a light inside another word", () => {
    const { code } = generateScene("a textured cube with a nice design");
    expect(code).not.toContain("TextNode(");
    expect(generateScene("three planets").code.match(/SphereNode\(/g)).toHaveLength(3);
  });

  it.each(["a chair", "AR with a chair", "AR with two chairs"])(
    "explains authored size when no fit is requested for %s",
    (description) => {
      const { code } = generateScene(description);
      expect(code).toContain("// Use the model's authored size in meters.");
      expect(code).not.toContain("scaleToUnits");
    }
  );

  it("fits AR models to an explicitly requested size", () => {
    const single = generateScene("AR scene with a chair, fit it into 0.3 m").code;
    expect(single).not.toContain("authored size");
    expect(single).toContain(
      'AutoPlacementScene("models/chair.glb", size = PlacementSize.FitInto(0.3f))'
    );
    const group = generateScene("AR scene with two chairs, scaleToUnits = 0.3f").code;
    expect(group).not.toContain("authored size");
    expect(group.match(/scaleToUnits = 0\.3f/g)).toHaveLength(2);
  });

  it("imports LightManager when AR code emits a custom light", () => {
    const code = generateScene("dark AR scene with a chair").code;
    expect(code).toContain("import com.google.android.filament.LightManager\n");
    expect(code).toContain("type = LightManager.Type.POINT");
  });

  it("delegates the single model to automatic placement", () => {
    const { code, notes } = generateScene("AR scene with a chair");
    expect(code).toContain('AutoPlacementScene("models/chair.glb")');
    expect(code).not.toMatch(
      /rememberModel|assetReady|rememberEngine|hitTest|onSingleTapConfirmed/
    );
    expect(notes.join(" ")).toContain("4.88");
  });

  it("imports what the scene uses, and the AR composables in AR scenes only", () => {
    const ar = generateScene("AR scene with a chair").code;
    expect(ar).toContain("import io.github.sceneview.ar.AutoPlacementScene\n");
    expect(ar).not.toContain("import io.github.sceneview.ar.AutoPlacementModel\n");
    expect(ar).not.toContain("import io.github.sceneview.ar.rememberAutoPlacementState\n");

    const scene = generateScene("a red sphere").code;
    expect(scene).toContain("import io.github.sceneview.SceneView\n");
    expect(scene).not.toContain("import io.github.sceneview.rememberEngine\n");
    expect(scene).not.toContain("io.github.sceneview.ar.");
  });

  it("places a group once all its models are loaded", () => {
    const code = generateScene("AR scene with a chair, a tree and a sphere").code;
    expect(code).toContain("chairInstance != null");
    expect(code).toContain("treeInstance != null");
    expect(code).toContain("AutoPlacementNode(placement, placementState) {");
    expect(code).toContain("SphereNode(");
    expect(code).toContain("ModelNode(");
    expect(code).not.toContain("scaleToUnits");
  });

  it("lights a 3D scene without asking for a file", () => {
    // An `.hdr` that is not in the assets throws when the scene opens: the app closes.
    for (const scene of ["a sphere", "outdoor scene with a tree", "a dark room with a table"]) {
      expect(generateScene(scene).code).not.toContain("createHDREnvironment");
    }
    expect(generateScene("a sphere").code).not.toContain("LightNode");
  });

  it("gives a scene one sun at most", () => {
    const sunny = generateScene("outdoor scene with a tree").code;
    expect(sunny).toContain("mainLightNode = rememberMainLightNode(engine) {");
    expect(sunny).not.toContain("LightManager.Type.SUN");

    const dark = generateScene("a dark room with a table").code;
    expect(dark).toContain("mainLightNode = null");
  });

  it("generates geometry nodes for basic shapes", () => {
    const result = generateScene("a red sphere and a cube");
    expect(result.code).toContain("SphereNode(");
    expect(result.code).toContain("CubeNode(");
  });

  it("adds ground plane for 3D scenes", () => {
    const result = generateScene("a chair");
    expect(result.code).toContain("PlaneNode(");
  });

  it("keeps explicitly requested floors in 3D scenes", () => {
    const { elements } = generateScene("a 3D scene with two floors");
    expect(elements.filter((element) => element.nodeType === "PlaneNode")).toHaveLength(2);
  });

  it("does not add ground plane for AR scenes", () => {
    const result = generateScene("AR with a chair");
    expect(result.code).not.toContain("PlaneNode(");
  });

  it.each(["floor", "ground", "plane"])("uses the real %s for AR placement", (surface) => {
    const result = generateScene(`AR with a chair on the ${surface}`);
    expect(result.code).toContain('AutoPlacementScene("models/chair.glb")');
    expect(result.code).not.toContain("PlaneNode(");
    expect(result.elements.map((element) => element.nodeType)).toEqual(["ModelNode"]);
  });

  it("keeps explicit objects when placing a group on an AR plane", () => {
    const { code } = generateScene("AR with an airplane and a cube on the ground");
    expect(code).toContain("AutoPlacementNode(placement, placementState)");
    expect(code).toContain("models/airplane.glb");
    expect(code).toContain("CubeNode(");
    expect(code).not.toContain("PlaneNode(");
  });

  it("handles multiple instances of same object", () => {
    const result = generateScene("three spheres");
    const sphereElements = result.elements.filter((e) => e.nodeType === "SphereNode");
    expect(sphereElements.length).toBe(3);
  });

  it("includes model notes when GLB models are referenced", () => {
    const result = generateScene("a car and a tree");
    expect(result.notes.some((n) => n.includes("GLB"))).toBe(true);
  });

  it("handles empty/minimal descriptions", () => {
    const result = generateScene("a scene");
    expect(result.elements.map((element) => element.comment)).toEqual(["Ground plane"]);
    expect(result.code).toContain("SceneView(");
    expect(result.notes.join()).toContain("matches no known object");
  });

  it("uses dim lighting for dark scenes", () => {
    const result = generateScene("a dark room with a table");
    expect(result.code).toContain("POINT");
    expect(result.code).toContain("50_000f");
  });
});

describe("formatGeneratedScene", () => {
  it("includes dependency block", () => {
    const result = generateScene("a sphere");
    const formatted = formatGeneratedScene(result);
    expect(formatted).toContain("```kotlin");
    expect(formatted).toContain("implementation(");
  });

  it("includes code block", () => {
    const result = generateScene("a cube");
    const formatted = formatGeneratedScene(result);
    expect(formatted).toContain("@Composable");
    expect(formatted).toContain("GeneratedScene");
  });

  it("shows AR mode for AR scenes", () => {
    const result = generateScene("AR with a robot");
    const formatted = formatGeneratedScene(result);
    expect(formatted).toContain("AR (AutoPlacementScene)");
  });

  it("shows 3D mode for regular scenes", () => {
    const result = generateScene("a table");
    const formatted = formatGeneratedScene(result);
    expect(formatted).toContain("3D (SceneView)");
  });
});

// #3054 — see samples.test.ts. The dependency line handed to the caller was a
// double-quoted `"io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}"`,
// i.e. an un-resolvable Gradle coordinate in every generated scene.
describe("version interpolation (#3054)", () => {
  it("emits a real Maven coordinate for 3D and for AR", () => {
    const scene = generateScene("a table");
    expect(scene.dependencies).toContain(
      `io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}`
    );
    expect(formatGeneratedScene(scene)).not.toContain("LATEST_SCENEVIEW_RELEASE");

    const arScene = generateScene("AR scene with a chair placed in real world");
    expect(arScene.dependencies).toContain(
      `io.github.sceneview:arsceneview:${LATEST_SCENEVIEW_RELEASE}`
    );
    expect(formatGeneratedScene(arScene)).not.toContain("LATEST_SCENEVIEW_RELEASE");
  });

  it("gives each model node its own instance", () => {
    const two = generateScene("two chairs");
    expect(two.code.split('ModelNode("models/chair.glb"')).toHaveLength(3);
    expect(two.code).not.toContain("rememberModel");
    expect(two.notes.join(" ")).toContain("4.88");
    const { code } = generateScene("AR with two chairs");
    const instances = [...code.matchAll(/val (\w+) = rememberModelInstance/g)].map(
      ([, name]) => name
    );
    expect(instances).toEqual(["chair1Instance", "chair2Instance"]);
    for (const name of instances) expect(code.split(`${name}?.let`)).toHaveLength(2);
  });

  it("lays the ground flat: a quad in x and y would stand upright", () => {
    expect(generateScene("a chair").code).toContain("size = Size(x = 10.0f, z = 10.0f)");
  });

  it("puts the shapes on the table, side by side", () => {
    const { code } = generateScene("a cube and a sphere on a table");
    expect(code).toContain("size = Size(1.2f, 0.05f, 0.7f)");
    expect(code).toContain("position = Position(-0.3f, 1.025f, 0f)");
    expect(code).toContain("position = Position(0.3f, 1.025f, 0f)");
  });

  it("passes each color directly to its shape", () => {
    const { code } = generateScene("a bottle on a desk");
    const colors = [...code.matchAll(/color = ([^,\n]+)/g)].map(([, color]) => color);
    expect(new Set(colors).size).toBeGreaterThan(1);
    expect(code).not.toContain("materialLoader");
  });

  it("spins the shapes, not the furniture under them", () => {
    const { code } = generateScene("two spinning cubes on a desk");
    expect(code.match(/rotation = Rotation\(y = rotationAngle\)/g)).toHaveLength(2);
    expect(generateScene("a spinning desk").code).not.toContain("rotationAngle");
  });

  it("counts through an adjective and an -es plural", () => {
    const count = (description: string, comment: string) =>
      generateScene(description).code.split(`// ${comment}\n`).length - 1;
    expect(count("three red cubes", "Box")).toBe(3);
    expect(count("3 small boxes", "Box")).toBe(3);
    expect(count("a 2 m cube", "Box")).toBe(1);
    expect(count("a 3 meter table", "Table top")).toBe(1);
    expect(count("two chairs and a table", "Table top")).toBe(1);
    expect(count("two chairs near a table", "Table top")).toBe(1);
  });

  it("uses the angle it animates", () => {
    expect(generateScene("a spinning cube").code).toContain(
      "rotation = Rotation(y = rotationAngle)"
    );
    expect(generateScene("a spinning chair").code).not.toContain("rotationAngle");
  });

  it("gives the shapes the number, the color and the motion asked for, in AR too", () => {
    const { code, elements, notes, isAR } = generateScene("3 blue spinning cubes in AR");
    expect(isAR).toBe(true);
    expect(elements.filter((each) => each.nodeType === "CubeNode")).toHaveLength(3);
    expect(code.match(/color = Color\.Blue/g)).toHaveLength(3);
    expect(code).not.toContain("Color.Red");
    expect(code.match(/rotation = Rotation\(y = rotationAngle\)/g)).toHaveLength(3);
    expect(notes.join(" ")).toContain("rotationAngle");
  });

  it("takes the color of each object, and no color from another one", () => {
    const { code } = generateScene("a red sofa and two shiny green balls");
    expect(code).toContain("color = Color.Red");
    expect(code).toContain("color = Color.Green");
    expect(generateScene("a cube that is yellow").code).toContain("Color.Yellow");
    expect(generateScene("3 chairs around a red cube").elements).toHaveLength(5);
  });

  it("does not announce a motion that the code does not have", () => {
    expect(generateScene("a spinning desk").notes.join(" ")).not.toMatch(/spin|animat/i);
  });
});

describe("an object drawn as a shape that stands for it", () => {
  it("is named in the notes, with where to find the real one", () => {
    const { notes } = generateScene("AR scene with a sofa in the room");
    const note = notes.find((each) => each.includes("plain shape"));
    expect(note).toContain("stands in for sofa.");
    expect(note).toContain('search_models("sofa")');
  });

  it("is not said of a shape, nor of a model to load", () => {
    for (const description of ["two cubes and a sphere on a floor", "a chair near a wall"]) {
      const { notes } = generateScene(description);
      expect(notes.filter((each) => each.includes("plain shape"))).toEqual([]);
    }
  });
});
