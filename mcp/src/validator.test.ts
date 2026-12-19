import { describe, expect, it } from "vitest";
import { LATEST_SCENEVIEW_RELEASE } from "./generated/version.js";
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
sceneview = { module = "io.github.sceneview:sceneview", version = "4.72.0" }
`;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("names the 4.18.0 fallback for AGP 8 toolchains", () => {
    const code = `implementation("io.github.sceneview:sceneview:2.2.1")`;
    const [issue] = validateCode(code).filter((i) => i.rule === RULE);
    expect(issue.message).toContain("io.github.sceneview:sceneview:4.18.0");
  });

  it("does NOT fire for SceneView 4.x dependencies", () => {
    const code = `
implementation("io.github.sceneview:sceneview:4.72.0")
implementation("io.github.sceneview:sceneview:4.0.0")
`;
    expect(hasRule(code, RULE)).toBe(false);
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

describe("ar/depth-off-on-running-session", () => {
  const RULE = "ar/depth-off-on-running-session";
  const AUTO = "Config.DepthMode.AUTOMATIC";
  const OFF = "Config.DepthMode.DISABLED";

  it("flags a state that switches depth off", () => {
    for (const code of [
      `var on by remember { mutableStateOf(true) }
ARSceneView(depthMode = if (on) ${AUTO} else ${OFF}) { }`,
      `var on by remember { mutableStateOf(true) }
val mode = if (on) ${AUTO} else ${OFF}
ARSceneView(depthMode = mode) { }`,
      `var mode by remember { mutableStateOf(${AUTO}) }
Button(onClick = { mode = ${OFF} }) { }
ARSceneView(depthMode = mode) { }`,
    ]) {
      expect(hasRule(code, RULE), code).toBe(true);
    }
  });

  it("accepts a fixed mode, a new session, and a state that never disables it", () => {
    for (const code of [
      `ARSceneView(depthMode = ${OFF}) { }`,
      `ARSceneView(depthMode = if (session.isDepthModeSupported(${AUTO})) ${AUTO} else ${OFF}) { }`,
      `var on by remember { mutableStateOf(true) }
key(on) { ARSceneView(depthMode = if (on) ${AUTO} else ${OFF}) { } }`,
      `var raw by remember { mutableStateOf(true) }
ARSceneView(depthMode = if (raw) Config.DepthMode.RAW_DEPTH_ONLY else ${AUTO}) { }`,
    ]) {
      expect(hasRule(code, RULE), code).toBe(false);
    }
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

  it("does NOT fire when guarded with !!", () => {
    const code = `
      val instance = rememberModelInstance(modelLoader, "models/chair.glb")
      ModelNode(modelInstance = instance!!, scaleToUnits = 1f)
    `;
    expect(hasRule(code, RULE)).toBe(false);
  });

  it("does NOT fire when rememberModelInstance is not assigned to a var", () => {
    const code = `ModelNode(modelInstance = someOtherInstance, scaleToUnits = 1f)`;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

// ─── api/light-node-trailing-lambda ──────────────────────────────────────────

describe("api/light-node-trailing-lambda", () => {
  const RULE = "api/light-node-trailing-lambda";

  it("fires on trailing lambda syntax", () => {
    const code = `LightNode(engine = engine, type = LightManager.Type.SUN) { intensity(100_000f) }`;
    expect(hasRule(code, RULE)).toBe(true);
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

// ─── api/reflection-probe-missing-camera ─────────────────────────────────────

describe("api/reflection-probe-missing-camera", () => {
  const RULE = "api/reflection-probe-missing-camera";

  it("fires when ReflectionProbeNode has no cameraPosition", () => {
    const code = `ReflectionProbeNode(filamentScene = scene, environment = env)`;
    expect(hasRule(code, RULE)).toBe(true);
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

describe("symbols/unknown-parameter", () => {
  const RULE = "symbols/unknown-parameter";

  it("fires on a named argument the composable does not have", () => {
    const issue = validateCode(`SceneView { ModelNode(modelInstance = model, onTap = { }) }`).find(
      (i) => i.rule === RULE
    );
    expect(issue?.message).toContain("`ModelNode` has no parameter `onTap`");
    expect(issue?.message).toContain("scaleToUnits");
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
        TextNode(text = "a, b = c", fontSize = if (zoom == 2) 48f else 24f)
      }
    `;
    expect(hasRule(code, RULE)).toBe(false);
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

  it("fires when rememberModelInstance used without modelLoader", () => {
    const code = `val m = rememberModelInstance(loader, "models/chair.glb")`;
    // 'loader' not 'modelLoader' — but the rule checks for the string "modelLoader"
    expect(hasRule(code, RULE)).toBe(true);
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

// ─── Web (Kotlin/JS) validation rules ──────────────────────────────────────

describe("web/ar-not-supported", () => {
  const RULE = "web/ar-not-supported";

  it("fires when ARScene used in web code", () => {
    const code = `
import io.github.sceneview.web.SceneView
import kotlinx.browser.document
ARSceneView(modifier = Modifier.fillMaxSize())
`;
    expect(hasRule(code, RULE)).toBe(true);
  });

  it("does not fire for 3D-only web code", () => {
    const code = `
import io.github.sceneview.web.SceneView
import kotlinx.browser.document
SceneView.create(canvas = canvas, configure = {})
`;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

describe("web/missing-start-rendering", () => {
  const RULE = "web/missing-start-rendering";

  it("fires when SceneView.create used without startRendering", () => {
    const code = `
import io.github.sceneview.web.SceneView
SceneView.create(canvas = canvas, configure = {}, onReady = { })
`;
    expect(hasRule(code, RULE)).toBe(true);
  });

  it("does not fire when startRendering is called", () => {
    const code = `
import io.github.sceneview.web.SceneView
SceneView.create(canvas = canvas, configure = {}, onReady = { it.startRendering() })
`;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

describe("web/missing-canvas-resize", () => {
  const RULE = "web/missing-canvas-resize";

  it("fires when canvas not sized before SceneView.create", () => {
    const code = `
import io.github.sceneview.web.SceneView
val canvas = document.getElementById("c") as HTMLCanvasElement
SceneView.create(canvas = canvas, configure = {}, onReady = { it.startRendering() })
`;
    expect(hasRule(code, RULE)).toBe(true);
  });

  it("does not fire when clientWidth is used", () => {
    const code = `
import io.github.sceneview.web.SceneView
val canvas = document.getElementById("c") as HTMLCanvasElement
canvas.width = canvas.clientWidth
SceneView.create(canvas = canvas, configure = {}, onReady = { it.startRendering() })
`;
    expect(hasRule(code, RULE)).toBe(false);
  });
});

describe("web language detection", () => {
  it("detects kotlin-js from sceneview.web import", () => {
    const code = `import io.github.sceneview.web.SceneView`;
    // Should not trigger Android-only rules
    expect(hasRule(code, "threading/filament-off-main-thread")).toBe(false);
  });

  it("detects kotlin-js from kotlinx.browser import", () => {
    const code = `
import kotlinx.browser.document
val canvas = document.getElementById("c") as HTMLCanvasElement
SceneView.create(canvas = canvas, configure = {}, onReady = { it.startRendering() })
`;
    // Should trigger web rules, not Android rules
    expect(hasRule(code, "web/missing-canvas-resize")).toBe(true);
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

describe("symbols/unknown-import", () => {
  const RULE = "symbols/unknown-import";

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

  it("never sees web imports — they route to the kotlin-js rule set", () => {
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
