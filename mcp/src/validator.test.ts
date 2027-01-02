import { readdirSync, readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { SYMBOLS } from "./generated/symbols.js";
import { LATEST_SCENEVIEW_RELEASE } from "./generated/version.js";
import { closingBracket, splitArguments } from "./kotlin-scan.js";
import { SAMPLES } from "./samples.js";
import { formatValidationReport, validateCode } from "./validator.js";

// ─── Helpers ─────────────────────────────────────────────────────────────────

function ruleIds(code: string) {
  return validateCode(code).map((i) => i.rule);
}

function hasRule(code: string, rule: string) {
  return ruleIds(code).includes(rule);
}

// ─── setup/outdated-sceneview-version ─────────────────────────────────────

describe("setup/outdated-sceneview-version", () => {
  const RULE = "setup/outdated-sceneview-version";

  it("fires for a Kotlin DSL arsceneview 0.x dependency", () => {
    const code = `dependencies {\n  implementation("io.github.sceneview:arsceneview:0.10.0")\n}`;
    const issues = validateCode(code).filter((issue) => issue.rule === RULE);

    expect(issues).toHaveLength(1);
    expect(issues[0].severity).toBe("error");
    expect(issues[0].line).toBe(2);
    expect(issues[0].message).toContain("0.10.0");
    expect(issues[0].message).toContain(LATEST_SCENEVIEW_RELEASE);
  });

  it("fires for a Groovy sceneview 2.x dependency", () => {
    const code = `implementation 'io.github.sceneview:sceneview:2.2.1'`;
    expect(validateCode(code).filter((issue) => issue.rule === RULE)).toHaveLength(1);
  });

  it("fires for a sceneview-compose 3.x dependency", () => {
    const code = `implementation("io.github.sceneview:sceneview-compose:3.6.0")`;
    expect(validateCode(code).filter((issue) => issue.rule === RULE)).toHaveLength(1);
  });

  it("fires for a literal SceneView version catalog entry", () => {
    const code = `
[versions]
sceneview = "2.3.0"

[libraries]
sceneview = { module = "io.github.sceneview:sceneview", version.ref = "sceneview" }
`;
    const issues = validateCode(code).filter((issue) => issue.rule === RULE);
    expect(issues).toHaveLength(1);
    expect(issues[0].line).toBe(3);
    expect(issues[0].message).toContain("2.3.0");
  });

  it("resolves a catalog version.ref whose key does not name SceneView", () => {
    const code = `
[versions]
sv = "0.10.0"

[libraries]
ar = { module = "io.github.sceneview:arsceneview", version.ref = "sv" }
`;
    const issues = validateCode(code).filter((issue) => issue.rule === RULE);
    expect(issues).toHaveLength(1);
    expect(issues[0].line).toBe(3);
    expect(issues[0].message).toContain("io.github.sceneview:arsceneview:0.10.0");
  });

  it("fires for an inline catalog version, in module or group/name form", () => {
    const code = `
[libraries]
a = { module = "io.github.sceneview:sceneview", version = "2.2.1" }
b = { group = "io.github.sceneview", name = "sceneview-compose", version = "3.6.0" }
`;
    const issues = validateCode(code).filter((issue) => issue.rule === RULE);
    expect(issues.map((issue) => issue.line)).toEqual([3, 4]);
    expect(issues[1].message).toContain("sceneview-compose:3.6.0");
  });

  it("does NOT fire for a [versions] key that only mentions sceneview", () => {
    const code = `
[versions]
sceneviewSamplesPlugin = "1.2.0"

[libraries]
sceneview = { module = "io.github.sceneview:sceneview", version = "${LATEST_SCENEVIEW_RELEASE}" }
`;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("names the 4.18.0 fallback for AGP 8 toolchains", () => {
    const code = `implementation("io.github.sceneview:sceneview:2.2.1")`;
    const [issue] = validateCode(code).filter((i) => i.rule === RULE);
    expect(issue.message).toContain("io.github.sceneview:sceneview:4.18.0");
  });

  it("offers the free 16 KB upgrade to an app on 2.0.1 to 2.2.1, and accepts it", () => {
    const at = (coordinate: string) => {
      const issue = validateCode(`implementation("io.github.sceneview:${coordinate}")`)[0];
      return `${issue.severity} ${issue.message}`;
    };
    for (const version of ["2.0.1", "2.1.1", "2.2.1"]) {
      expect(at(`arsceneview:${version}`)).toMatch(
        /^error .*`io.github.sceneview:arsceneview:2.3.5`/
      );
    }
    for (const version of ["1.2.0", "2.0.0", "2.3.0", "3.6.0"]) {
      expect(at(`sceneview:${version}`)).toMatch(/^error /);
      expect(at(`sceneview:${version}`)).not.toContain("2.3.5");
    }
    expect(at("sceneview:2.3.5")).toMatch(/^info .*existing 2\.x app/);
    expect(at("sceneview:2.3.5")).not.toContain("Change it to");
    expect(at("sceneview:2.3.4")).toMatch(
      /^info .*existing 2\.x app.*Change it to `io.github.sceneview:sceneview:2\.3\.5`/
    );
  });

  it("only informs about an older 4.x, and says nothing of the latest", () => {
    const at = (version: string) =>
      validateCode(`implementation("io.github.sceneview:sceneview:${version}")`).map(
        ({ severity, message }) => `${severity} ${message}`
      );
    expect(at("4.0.0")).toEqual([expect.stringMatching(/^info .*4\.0\.0.* is older than/)]);
    expect(at(LATEST_SCENEVIEW_RELEASE)).toEqual([]);
    expect(at("5.0.0")).toEqual([]);
  });

  it("does NOT fire for interpolated or dynamic versions", () => {
    const code = `
implementation("io.github.sceneview:sceneview:$sceneviewVersion")
implementation("io.github.sceneview:arsceneview:\${sceneviewVersion}")
implementation("io.github.sceneview:sceneview:+")
implementation("io.github.sceneview:sceneview:latest.release")
`;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does NOT fire for Sceneform coordinates", () => {
    const code = `
implementation("com.google.ar.sceneform:core:1.17.1")
implementation("com.gorisse.thomas.sceneform:sceneform:1.23.0")
`;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

// ─── setup/sceneview-compose-android-api ────────────────────────────────────

describe("setup/sceneview-compose-android-api", () => {
  const RULE = "setup/sceneview-compose-android-api";

  it("fires when sceneview-compose is pinned with the Android API", () => {
    const code = `
      implementation("io.github.sceneview:sceneview-compose:4.72.0")
      import io.github.sceneview.SceneView
      import io.github.sceneview.rememberEngine

      val engine = rememberEngine()
      SceneView(engine = engine) { ModelNode(modelInstance = instance) }
    `;
    const issues = validateCode(code).filter((issue) => issue.rule === RULE);
    expect(issues).toHaveLength(1);
    expect(issues[0].severity).toBe("error");
    expect(issues[0].message).toContain("`io.github.sceneview:sceneview`");
  });

  it("does NOT fire for sceneview-compose code using only the façade API", () => {
    const code = `
      implementation("io.github.sceneview:sceneview-compose:4.72.0")
      import io.github.sceneview.compose.ModelSource
      import io.github.sceneview.compose.SceneViewer

      SceneViewer(model = ModelSource.Asset("models/chair.glb"))
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does NOT fire when a KMP module also declares the Android artifact", () => {
    const code = `
      commonMain.dependencies { implementation("io.github.sceneview:sceneview-compose:4.72.0") }
      androidMain.dependencies { implementation("io.github.sceneview:arsceneview:4.72.0") }
      import io.github.sceneview.ar.ARSceneView

      ARSceneView(engine = engine) { }
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does NOT fire on a local Scene type or a SceneView mention in a comment or string", () => {
    const code = `
      implementation("io.github.sceneview:sceneview-compose:4.72.0")
      import io.github.sceneview.compose.SceneViewer
      // Unlike the Android SceneView { } composable, the façade has its own API.
      class Scene(val title: String)
      val label = "SceneView"
      val scene = Scene("Shop")
      SceneViewer(model = ModelSource.Asset("models/chair.glb"))
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("names arsceneview when the code is AR", () => {
    const code = `
      implementation("io.github.sceneview:sceneview-compose:4.72.0")
      ARSceneView(engine = rememberEngine()) { }
    `;
    const issues = validateCode(code).filter((issue) => issue.rule === RULE);
    expect(issues).toHaveLength(1);
    expect(issues[0].message).toContain("`io.github.sceneview:arsceneview`");
  });

  it("does NOT fire when the Android API uses the sceneview artifact", () => {
    const code = `
      implementation("io.github.sceneview:sceneview:4.72.0")
      import io.github.sceneview.SceneView
      import io.github.sceneview.rememberEngine

      SceneView(engine = rememberEngine()) { ModelNode(modelInstance = instance) }
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

// ─── threading/filament-off-main-thread ──────────────────────────────────────

describe("threading/filament-off-main-thread", () => {
  const RULE = "threading/filament-off-main-thread";

  it("fires when modelLoader.createModel* used near Dispatchers.IO", () => {
    const code = `
      withContext(Dispatchers.IO) {
        val model = modelLoader.createModelInstance("models/chair.glb")
      }
    `;
    expect(hasRule(code, RULE)).toBe(true);
  });

  it("fires when Texture.Builder used near Dispatchers.Default", () => {
    const code = `
      launch(Dispatchers.Default) {
        val texture = Texture.Builder().width(4).build(engine)
      }
    `;
    expect(hasRule(code, RULE)).toBe(true);
  });

  it("does NOT fire without a background dispatcher", () => {
    const code = `val model = modelLoader.createModelInstance("models/chair.glb")`;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does NOT fire on a call outside the background block", () => {
    const code = `
      LaunchedEffect(Unit) {
        val bytes = withContext(Dispatchers.IO) { download() }
        instance = modelLoader.createModelInstance(bytes)
      }
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does NOT fire on the suspend loaders, which switch threads themselves", () => {
    const code = `scope.launch(Dispatchers.IO) { modelLoader.loadModelInstance("models/a.glb") }`;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does NOT fire when Dispatchers.Main is used", () => {
    const code = `
      withContext(Dispatchers.Main) {
        val model = modelLoader.createModelInstance("models/chair.glb")
      }
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

// ─── ar/node-not-anchor ───────────────────────────────────────────────────────

describe("ar/node-not-anchor", () => {
  const RULE = "ar/node-not-anchor";

  it("fires when worldPosition is set inside an ARScene", () => {
    const code = `
      ARSceneView(engine = engine) {
        node.worldPosition = Position(0f, 0f, -1f)
      }
    `;
    expect(hasRule(code, RULE)).toBe(true);
  });

  it("does NOT fire for worldPosition outside ARScene", () => {
    const code = `node.worldPosition = Position(0f, 0f, -1f)`;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does NOT fire when AnchorNode is used correctly", () => {
    const code = `
      ARSceneView(engine = engine) {
        AnchorNode(anchor = hitResult.createAnchor()) { }
      }
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

// ─── composable/model-instance-null-check ────────────────────────────────────

describe("api/shared-model-instance", () => {
  const RULE = "api/shared-model-instance";
  const scene = (loop: string) => `
val chair = rememberModelInstance(modelLoader, "models/chair.glb")
ARSceneView {
    ${loop}
}`;

  it("flags an instance that a loop gives to several nodes", () => {
    const node = "chair?.let { ModelNode(modelInstance = it) }";
    expect(hasRule(scene(`anchors.forEach { AnchorNode(anchor = it) { ${node} } }`), RULE)).toBe(
      true
    );
    expect(hasRule(scene(`for (a in anchors) { AnchorNode(anchor = a) { ${node} } }`), RULE)).toBe(
      true
    );
    expect(hasRule(scene(`repeat(3) { ModelNode(modelInstance = chair!!) }`), RULE)).toBe(true);
  });

  it("accepts an instance per node, and a single node", () => {
    const own = `rememberModelInstance(modelLoader, "a.glb")?.let { ModelNode(modelInstance = it) }`;
    expect(hasRule(scene(`anchors.forEach { AnchorNode(anchor = it) { ${own} } }`), RULE)).toBe(
      false
    );
    expect(hasRule(scene("chair?.let { ModelNode(modelInstance = it) }"), RULE)).toBe(false);
    const one =
      "anchors.forEach { if (it == last) chair?.let { c -> ModelNode(modelInstance = c) } }";
    expect(hasRule(scene(one), RULE)).toBe(false);
  });
});

describe("api/parameter-read-once", () => {
  const RULE = "api/parameter-read-once";
  const screen = (state: string, node: string) => `
@Composable
fun Viewer() {
    val model = rememberModelInstance(modelLoader, "models/a.glb")
    ${state}
    SceneView(modelLoader = modelLoader) {
        ${node}
    }
}`;
  const size = "var size by remember { mutableFloatStateOf(1f) }";
  const model = (args: string) => `model?.let { ModelNode(modelInstance = it, ${args}) }`;

  it("flags a state that drives nothing", () => {
    for (const state of [
      size,
      'val size by animateFloatAsState(\n        if (big) 2f else 1f,\n        label = "size"\n    )',
      "val size by viewModel.size\n        .collectAsStateWithLifecycle()",
      "var big by remember { mutableStateOf(false) }\n    val size = if (big) 2f else 1f",
    ]) {
      expect(hasRule(screen(state, model("scaleToUnits = size")), RULE), state).toBe(true);
    }
    const holder = "val playing = remember { mutableStateOf(true) }";
    expect(hasRule(screen(holder, model("autoAnimate = playing.value")), RULE)).toBe(true);
    const toggle = `
var fixed by remember { mutableStateOf(false) }
ARSceneView(sessionConfiguration = { _, config ->
    config.focusMode = if (fixed) Config.FocusMode.FIXED else Config.FocusMode.AUTO
})`;
    expect(hasRule(toggle, RULE)).toBe(true);
  });

  it("flags a state in `apply`, which runs once", () => {
    const light = (args: string) => `LightNode(type = LightManager.Type.SUN, ${args})`;
    for (const [state, node] of [
      [size, light("apply = { intensity(size) }")],
      // Moving the light does not run `apply` again.
      [size, light("position = Position(y = size), apply = { intensity(size) }")],
      [size, "CubeNode(apply = { isEditable = size > 1f })"],
      // `forEach` runs with `apply`, unlike a callback.
      [size, "CubeNode(apply = { parts.forEach { part -> if (part.isBig) { part.grow(size) } } })"],
      [size, "val cameraNode = rememberCameraNode(engine) { position = Position(z = size) }"],
    ]) {
      const found = validateCode(screen(state, node)).filter((i) => i.rule === RULE);
      expect(found.map((i) => i.message).join(), node).toContain("reads `apply` once");
    }
    for (const [state, node] of [
      [size, light("intensity = size, apply = { castShadows(true) }")],
      [size, `key(size) { ${light("apply = { intensity(size) }")} }`],
      // The callback reads the state each time it runs.
      [size, "CubeNode(apply = { onSingleTapConfirmed = { size > 1f } })"],
      ["var node by remember { mutableStateOf<Node?>(null) }", "CubeNode(apply = { node = this })"],
      // The node is kept, for the rest of the screen to change it.
      [size, "CubeNode(apply = { nodeRef[0] = this; grow(size) })"],
      [
        "var node by remember { mutableStateOf<Node?>(null) }",
        "CubeNode(apply = { if (node !== this) { node = this } })",
      ],
    ]) {
      expect(hasRule(screen(state, node), RULE), node).toBe(false);
    }
  });

  it("says what to write instead", () => {
    const issue = validateCode(screen(size, model("scaleToUnits = size"))).find(
      (i) => i.rule === RULE
    );
    expect(issue?.message).toContain("changing `size` later has no effect");
    expect(issue?.message).toContain("Node(scale = Scale(factor))");
  });

  it("accepts a value that does not change, and a node that is created again", () => {
    for (const [state, node] of [
      [size, `key(size) { ${model("scaleToUnits = size")} }`],
      [size, `Node(scale = Scale(size)) { ${model("scaleToUnits = 1f")} }`],
      ["val size by lazy { 1f }", model("scaleToUnits = size")],
      [
        "var size by remember { mutableStateOf<Float?>(null) }",
        `if (size != null) ${model("scaleToUnits = size")}`,
      ],
      // The same state picks the clip, and a new clip reads the speed again.
      [
        'var clip by remember { mutableStateOf("Walk") }',
        model('animationName = clip, animationSpeed = if (clip == "Run") 2f else 1f'),
      ],
      // Another model is another node.
      [
        "var index by remember { mutableIntStateOf(0) }",
        "rememberModelInstance(modelLoader, paths[index])?.let { ModelNode(modelInstance = it, scaleToUnits = sizes[index]) }",
      ],
      // The call sets the state: it is a result.
      [
        "var id by remember { mutableStateOf<String?>(null) }",
        "CloudAnchorNode(anchor = anchor, cloudAnchorId = id, onHosted = { hosted, _ -> id = hosted })",
      ],
    ]) {
      expect(hasRule(screen(state, node), RULE), node).toBe(false);
    }
  });
});

describe("api/ignored-scale", () => {
  it("flags scale beside scaleToUnits, and accepts either alone", () => {
    const node = (args: string) => `SceneView { ModelNode(modelInstance = model, ${args}) }`;
    const RULE = "api/ignored-scale";
    expect(hasRule(node("scaleToUnits = 1f, scale = Scale(2f)"), RULE)).toBe(true);
    expect(hasRule(node("scaleToUnits = null, scale = Scale(2f)"), RULE)).toBe(false);
    expect(hasRule(node("scaleToUnits = 1f"), RULE)).toBe(false);
    expect(hasRule(node("scale = Scale(2f)"), RULE)).toBe(false);
  });
});

describe("api/drag-without-surface", () => {
  const RULE = "api/drag-without-surface";
  const model = `ModelNode(modelInstance = model, isEditable = true, apply = { isPositionEditable = true })`;

  it("flags a drag that its parent gives no surface to", () => {
    for (const code of [
      `SceneView { ${model} }`,
      `SceneView { model?.let { model -> Node { ${model} } } }`,
      `ARSceneView { AnchorNode(anchor = anchor, apply = { isEditable = true }) { ${model} } }`,
    ]) {
      expect(hasRule(code, RULE)).toBe(true);
    }
  });

  it("accepts a floor, an anchor that drags itself and a fragment without its parent", () => {
    for (const code of [
      `SceneView { PlaneNode(size = Size(x = 4f, z = 4f)) { model?.let { model -> ${model} } } }`,
      `ARSceneView { AnchorNode(anchor = anchor, apply = { isEditable = true; isPositionEditable = true }) { } }`,
      `SceneView { ModelNode(modelInstance = model, isEditable = true, apply = { isPositionEditable = false }) }`,
      model,
    ]) {
      expect(hasRule(code, RULE)).toBe(false);
    }
  });
});

describe("Compose colors in SceneView", () => {
  it("accepts both Compose and linear light colors", () => {
    expect(
      validateCode(`import androidx.compose.ui.graphics.Color
        SceneView {
          LightNode(color = Color.Red)
          LightNode(type = LightManager.Type.SUN, color = Color(0xFFFFE0B0))
          LightNode(type = LightManager.Type.SUN, color = colorOf(1f, 0.9f, 0.8f))
        }`)
    ).toEqual([]);
  });

  it("explains which color a shape takes and how to migrate vertex data", () => {
    for (const value of ["colorOf(1f, 0f, 0f)", "android.graphics.Color.RED", "0xFFFF0000"]) {
      const issues = validateCode(`SceneView { ShapeNode(polygonPath = p, color = ${value}) }`);
      expect(issues[0]?.message).toContain("androidx.compose.ui.graphics.Color");
      expect(issues[0]?.message).toContain("vertexColor");
    }
    expect(validateCode("SceneView { SphereNode(color = Color(0xFFFF0000)) }")).toEqual([]);
    expect(validateCode("SceneView { SphereNode(color = tint) }")).toEqual([]);
  });
});

describe("api/hdr-file-must-exist", () => {
  const RULE = "api/hdr-file-must-exist";
  const scene = (environment: string) =>
    `SceneView(environmentLoader = environmentLoader, environment = ${environment}) { }`;

  it("flags an HDR asset that only looks like it has a fallback", () => {
    for (const environment of [
      'environmentLoader.createHDREnvironment("environments/sky_2k.hdr")!!',
      'rememberEnvironment(environmentLoader) { environmentLoader.createHDREnvironment("environments/sky_2k.hdr") ?: createEnvironment(environmentLoader) }',
      'environmentLoader.createHDREnvironment(assetFileLocation = "environments/sky_2k.hdr") ?: studio',
    ]) {
      const issue = validateCode(scene(environment)).find(({ rule }) => rule === RULE);
      expect(issue?.message, environment).toContain(
        'rememberHDREnvironment(environmentLoader, "environments/sky_2k.hdr") ?:'
      );
    }
  });

  it("accepts the built-in light, the helper that falls back, and a file the app has", () => {
    for (const code of [
      scene("rememberEnvironment(environmentLoader)"),
      scene('rememberHDREnvironment(environmentLoader, "environments/sky_2k.hdr") ?: studio'),
      "val environment = environmentLoader.createHDREnvironment(downloadedFile)",
      "val environment = environmentLoader.createHDREnvironment(R.raw.sky)",
    ]) {
      expect(hasRule(code, RULE), code).toBe(false);
    }
  });
});

describe("ar/anchor-detached-on-dispose", () => {
  const RULE = "ar/anchor-detached-on-dispose";

  it("flags an anchor detached when the screen leaves", () => {
    for (const body of ["anchor?.detach()", "panels.forEach { it.anchor.detach() }"]) {
      expect(hasRule(`DisposableEffect(Unit) { onDispose { ${body} } }`, RULE), body).toBe(true);
    }
  });

  it("accepts an anchor dropped while the session runs, and another cleanup", () => {
    for (const code of [
      "Button(onClick = { anchor?.detach(); anchor = null }) { Text(text) }",
      "DisposableEffect(Unit) { onDispose { recorder.detach() } }",
    ]) {
      expect(hasRule(code, RULE), code).toBe(false);
    }
  });
});

describe("ar/camera-exposure-scale", () => {
  const RULE = "ar/camera-exposure-scale";

  it("accepts stops on both AR scenes and in the slider recipe", () => {
    expect(validateCode("ARSceneView(objectExposure = -0.5f) { }")).toEqual([]);
    expect(
      validateCode("AutoPlacementScene(assetReady = true, objectExposure = stops) { }")
    ).toEqual([]);
    const { code } = SAMPLES["camera-exposure"];
    expect(code).toContain("objectExposure = stops");
    expect(code).not.toContain("setExposure(");
    expect(validateCode(code)).toEqual([]);
  });

  it("points old calls to stops without suggesting the same number on the new scale", () => {
    const issues = validateCode("ARSceneView(cameraExposure = 0.00006f) { }");
    expect(issues.map(({ rule }) => rule)).toEqual([RULE]);
    expect(issues[0].message).toContain("objectExposure");
    expect(issues[0].message).toContain("stops");
  });

  it("rejects mixing the two overloads even when the old argument is null", () => {
    const issues = validateCode("ARSceneView(cameraExposure = null, objectExposure = 1f) { }");
    expect(issues.some((issue) => issue.rule === RULE && issue.severity === "error")).toBe(true);
  });

  it("flags every value, the ones our docs advised first", () => {
    for (const value of ["0.5f", "2.0f", "-1f", "exposure", "if (dark) 2f else null"]) {
      const code = `ARSceneView(cameraExposure = ${value}) { }`;
      expect(hasRule(code, RULE), code).toBe(true);
    }
  });

  it("accepts null, a wrapper that passes it on, stops on the camera node and iOS", () => {
    for (const code of [
      "ARSceneView(cameraExposure = null) { }",
      "ARSceneView(cameraExposure = cameraExposure) { }",
      "ARSceneView(cameraNode = cameraNode) { }\ncameraNode.setExposure(12f, 1f / 200f, 400f)",
      "ARSceneView(cameraExposure: 1.5)",
    ]) {
      expect(hasRule(code, RULE), code).toBe(false);
    }
  });
});

describe("api/light-out-of-reach", () => {
  const RULE = "api/light-out-of-reach";
  const lamp = (args: string) =>
    `SceneView { LightNode(type = LightManager.Type.POINT, intensity = 50_000f, ${args}) }`;

  it("flags a lamp that keeps the default reach of 1 m", () => {
    for (const code of [
      lamp("position = Position(0f, 2f, 0f)"),
      lamp("position = Position(x = -1.5f), apply = { castShadows(true) }"),
      "SceneView { LightNode(LightManager.Type.SPOT, position = Position(y = 3f)) }",
    ]) {
      expect(hasRule(code, RULE), code).toBe(true);
    }
  });

  it("accepts a reach, a near lamp, a position it cannot read and the sun", () => {
    for (const code of [
      lamp("position = Position(0f, 2f, 0f), apply = { falloff(5f) }"),
      lamp("position = Position(0f, 0.8f, 0f)"),
      lamp("position = lampPosition"),
      "SceneView { LightNode(type = LightManager.Type.SUN, position = Position(y = 5f)) }",
    ]) {
      expect(hasRule(code, RULE), code).toBe(false);
    }
  });
});

describe("api/transparent-scene-surface", () => {
  it("flags a transparent scene on the surface that covers what is in front of it", () => {
    const RULE = "api/transparent-scene-surface";
    const texture = "surfaceType = SurfaceType.TextureSurface";
    expect(hasRule("SceneView(modifier = modifier, isOpaque = false) { }", RULE)).toBe(true);
    expect(hasRule("SceneView(surfaceType = SurfaceType.Surface, isOpaque = false)", RULE)).toBe(
      true
    );
    expect(hasRule(`SceneView(${texture}, isOpaque = false) { }`, RULE)).toBe(false);
    expect(hasRule("SceneView(surfaceType = surface, isOpaque = false) { }", RULE)).toBe(false);
    expect(hasRule("SceneView(isOpaque = opaque) { }", RULE)).toBe(false);
  });

  it("leaves a scene on a stage alone: its surface is a TextureView", () => {
    const RULE = "api/transparent-scene-surface";
    const studio = "stage = SceneStage.Studio, isOpaque = false";
    expect(hasRule(`SceneView(${studio}) { }`, RULE)).toBe(false);
    const direct = "surfaceType = SurfaceType.Surface";
    expect(hasRule(`SceneView(${studio}, ${direct}) { }`, RULE)).toBe(true);
    expect(hasRule("SceneView(stage = SceneStage.None, isOpaque = false) { }", RULE)).toBe(true);
  });
});

describe("api/stage-and-own-shadow", () => {
  it("flags the second shadow of a scene on a stage", () => {
    const RULE = "api/stage-and-own-shadow";
    const scene = (stage: string, shadow: string) =>
      `SceneView(stage = ${stage}) { ModelNode(instance); ${shadow} }`;
    expect(hasRule(scene("SceneStage.Studio", "ShadowGround()"), RULE)).toBe(true);
    expect(hasRule(scene("SceneStage(framing = false)", "ContactShadow()"), RULE)).toBe(true);
    expect(hasRule(scene("SceneStage(groundShadow = false)", "ShadowGround()"), RULE)).toBe(false);
    expect(hasRule(scene("SceneStage.None", "ShadowGround()"), RULE)).toBe(false);
    expect(hasRule("SceneView { ShadowGround() }", RULE)).toBe(false);
    expect(hasRule(scene("SceneStage.Studio", "CubeNode()"), RULE)).toBe(false);
  });
});

describe("ViewNode panels", () => {
  it("warns about the manager overload and explains the changed defaults", () => {
    for (const arg of [
      "windowManager = rememberViewNodeManager()",
      "windowManager = shared",
      "rememberViewNodeManager()",
      "manager",
    ]) {
      const issues = validateCode(`SceneView {\n  ViewNode(${arg}) { Text("Hi") }\n}`);
      expect(issues).toHaveLength(1);
      expect(issues[0]).toMatchObject({
        rule: "api/view-node-window-manager",
        severity: "warning",
        line: 2,
      });
      for (const term of [
        "ViewNode {",
        "theme",
        "lighting",
        "250 dp",
        "600 dp",
        "rotation = if (faceCamera) null else Rotation(y = 30f)",
        "position = Position(z = 0f)",
      ]) {
        expect(issues[0].message).toContain(term);
      }
    }
    expect(
      hasRule(
        "val wm = rememberViewNodeManager()\nSceneView { ViewNode(wm) {} }",
        "api/view-node-window-manager"
      )
    ).toBe(true);
  });

  it("accepts a scene manager, a fixed rotation and an imperative node", () => {
    expect(
      validateCode(
        "SceneView(viewNodeWindowManager = manager) { ViewNode(rotation = Rotation(y = 30f)) {} }"
      )
    ).toEqual([]);
    expect(validateCode("SceneView { ViewNode(Position(y = 0.2f)) {} }")).toEqual([]);
    expect(
      validateCode(
        "val panel = ViewNode(engine, windowManager = manager, materialLoader = loader, view = view)"
      )
    ).toEqual([]);
    expect(
      validateCode('SceneView { ViewNode { Text("ViewNode(windowManager = manager)") } }')
    ).toEqual([]);
  });

  it("warns about implicit world z = 0 only at the AR scene root", () => {
    const panel = "ViewNode(position = Position(y = 0.2f)) {}";
    const rule = "api/view-node-ar-depth";
    const [issue] = validateCode(`ARSceneView { ${panel} }`);
    expect(issue).toMatchObject({ rule, severity: "warning" });
    expect(issue.message).toContain("Omit `position`");
    expect(issue.message).toContain("first tracked frame");
    expect(hasRule("ARSceneView(engine = engine) { ViewNode(Position(x = 0.2f)) {} }", rule)).toBe(
      true
    );
    for (const code of [
      `SceneView { ${panel} }`,
      `ARSceneView { AnchorNode(anchor) { ${panel} } }`,
      `ARSceneView { Node { ${panel} } }`,
      'ARSceneView { ViewNode { Text("Here") } }',
      "ARSceneView { ViewNode(position = Position(y = 0.2f, z = 0f)) {} }",
      "ARSceneView { ViewNode(position = Position(0f, 0.2f, -1f)) {} }",
      "ARSceneView { ViewNode(position = point) {} }",
      "ARSceneView { ViewNode(position = Position(y = 0.2f) + offset) {} }",
      "ARSceneView { ViewNode(windowManager = manager, position = Position(y = 0.2f)) {} }",
      "ARSceneView { ViewNode(manager, position = Position(y = 0.2f)) {} }",
    ]) {
      expect(hasRule(code, rule), code).toBe(false);
    }
  });
});

describe("api/billboard-missing-camera", () => {
  it("flags a BillboardNode that never turns, not a label or a node class", () => {
    const RULE = "api/billboard-missing-camera";
    const camera = "cameraPositionProvider = { cameraNode.worldPosition }";
    expect(hasRule("SceneView { BillboardNode(bitmap = icon) }", RULE)).toBe(true);
    expect(hasRule(`SceneView { BillboardNode(bitmap = icon, ${camera}) }`, RULE)).toBe(false);
    expect(hasRule('SceneView { TextNode(text = "Sun") }', RULE)).toBe(false);
    expect(hasRule("val marker = BillboardNode(materialLoader, icon)", RULE)).toBe(false);
  });
});

describe("Android file overloads from 4.88", () => {
  it.each([
    'ModelNode("a.glb") { hit -> println(hit) }',
    "ModelNode(modelInstance = chair) { hit: ModelPartHit -> select(hit) }",
    'SplatNode("a.spz") { state -> println(state) }',
    'ModelThumbnail("a.glb", "A") { state -> println(state) }',
    "AutoPlacementScene(path, onState = observe) { state -> println(state) }",
    'SceneView { Hotspot(Position(), "A") }',
    'ARSceneView { AnchorNode(anchor) { Hotspot(Position(), "A") } }',
    'SplatNode("a.spz") { Hotspot(Position(), "A") }',
    'SceneView { ModelNode(chair) { Node { Hotspot(Position(), "A") } } }',
    'AutoPlacementScene(assetReady = true) { placement -> Hotspot(Position(), "A") }',
    'ModelNode(chair) { Hotspot(Position(), "A") { open -> setOpen(open) } }',
    'ModelNode(chair) { Hotspot(Position(), "A") { notes += it } }',
    '@Composable fun Watch(notes: MutableList<Boolean>) { Box(Modifier) { SceneView { ModelNode("a.glb") { if (ready) { Hotspot(Position(), "A") { notes += it } } } } } }',
    "ShapeNode(polygonPath = p, color = null)",
  ])("diagnoses %s", (code) => {
    expect(validateCode(code).some((issue) => issue.severity === "error")).toBe(true);
  });

  it.each([
    'ModelNode(chair) { Hotspot(Position(), "A") { showSheet = true } }',
    "ModelNode(chair) { parts.forEach { Hotspot(it.point, it.name) { select(it) } } }",
    'ModelNode(chair) { Hotspot(Position(), "A") { parts.forEach { select(it) } } }',
    'part?.let { ModelNode(chair) { Hotspot(Position(), "A") { select(it) } } }',
    'ModelNode("a.glb") { Hotspot(it.point, it.name) { select(it) } }',
    'ModelNode(chair) { for (it in parts) { Hotspot(Position(), "A") { select(it) } } }',
    'fun ModelScope.Note(it: Part) { Hotspot(Position(), "A") { select(it) } }',
    "SceneView { ModelNode(it.path) }",
    "SceneView { ModelNode(chair) { Text(it.name) } }",
    "@Composable fun SceneScope.PartNode(part: Part, content: @Composable (Part) -> Unit) {}\nPartNode(part) { ModelNode(it.path) }",
    'ModelNode(chair) { Hotspot(Position(), "A", onClick = { showSheet = true }) }',
    'ModelNode(chair) { Hotspot(Position(), "A", onOpenChange = { open -> setOpen(open) }) }',
    'SceneView { Node { ModelNode("a.glb") { Hotspot(Position(), "A") } } }',
    'ModelNode(path) { Node { this@ModelNode.Hotspot(Position(), "A") } }',
    'SceneView { ModelNode(content = { Hotspot(Position(), "A") }, modelInstance = chair) }',
    'SceneView { with(modelScope) { Hotspot(Position(), "A") } }',
    'fun ModelScope.Note() { Hotspot(Position(), "A") }',
    'import example.Hotspot\nSceneView { Hotspot(Position(), "A") }',
    'val Hotspot: @Composable (Position, String) -> Unit = widget\nSceneView { Hotspot(Position(), "A") }',
    'fun show(ModelNode: (String, (Int) -> Unit) -> Unit) { ModelNode("x") { id -> use(id) } }',
    'AutoPlacementScene(path) { Hotspot(Position(), "A") }',
    "AutoPlacementScene(ready) { placement -> ModelNode(chair) }",
    'AutoPlacementScene(assetReady = ready) { placement -> ModelNode("a.glb") }',
    "SceneView { DebugOverlay { stats -> Text(stats.toString()) } }",
    'ModelThumbnail("chair.glb", null) { items.forEach { item -> Text(item) } }',
    "SceneView { ViewNode { list.forEach { x -> Text(x) } } }",
    "ShapeNode(polygonPath = p, vertexColor = null, materialInstance = null)",
    "import io.github.sceneview.node.ShapeNode\nval n = ShapeNode(e, polygonPath = p, color = null)",
    "SceneView { LightNode(color = null) }",
    'fun ModelNode(name: String, onTap: (Int) -> Unit) {}\nModelNode("x") { id -> use(id) }',
  ])("leaves a valid or ambiguous call alone in %s", (code) => {
    expect(validateCode(code)).toEqual([]);
  });

  it.each([
    'SceneView { ModelNode("https://example.com/chair.glb") }',
    "SceneView { ModelNode(fileLocation = url, onState = { state = it }) { Node() } }",
    'ARSceneView { AnchorNode(anchor) { ModelNode("models/chair.glb", false, null, true, 1f, 1f) } }',
    'SceneView { ModelNode("robot.glb", animationName = "Walk", animationLoop = false, animationSpeed = 1.5f, onPartTap = { hit -> hit.part.setColor(Color.Red) }, apply = { setMaterialInstance(paint) }, onState = observe) { Node() } }',
    'SceneView { ModelNode("chair.glb", onState = { if (it is AssetLoadState.Failed) showError(it.error) }) }',
    "val error = when (state) { is AssetLoadState.Failed -> state.error; else -> null }",
    "val failed = AssetLoadState.Failed(error)",
    "import my.app.AssetLoadState\nif (state == AssetLoadState.Failed) retry()",
    'SceneView { SplatNode("scan.spz", scaleToUnits = 1f) }',
    'AutoPlacementScene("models/chair.glb")',
    'AutoPlacementScene("chair.glb", onState = observe) { Hotspot(Position(y = 0.45f), "Seat") }',
    "AutoPlacementScene(fileLocation = path, size = PlacementSize.RealWorld, onState = observe)",
    "AutoPlacementScene(true) { ModelNode(modelInstance = chair) }",
  ])("accepts %s", (code) => {
    expect(validateCode(code)).toEqual([]);
  });

  it.each([
    "ModelNode(null)",
    "ModelNode(fileLocation = null)",
    'ModelNode("chair.glb", modelInstance = model)',
    'AutoPlacementScene("chair.glb") { state -> observe(state) }',
    "val status = AssetLoadState.Ready",
    "val status = AssetLoadState.Failed",
    "ModelNode(fileLocation = path, modelInstance = model)",
    "SplatNode(fileLocation = path, splatCount = 1)",
    "AutoPlacementScene(true)",
    "AutoPlacementScene(assetReady = true, fileLocation = path)",
  ])("rejects %s", (code) => {
    expect(validateCode(code).some((issue) => issue.severity === "error")).toBe(true);
  });

  it.each([
    "if (state == AssetLoadState.Failed) retry()",
    "when (state) { AssetLoadState.Failed -> retry() }",
  ])("explains how to inspect a failure in %s", (code) => {
    const [issue] = validateCode(code);
    expect(issue.message).toContain("is AssetLoadState.Failed");
    expect(issue.message).toContain("state.error");
  });

  it("explains how to keep a path while adding interaction", () => {
    const [tap] = validateCode('SceneView { ModelNode("chair.glb", onTap = {}) }');
    expect(tap.message).toContain("onPartTap");
    expect(tap.message).not.toContain("rememberModelInstance");
    const [apply] = validateCode(
      'SceneView { ModelNode("chair.glb").apply { isEditable = true } }'
    );
    expect(apply.message).toContain("ModelNode(path, isEditable = true, apply =");
    const [cloud] = validateCode('SceneView { SplatNode("scan.spz", splatCount = 10) }');
    expect(cloud.message).toContain("centerOrigin = Position(0f)");
  });

  it("suggests the short form alongside the instance form", () => {
    const [issue] = validateCode("SceneView { ModelNode(scaleToUnits = 1f) }");
    expect(issue.message).toContain("4.88");
    expect(issue.message).toContain("ModelNode(fileLocation = path)");
    expect(issue.message).toContain("modelInstance:");
  });
});

describe("composable/model-instance-null-check", () => {
  const RULE = "composable/model-instance-null-check";

  it("fires when rememberModelInstance result used without null guard", () => {
    const code = `
      val instance = rememberModelInstance(modelLoader, "models/chair.glb")
      ModelNode(modelInstance = instance, scaleToUnits = 1f)
    `;
    expect(hasRule(code, RULE)).toBe(true);
  });

  it("does NOT fire when guarded with ?.", () => {
    const code = `
      val instance = rememberModelInstance(modelLoader, "models/chair.glb")
      instance?.let { ModelNode(modelInstance = it) }
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does NOT fire after a null check that smart-casts", () => {
    const code = `
      val instance = rememberModelInstance(modelLoader, "models/chair.glb")
      if (instance != null) ModelNode(modelInstance = instance)
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("refuses !!, which crashes on the first composition", () => {
    const onUse = `
      val instance = rememberModelInstance(modelLoader, "models/chair.glb")
      ModelNode(modelInstance = instance!!, scaleToUnits = 1f)
    `;
    const onCall = `
      val instance = rememberModelInstance(modelLoader, "models/chair.glb")!!
      ModelNode(modelInstance = instance, scaleToUnits = 1f)
    `;
    const inline = `ModelNode(modelInstance = rememberModelInstance(modelLoader, "a.glb")!!)`;
    for (const code of [onUse, onCall, inline]) {
      const [issue] = validateCode(code).filter((each) => each.rule === RULE);
      expect(issue?.severity).toBe("error");
      expect(issue.message).toContain("NullPointerException");
    }
    expect(validateCode(onUse).find((each) => each.rule === RULE)?.line).toBe(3);
  });

  it("does NOT fire on a !! that a null check makes useless", () => {
    for (const code of [
      `val instance = rememberModelInstance(modelLoader, "a.glb")
       if (instance != null) ModelNode(modelInstance = instance!!)`,
      `val instance = rememberModelInstance(modelLoader, "a.glb")
       if (instance == null) return
       ModelNode(modelInstance = instance!!)`,
      `val instance = rememberModelInstance(modelLoader, "a.glb") ?: return
       ModelNode(modelInstance = instance!!)`,
    ]) {
      expect(hasRule(code, RULE)).toBe(false);
    }
  });

  it("does NOT fire when the call itself returns early on null", () => {
    for (const early of ["?: return", "?: return@SceneView", '?: error("missing")']) {
      const code = `
        val instance = rememberModelInstance(modelLoader, "models/chair.glb") ${early}
        ModelNode(modelInstance = instance, scaleToUnits = 1f)
      `;
      expect(hasRule(code, RULE)).toBe(false);
    }
  });

  it("does NOT fire when rememberModelInstance is not assigned to a var", () => {
    const code = `ModelNode(modelInstance = someOtherInstance, scaleToUnits = 1f)`;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

// ─── api/label-of-parameter ──────────────────────────────────────────────────

describe("api/label-of-parameter", () => {
  const RULE = "api/label-of-parameter";
  const session = (body: string) =>
    `ARSceneView(\n  engine = rememberEngine(),\n  onSessionUpdated = ${body}\n)`;

  it("names the function whose label to use", () => {
    const code = session(
      "{ _, frame ->\n    val image = frame.cameraImage() ?: return@onSessionUpdated\n  }"
    );
    const issue = validateCode(code).find((i) => i.rule === RULE);
    expect(issue?.message).toContain("`return@ARSceneView`");
    expect(issue?.line).toBe(4);
  });

  it("does NOT fire on the label of the function", () => {
    expect(
      hasRule(session("{ _, frame -> if (frame.timestamp == 0L) return@ARSceneView }"), RULE)
    ).toBe(false);
  });

  it("does NOT fire on a label that the code declares", () => {
    const code = session(
      "onSessionUpdated@{ _, frame -> if (frame.timestamp == 0L) return@onSessionUpdated }"
    );
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does NOT fire inside a function of that name", () => {
    expect(
      hasRule("DisposableEffect(anchor) { onDispose { if (!ready) return@onDispose } }", RULE)
    ).toBe(false);
  });
});

// ─── api/light-node-trailing-lambda ──────────────────────────────────────────

describe("api/light-node-trailing-lambda", () => {
  const RULE = "api/light-node-trailing-lambda";

  it("fires on trailing lambda syntax", () => {
    const code = `SceneView { LightNode(type = LightManager.Type.SUN) { intensity(100_000f) } }`;
    expect(hasRule(code, RULE)).toBe(true);
  });

  it("does NOT fire on the node class, whose trailing lambda is the light builder", () => {
    const code = `val light = rememberNode {
      LightNode(engine, LightManager.Type.SUN) { intensity(100_000f) }
    }`;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does NOT fire on a block that declares child nodes", () => {
    const code = `LightNode(type = LightManager.Type.POINT) { SphereNode(radius = 0.1f) }`;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does NOT fire when apply = { } is used correctly", () => {
    const code = `LightNode(engine = engine, type = LightManager.Type.SUN, apply = { intensity(100_000f) })`;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does NOT fire on rememberMainLightNode / rememberFillLightNode trailing lambdas", () => {
    const code = `mainLightNode = rememberMainLightNode(engine) { intensity = 9_000f },
fillLightNode = rememberFillLightNode(engine) { intensity = 3_500f },`;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

// ─── lifecycle/manual-engine-create ──────────────────────────────────────────

describe("lifecycle/manual-engine-create", () => {
  const RULE = "lifecycle/manual-engine-create";

  it("fires on Engine.create()", () => {
    const code = `val engine = Engine.create(eglContext)`;
    expect(hasRule(code, RULE)).toBe(true);
  });

  it("does NOT fire when rememberEngine() is used", () => {
    const code = `val engine = rememberEngine()`;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

// ─── lifecycle/manual-engine-destroy ─────────────────────────────────────────

describe("lifecycle/manual-engine-destroy", () => {
  const RULE = "lifecycle/manual-engine-destroy";

  it("fires when engine.destroy() called alongside rememberEngine", () => {
    const code = `
      val engine = rememberEngine()
      DisposableEffect(Unit) { onDispose { engine.destroy() } }
    `;
    expect(hasRule(code, RULE)).toBe(true);
  });

  it("does NOT fire when rememberEngine is absent (imperative code)", () => {
    const code = `engine.destroy()`;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

// ─── lifecycle/texture-destroy-order ─────────────────────────────────────────

describe("lifecycle/texture-destroy-order", () => {
  const RULE = "lifecycle/texture-destroy-order";

  it("fires when texture is destroyed before material instance", () => {
    const code = `
      engine.safeDestroyTexture(texture)
      materialLoader.destroyMaterialInstance(instance)
    `;
    expect(hasRule(code, RULE)).toBe(true);
  });

  it("does NOT fire when material instance destroyed first", () => {
    const code = `
      materialLoader.destroyMaterialInstance(instance)
      engine.safeDestroyTexture(texture)
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does NOT take the import for a call, nor one function for another", () => {
    const code = `
      import io.github.sceneview.safeDestroyTexture
      fun release() {
        materialLoader.destroyMaterialInstance(instance)
        engine.safeDestroyTexture(texture)
      }
      fun swap() { materialLoader.destroyMaterialInstance(old) }
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does NOT fire when only one of the two is present", () => {
    expect(hasRule(`engine.safeDestroyTexture(texture)`, RULE)).toBe(false);
    expect(hasRule(`materialLoader.destroyMaterialInstance(instance)`, RULE)).toBe(false);
  });
});

// ─── composable/prefer-remember-model-instance ────────────────────────────────

describe("composable/prefer-remember-model-instance", () => {
  const RULE = "composable/prefer-remember-model-instance";

  it("fires when createModelInstance is used directly", () => {
    const code = `val m = modelLoader.createModelInstance("models/chair.glb")`;
    expect(hasRule(code, RULE)).toBe(true);
  });

  it("does NOT fire for rememberModelInstance", () => {
    const code = `val m = rememberModelInstance(modelLoader, "models/chair.glb")`;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

// ─── ar/anchor-node-missing-anchor ───────────────────────────────────────────

describe("ar/anchor-node-missing-anchor", () => {
  const RULE = "ar/anchor-node-missing-anchor";

  it("fires on empty AnchorNode()", () => {
    const code = `val node = AnchorNode()`;
    expect(hasRule(code, RULE)).toBe(true);
  });

  it("does NOT fire when anchor param is provided", () => {
    const code = `AnchorNode(anchor = hitResult.createAnchor())`;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

// ─── migration/old-api ────────────────────────────────────────────────────────

describe("migration/old-api", () => {
  const RULE = "migration/old-api";

  it("names the 2.x composables and their list of nodes, as warnings: they still compile", () => {
    const code = `ARScene(engine = engine, childNodes = childNodes)`;
    const [issue] = validateCode(code);
    expect(issue).toMatchObject({ rule: RULE, severity: "warning" });
    expect(issue.message).toContain("`ARScene` is the 2.x name of `ARSceneView`");
    expect(issue.message).toContain("Declare each node in the block");
    expect(hasRule(`Scene(modifier = Modifier.fillMaxSize()) { }`, RULE)).toBe(true);
  });

  it("says that the new names take no list of nodes, and that there is no View", () => {
    const [issue] = validateCode(`SceneView(childNodes = rememberNodes { add(node) })`);
    expect(issue).toMatchObject({ rule: "symbols/unknown-parameter", severity: "error" });
    expect(issue.message).toContain("Declare each node in the block");
    expect(hasRule(`val view = ARSceneView(context)`, RULE)).toBe(true);
    expect(hasRule(`val view = SceneView(requireContext())`, RULE)).toBe(true);
  });

  it("does NOT fire on a type of the app, nor on a comment", () => {
    expect(hasRule(`Scene(id = 3)`, RULE)).toBe(false);
    expect(hasRule(`enum class Scene { HOME, SHOP }`, RULE)).toBe(false);
    expect(hasRule(`// was: ARScene { }\nARSceneView { }`, RULE)).toBe(false);
  });

  it("does NOT fire on SceneView composable (correct 3.0 name)", () => {
    expect(hasRule(`SceneView(modifier = Modifier.fillMaxSize())`, RULE)).toBe(false);
  });

  it("fires on ArSceneView composable", () => {
    expect(hasRule(`ArSceneView(modifier = Modifier.fillMaxSize())`, RULE)).toBe(true);
  });

  // ── 4.0 rename: `Scene { }` / `ARScene { }` → `SceneView { }` / `ARSceneView { }`
  it("fires on legacy Scene { } trailing-lambda call (4.0 rename — #939)", () => {
    expect(hasRule(`Scene { ModelNode(...) }`, RULE)).toBe(true);
  });

  it("fires on legacy ARScene { } trailing-lambda call (4.0 rename — #939)", () => {
    expect(hasRule(`ARScene { ModelNode(...) }`, RULE)).toBe(true);
  });

  it("does NOT false-positive on Filament's `Scene` class (followed by `.` or `(`)", () => {
    // Filament has its own `Scene` class which is used as `Scene()` or
    // `scene.addEntity(...)`. The 4.0-rename rule must NOT fire there.
    expect(hasRule(`val s = Scene()`, RULE)).toBe(false);
    expect(hasRule(`scene.addEntity(entity)`, RULE)).toBe(false);
  });

  it("shows how the debug overlay is written since the scene feeds it", () => {
    const old = `val stats = rememberDebugStats()
SceneView(onFrame = { stats.onFrame(it, childNodes.size) }) { }
DebugOverlay(stats = stats)`;
    const [gone, parameter, ...others] = validateCode(old).filter(
      ({ severity }) => severity === "error"
    );
    expect(others).toEqual([]);
    expect(gone).toMatchObject({ rule: RULE, line: 1 });
    expect(gone.message).toContain("`DebugOverlay()` inside `SceneView { }`");
    expect(parameter).toMatchObject({ rule: "symbols/unknown-parameter", line: 3 });
    expect(validateCode("SceneView { DebugOverlay() }")).toEqual([]);
    // An app may have its own.
    expect(hasRule("fun rememberDebugStats() = 1\nval stats = rememberDebugStats()", RULE)).toBe(
      false
    );
  });

  it("fires on TransformableNode", () => {
    expect(hasRule(`val node = TransformableNode(system)`, RULE)).toBe(true);
  });

  it("fires on PlacementNode", () => {
    expect(hasRule(`val node = PlacementNode()`, RULE)).toBe(true);
  });

  it("fires on ViewRenderable", () => {
    expect(hasRule(`ViewRenderable.builder()`, RULE)).toBe(true);
  });

  it("does NOT fire on loadModel and loadModelAsync, which still exist", () => {
    expect(hasRule(`modelLoader.loadModelAsync("models/x.glb") { }`, RULE)).toBe(false);
    expect(hasRule(`modelLoader.loadModel("models/x.glb")`, RULE)).toBe(false);
  });

  it("does NOT fire on a function that returns Filament's Scene", () => {
    expect(hasRule(`fun create(): Scene { return engine.createScene() }`, RULE)).toBe(false);
  });

  it("does NOT fire on modern 3.0 APIs", () => {
    const code = `
      val engine = rememberEngine()
      SceneView(engine = engine) {
        rememberModelInstance(modelLoader, "models/x.glb")?.let { ModelNode(modelInstance = it) }
      }
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

// ─── api/scene-missing-engine ─────────────────────────────────────────────────

describe("api/scene-missing-engine", () => {
  const RULE = "api/scene-missing-engine";

  it("does NOT fire on SceneView with its default engine", () => {
    const code = `SceneView(modifier = Modifier.fillMaxSize()) { }`;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does NOT fire on ARSceneView with its default engine", () => {
    const code = `ARSceneView(modifier = Modifier.fillMaxSize()) { }`;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does NOT fire when engine is provided", () => {
    const code = `
      val engine = rememberEngine()
      SceneView(modifier = Modifier.fillMaxSize(), engine = engine) { }
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

// ─── api/fog-node-missing-view ────────────────────────────────────────────────

describe("api/fog-node-missing-view", () => {
  const RULE = "api/fog-node-missing-view";

  it("fires when FogNode has no view parameter", () => {
    const code = `FogNode(density = 0.1f, enabled = true)`;
    expect(hasRule(code, RULE)).toBe(true);
  });

  it("does NOT fire when view is provided", () => {
    const code = `FogNode(view = view, density = 0.1f)`;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does NOT fire when FogNode is not used", () => {
    const code = `SceneView(engine = engine) { }`;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

describe("api/camera-path-clock", () => {
  const rule = "api/camera-path-clock";
  it("warns only when a frame callback advances the same attached player", () => {
    const scene = (callback: string) => `SceneView(cameraPath = flight, ${callback}) { }`;
    expect(hasRule(scene("onFrame = { flight.advanceFrame(it) }"), rule)).toBe(true);
    expect(hasRule(scene("onAnimationFrame = { flight.advance(dt) }"), rule)).toBe(true);
    expect(hasRule(scene("onAnimationFrame = { other.advanceFrame(it) }"), rule)).toBe(false);
    expect(hasRule(scene("onFrame = { log(flight.seconds) }"), rule)).toBe(false);
    expect(hasRule("SceneView(onFrame = { flight.advanceFrame(it) }) { }", rule)).toBe(false);
  });
});

// ─── api/reflection-probe-missing-camera ─────────────────────────────────────

describe("api/reflection-probe-missing-camera", () => {
  const RULE = "api/reflection-probe-missing-camera";

  it("fires when a zone has no cameraPosition", () => {
    const code = `ReflectionProbeNode(filamentScene = scene, environment = env, radius = 3f)`;
    expect(hasRule(code, RULE)).toBe(true);
  });

  it("does NOT fire on a probe without a radius, active wherever the camera is", () => {
    const code = `ReflectionProbeNode(filamentScene = scene, environment = env)`;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does NOT fire when cameraPosition is provided", () => {
    const code = `ReflectionProbeNode(
      filamentScene = scene,
      environment = env,
      cameraPosition = cameraPos
    )`;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

// ─── api/physics-node-missing-radius ─────────────────────────────────────────

describe("api/physics-node-missing-radius", () => {
  const RULE = "api/physics-node-missing-radius";

  it("fires info when PhysicsNode has no radius", () => {
    const code = `PhysicsNode(node = sphere, mass = 1f, restitution = 0.7f)`;
    expect(hasRule(code, RULE)).toBe(true);
  });

  it("does NOT fire when radius is provided", () => {
    const code = `PhysicsNode(node = sphere, mass = 1f, radius = 0.15f)`;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

// ─── api/dynamic-sky-outside-scene ───────────────────────────────────────────

describe("api/dynamic-sky-outside-scene", () => {
  const RULE = "api/dynamic-sky-outside-scene";

  it("fires when DynamicSkyNode is used without a Scene", () => {
    const code = `DynamicSkyNode(timeOfDay = 12f)`;
    expect(hasRule(code, RULE)).toBe(true);
  });

  it("does NOT fire when inside a SceneView", () => {
    const code = `
      SceneView(engine = engine) {
        DynamicSkyNode(timeOfDay = 12f)
      }
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

// ─── symbols/unknown-parameter ──────────────────────────────────────────────

describe("symbols/deprecated-parameter", () => {
  const RULE = "symbols/deprecated-parameter";

  /** Every composable overload of the index: its name, its parameters and those it requires. */
  const overloads = Object.values(SYMBOLS.signatures)
    .flatMap((declared) => Object.values(declared).flat())
    .flatMap((signature) => {
      const [head, name] =
        /@Composable .*?\bfun (?:<[^>]+> )?(?:[\w.<>]+\.)?(\w+)\(/.exec(signature) ?? [];
      if (!head) return [];
      const open = signature.indexOf(head) + head.length - 1;
      const parameters = splitArguments(signature, open, closingBracket(signature, open)).flatMap(
        ({ start, end }) => {
          const text = signature.slice(start, end).replace(/@\w+(?:\([^)]*\))?\s*/g, "");
          const parameter = /^\s*(?:vararg )?(\w+)\s*:/.exec(text)?.[1];
          return parameter ? [{ parameter, required: !/[^=]=[^=]|^vararg/.test(text) }] : [];
        }
      );
      return [{ name, parameters, deprecated: signature.startsWith("@Deprecated") }];
    });

  it("lets through every call that a deprecated overload takes, and says so", () => {
    const deprecated = overloads.filter((each) => each.deprecated);
    expect(deprecated.length).toBeGreaterThan(5);
    for (const { name, parameters } of deprecated) {
      const current = overloads.filter((each) => each.name === name && !each.deprecated);
      const kept = current.flatMap((each) => each.parameters.map(({ parameter }) => parameter));
      const dropped = parameters
        .map(({ parameter }) => parameter)
        .filter((parameter) => current.length && !kept.includes(parameter));
      const everything = parameters.map(({ parameter }) => parameter);
      const least = parameters
        .filter(({ parameter, required }) => required || dropped.includes(parameter))
        .map(({ parameter }) => parameter);
      for (const names of [everything, least]) {
        const call = `${name}(${names.map((each) => `${each} = given`).join(", ")})`;
        const issues = validateCode(/^(?:AR)?Scene/.test(name) ? call : `SceneView { ${call} }`);
        expect(
          issues.filter(
            ({ rule, severity }) => rule.startsWith("symbols/") && severity === "error"
          ),
          call
        ).toEqual([]);
        for (const parameter of dropped) {
          const said = issues.filter(({ message }) => message.includes(`\`${parameter}\``));
          expect(said, `${call}: ${parameter}`).toHaveLength(1);
          expect(said[0].severity).toBe("warning");
        }
      }
    }
  });

  it("shows the current form", () => {
    const [caps, ...others] = validateCode("SceneView {\n  TubeNode(caps = true)\n}");
    expect(others).toEqual([]);
    expect(caps).toMatchObject({ rule: RULE, severity: "warning", line: 2 });
    expect(caps.message).toContain("`caps`");
    expect(caps.message).toContain("capStyle: Tube.CapStyle");

    const issues = validateCode("PhysicsNode(node = ball, mass = 1f, radius = 0.15f)");
    expect(issues).toMatchObject([{ rule: RULE, severity: "warning" }]);
    expect(issues[0].message).toContain("PhysicsNode(node: Node, restitution: Float");
  });

  it("leaves `cameraExposure` to its own rule", () => {
    expect(ruleIds("ARSceneView(cameraExposure = 0.5f) { }")).toEqual(["ar/camera-exposure-scale"]);
    expect(validateCode("ARSceneView(cameraExposure = null) { }")).toEqual([]);
  });

  it("still refuses what no overload takes", () => {
    const errors = (code: string) =>
      validateCode(code).flatMap(({ severity, message }) =>
        severity === "error" ? [message] : []
      );
    const [mixed, ...others] = errors(
      "SceneView { TubeNode(caps = true, capStyle = Tube.CapStyle.Round) }"
    );
    expect(others).toEqual([]);
    expect(mixed).toContain("`caps`");
    expect(errors("SceneView { TubeNode(caps = true, bogus = 1f) }").join()).toContain("`bogus`");
    expect(errors("PhysicsNode(mass = 1f, radius = 0.15f)").join()).toContain("`node: Node`");
  });
});

describe("symbols/unknown-parameter", () => {
  const RULE = "symbols/unknown-parameter";

  it("accepts Compose colors on shapes and still checks the chosen material", () => {
    for (const shape of [
      "Cube",
      "Sphere",
      "Cylinder",
      "Cone",
      "Torus",
      "Capsule",
      "Plane",
      "Tube",
    ]) {
      expect(
        validateCode(
          `SceneView { ${shape}Node(color = Color.Red, metallic = 1f, roughness = 0.2f) }`
        )
      ).toEqual([]);
    }
    expect(
      validateCode(`ARSceneView {
      ShapeNode(polygonPath = outline, color = Color.Blue)
      LineNode(color = Color.White)
      PathNode(points = route, color = tint)
      GeometryNode(mesh, color = Color.Red)
      SphereNode(materialInstance = paint)
    }`)
    ).toEqual([]);
    expect(
      hasRule("SceneView { SphereNode(materialInstance = paint, color = Color.Red) }", RULE)
    ).toBe(true);
    expect(hasRule("SceneView { CubeNode(materialInstance = paint, metallic = 1f) }", RULE)).toBe(
      true
    );
    expect(
      validateCode(
        "SceneView { ShapeNode(materialInstance = paint, vertexColor = colorOf(1f, 0f, 0f)) }"
      )
    ).toEqual([]);
    expect(hasRule("SceneView { ShapeNode(materialInstance = paint, color = tint) }", RULE)).toBe(
      true
    );
    expect(hasRule("SceneView { SphereNode(reflectance = 1f) }", RULE)).toBe(true);
    expect(hasRule("SceneView { SphereNode(colour = Color.Red) }", RULE)).toBe(true);
    expect(validateCode("SceneView { SphereNode(roughness = 1f) }")).toEqual([]);
  });

  it("fires on a named argument the composable does not have", () => {
    const issue = validateCode(`SceneView { ModelNode(modelInstance = model, onTap = { }) }`).find(
      (i) => i.rule === RULE
    );
    expect(issue?.message).toContain("`ModelNode` has no parameter `onTap`");
    expect(issue?.message).toContain("scaleToUnits");
  });

  it("checks a composable with an opt-in annotation", () => {
    expect(hasRule("SceneView { ShadowGround() }", RULE)).toBe(false);
    expect(hasRule("SceneView { ShadowGround(position = Position(0f)) }", RULE)).toBe(false);
    expect(hasRule("SceneView { ShadowGround(radius = 1f) }", RULE)).toBe(true);
    expect(hasRule("SceneView { ShadowGround(size = Size(1f, 0f, 1f)) }", RULE)).toBe(false);
  });

  it("checks both AutoPlacementNode overloads in the wall recipe", () => {
    expect(hasRule("AutoPlacementNode(placement, state, bogus = 1f)", RULE)).toBe(true);
    expect(validateCode("AutoPlacementNode(placement, state, size = frame) { }")).toEqual([]);
    expect(validateCode(SAMPLES["ar-wall-placement"].code)).toEqual([]);
  });

  it("takes what the last release does not have yet", () => {
    const recorded =
      "AutoPlacementScene(assetReady = true, surfaceMirrorer = recorder.surfaceMirrorer) { }";
    expect(validateCode(recorded)).toEqual([]);
    const sized = "SplatNode(cloud, scaleToUnits = 1f, centerOrigin = Position(0f, -1f, 0f))";
    expect(hasRule(sized, RULE)).toBe(false);
    const recentered = "SceneView(stage = SceneStage.Studio, cameraState = camera) { }";
    expect(validateCode(recentered)).toEqual([]);
  });

  it("gives the 2.x names their own parameters, not those of their replacement", () => {
    const unknown = (code: string) =>
      validateCode(code)
        .filter((i) => i.rule === RULE)
        .map((i) => /no parameter `(\w+)`/.exec(i.message)?.[1]);
    expect(unknown("ARScene(objectExposure = 1f) { }")).toEqual(["objectExposure"]);
    expect(unknown("Scene(cameraState = camera) { }")).toEqual(["cameraState"]);
    expect(unknown("ARScene(planeFindingMode = mode) { }")).toEqual(["planeFindingMode"]);
    expect(unknown("ARScene(childNodes = nodes, cameraExposure = 1f)")).toEqual([]);
    expect(unknown("Scene(engine = engine, childNodes = nodes)")).toEqual([]);
  });

  it("accepts a player on SceneView and leaves the AR camera to tracking", () => {
    expect(
      validateCode(`import io.github.sceneview.camera.rememberCameraPathPlayer
val player = rememberCameraPathPlayer(path)
SceneView(cameraPath = player) { }`)
    ).toEqual([]);
    expect(hasRule("ARSceneView(cameraPath = player) { }", RULE)).toBe(true);
    expect(
      validateCode("SceneView(cameraPaths = player) { }").find((i) => i.rule === RULE)?.message
    ).toContain("Did you mean `cameraPath`?");
  });

  it("accepts camera listening by default and the two audio overrides", () => {
    expect(
      validateCode(`import io.github.sceneview.audio.AudioListener
import io.github.sceneview.audio.AudioListenerSource
import io.github.sceneview.audio.SpatialAudioNode
ARSceneView {
    SpatialAudioNode(source = sound, loop = true)
    AudioListener(AudioListenerSource.Anchor(node))
    SpatialAudioNode(source = music, pauseOnStop = false)
}`)
    ).toEqual([]);
    expect(hasRule("AudioListener(position = Position())", RULE)).toBe(true);
  });

  it("checks the composables the compact surface leaves out", () => {
    const issue = validateCode("SpatialAudioNode(source = sound, handleFocus = true)").find(
      (i) => i.rule === RULE
    );
    expect(issue?.message).toContain(
      "`SpatialAudioNode` has no parameter `handleFocus`. Did you mean `handleAudioFocus`?"
    );
    expect(validateCode("SpatialAudioNode(source = sound, handleAudioFocus = true)")).toEqual([]);
    expect(hasRule("FogNode(view = view, thickness = 1f)", RULE)).toBe(true);
  });

  it.each([
    ["ARSceneView(exposure = 1f) { }", "objectExposure", "cameraExposure"],
    ["ViewNode(positon = point) { }", "position", "windowManager"],
  ])("suggests only current parameters for %s", (code, current, deprecated) => {
    const issue = validateCode(code).find((i) => i.rule === RULE);
    expect(issue?.message).toContain(`Did you mean \`${current}\`?`);
    expect(issue?.message).not.toContain(deprecated);
  });

  it("fires on an engine passed to a node composable", () => {
    expect(hasRule(`ARSceneView { HitResultNode(engine = engine) { } }`, RULE)).toBe(true);
    expect(hasRule(`SceneView { SphereNode(engine, radius = 1f) }`, RULE)).toBe(true);
  });

  it("does NOT fire on the node class created in remember", () => {
    const code = `
      SceneView {
        val ball = remember(engine) { SphereNode(engine = engine, radius = 0.1f) }
        PhysicsNode(node = ball, radius = 0.1f)
      }
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does NOT fire on nested arguments, comparisons, comments or strings", () => {
    const code = `
      SceneView(
        engine = engine, // onTap = later
        environment = rememberEnvironment(environmentLoader) { createEnvironment(environmentLoader) },
      ) {
        TextNode(text = "a, b = c", height = if (zoom == 2) 0.2f else 0.1f)
      }
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("recognizes measured text and catches the old pixel and ARGB arguments", () => {
    expect(
      hasRule(
        'TextNode("Hi", color = Color.Red, height = 0.1f, maxWidth = 1f, rotation = tilt)',
        RULE
      )
    ).toBe(false);
    const said = (code: string) =>
      validateCode(code)
        .filter((issue) => issue.severity === "error")
        .map((issue) => issue.message);
    for (const old of [
      'TextNode("Hi", fontSize = 48f, textColor = argb, widthMeters = 1f)',
      'TextNode("Hi", 48f)',
    ]) {
      expect(said(old)).toHaveLength(1);
      expect(said(old)[0]).toContain('TextNode("Hi", color = Color.Red, height = 0.2f)');
    }
    for (const argb of [
      "color = android.graphics.Color.WHITE",
      "backgroundColor = 0xCC000000.toInt()",
    ]) {
      expect(said(`TextNode("Hi", ${argb})`)[0]).toContain("androidx.compose.ui.graphics.Color");
    }
    expect(said("TextNode(name, tint, 0.2f, backgroundColor = Color(0xCC000000))")).toEqual([]);
  });

  it("does NOT judge a composable the snippet declares itself", () => {
    const code = `@Composable fun TextNode(label: String) { }\nTextNode(label = "x")`;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

// ─── api/asset-path-leading-slash ──────────────────────────────────────────

describe("api/asset-path-leading-slash", () => {
  const RULE = "api/asset-path-leading-slash";

  it("fires when asset path starts with /", () => {
    const code = `val m = rememberModelInstance(modelLoader, "/models/chair.glb")`;
    expect(hasRule(code, RULE)).toBe(true);
  });

  it("does NOT fire for correct relative path", () => {
    const code = `val m = rememberModelInstance(modelLoader, "models/chair.glb")`;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

// ─── api/scene-zero-size ──────────────────────────────────────────────────

describe("api/scene-zero-size", () => {
  const RULE = "api/scene-zero-size";

  it("fires in a scrolling parent, where fillMaxSize gives no height", () => {
    for (const code of [
      "LazyColumn { item { SceneView(engine = engine) { } } }",
      "LazyColumn(state = state) {\n    item {\n        SceneView(engine = engine) { }\n    }\n}",
      "Column(\n    modifier = Modifier\n        .verticalScroll(rememberScrollState())\n) {\n    SceneView(modifier = Modifier.fillMaxSize()) { }\n}",
      "LazyRow { item { ARSceneView(modifier = Modifier.fillMaxSize()) { } } }",
    ]) {
      expect(hasRule(code, RULE), code).toBe(true);
    }
  });

  it("does NOT fire when the scene fills a bounded parent, or has a height", () => {
    for (const code of [
      "SceneView { }",
      "SceneView(engine = engine) { }",
      "Column { SceneView(modifier = Modifier.weight(1f).fillMaxWidth()) { } }",
      "LazyColumn { item { SceneView(modifier = Modifier.fillMaxWidth().height(250.dp)) { } } }",
      "LazyColumn { items(3) { Text(it.toString()) } }\nSceneView { }",
      "LazyRow { item { SceneView(modifier = Modifier.width(200.dp)) { } } }",
      "LazyColumn { item { SceneView(modifier = modifier) { } } }",
      "Sheet(\n    content = { Column(Modifier.verticalScroll(state)) { Text(title) } }\n) {\n    SceneView(modifier = Modifier.fillMaxSize()) { }\n}",
    ]) {
      expect(hasRule(code, RULE), code).toBe(false);
    }
  });
});

// ─── api/remember-model-missing-loader ──────────────────────────────────────

describe("api/remember-model-missing-loader", () => {
  const RULE = "api/remember-model-missing-loader";

  it("fires when the path comes first", () => {
    expect(hasRule(`val m = rememberModelInstance("models/chair.glb")`, RULE)).toBe(true);
    expect(hasRule(`val m = rememberModelInstance(fileLocation = path)`, RULE)).toBe(true);
  });

  it("does NOT care how the loader is called", () => {
    const code = `val m = rememberModelInstance(loader, "models/chair.glb")`;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does NOT fire when modelLoader is present", () => {
    const code = `
      val modelLoader = rememberModelLoader(engine)
      val m = rememberModelInstance(modelLoader, "models/chair.glb")
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

// ─── formatValidationReport ───────────────────────────────────────────────────

describe("formatValidationReport", () => {
  it("returns success message when no issues", () => {
    expect(formatValidationReport([])).toContain("No issues found");
  });

  it("says that a clean report is not a compilation, and what was not checked", () => {
    expect(formatValidationReport([], "SceneView { }")).toContain("not a compiler");
    expect(formatValidationReport([], `SceneView.modelViewer("c", "a.glb")`)).toContain(
      "JavaScript and `sceneview-web` names are not checked"
    );
    expect(formatValidationReport([], "import SceneViewSwift")).toContain(
      "SceneViewSwift names and signatures are not checked"
    );
  });

  it("includes severity counts in the header", () => {
    const issues = validateCode(`
      val instance = rememberModelInstance(modelLoader, "x.glb")
      ModelNode(modelInstance = instance, scaleToUnits = 1f)
      LightNode(engine = engine) { intensity(1f) }
    `);
    const report = formatValidationReport(issues);
    expect(report).toMatch(/error/);
    expect(report).toContain("🔴");
  });

  it("includes line numbers when available", () => {
    const code = `\nval instance = rememberModelInstance(modelLoader, "x.glb")\nModelNode(modelInstance = instance, scaleToUnits = 1f)`;
    const report = formatValidationReport(validateCode(code));
    expect(report).toMatch(/line \d+/);
  });
});

// ─── Web rules, for the published JavaScript package ───────────────────────

describe("web rules", () => {
  const rules = (code: string) =>
    validateCode(code).map((issue) => `${issue.severity} ${issue.rule}`);

  it("accepts the JavaScript that the web skill and the web setup give", () => {
    // Each of these got wrong advice from rules written for Kotlin: `as? HTMLCanvasElement`,
    // `startRendering()`, or the checks of Android code.
    for (const code of [
      `const viewer = await SceneView.create('viewer', { studio: 'light' });
await viewer.loadModel('/models/chair.glb');`,
      `const canvas = document.getElementById('viewer');
const viewer = await sceneview.createViewer('viewer');
canvas.addEventListener('click', (event) => viewer.pickNode(event.offsetX, event.offsetY));`,
      `import { ModelViewer } from "sceneview-web/react";

export default function Product() {
  return <ModelViewer src="/models/chair.glb" style={{ height: 480 }} />;
}`,
      `sceneview.createViewer(canvasId).then((viewer) => viewer.startRendering())`,
      `viewer.addNode()                 // an empty group
viewer.addCubeNode(size)
viewer.startRendering()`,
      `<model-viewer src="chair.glb" ar ar-modes="webxr quick-look" camera-controls></model-viewer>`,
    ]) {
      expect(rules(code), code).toEqual([]);
      expect(formatValidationReport([], code)).toContain("JavaScript and `sceneview-web` names");
    }
  });

  it("refuses Kotlin for the web, which no app can depend on", () => {
    const code = `
import io.github.sceneview.web.SceneView
import kotlinx.browser.document
SceneView.create(canvas = canvas, configure = {}, onReady = { })
`;
    expect(rules(code)).toEqual(["error web/kotlin-not-published"]);
    expect(validateCode(code)[0].line).toBe(2);
    expect(validateCode(code)[0].message).toContain("sceneview-web/viewer");
  });

  it("refuses AR, and names what works in a page", () => {
    const code = `const viewer = await SceneView.create('viewer');
const scene = new ARSceneView();`;
    expect(rules(code)).toEqual(["error web/ar-not-supported"]);
    expect(validateCode(code)[0].message).toContain("<model-viewer>");
    expect(
      rules(`const viewer = await SceneView.create('viewer'); // no ARSceneView here`)
    ).toEqual([]);
  });

  it("refuses startRendering() on a viewer that does not have it", () => {
    expect(
      rules(`const viewer = await SceneView.modelViewer('viewer', '/chair.glb');
viewer.startRendering();`)
    ).toEqual(["error web/no-start-rendering"]);
    expect(
      rules(`import { modelViewer } from 'sceneview-web/viewer';
const viewer = await modelViewer('viewer', '/chair.glb');
viewer.startRendering();`)
    ).toEqual(["error web/no-start-rendering"]);
  });

  it("still reads Android code as Android code", () => {
    const code = `val viewer = remember { Viewer() }
viewer.show()
modelLoader.createModelInstanceAsync("models/chair.glb")`;
    expect(hasRule(code, "symbols/unknown-member")).toBe(true);
  });
});

// ─── symbols/* — existence checks against the generated .api index (#2760) ───

describe("symbols/unknown-member", () => {
  const RULE = "symbols/unknown-member";

  it("rejects the canonical hallucination with the right suggestion", () => {
    // The exact failure mode from the issue: a method that does not exist,
    // structurally close to the real `loadModelInstanceAsync`.
    const code = `modelLoader.createModelInstanceAsync("models/chair.glb")`;
    const issues = validateCode(code).filter((i) => i.rule === RULE);
    expect(issues).toHaveLength(1);
    expect(issues[0].severity).toBe("error");
    expect(issues[0].message).toContain("`loadModelInstanceAsync`");
  });

  it("accepts every real loader call", () => {
    const code = `
      val instances = modelLoader.createInstancedModel("models/chair.glb", 4)
      val model = modelLoader.loadModelInstanceAsync("https://example.com/x.glb")
      val mat = materialLoader.createColorInstance(color)
      modelLoader.clear()
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does not flag Kotlin stdlib scope functions on a loader", () => {
    const code = `modelLoader.apply { clear() }`;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does not flag chained calls through a loader property", () => {
    // The receiver of `createScene()` is `engine`, not the loader — the
    // member check must only look at direct `loader.member(` calls.
    const code = `modelLoader.engine.createScene()`;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does not flag a receiver rebound to a non-loader type (PR #2814 finding #3)", () => {
    // The snippet redefines `modelLoader` as its own repository — checking
    // its members against the SceneView ModelLoader would be a false
    // positive. Exact reviewer snippet.
    const code = `
      class MyRepository { fun fetchAll(): List<String> = emptyList() }

      fun load() {
          val modelLoader = MyRepository()
          modelLoader.fetchAll()
      }
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("keeps checking when the rebinding IS the real loader", () => {
    // `val modelLoader = rememberModelLoader(engine)` is the canonical
    // pattern — the bogus-member check must survive it.
    const code = `
      val modelLoader = rememberModelLoader(engine)
      val i = modelLoader.createModelInstanceAsync("m.glb")
    `;
    expect(hasRule(code, RULE)).toBe(true);
  });

  it("keeps checking a loader obtained as a property or with a type annotation", () => {
    const viaProperty = `
      val modelLoader = sceneView.modelLoader
      modelLoader.createModelInstanceAsync("m.glb")
    `;
    expect(hasRule(viaProperty, RULE)).toBe(true);
    const viaAnnotation = `
      val modelLoader: ModelLoader = provide()
      modelLoader.createModelInstanceAsync("m.glb")
    `;
    expect(hasRule(viaAnnotation, RULE)).toBe(true);
  });
});

describe("symbols/unknown-type", () => {
  const RULE = "symbols/unknown-type";

  it("rejects a close-typo node type with a suggestion", () => {
    const code = `ModellNode(modelInstance = instance)`;
    const issues = validateCode(code).filter((i) => i.rule === RULE);
    expect(issues).toHaveLength(1);
    expect(issues[0].message).toContain("`ModelNode`");
  });

  it("rejects a made-up node type even with no close suggestion", () => {
    const code = `HologramNode(size = Size(1f))`;
    expect(hasRule(code, RULE)).toBe(true);
  });

  it("accepts real node classes, factories and Scene composables", () => {
    const code = `
      ModelNode(modelInstance = instance)
      SplatNode(splat = splat)
      WallPlacementScene(engine = engine)
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("leaves migration-covered legacy names to migration/old-api", () => {
    const code = `PlacementNode(engine)`;
    expect(hasRule(code, RULE)).toBe(false);
    expect(hasRule(code, "migration/old-api")).toBe(true);
  });

  it("still flags a made-up type next to a declared one", () => {
    // The locally-declared exemption must not blanket the whole snippet.
    const code = `
      class CursorNode(engine: Engine) : Node(engine)
      val a = CursorNode(engine)
      val b = HologramNode(engine)
    `;
    const issues = validateCode(code).filter((i) => i.rule === RULE);
    expect(issues).toHaveLength(1);
    expect(issues[0].message).toContain("`HologramNode`");
  });
});

describe("symbols/missing-argument", () => {
  const RULE = "symbols/missing-argument";
  const messages = (code: string) =>
    validateCode(code)
      .filter(({ rule }) => rule === RULE)
      .map(({ message }) => message);

  it("requires the placement, state and content of an AutoPlacementNode", () => {
    expect(messages("AutoPlacementNode()")[0]).toContain("placement");
    expect(messages("AutoPlacementNode(placement, state)")[0]).toContain("content");
  });

  it("accepts a ViewNode with just UI in 3D and AR, but still requires the UI", () => {
    expect(
      validateCode('SceneView { ViewNode { Button(onClick = {}) { Text("Use gold") } } }')
    ).toEqual([]);
    expect(
      validateCode('ARSceneView { AnchorNode(anchor) { ViewNode { Text("Here") } } }')
    ).toEqual([]);
    expect(messages("SceneView { ViewNode() }")[0]).toContain("viewContent");
  });

  it("names the argument and where it comes from", () => {
    expect(messages("val modelLoader = rememberModelLoader()")).toHaveLength(1);
    expect(messages("SceneView { ModelNode(scaleToUnits = 1f) }")[0]).toContain("`modelInstance:");
  });

  it("accepts positional, named and trailing arguments, strings included", () => {
    expect(
      messages(`
        val loader = rememberModelLoader(engine)
        SceneView {
          ImageNode("images/poster.png")
          LightNode(LightManager.Type.POINT) { CubeNode() }
          ViewNode { Text("Hi") }
        }
      `)
    ).toEqual([]);
  });

  it("accepts any overload, and the node class", () => {
    const code = `
      val camera = rememberNode { CameraNode(engine) }
      val root = rememberNode(engine)
      val poster = remember { ImageNode(materialLoader = loader, bitmap = image) }
    `;
    expect(validateCode(code)).toEqual([]);
  });

  it("ignores an argument that the author left out on purpose", () => {
    expect(messages("SceneView { ModelNode(/* ... */) }")).toEqual([]);
    expect(messages("SceneView { ModelNode(…) }")).toEqual([]);
  });
});

describe("symbols/missing-import", () => {
  const RULE = "symbols/missing-import";
  const file = (imports: string) => `
import androidx.compose.runtime.Composable
import io.github.sceneview.SceneView
${imports}
@Composable
fun SkyScreen() {
    val engine = rememberEngine()
    SceneView(engine = engine) {
        DynamicSkyNode(timeOfDay = 8f)
        CubeNode(position = Position(y = 1f))
    }
}`;

  it("lists the SceneView imports that a whole file misses", () => {
    const [issue] = validateCode(file("")).filter(({ rule }) => rule === RULE);
    expect(issue.message).toContain("`import io.github.sceneview.rememberEngine`");
    expect(issue.message).toContain("`import io.github.sceneview.node.DynamicSkyNode`");
    expect(issue.message).toContain("`import io.github.sceneview.math.Position`");
    expect(issue.message).not.toContain("CubeNode");
  });

  it("accepts explicit and wildcard imports", () => {
    const imports = [
      "import io.github.sceneview.*",
      "import io.github.sceneview.math.Position",
      "import io.github.sceneview.node.*",
    ];
    expect(hasRule(file(imports.join("\n")), RULE)).toBe(false);
  });

  it("ignores an excerpt, the user's own functions and the names of other libraries", () => {
    expect(hasRule("SceneView(engine = rememberEngine()) { }", RULE)).toBe(false);
    const own = `
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Size
@Composable
fun DebugOverlay() { draw(Size(1f, 1f)) }
@Composable
fun Screen() { DebugOverlay() }`;
    expect(hasRule(own, RULE)).toBe(false);
  });
});

describe("adaptive rendering on Android", () => {
  it("accepts the real providers, a fixed comparison and an explicit override", () => {
    expect(
      validateCode(`
      import io.github.sceneview.AdaptiveSavings
      import io.github.sceneview.ExperimentalSceneViewApi
      import io.github.sceneview.LocalAdaptiveSavings
      import io.github.sceneview.LocalRenderQuality
      import io.github.sceneview.RenderQuality
      import io.github.sceneview.SceneView

      @OptIn(ExperimentalSceneViewApi::class)
      @Composable fun Viewer() {
        CompositionLocalProvider(
          LocalRenderQuality provides RenderQuality.Adaptive,
          LocalAdaptiveSavings provides AdaptiveSavings(noAntiAliasing = true)
        ) {
          SceneView { }
          SceneView(renderQuality = RenderQuality.Default) { }
        }
      }
    `)
    ).toEqual([]);
    expect(hasRule("SceneView(renderQuality = RenderQuality.Auto)", "symbols/unknown-choice")).toBe(
      true
    );
    expect(
      hasRule("import io.github.sceneview.ar.LocalRenderQuality", "symbols/unknown-import")
    ).toBe(true);
  });

  it("warns when a fixed preset application cannot learn from gestures", () => {
    const rule = "api/adaptive-quality";
    for (const code of [
      "ARSceneView(renderQuality = RenderQuality.Adaptive) { }",
      "view.applyRenderQuality(RenderQuality.Adaptive)",
    ])
      expect(hasRule(code, rule)).toBe(true);
    for (const code of [
      "SceneView(renderQuality = RenderQuality.Adaptive) { }",
      "ARSceneView(renderQuality = RenderQuality.Performance) { }",
      'val hint = "ARSceneView(renderQuality = RenderQuality.Adaptive)"',
      "import other.RenderQuality\nview.applyRenderQuality(RenderQuality.Adaptive)",
      "ARSceneView { SceneView(renderQuality = RenderQuality.Adaptive) { } }",
    ])
      expect(hasRule(code, rule)).toBe(false);
  });
});

describe("symbols/unknown-import", () => {
  const RULE = "symbols/unknown-import";

  it("recognizes the same screen projection in 3D and AR", () => {
    const code =
      "import io.github.sceneview.utils.screenToPlane\nview.screenToPlane(x, y, through = node.worldPosition)";
    expect(validateCode(code)).toEqual([]);
    const issues = validateCode("import io.github.sceneview.ar.screenToPlane");
    expect(issues.find((issue) => issue.rule === RULE)?.message).toContain(
      "io.github.sceneview.utils.screenToPlane"
    );
  });

  it("explains how to choose a plane when the touch has no depth", () => {
    const project = (args: string) =>
      validateCode(`import io.github.sceneview.utils.screenToPlane\nview.screenToPlane(${args})`);
    expect(project("x, y,")[0]?.message).toContain("through = node.worldPosition");
    expect(project("x, y, Position()")).toEqual([]);
  });

  it("rejects an import of a nonexistent SceneView class", () => {
    const code = `import io.github.sceneview.node.ShadowNode`;
    expect(hasRule(code, RULE)).toBe(true);
  });

  it("gives the right package of a function imported from the wrong one", () => {
    const [issue] = validateCode("import io.github.sceneview.DynamicSkyNode").filter(
      ({ rule }) => rule === RULE
    );
    expect(issue.message).toContain("`import io.github.sceneview.node.DynamicSkyNode`");
  });

  it("says that a scope node needs no import", () => {
    const [issue] = validateCode("import io.github.sceneview.CubeNode").filter(
      ({ rule }) => rule === RULE
    );
    expect(issue.message).toContain("needs no import");
  });

  it("accepts class, composable-member and wildcard imports", () => {
    const code = `
import io.github.sceneview.SceneView
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.*
import io.github.sceneview.rememberEngine
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("ignores non-SceneView imports entirely", () => {
    const code = `
import androidx.compose.ui.Modifier
import com.google.android.filament.Engine
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("never sees web imports — they route to the web rule set", () => {
    // `io.github.sceneview.web.*` is not in the index (no committed dump),
    // but detectLanguage routes such snippets to WEB_RULES before the
    // symbol rules run. Guard the routing so this stays true.
    const code = `import io.github.sceneview.web.SceneView`;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("accepts typealias imports — Position, Rotation, … (PR #2814 finding #1)", () => {
    // Typealiases are erased from the .api dumps but recovered from the
    // Kotlin sources at generation time. llms.txt imports them everywhere.
    const code = `
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Color
import io.github.sceneview.model.ModelInstance
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("accepts a Companion import of a real class (PR #2814 finding #4)", () => {
    const code = `import io.github.sceneview.node.ModelNode.Companion`;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("skips aliased imports — tolerated false negative, never a false positive", () => {
    // `import … as MN` doesn't match the end-of-line anchor: even a bogus
    // aliased import goes unchecked rather than risking a wrong flag.
    const code = `
import io.github.sceneview.node.ModelNode as MN
import io.github.sceneview.node.ShadowNode as SN
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

describe("symbols/unknown-remember-helper", () => {
  const RULE = "symbols/unknown-remember-helper";

  it("warns on an invented SceneView-ish remember helper, with suggestion", () => {
    const code = `val instance = rememberModelInstanceAsync(modelLoader, "models/x.glb")`;
    const issues = validateCode(code).filter((i) => i.rule === RULE);
    expect(issues).toHaveLength(1);
    expect(issues[0].severity).toBe("warning");
    expect(issues[0].message).toContain("`rememberModelInstance`");
  });

  it("accepts every real remember helper", () => {
    const code = `
      val engine = rememberEngine()
      val modelLoader = rememberModelLoader(engine)
      val view = rememberView(engine)
      val instance = rememberModelInstance(modelLoader, "models/x.glb")
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does not flag non-SceneView Compose helpers", () => {
    const code = `
      val scope = rememberCoroutineScope()
      val state = rememberSaveable { mutableStateOf(0) }
      val nav = rememberNavController()
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

describe("AR placement", () => {
  it("accepts the automatic placement composable with all session hooks", () => {
    const code = `
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.AutoPlacementModel
import io.github.sceneview.ar.PlacementSurface
import io.github.sceneview.ar.rememberAutoPlacementState
import io.github.sceneview.ar.rememberHostLifecycle

val state = rememberAutoPlacementState()
AutoPlacementScene(
    assetReady = instance != null,
    state = state,
    surface = PlacementSurface.WALL,
    cameraStream = stream,
    sessionConfiguration = { _, config -> config.cloudAnchorMode = Config.CloudAnchorMode.ENABLED },
    onSessionCreated = onCreated,
    onSessionResumed = onResumed,
    onSessionPaused = onPaused,
    onSessionUpdated = { _, frame -> onFrame(frame) },
    onSessionFailure = onFailure,
    lifecycle = rememberHostLifecycle(),
    sceneContent = { resolvedAnchor?.let { AnchorNode(anchor = it) } },
) { placement ->
    instance?.let { AutoPlacementModel(placement, state, it) }
}
`;
    expect(validateCode(code)).toEqual([]);
  });

  it("reports manual placement as deprecated and points wall placement to the wall variant", () => {
    const code = `import io.github.sceneview.ar.PlacementScene
PlacementScene(onPlaced = { anchor -> AnchorNode(anchor = anchor) })
io.github.sceneview.ar.WallPlacementScene(onPlaced = { anchor -> AnchorNode(anchor = anchor) })`;
    const issues = validateCode(code);
    expect(issues).toMatchObject([
      { severity: "warning", rule: "ar/deprecated-manual-placement", line: 2 },
      { severity: "warning", rule: "ar/deprecated-manual-placement", line: 3 },
    ]);
    expect(issues[0].message).toContain("AutoPlacementScene");
    expect(issues[1].message).toContain("PlacementSurface.WALL");
  });

  it("ignores local declarations, comments and string literals", () => {
    const code = `
fun PlacementScene() {}
PlacementScene()
// WallPlacementScene()
val documentation = "WallPlacementScene()"
/* WallPlacementScene() */
`;
    expect(validateCode(code)).toEqual([]);
  });
});

describe("symbols/* — false-positive guard on real canonical snippets", () => {
  it("the llms.txt hello-world passes with zero symbols/* issues", () => {
    const code = `
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun ModelViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val modelInstance = rememberModelInstance(modelLoader, "models/damaged_helmet.glb")
    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
    ) {
        modelInstance?.let {
            ModelNode(modelInstance = it, scaleToUnits = 1.0f)
        }
    }
}
`;
    const symbolIssues = validateCode(code).filter((i) => i.rule.startsWith("symbols/"));
    expect(symbolIssues).toEqual([]);
  });

  it("a real AR wall-placement snippet passes with zero symbols/* issues", () => {
    const code = `
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.WallPlacementScene
import io.github.sceneview.ar.rememberARCameraStream

@Composable
fun WallDemo() {
    val engine = rememberEngine()
    WallPlacementScene(
        engine = engine,
        onSeamChanged = { seam -> },
        onPlaced = { anchor -> },
    )
}
`;
    const symbolIssues = validateCode(code).filter((i) => i.rule.startsWith("symbols/"));
    expect(symbolIssues).toEqual([]);
  });

  it("a snippet's own *Scene wrapper and *Node subclass are not flagged", () => {
    // The SDK's naming idiom (WallPlacementScene, PhysicsNode) makes these suffixes
    // natural for user code — a declaration site must never be treated as a call into
    // an unknown SceneView symbol.
    const code = `
import io.github.sceneview.SceneView
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

class CustomShelfNode(engine: Engine) : Node(engine) {
}

@Composable
fun FurnitureShowcaseScene(modelPath: String) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val modelInstance = rememberModelInstance(modelLoader, modelPath)
    SceneView(engine = engine, modelLoader = modelLoader) {
        modelInstance?.let { ModelNode(modelInstance = it) }
    }
}

@Composable
fun App() {
    FurnitureShowcaseScene(modelPath = "models/shelf.glb")
}
`;
    const symbolIssues = validateCode(code).filter((i) => i.rule.startsWith("symbols/"));
    expect(symbolIssues).toEqual([]);
  });

  it("a locally-declared remember* helper is not flagged", () => {
    const code = `
import io.github.sceneview.rememberEngine

@Composable
fun rememberModelPool(engine: Engine): ModelPool {
    return remember(engine) { ModelPool(engine) }
}

@Composable
fun Viewer() {
    val engine = rememberEngine()
    val pool = rememberModelPool(engine)
}
`;
    const helperIssues = validateCode(code).filter(
      (i) => i.rule === "symbols/unknown-remember-helper"
    );
    expect(helperIssues).toEqual([]);
  });
});

// ─── Code that is right ──────────────────────────────────────────────────────

describe("code that is right gives no report", () => {
  it("on words that Swift and JavaScript also use", () => {
    const code = `
      import androidx.lifecycle.ViewModel
      // Reconstruct the list of parts, then document.parts shows it.
      class PartsViewModel(val document: Document) : ViewModel() {
        val count = document.parts.size
      }
    `;
    expect(validateCode(code)).toEqual([]);
    expect(formatValidationReport([], code)).toContain("compileDebugKotlin");
  });

  it("on what the app owns", () => {
    const code = `
      import com.example.shop.PriceTagNode
      import com.example.shop.glowMaterial
      import com.google.maps.android.compose.rememberCameraPositionState
      fun ModelLoader.loadHero() = createModelInstance("models/hero.glb")
      @Composable
      fun Shop(modelLoader: ModelLoader, materialLoader: MaterialLoader) {
        val map = rememberCameraPositionState()
        val hero = remember { modelLoader.loadHero() }
        val glow = remember { materialLoader.glowMaterial() }
        val ballNode = remember(engine) { SphereNode(engine, radius = 0.1f) }
        DisposableEffect(Unit) { onDispose { ballNode.destroy(); recognizer.destroy() } }
        SceneView { PriceTagNode(hero, glow, ballNode) }
      }
    `;
    const reports = validateCode(code).filter(
      ({ rule }) => rule !== "composable/prefer-remember-model-instance"
    );
    expect(reports).toEqual([]);
  });

  it("on the answers of AI agents that :sceneview and :arsceneview compile as tests", () => {
    const files = ["sceneview", "arsceneview"].flatMap((module) => {
      const folder = new URL(
        `../../${module}/src/test/java/io/github/sceneview/agentcompat/`,
        import.meta.url
      );
      return readdirSync(folder, { recursive: true })
        .map(String)
        .filter((file) => file.endsWith(".kt"))
        .map((file) => ({ file, code: readFileSync(new URL(file, folder), "utf8") }));
    });
    const errors = files.flatMap(({ file, code }) =>
      validateCode(code)
        .filter(({ severity }) => severity === "error")
        .map(({ rule, line, message }) => `${file}:${line} ${rule}: ${message}`)
    );
    expect(errors).toEqual([]);
    expect(files.length).toBeGreaterThan(70);
  });
});

describe("what AI answers still got wrong, and the compiler or the eye found", () => {
  const rulesOf = (code: string) => validateCode(code).map(({ rule }) => rule);

  it("reports an enum entry that does not exist, with those that do", () => {
    const issues = validateCode(`
      import io.github.sceneview.SurfaceType
      @Composable fun Thumbnail() { SceneView(surfaceType = SurfaceType.TextureView) }
    `);
    const issue = issues.find(({ rule }) => rule === "symbols/unknown-choice");
    expect(issue?.severity).toBe("error");
    expect(issue?.message).toBe(
      "`SurfaceType.TextureView` does not exist. `SurfaceType` has `SurfaceType.Surface`, `SurfaceType.TextureSurface`."
    );
  });

  it.each([
    "import io.github.sceneview.SurfaceType\nval a = SurfaceType.TextureSurface",
    "import io.github.sceneview.ar.PlacementSize\nval a = PlacementSize.FitInto(Size(1f))",
    "import com.example.SurfaceType\nval a = SurfaceType.TextureView",
    "enum class SurfaceType { TextureView }\nval a = SurfaceType.TextureView",
    "// SurfaceType.TextureView does not exist",
  ])("accepts %j", (code) => {
    expect(rulesOf(code)).not.toContain("symbols/unknown-choice");
  });

  it("reports a class where its instance goes", () => {
    const rule = "symbols/class-as-value";
    const issues = validateCode("SceneView(frameRatePolicy = FrameRatePolicy.Continuous, a = 1)");
    expect(issues.find((issue) => issue.rule === rule)?.message).toBe(
      "`FrameRatePolicy.Continuous` is a class, not a value: create one with `FrameRatePolicy.Continuous(maxFps:Int?=null)`."
    );
    for (const code of [
      "SceneView(frameRatePolicy = FrameRatePolicy.Continuous())",
      "AutoPlacementModel(size = PlacementSize.RealWorld)",
      "SceneView(surfaceType = SurfaceType.TextureSurface)",
      "typealias Ready = ModelLoadState.Ready",
      "val failed = state is ModelLoadState.Failed",
      "val same = type == ModelLoadState.Failed",
      "val type = ModelLoadState.Failed::class",
    ]) {
      expect(rulesOf(code), code).not.toContain(rule);
    }
  });

  it("reports the import of a modifier that its container gives", () => {
    const rule = "compose/scope-member-import";
    const layout = "import androidx.compose.foundation.layout";
    const code = `${layout}.Column\n${layout}.weight\nText("a", Modifier.weight(1f))`;
    expect(validateCode(code).find((issue) => issue.rule === rule)?.line).toBe(2);
    expect(rulesOf(`${layout}.fillMaxSize\nText("a", Modifier.weight(1f))`)).not.toContain(rule);
  });

  it("reports a nullable const val", () => {
    const rule = "kotlin/const-val-nullable";
    expect(rulesOf("private const val PAINT: String? = null")).toContain(rule);
    expect(
      rulesOf('private const val PAINT: String = "a"\nval other: String? = null')
    ).not.toContain(rule);
  });

  it("reports the collision Quaternion given to a node", () => {
    const code = (type: string) => `
      import ${type}
      AnchorNode(anchor) { ModelNode(model, apply = { quaternion = Quaternion.fromAxisAngle(Float3(1f), 90f) }) }
    `;
    expect(rulesOf(code("io.github.sceneview.collision.Quaternion"))).toContain(
      "symbols/collision-quaternion"
    );
    expect(rulesOf(code("dev.romainguy.kotlin.math.Quaternion"))).not.toContain(
      "symbols/collision-quaternion"
    );
  });

  it("asks for a linear color where a material factor is linear", () => {
    const rule = "api/srgb-material-factor";
    for (const code of [
      "material.setBaseColorFactor(colorOf(swatch))",
      "material.setEmissiveFactor(colorOf(Color.Red))",
      "val paint = colorOf(swatch)\nmaterial.setBaseColorFactor(paint)",
    ]) {
      expect(rulesOf(code), code).toContain(rule);
    }
    for (const code of [
      "material.setBaseColorFactor(colorOf(swatch).toLinearSpace())",
      "val paint = colorOf(swatch).toLinearSpace()\nmaterial.setBaseColorFactor(paint)",
      "material.setBaseColorFactor(colorOf(0.2f, 0.4f, 0.8f))",
      "material.setBaseColorFactor(colorOf(rgb = 0.5f))",
      "material.setColor(colorOf(swatch))",
    ]) {
      expect(rulesOf(code), code).not.toContain(rule);
    }
  });

  it("accepts every sample this server gives", () => {
    const errors = Object.values(SAMPLES)
      .filter(({ language = "kotlin" }) => language === "kotlin")
      .flatMap(({ id, code }) =>
        validateCode(code)
          .filter(({ severity }) => severity === "error")
          .map(({ rule, message }) => `${id} ${rule}: ${message}`)
      );
    expect(errors).toEqual([]);
  });
});

describe("migration/old-api — SceneView held as an Android View", () => {
  const RULE = "migration/old-api";

  it("refuses a field or a findViewById of that type", () => {
    for (const code of [
      "lateinit var sceneView: ArSceneView",
      "val sceneView = findViewById<SceneView>(R.id.sceneView)",
      "private val arSceneView: ARSceneView by lazy { binding.sceneView }",
    ]) {
      const [issue] = validateCode(code).filter((each) => each.rule === RULE);
      expect(issue?.severity).toBe("error");
      expect(issue.message).toContain("composables in 4.x");
    }
  });

  it("accepts the composables and their scopes", () => {
    const code = `
      val scope: ARSceneScope? = null
      SceneView(modifier = Modifier.fillMaxSize()) { }
      ARSceneView(modifier = Modifier.fillMaxSize()) { }
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

describe("Android taps and frequently guessed calls", () => {
  it("accepts confirmed taps", () => {
    const code = `SceneView(onTap = { hit -> println(hit.node to hit.worldPosition) })
ARSceneView(onTap = { it.createAnchorOrNull() }, onPlaneTap = { hit, plane -> place(hit, plane) })
ARSceneView(onTap = { hit -> pair(hit.x, hit.y) { a, b -> hit.plane } })
ARSceneView(onTap = { place(it.x, it.y); val done: (Int) -> Unit = {} })
ARSceneView(onPlaneTap = { hit, _ -> anchor = hit.createAnchor() })`;
    expect(validateCode(code).filter((issue) => issue.severity === "error")).toEqual([]);
  });

  it("corrects the two other spellings of a tap", () => {
    const said = (code: string) =>
      validateCode(code)
        .filter((issue) => issue.rule === "api/on-tap")
        .map((issue) => issue.message)
        .join();
    expect(said("ARSceneView(onTap = { hitResult, _ -> place(hitResult) })")).toContain(
      "onPlaneTap = { hit, plane -> … }"
    );
    expect(said("SceneView(onTap = { event, node -> select(node) })")).toContain("one `SceneTap`");
    expect(said("ARSceneView(onTap = { hit -> anchor = hit.createAnchor() })")).toContain(
      "createAnchorOrNull"
    );
  });

  it.each(["ar.rememberOnGestureListener", "splat.rememberSplatCloud"])(
    "points a guessed import of %s at the real one",
    (path) => {
      const [issue] = validateCode(`import io.github.sceneview.${path}`);
      expect(issue.message).toContain(`import io.github.sceneview.${path.split(".")[1]}`);
    }
  );

  it("explains how to configure a composable returning Unit", () => {
    const [issue] = validateCode(`SceneView {
      ModelNode(modelInstance = model()). /* configure */ apply { isEditable = true }
    }`).filter((issue) => issue.rule === "api/model-node-apply");
    expect(issue.line).toBe(2);
    expect(issue.message).toContain("isEditable = true, apply = {");
    expect(
      hasRule(
        `SceneView {
      ModelNode(modelInstance = model, apply = { isScaleEditable = false })
      remember { ModelNode(model).apply { isEditable = true } }
      // ModelNode(model).apply {}
    }`,
        "api/model-node-apply"
      )
    ).toBe(false);
  });

  it("points long channel names at the actual colorOf parameters", () => {
    const call = "colorOf(red = 1f, green = 0f, blue = 0f, alpha = 1f)";
    expect(validateCode("import io.github.sceneview.math.colorOf\n" + call)[0]?.message).toContain(
      "colorOf(r = 1f, g = 0f, b = 0f, a = 1f)"
    );
    expect(hasRule("import own.colors.colorOf\n" + call, "symbols/unknown-parameter")).toBe(false);
    expect(
      hasRule("colorOf(Color(red = 1f, green = 0f, blue = 0f))", "symbols/unknown-parameter")
    ).toBe(false);
  });

  it("distinguishes plane detection from the grid", () => {
    const issues = validateCode("ARSceneView(planeDetection = false)");
    expect(issues.find((issue) => issue.rule === "symbols/unknown-parameter")?.message).toContain(
      "Config.PlaneFindingMode.DISABLED"
    );
  });

  it.each(["SceneViewer", "ModelSource", "model.ModelSource"])(
    "points %s to the Compose Multiplatform module",
    (name) => {
      const issues = validateCode("import io.github.sceneview." + name);
      expect(issues[0]?.message).toContain(
        "import io.github.sceneview.compose." + name.split(".").pop()
      );
    }
  );
});
