import { describe, expect, it } from "vitest";
import { formatMigrationResult, migrateCode } from "./migrate-code.js";

describe("migrateCode", () => {
  it("does not change SceneView() (already correct 3.0 name)", () => {
    const result = migrateCode(`SceneView(modifier = Modifier.fillMaxSize())`);
    expect(result.migratedCode).toContain("SceneView(");
    expect(result.changes).toHaveLength(0);
  });

  it("renames ArSceneView() to ARSceneView()", () => {
    const result = migrateCode(`ArSceneView(modifier = Modifier.fillMaxSize())`);
    expect(result.migratedCode).toContain("ARSceneView(");
    expect(result.changes.some((c) => c.rule === "rename-arsceneview-capitalization")).toBe(true);
  });

  it("replaces loadModelAsync with rememberModelInstance", () => {
    const result = migrateCode(`modelLoader.loadModelAsync("models/chair.glb")`);
    expect(result.migratedCode).toContain("rememberModelInstance");
    expect(result.migratedCode).toContain("models/chair.glb");
  });

  it("replaces Engine.create() with rememberEngine()", () => {
    const result = migrateCode(`val engine = Engine.create()`);
    expect(result.migratedCode).toContain("rememberEngine()");
    expect(result.migratedCode).not.toContain("Engine.create()");
  });

  it("removes manual engine.destroy()", () => {
    const result = migrateCode(`engine.destroy()`);
    expect(result.migratedCode).toContain("/* engine.destroy() removed");
  });

  it("keeps the code balanced when it removes a call from a one-line block", () => {
    const result = migrateCode(`DisposableEffect(Unit) { onDispose { engine.destroy() } }`);
    expect(result.migratedCode).toMatch(/\*\/ \} \}$/);
  });

  it("renames Scene and ARScene, but not Filament's Scene type", () => {
    const result = migrateCode(
      "Scene(modifier = m) { }\nARScene { }\nfun filamentScene(): Scene { return scene }"
    );
    expect(result.migratedCode).toBe(
      "SceneView(modifier = m) { }\nARSceneView { }\nfun filamentScene(): Scene { return scene }"
    );
  });

  it("declares the models of a childNodes list in the block", () => {
    const { migratedCode, changes } = migrateCode(`import io.github.sceneview.Scene
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes

Scene(
    modelLoader = modelLoader,
    childNodes = rememberNodes {
        add(
            ModelNode(
                modelInstance = modelLoader.createModelInstance("models/chair.glb"),
                scaleToUnits = 1f // meters
            )
        )
    },
    onFrame = { tick() }
)`);
    expect(migratedCode).toBe(`import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberModelInstance

SceneView(
    modelLoader = modelLoader,
    onFrame = { tick() }
) {
    rememberModelInstance(modelLoader, "models/chair.glb")?.let {
        ModelNode(
            modelInstance = it,
            scaleToUnits = 1f // meters
        )
    }
}`);
    expect(changes.map(({ rule }) => rule)).toEqual(["declare-child-nodes", "rename-scene-import"]);
  });

  it("accepts listOf, a positional instance and an instance created above", () => {
    const code = `Scene(childNodes = listOf(rememberNode { ModelNode(loader.createModelInstance(assetPath)) }, ModelNode(modelInstance = chair)))`;
    expect(migrateCode(code).migratedCode).toBe(`SceneView() {
    rememberModelInstance(loader, assetPath)?.let {
        ModelNode(modelInstance = it)
    }
    ModelNode(modelInstance = chair)
}`);
  });

  it("keeps the 2.x name of a call whose nodes it cannot translate", () => {
    const code = `import io.github.sceneview.ar.ARScene
val childNodes = rememberNodes()
ARScene(childNodes = childNodes, onSessionUpdated = { _, frame ->
    val hit = frame.hitTest(0f, 0f).firstOrNull() ?: return@ARScene
    childNodes += AnchorNode(engine, hit.createAnchor()).apply { addChildNode(model) }
})`;
    const { migratedCode, changes, warnings } = migrateCode(code);
    // \`ARSceneView\` has no \`childNodes\`: the new name would not compile.
    expect(migratedCode).toBe(code);
    expect(changes).toEqual([]);
    expect(warnings.join("\n")).toContain("ARSceneView(…) { anchor?.let { AnchorNode(anchor = it)");
    // A resource id is an Int, which \`rememberModelInstance\` does not take.
    const raw = "Scene(childNodes = listOf(ModelNode(loader.createModelInstance(R.raw.chair))))";
    expect(migrateCode(raw).migratedCode).toBe(raw);
  });

  it("renames the label with the function", () => {
    const code = `ARScene(onSessionUpdated = { _, frame -> if (done) return@ARScene; place(frame) })`;
    expect(migrateCode(code).migratedCode).toContain("return@ARSceneView;");
  });

  it("does not delete a call that still works", () => {
    const code = `ARSceneView { } // AR
anchorNode.addChildNode(modelNode)
node.worldPosition = Position(y = 1f)
view.setBackground(drawable)`;
    const { migratedCode, warnings } = migrateCode(code);
    expect(migratedCode).toBe(code);
    expect(warnings).toHaveLength(2);
  });

  it("uses the suspend loader in a coroutine", () => {
    const result = migrateCode(`scope.launch { val m = modelLoader.loadModel("models/a.glb") }`);
    expect(result.migratedCode).toContain(`modelLoader.loadModelInstance("models/a.glb")`);
  });

  it("moves LightNode settings from the trailing lambda to apply", () => {
    const result = migrateCode(
      `LightNode(type = LightManager.Type.SUN, direction = Direction(y = -1f)) {\n    intensity(1f)\n}`
    );
    expect(result.migratedCode).toBe(
      `LightNode(type = LightManager.Type.SUN, direction = Direction(y = -1f), apply = {\n    intensity(1f)\n})`
    );
  });

  it("leaves a LightNode block that declares child nodes", () => {
    const code = `LightNode(type = LightManager.Type.POINT) { SphereNode(radius = 0.1f) }`;
    expect(migrateCode(code).migratedCode).toBe(code);
  });

  it("leaves light settings in a child or a node constructor", () => {
    const code = `LightNode(type = LightManager.Type.POINT) {
      SphereNode(position = pose.position())
      SphereNode(position = position())
      pose.position()
      LightNode(type = LightManager.Type.POINT, apply = { intensity(500f) })
    }
    val sun = LightNode(renderEngine, LightManager.Type.SUN) { intensity(100_000f) }
    val point = LightNode(renderer.engine(), type = LightManager.Type.POINT) { intensity(500f) }
    val named = LightNode(engine = renderer, type = LightManager.Type.POINT) { intensity(500f) }`;
    expect(migrateCode(code)).toMatchObject({ migratedCode: code, changes: [], warnings: [] });
  });

  it("leaves application callbacks in their composable scope", () => {
    const code = `fun draw(intensity: (Float) -> Unit) {
      val position = { x: Float -> place(x) }
      LightNode(type = LightManager.Type.POINT) { intensity(500f); position(1f) }
    }`;
    expect(migrateCode(code).migratedCode).toBe(code);
  });

  it.each([
    "LightNode(type = LightManager.Type.SUN) { intensity(400f); SphereNode() }",
    "LightNode(type = LightManager.Type.POINT, apply = { falloff(2f) }) { intensity(400f) }",
    "LightNode(first, second) { intensity(400f) }",
    "LightNode(type = LightManager.Type.SUN) { intensity(remember { 400f }) }",
    "LightNode(type = LightManager.Type.SUN, // day\n) { intensity(400f) }",
    "LightNode(type = choose { LightNode(type = sun) { intensity(500f) } }) { intensity(400f) }",
    `LightNode(type = LightManager.Type.SUN) {
      intensity(400f)
      LightNode(type = LightManager.Type.POINT) { intensity(500f) }
    }`,
  ])("keeps an ambiguous light intact and explains where to edit it in %s", (call) => {
    // Even the independent Scene rename must wait for the manual review.
    const code = `Scene {\n  ${call}\n}`;
    const result = migrateCode(code);
    expect(result.migratedCode).toBe(code);
    expect(result.changes).toEqual([]);
    expect(result.warnings.join(" ")).toMatch(/LightNode.*line 2.*apply/);
    expect(formatMigrationResult(result)).toContain("Manual Attention Required");
  });

  it("moves only complete settings blocks and keeps offsets of sibling lights", () => {
    const code = `LightNode(type = LightManager.Type.SUN) {
      SphereNode(position = pose.position())
      LightNode(LightManager.Type.POINT) { intensity(400f); castShadows(true) }
      LightNode(type = LightManager.Type.SUN) { intensity(500f) }
    }`;
    const result = migrateCode(code);
    expect(result.migratedCode).toBe(`LightNode(type = LightManager.Type.SUN) {
      SphereNode(position = pose.position())
      LightNode(LightManager.Type.POINT, apply = { intensity(400f); castShadows(true) })
      LightNode(type = LightManager.Type.SUN, apply = { intensity(500f) })
    }`);
    expect(result.warnings).toEqual([]);
    expect(migrateCode(result.migratedCode).changes).toEqual([]);
  });

  it("removes Sceneform imports instead of inventing a SceneView one", () => {
    const result = migrateCode(`import com.google.ar.sceneform.Node`);
    expect(result.migratedCode).toBe("/* removed import: com.google.ar.sceneform.Node */");
  });

  it("replaces loadEnvironment with createHDREnvironment", () => {
    const result = migrateCode(`environmentLoader.loadEnvironment("environments/sky.hdr")`);
    expect(result.migratedCode).toContain("createHDREnvironment");
  });

  it("marks TransformableNode as removed", () => {
    const result = migrateCode(`val node = TransformableNode(system)`);
    expect(result.migratedCode).toContain("TransformableNode removed");
    expect(result.migratedCode).toContain("isEditable = true");
  });

  it("marks PlacementNode as removed", () => {
    const result = migrateCode(`val node = PlacementNode()`);
    expect(result.migratedCode).toContain("PlacementNode removed");
    expect(result.migratedCode).toContain("AnchorNode");
  });

  it("marks ViewRenderable as removed", () => {
    const result = migrateCode(`ViewRenderable.builder()`);
    expect(result.migratedCode).toContain("ViewRenderable removed");
    expect(result.migratedCode).toContain("ViewNode");
  });

  it("replaces loadMaterial with createMaterial", () => {
    const result = migrateCode(`materialLoader.loadMaterial("materials/custom.filamat")`);
    expect(result.migratedCode).toContain("createMaterial");
    expect(result.changes.some((c) => c.rule === "replace-materialLoader-loadMaterial")).toBe(true);
  });

  it("marks ArFragment as removed", () => {
    const result = migrateCode(`val fragment = ArFragment()`);
    expect(result.migratedCode).toContain("ArFragment removed");
    expect(result.migratedCode).toContain("ARSceneView");
  });

  it("replaces setRenderable with comment", () => {
    const result = migrateCode(`node.setRenderable(renderable)`);
    expect(result.migratedCode).toContain("ModelNode()");
  });

  it("replaces setParent with comment", () => {
    const result = migrateCode(`child.setParent(parent)`);
    expect(result.migratedCode).toContain("nest nodes as composables");
  });

  it("replaces onTapArPlane with comment", () => {
    const result = migrateCode(`fragment.onTapArPlane { hit, _, _ -> place(hit) }`);
    expect(result.migratedCode).toContain("onSingleTapConfirmed");
    expect(result.migratedCode).toContain("node == null");
    expect(result.migratedCode).toContain("createAnchorOrNull()");
    expect(result.migratedCode).not.toContain("onTouchEvent");
    expect(result.migratedCode).not.toContain("ACTION_UP");
  });

  it("adds warning for Dispatchers.IO with modelLoader", () => {
    const code = `
launch(Dispatchers.IO) {
    modelLoader.loadModelAsync("models/chair.glb")
}`;
    const result = migrateCode(code);
    expect(result.warnings.some((w) => w.includes("SIGABRT") || w.includes("Dispatchers.IO"))).toBe(
      true
    );
  });

  it("returns no changes for 3.x code", () => {
    const code = `
val engine = rememberEngine()
SceneView(engine = engine) {
    rememberModelInstance(modelLoader, "models/chair.glb")?.let { instance ->
        ModelNode(modelInstance = instance, scaleToUnits = 1.0f)
    }
}`;
    const result = migrateCode(code);
    expect(result.changes).toHaveLength(0);
  });

  it("adds warning for ModelRenderable.builder", () => {
    const result = migrateCode(`ModelRenderable.builder().setSource(context, uri)`);
    expect(result.warnings.length).toBeGreaterThan(0);
    expect(result.warnings[0]).toContain("ModelRenderable.builder");
  });

  it("applies multiple rules in one pass", () => {
    const code = `
import com.google.ar.sceneform.Node
val engine = Engine.create()
ArSceneView(modifier = Modifier.fillMaxSize())
modelLoader.loadModelAsync("models/chair.glb")
`;
    const result = migrateCode(code);
    expect(result.changes.length).toBeGreaterThanOrEqual(4);
    expect(result.migratedCode).toContain("rememberEngine");
    expect(result.migratedCode).toContain("ARSceneView(");
    expect(result.migratedCode).toContain("rememberModelInstance");
  });
});

describe("what a migration must leave alone", () => {
  it("keeps the texts and the comments of the app", () => {
    const code = `val label = "Scene (2026)"
// Scene (old) was here
val page = "ArFragment"
Scene(engine = engine) { }`;
    const { migratedCode, changes } = migrateCode(code);
    expect(migratedCode).toBe(code.replace("Scene(engine", "SceneView(engine"));
    expect(changes).toHaveLength(1);
  });

  it("imports what it writes when the loader is a parameter", () => {
    const { migratedCode, warnings } = migrateCode(`package app

import androidx.compose.runtime.Composable
import io.github.sceneview.Scene
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberNodes

@Composable
fun Viewer(modelLoader: ModelLoader) {
    Scene(
        modelLoader = modelLoader,
        childNodes = rememberNodes {
            add(ModelNode(modelInstance = modelLoader.createModelInstance("models/chair.glb")))
        }
    )
}
`);
    expect(migratedCode).toContain("rememberModelInstance(modelLoader,");
    expect(
      migratedCode.match(/^import io\.github\.sceneview\.rememberModelInstance$/gm)
    ).toHaveLength(1);
    expect(migratedCode).not.toMatch(/^import .*rememberNodes/m);
    expect(warnings).toEqual([]);
  });
});

describe("formatMigrationResult", () => {
  it("reports no changes for clean code", () => {
    const result = migrateCode(`SceneView(engine = engine) { }`);
    const formatted = formatMigrationResult(result);
    expect(formatted).toContain("No 2.x or 3.x patterns detected");
  });

  it("includes migrated code block", () => {
    const result = migrateCode(`ArSceneView(modifier = Modifier.fillMaxSize())`);
    const formatted = formatMigrationResult(result);
    expect(formatted).toContain("```kotlin");
    expect(formatted).toContain("ARSceneView(");
    expect(formatted).toContain("Changes Applied");
  });

  it("includes migration checklist", () => {
    const result = migrateCode(`ArSceneView(modifier = Modifier.fillMaxSize())`);
    const formatted = formatMigrationResult(result);
    expect(formatted).toContain("Migration Checklist");
    expect(formatted).toContain("rememberEngine");
  });
});
