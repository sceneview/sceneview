import { describe, expect, it } from "vitest";
import { validateCode } from "./validator.js";

// The version is written in every snippet: these rules depend on it, and the version that this
// server describes changes at each release.
const BEFORE = "4.83.0";
const FIXED = "4.83.1";

function found(rule: string, code: string, version = BEFORE) {
  const dependency = `dependencies { implementation("io.github.sceneview:arsceneview:${version}") }`;
  return validateCode(`${dependency}\n${code}`).filter((issue) => issue.rule === rule);
}

describe("api/change-without-render", () => {
  const RULE = "api/change-without-render";
  const flagged = (code: string, version?: string) => found(RULE, code, version).length > 0;

  const screen = (body: string, node = "", scene = "") => `
import androidx.compose.runtime.Composable
import io.github.sceneview.material.setColor

@Composable
fun Viewer(tint: Color) {
    val model = rememberModelInstance(modelLoader, "models/a.glb")
    val nodeRef = remember { arrayOfNulls<ModelNodeImpl>(1) }
    var color by remember { mutableStateOf(Color.Red) }
    var playing by remember { mutableStateOf(true) }
    var angle by remember { mutableFloatStateOf(0f) }
    SceneView(modelLoader = modelLoader${scene}) {
        model?.let { ModelNode(modelInstance = it, autoAnimate = false, apply = { nodeRef[0] = this }${node}) }
    }
    Swatches(onPick = { color = it })
    Button(onClick = { playing = !playing }) { Text("Play") }
    ${body}
}`;
  const RAW = 'material.setParameter("roughnessFactor", 1f)';
  const PLAY = "nodeRef[0]?.playAnimation(0)";

  it("flags a write that a scene at rest does not show", () => {
    for (const body of [
      `Button(onClick = { ${RAW} }) { Text("Rough") }`,
      `Slider(value = angle, onValueChange = { ${RAW} })`,
      `Box(Modifier.clickable { materials.forEach { ${RAW.replace("material", "it")} } })`,
      `LaunchedEffect(material, color) { ${RAW} }`,
      `val picked = color\n    LaunchedEffect(picked) { ${RAW} }`,
      `LaunchedEffect(tint) { ${RAW} }`,
      "SideEffect { material.setBaseColorFactor(color) }",
      'Button(onClick = { material.setColor(colorOf(1f, 0f, 0f)) }) { Text("Red") }',
      `Button(onClick = { ${PLAY} }) { Text("Wave") }`,
      `LaunchedEffect(playing) { if (playing) ${PLAY} else nodeRef[0]?.playingAnimations?.clear() }`,
      // The other branch wakes the scene, this one does not.
      `LaunchedEffect(playing) { if (playing) { ${PLAY} } else { nodeRef[0]?.requestRender() } }`,
      // A loop of the app, which the scene does not see.
      "LaunchedEffect(model) { while (true) withFrameNanos { model?.animator?.applyAnimation(0, seconds(it)) } }",
    ]) {
      expect(flagged(screen(body)), body).toBe(true);
    }
    const observer = ", onFrame = { model?.animator?.applyAnimation(0, seconds(it)) }";
    expect(flagged(screen("", "", observer))).toBe(true);
  });

  it("follows the functions of the snippet", () => {
    const helper = (body: string, click: string) =>
      `${screen(`Button(onClick = { ${click} }) { Text("Red") }`)}\nprivate fun paint(node: ModelNodeImpl?) {\n    ${body}\n}`;
    expect(flagged(helper(RAW, "paint(nodeRef[0])"))).toBe(true);
    expect(flagged(helper(`${RAW}\n    node?.requestRender()`, "paint(nodeRef[0])"))).toBe(false);
    expect(flagged(helper(RAW, "paint(nodeRef[0]); nodeRef[0]?.requestRender()"))).toBe(false);
    // Nothing in the snippet says when it runs.
    expect(flagged(helper(RAW, "close()"))).toBe(false);
  });

  it("says what to write instead", () => {
    const click = found(RULE, screen(`Button(onClick = { ${RAW} }) { Text("Rough") }`));
    expect(click).toHaveLength(1);
    expect(click[0].severity).toBe("warning");
    expect(click[0].message).toContain("node.requestRender()");
    expect(click[0].line).toBe(
      1 +
        screen("@@")
          .split("\n")
          .findIndex((l) => l.includes("@@")) +
        1
    );
    const loop = `LaunchedEffect(playing) {
        model?.animator?.applyAnimation(0, 0f)
        while (playing) withFrameNanos { model?.animator?.applyAnimation(0, seconds(it)) }
    }`;
    const [issue, ...others] = found(RULE, screen(loop));
    expect(issue.message).toContain("onAnimationFrame");
    expect(others).toEqual([]);
  });

  it("accepts a write that shows", () => {
    for (const code of [
      // Woken in the same place, before or after, or by a function that does it.
      screen(`Button(onClick = { ${RAW}; nodeRef[0]?.requestRender() }) { Text("Rough") }`),
      screen(
        `LaunchedEffect(color) { ${RAW}\n        if (nodeRef[0] != null) { nodeRef[0]?.requestRender() } }`
      ),
      screen(
        `fun wake() { invalidator.requestRender() }\n    Button(onClick = { ${RAW}; wake() }) { Text("Rough") }`
      ),
      // Something else in the same change moves the scene.
      screen(
        `Button(onClick = { ${RAW}; angle += 90f }) { Text("Turn") }`,
        ", rotation = Rotation(y = angle)"
      ),
      screen(`Button(onClick = { ${RAW}; nodeRef[0]?.scale = Scale(2f) }) { Text("Grow") }`),
      screen(
        `LaunchedEffect(color) { ${RAW} }`,
        ", content = { CubeNode(materialInstance = materials[color]) }"
      ),
      screen(
        `val turn by animateFloatAsState(if (playing) 90f else 0f)\n    LaunchedEffect(playing) { ${RAW} }`,
        ", rotation = Rotation(y = turn)"
      ),
      // The scene never sleeps.
      screen(
        `LaunchedEffect(color) { ${RAW} }`,
        "",
        ", frameRatePolicy = FrameRatePolicy.Continuous()"
      ),
      screen(`LaunchedEffect(color) { ${RAW} }`, "", ", onAnimationFrame = { spin(it) }"),
      screen(
        `LaunchedEffect(color) { ${RAW} }`,
        ', animationName = if (playing) "Walk" else "Idle"'
      ),
      screen(`LaunchedEffect(color) { ${RAW} }`).replace(
        "autoAnimate = false",
        "autoAnimate = true"
      ),
      screen(
        `LaunchedEffect(Unit) { while (true) withFrameNanos { angle = degrees(it) } }\n    LaunchedEffect(color) { ${RAW} }`,
        ", rotation = Rotation(y = angle)"
      ),
      screen(`Button(onClick = { ${PLAY} }) { Text("Wave") }`).replace(
        "nodeRef[0] = this",
        "nodeRef[0] = this; playAnimation(1)"
      ),
      // It has just appeared.
      screen(`LaunchedEffect(model) { ${RAW} }`),
      screen("", `, content = { CubeNode(apply = { ${RAW} }) }`),
      screen(
        `val paint = remember(color) { loader.createInstance().apply { ${RAW.replace("material.", "")} } }`
      ),
      // A touch on the scene wakes it.
      screen(
        "",
        "",
        `, onGestureListener = rememberOnGestureListener(onSingleTapConfirmed = { _, _ -> ${RAW} })`
      ),
      // A request has a `setParameter` too.
      screen('Button(onClick = { request.setParameter("page", "2") }) { Text("Next") }').replace(
        /^import io.*$/m,
        "import androidx.compose.material.icons.Icons"
      ),
      // `ARSceneView` draws all the time.
      screen(`LaunchedEffect(color) { ${RAW} }`).replace("SceneView(", "ARSceneView("),
      // Other libraries have a `setColor`.
      screen('Button(onClick = { paint.setColor(1) }) { Text("Red") }').replace(
        /^import io.*$/m,
        ""
      ),
    ]) {
      expect(found(RULE, code), code).toEqual([]);
    }
  });

  it("flags a clip that starts again in a scene that sleeps", () => {
    const named = ', animationName = if (playing) "Walk" else null';
    const [issue] = found(RULE, screen("", named));
    expect(issue.message).toContain("frameRatePolicy = if (playing)");
    const awake =
      ", frameRatePolicy = if (playing) FrameRatePolicy.Continuous() else FrameRatePolicy.OnDemand()";
    expect(found(RULE, screen("", named, awake))).toEqual([]);
  });

  it("depends on the version of SceneView", () => {
    const raw = screen(`Button(onClick = { ${RAW} }) { Text("Rough") }`);
    const pose = screen(
      "LaunchedEffect(model) { while (true) withFrameNanos { model?.animator?.applyAnimation(0, seconds(it)) } }"
    );
    const own = screen("LaunchedEffect(color) { material.setBaseColorFactor(color) }");
    const clip = screen(`Button(onClick = { ${PLAY} }) { Text("Wave") }`);
    const named = screen("", ', animationName = if (playing) "Walk" else null');
    // Before `OnDemand`, a scene drew all the time.
    for (const code of [raw, pose, own, clip, named]) expect(flagged(code, "4.37.0")).toBe(false);
    // SceneView's own calls wake the scene, Filament's never do.
    for (const code of [own, clip, named]) expect(flagged(code, FIXED), code).toBe(false);
    for (const code of [raw, pose]) expect(flagged(code, FIXED), code).toBe(true);
  });
});

describe("ar/anchor-replaced", () => {
  const RULE = "ar/anchor-replaced";
  const flagged = (code: string, version?: string) => found(RULE, code, version).length > 0;

  const screen = (
    tap: string,
    node = "anchor?.let { placed -> AnchorNode(anchor = placed) { ModelNode(modelInstance = chair) } }",
    gesture = "rememberOnGestureListener(onSingleTapConfirmed = { event, node -> @tap })"
  ) => `
@Composable
fun Placement() {
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    var isMoving by remember { mutableStateOf(false) }
    val latestFrame = remember { arrayOfNulls<Frame>(1) }
    ARSceneView(
        planeRenderer = anchor == null,
        onSessionUpdated = { _, frame -> latestFrame[0] = frame },
        onGestureListener = ${gesture.replace("@tap", tap)}
    ) {
        ${node}
    }
    Button(onClick = { anchor = null }) { Text("Remove") }
}`;
  const NEW = "latestFrame[0]?.hitTest(event)?.firstOrNull()?.createAnchorOrNull()";
  const EDITABLE = "apply = { isEditable = true }";

  it("flags an anchor that a second tap replaces", () => {
    for (const tap of [
      `${NEW}?.let { anchor = it }`,
      `anchor?.detach()\n        anchor = ${NEW}`,
      `if (node == null) { ${NEW}?.let { anchor = it } }`,
      `val hit = hits.firstOrNull() ?: return@rememberOnGestureListener\n        anchor = hit.createAnchor()`,
      "if (hit != null) anchor = hit.createAnchor()",
      "if (hit == null) return@rememberOnGestureListener\n        anchor = hit.createAnchor()",
    ]) {
      expect(flagged(screen(tap)), tap).toBe(true);
    }
    const tap = `anchor = ${NEW}`;
    for (const node of [
      "val placed = anchor\n        if (placed != null) AnchorNode(anchor = placed) { ModelNode(modelInstance = chair) }",
      "anchor?.let { AnchorNode(it) { ModelNode(modelInstance = chair) } }",
      "if (anchor != null) AnchorNode(anchor = anchor!!) { ModelNode(modelInstance = chair) }",
    ]) {
      expect(flagged(screen(tap, node)), node).toBe(true);
    }
    // Everything on one line.
    const oneLine = `@Composable fun P() { var anchor by remember { mutableStateOf<Anchor?>(null) }
      ARSceneView(onGestureListener = rememberOnGestureListener(onSingleTapConfirmed = { e, _ -> hit(e)?.let { anchor = it } })) { anchor?.let { AnchorNode(it) { ModelNode(chair) } } } }`;
    expect(flagged(oneLine)).toBe(true);
    const [issue] = found(RULE, screen(tap));
    expect(issue.message).toContain("key(anchor) {");
    expect(flagged(`${screen("place(event)")}\nfun Never() {}`)).toBe(false);
  });

  it("accepts an anchor that is placed once, or a node that is made again", () => {
    for (const tap of [
      `if (anchor == null) anchor = ${NEW}`,
      `if (anchor != null) return@rememberOnGestureListener\n        anchor = ${NEW}`,
      `anchor = anchor ?: ${NEW}`,
      `if (!isMoving) anchor = ${NEW}`,
      `if (placedNode == null) anchor = ${NEW}`,
      "anchor = null",
    ]) {
      expect(flagged(screen(tap)), tap).toBe(false);
    }
    const tap = `anchor = ${NEW}`;
    for (const node of [
      "anchor?.let { placed -> key(placed) { AnchorNode(anchor = placed) { ModelNode(modelInstance = chair) } } }",
      "anchor?.let { placed -> AnchorNode(anchor = placed) { key(placed) { ModelNode(modelInstance = chair) } } }",
      // Nothing to lose, or an anchor that is not this state.
      "anchor?.let { placed -> AnchorNode(anchor = placed) }",
      "chairs.forEach { chair -> AnchorNode(anchor = chair.anchor) { ModelNode(modelInstance = chair.model) } }",
    ]) {
      expect(flagged(screen(tap, node)), node).toBe(false);
    }
    const once =
      "if (anchor == null) rememberOnGestureListener(onSingleTapConfirmed = { event, node -> @tap }) else null";
    expect(flagged(screen(tap, undefined, once))).toBe(false);
    const button = `if (\n        anchor == null\n    ) {\n        Button(onClick = { anchor = frame.place() }) { Text("Place") }\n    }`;
    expect(
      flagged(
        screen("Unit").replace(
          "    Button(onClick = { anchor = null })",
          `    ${button}\n    Button(onClick = { anchor = null })`
        )
      )
    ).toBe(false);
  });

  it("flags `onAnchorChanged` that writes the state back, even in a `key`", () => {
    const node = (args: string) =>
      `anchor?.let { placed -> key(placed) { AnchorNode(anchor = placed, ${args}) { ModelNode(modelInstance = chair) } } }`;
    const tap = `if (anchor == null) anchor = ${NEW}`;
    const back = "onAnchorChanged = { anchor = it }";
    const [issue] = found(RULE, screen(tap, node(`${back}, ${EDITABLE}`)));
    expect(issue.message).toContain("Remove `onAnchorChanged`");
    expect(flagged(screen(tap, node(EDITABLE)))).toBe(false);
    expect(flagged(screen(tap, node(`onAnchorChanged = { save(it) }, ${EDITABLE}`)))).toBe(false);
    // Without a drag, it is never called.
    expect(flagged(screen(tap, node(back)))).toBe(false);
  });

  it("depends on the version of SceneView", () => {
    const code = screen(`anchor = ${NEW}`);
    expect(flagged(code)).toBe(true);
    expect(flagged(code, FIXED)).toBe(false);
    expect(flagged(code, "5.0.0")).toBe(false);
  });
});
