import { describe, expect, it } from "vitest";
import {
  COLLISION_GUIDE,
  MATERIAL_GUIDE,
  MODEL_OPTIMIZATION_GUIDE,
  WEB_RENDERING_GUIDE,
} from "./extra-guides.js";
import { FILAMENT_WEB_NPM_VERSION } from "./generated/version.js";

// ─── Material Guide Tests ───────────────────────────────────────────────────

describe("MATERIAL_GUIDE", () => {
  it("separates the setters of a color material from those of a glTF material", () => {
    for (const setter of ["setColor", "setMetallic", "setRoughness", "setReflectance"]) {
      expect(MATERIAL_GUIDE).toContain(`\`${setter}\``);
    }
    expect(MATERIAL_GUIDE).toContain("material.setBaseColorFactor(");
    expect(MATERIAL_GUIDE).toContain("material.setMetallicFactor(");
    expect(MATERIAL_GUIDE).toContain("material.setRoughnessFactor(");
    expect(MATERIAL_GUIDE).not.toContain("setBaseColor(");
  });

  it("contains material recipes", () => {
    for (const look of ["Chrome", "Gold", "Rubber", "glass"]) {
      expect(MATERIAL_GUIDE).toContain(look);
    }
  });

  it("mentions IBL requirement for materials", () => {
    expect(MATERIAL_GUIDE).toContain("IBL");
    expect(MATERIAL_GUIDE).toContain("Image-Based Lighting");
    expect(MATERIAL_GUIDE).toContain("metallic surfaces appear black");
  });

  it("includes practical tips", () => {
    expect(MATERIAL_GUIDE).toContain("Tips");
    expect(MATERIAL_GUIDE).toContain("power-of-2");
    expect(MATERIAL_GUIDE).toContain("Normal maps");
  });
});

// ─── Collision Guide Tests ──────────────────────────────────────────────────

describe("COLLISION_GUIDE", () => {
  it("contains hit testing section", () => {
    expect(COLLISION_GUIDE).toContain("Hit Testing");
    expect(COLLISION_GUIDE).toContain("onTouchEvent");
    expect(COLLISION_GUIDE).toContain("isTouchable");
  });

  it("contains AR hit testing", () => {
    expect(COLLISION_GUIDE).toContain("AR Hit Testing");
    expect(COLLISION_GUIDE).toContain("hitTest");
    expect(COLLISION_GUIDE).toContain("ARScene");
  });

  it("taps a node through apply { onSingleTapConfirmed }, never by assigning onTouchEvent", () => {
    expect(COLLISION_GUIDE).toContain("apply = {");
    expect(COLLISION_GUIDE).toContain("onSingleTapConfirmed = { _ ->");
    expect(COLLISION_GUIDE).not.toMatch(/onTouchEvent\s*=\s*\{\s*hitResult/);
    expect(COLLISION_GUIDE).not.toContain("nodes are not touchable by default");
  });

  it("fills the AR tap-to-place example with a confirmed tap on empty space", () => {
    const ar = COLLISION_GUIDE.slice(
      COLLISION_GUIDE.indexOf("## AR Hit Testing"),
      COLLISION_GUIDE.indexOf("## Hit-Test from Your Own Code")
    );
    expect(ar).toContain("onSessionUpdated = { _, frame -> latestFrame = frame }");
    expect(ar).toContain("onSingleTapConfirmed = { event, node ->");
    expect(ar).toContain("if (node == null)");
    expect(ar).toContain("?.createAnchorOrNull()");
    expect(ar).toContain("AnchorNode(anchor = a)");
    expect(ar).not.toContain("onTouchEvent = {");
    expect(ar).toContain("import com.google.ar.core.Plane\n");
    expect(ar).toContain("import io.github.sceneview.ar.arcore.createAnchorOrNull\n");
    expect(ar).toContain("import io.github.sceneview.rememberOnGestureListener\n");
  });

  it("hit-tests the nodes with the CollisionSystem", () => {
    expect(COLLISION_GUIDE).toContain("collisionSystem.hitTest(event)");
    expect(COLLISION_GUIDE).not.toContain("Intersections");
  });

  it("describes the physics that exists", () => {
    expect(COLLISION_GUIDE).toContain("PhysicsNode(");
    expect(COLLISION_GUIDE).toContain("There is no physics world");
    expect(COLLISION_GUIDE).not.toContain("RigidBody");
    expect(COLLISION_GUIDE).toContain("gravity");
    expect(COLLISION_GUIDE).toContain("restitution");
  });

  it("includes practical tips", () => {
    expect(COLLISION_GUIDE).toContain("Tips");
    expect(COLLISION_GUIDE).toContain("isTouchable = false");
  });
});

// ─── Model Optimization Guide Tests ─────────────────────────────────────────

describe("MODEL_OPTIMIZATION_GUIDE", () => {
  it("contains polygon budget table by device tier", () => {
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("High-end");
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("Mid-range");
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("Low-end");
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("triangles");
  });

  it("contains file size targets", () => {
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("File Size Targets");
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("GLB");
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("Draco");
  });

  it("contains compression techniques", () => {
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("Draco Mesh Compression");
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("Meshopt");
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("KTX2");
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("Basis Universal");
  });

  it("contains gltf-transform CLI commands", () => {
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("gltf-transform");
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("npx");
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("simplify");
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("dedup");
  });

  it("contains texture optimization section", () => {
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("Texture Optimization");
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("1024x1024");
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("power-of-2");
  });

  it("contains LOD section", () => {
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("LOD");
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("Level of Detail");
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("ignores LOD extensions");
  });

  it("contains tools table", () => {
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("gltf.report");
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("Blender");
    expect(MODEL_OPTIMIZATION_GUIDE).toContain("glTF Validator");
  });
});

// ─── Web Rendering Guide Tests ──────────────────────────────────────────────

describe("WEB_RENDERING_GUIDE", () => {
  it("describes Filament.js WASM architecture", () => {
    expect(WEB_RENDERING_GUIDE).toContain("Filament.js");
    expect(WEB_RENDERING_GUIDE).toContain("WebAssembly");
    expect(WEB_RENDERING_GUIDE).toContain("WebGL2");
  });

  it("loads Filament before the package, at the pinned version", () => {
    const filament = WEB_RENDERING_GUIDE.indexOf(
      `cdn.jsdelivr.net/npm/filament@${FILAMENT_WEB_NPM_VERSION}/filament.js`
    );
    expect(filament).toBeGreaterThan(0);
    expect(WEB_RENDERING_GUIDE.indexOf("cdn.jsdelivr.net/npm/sceneview-web@")).toBeGreaterThan(
      filament
    );
  });

  it("contains IBL environment section", () => {
    expect(WEB_RENDERING_GUIDE).toContain("IBL Environment Lighting");
    expect(WEB_RENDERING_GUIDE).toContain("neutral IBL");
    expect(WEB_RENDERING_GUIDE).toContain("metallic surfaces appear black");
    expect(WEB_RENDERING_GUIDE).toContain("setEnvironmentWithSkybox");
  });

  it("names the passes that are on by default", () => {
    expect(WEB_RENDERING_GUIDE).toContain("SSAO");
    expect(WEB_RENDERING_GUIDE).toContain("Bloom");
    expect(WEB_RENDERING_GUIDE).toContain("TAA");
  });

  it("gives the fixed exposure and the light that fits it", () => {
    expect(WEB_RENDERING_GUIDE).toContain("f/12, 1/200 s, ISO 200");
    expect(WEB_RENDERING_GUIDE).toContain("lightIntensity");
  });

  it("contains Filament.js vs model-viewer comparison", () => {
    expect(WEB_RENDERING_GUIDE).toContain("model-viewer");
    expect(WEB_RENDERING_GUIDE).toContain("Procedural geometry");
    expect(WEB_RENDERING_GUIDE).toContain("Web component");
  });

  it("shows no Kotlin: the classes are on no registry", () => {
    expect(WEB_RENDERING_GUIDE).not.toContain("```kotlin");
    expect(WEB_RENDERING_GUIDE).toContain("on no registry");
  });

  it("contains web performance tips", () => {
    expect(WEB_RENDERING_GUIDE).toContain("Performance Tips");
    expect(WEB_RENDERING_GUIDE).toContain("stopRendering()");
    expect(WEB_RENDERING_GUIDE).toContain("dispose()");
  });
});
