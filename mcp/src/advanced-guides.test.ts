import { describe, expect, it } from "vitest";
import { ANIMATION_GUIDE, GESTURE_GUIDE, PERFORMANCE_TIPS } from "./advanced-guides.js";
import { SAMPLES } from "./samples.js";

// ─── Animation Guide Tests ───────────────────────────────────────────────────

describe("ANIMATION_GUIDE", () => {
  it("lets ModelNode play the embedded animations", () => {
    expect(ANIMATION_GUIDE).toContain("autoAnimate");
    expect(ANIMATION_GUIDE).toContain("animationName");
    expect(ANIMATION_GUIDE).toContain("animationCount");
    expect(ANIMATION_GUIDE).toContain(SAMPLES["animated-model"].code);
    expect(ANIMATION_GUIDE).toContain("pauseAt(node, clip, pausedSeconds)");
    expect(ANIMATION_GUIDE).toContain("resumeFrom(node, clip, pausedSeconds)");
  });

  it("uses the Compose spring, not an invented SceneView one", () => {
    expect(ANIMATION_GUIDE).toContain("Spring.StiffnessMedium");
    expect(ANIMATION_GUIDE).not.toContain("io.github.sceneview.core.animation");
  });

  it("contains property animation section with Compose integration", () => {
    expect(ANIMATION_GUIDE).toContain("animateFloatAsState");
    expect(ANIMATION_GUIDE).toContain("InfiniteTransition");
    expect(ANIMATION_GUIDE).toContain("rememberInfiniteTransition");
  });

  it("eases a node with Node.transform, and drives motion from onAnimationFrame", () => {
    expect(ANIMATION_GUIDE).toContain("smooth = true, smoothSpeed = 5.0f");
    expect(ANIMATION_GUIDE).toContain("onAnimationFrame");
  });

  it("contains compilable Kotlin code with proper imports and structure", () => {
    expect(ANIMATION_GUIDE).toContain("@Composable");
    expect(ANIMATION_GUIDE).toContain("rememberEngine");
    expect(ANIMATION_GUIDE).toContain("rememberModelLoader");
    expect(ANIMATION_GUIDE).toContain("rememberModelInstance");
    expect(ANIMATION_GUIDE).toContain("SceneView(");
  });

  it("contains AR animation example", () => {
    expect(ANIMATION_GUIDE).toContain("ARSceneView(");
    expect(ANIMATION_GUIDE).toContain("AnchorNode");
    expect(ANIMATION_GUIDE).toContain("createAnchorOrNull()");
  });

  it("places the AR model on a confirmed tap on empty space, not on ACTION_UP", () => {
    expect(ANIMATION_GUIDE).toContain("onSingleTapConfirmed = { event, node ->");
    expect(ANIMATION_GUIDE).toContain("if (node == null)");
    expect(ANIMATION_GUIDE).not.toContain("ACTION_UP)");
    expect(ANIMATION_GUIDE).not.toContain("anchorCreated");
    expect(ANIMATION_GUIDE).toContain("import com.google.ar.core.Plane\n");
    expect(ANIMATION_GUIDE).toContain("import io.github.sceneview.ar.arcore.createAnchorOrNull\n");
    expect(ANIMATION_GUIDE).toContain("import io.github.sceneview.rememberOnGestureListener\n");
  });

  it("includes key takeaways section", () => {
    expect(ANIMATION_GUIDE).toContain("Key Takeaways");
    expect(ANIMATION_GUIDE).toContain("Compose animations");
    expect(ANIMATION_GUIDE).toContain("main thread");
  });
});

// ─── Gesture Guide Tests ─────────────────────────────────────────────────────

describe("GESTURE_GUIDE", () => {
  it("names the gesture behind each editing flag", () => {
    expect(GESTURE_GUIDE).toContain(
      "| One-finger drag | Move over the parent's surface | `isPositionEditable`"
    );
    expect(GESTURE_GUIDE).toContain("| Two-finger twist | Rotate | `isRotationEditable`");
    expect(GESTURE_GUIDE).toContain("| Two-finger pinch | Scale | `isScaleEditable`");
  });

  it("keeps onTouchEvent as the last resort, without swallowing events", () => {
    expect(GESTURE_GUIDE).toContain("MotionEvent.ACTION_DOWN");
    expect(GESTURE_GUIDE).toContain("MotionEvent.ACTION_MOVE");
    expect(GESTURE_GUIDE).toContain("else -> false");
  });

  it("shares the automatic placement sample in the AR gestures section", () => {
    const placement = GESTURE_GUIDE.slice(
      GESTURE_GUIDE.indexOf("## 3. Automatic Placement in AR"),
      GESTURE_GUIDE.indexOf("## 4. ")
    );
    expect(placement).toContain(SAMPLES["ar-model-viewer"].code);
    expect(placement).not.toContain("onSingleTapConfirmed");
    expect(GESTURE_GUIDE).toContain("**Automatic AR placement**");
  });

  it("contains drag-to-rotate with custom sensitivity", () => {
    expect(GESTURE_GUIDE).toContain("sensitivity");
    expect(GESTURE_GUIDE).toContain("rotationY");
  });

  it("limits the pinch with editableScaleRange, not a gesture detector", () => {
    expect(GESTURE_GUIDE).toContain("editableScaleRange");
    expect(GESTURE_GUIDE).not.toContain("ScaleGestureDetector");
  });

  it("gives HitResultNode the screen point it requires", () => {
    expect(GESTURE_GUIDE).toContain("xPx = viewSize.width / 2f");
    expect(GESTURE_GUIDE).not.toContain("HitResultNode(engine");
  });

  it("contains compilable Kotlin code with proper SceneView patterns", () => {
    expect(GESTURE_GUIDE).toContain("@Composable");
    expect(GESTURE_GUIDE).toContain("rememberEngine");
    expect(GESTURE_GUIDE).toContain("rememberModelLoader");
    expect(GESTURE_GUIDE).toContain("ModelNode(");
  });
});

// ─── Performance Tips Tests ──────────────────────────────────────────────────

describe("PERFORMANCE_TIPS", () => {
  it("loads the small HDR off the main thread", () => {
    expect(PERFORMANCE_TIPS).toContain(
      'rememberHDREnvironment(environmentLoader, "environments/sky_2k.hdr")'
    );
  });

  it("contains polygon budget table with device tiers", () => {
    expect(PERFORMANCE_TIPS).toContain("Low-end");
    expect(PERFORMANCE_TIPS).toContain("Mid-range");
    expect(PERFORMANCE_TIPS).toContain("High-end");
    expect(PERFORMANCE_TIPS).toContain("Max Triangles");
  });

  it("says there is no automatic LOD", () => {
    expect(PERFORMANCE_TIPS).toContain("There is no automatic LOD");
  });

  it("contains texture compression guidance with KTX2", () => {
    expect(PERFORMANCE_TIPS).toContain("KTX2");
    expect(PERFORMANCE_TIPS).toContain("Basis Universal");
    expect(PERFORMANCE_TIPS).toContain("gltf-transform");
    expect(PERFORMANCE_TIPS).toContain("1024x1024");
  });

  it("contains Draco and Meshopt compression commands", () => {
    expect(PERFORMANCE_TIPS).toContain("draco");
    expect(PERFORMANCE_TIPS).toContain("meshopt");
    expect(PERFORMANCE_TIPS).toContain("60-90%");
  });

  it("explains the shared engine and on-demand rendering", () => {
    expect(PERFORMANCE_TIPS).toContain("share one engine per process");
    expect(PERFORMANCE_TIPS).toContain("onAnimationFrame");
  });

  it("contains frustum culling section", () => {
    expect(PERFORMANCE_TIPS).toContain("Frustum Culling");
    expect(PERFORMANCE_TIPS).toContain("bounding boxes");
  });

  it("gives each copy its own ModelInstance", () => {
    expect(PERFORMANCE_TIPS).toContain('createInstancedModel("models/tree.glb", count = 10)');
  });

  it("profiles with a tool that still ships", () => {
    expect(PERFORMANCE_TIPS).toContain("perfetto");
    expect(PERFORMANCE_TIPS).not.toContain("systrace.py");
    expect(PERFORMANCE_TIPS).toContain("16.6ms");
  });

  it("contains post-processing optimization table", () => {
    // Off, Filament also drops tone mapping, gamma encoding and dynamic resolution.
    expect(PERFORMANCE_TIPS).not.toContain("isPostProcessingEnabled = false }");
    expect(PERFORMANCE_TIPS).not.toMatch(/or `view\.isPostProcessingEnabled = false`/);
    expect(PERFORMANCE_TIPS).toContain("Keep post-processing itself on");
    expect(PERFORMANCE_TIPS).not.toContain("postProcessing = false");
    expect(PERFORMANCE_TIPS).toContain("Bloom");
    expect(PERFORMANCE_TIPS).toContain("SSAO");
    expect(PERFORMANCE_TIPS).toContain("FXAA");
  });

  it("contains key takeaways section", () => {
    expect(PERFORMANCE_TIPS).toContain("Key Takeaways");
    expect(PERFORMANCE_TIPS).toContain("Compress models");
  });
});
