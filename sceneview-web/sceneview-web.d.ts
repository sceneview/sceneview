// TypeScript declarations for `sceneview-web`, the browser build of SceneView (Filament.js).
// To show a model, prefer `sceneview-web/viewer` or `sceneview-web/react`: colors, animations,
// sharp on high-density screens. This entry adds STL, OBJ, PLY, 3MF, Gaussian splats and picking.

export as namespace sceneview;

/** Compile-time version string (e.g. `"4.14.0"`). Same value the
 *  Kotlin sources advertise via `SCENEVIEW_VERSION`. */
export const version: string;

/** Source unit for STL, OBJ and PLY meshes. Defaults to millimeters. */
export type ModelUnit = 'mm' | 'cm' | 'm' | 'in';

/** What each argument of {@link createViewerFull} means. No function takes this object:
 *  `createViewerFull` takes the values one by one. */
export interface ViewerOptions {
  /** Start auto-rotating the camera around the model. Default `true`. */
  autoRotate?: boolean;
  /** Enable orbit/pinch camera controls. Default `true`. */
  cameraControls?: boolean;
  /** Initial camera position (world space). Default `(0, 1.5, 5)`. */
  cameraX?: number;
  cameraY?: number;
  cameraZ?: number;
  /** Vertical field of view in degrees. Default `45`; applied to every projection update and model fit. */
  fov?: number;
  /** Main-light intensity in lux. Default `15_000`. */
  lightIntensity?: number;
}

/**
 * An opaque handle to a scene-graph node. Obtain one from a {@link SceneViewer}
 * node factory (`addNode` / `addCubeNode` / `addSphereNode` / `addLightNode` /
 * `addModelNode`) and use it to move, rotate, scale, show/hide, re-parent or
 * destroy the node. Method names mirror the Android `Node` API. The wrapped
 * Kotlin node and its Filament internals are not exposed.
 */
export interface NodeHandle {
  /** Local position in the parent's space (world space for a root node).
   *  +x right, +y up, -z forward — Android `Node.position` axes. */
  setPosition(x: number, y: number, z: number): void;

  /** Local rotation as Euler angles in **degrees** (ZYX order) — Android
   *  `Node.rotation`. */
  setRotation(x: number, y: number, z: number): void;

  /** Non-uniform local scale per axis. Prefer {@link setScaleUniform} for the
   *  common uniform case. */
  setScale(x: number, y: number, z: number): void;

  /** Uniform local scale on all three axes — the common case. */
  setScaleUniform(s: number): void;

  /** Choose where the model turns and scales. On each bounding-box axis
   *  `0` selects the center and `±1` a face. Use `(0, -1, 0)` for bottom center.
   *  Each call replaces the previous choice and leaves the node's position
   *  unchanged. Other node types ignore this call. */
  centerOrigin(originX: number, originY: number, originZ: number): void;

  /** Show/hide the node's renderable content. For a model/geometry node this
   *  adds/removes its asset entities from the scene, so it actually
   *  disappears/reappears. An empty pivot node only flips the stored flag. */
  setVisible(v: boolean): void;

  /** Whether the node is currently marked visible. */
  readonly visible: boolean;

  /** For a Gaussian-splat node: how many splats are on screen now. Fewer than
   *  the file holds on a device that cannot draw them all, where the node holds
   *  some back (see {@link setAdaptiveDetail}). `0` for any other node. */
  readonly drawnSplatCount: number;

  /** For a Gaussian-splat node: `false` draws every splat on every device —
   *  for a benchmark, a screenshot test, or a scan sized for your slowest
   *  device. The default, `true`, starts with a few thousand splats and adds
   *  more while the frames stay responsive. A no-op for any other node. */
  setAdaptiveDetail(on: boolean): void;

  /** Parent `child` under this node (child keeps its local transform, so its
   *  world transform recomposes under this node). */
  addChild(child: NodeHandle): void;

  /** Detach `child` from this node (no-op if it is not a child). */
  removeChild(child: NodeHandle): void;

  /** The node's world-space position as a fresh `[x, y, z]` array, composed
   *  through the parent chain. */
  getWorldPosition(): [number, number, number];

  /** Remove the node (and its subtree) from the graph and free its Filament
   *  entity. Idempotent; the handle must not be used afterwards. */
  destroy(): void;
}

/**
 * The viewer instance returned by every `sceneview.*` factory.
 *
 * Method names mirror Kotlin's `SceneViewJS` 1:1. All numbers are
 * standard JS `number`s; the original `Double` / `Int` distinction
 * doesn't surface in the JS runtime.
 */
export interface SceneViewer {
  /** Load glTF, GLB, 3MF, STL, OBJ or a PLY mesh from a URL, including a blob URL.
   *  Only STL, OBJ and PLY use `unit` (default 'mm'). For Gaussian PLY use {@link addSplatNode}.
   *  Resolves with the URL after loading.
   *  It adds the model. Loading the same URL again replaces that model.
   *  Rejects if loading fails, including when a 3MF model part exceeds 128 MiB
   *  after decompression, regardless of the downloaded archive size. */
  loadModel(url: string, unit?: ModelUnit): Promise<string>;

  /** Apply environment-map lighting (IBL only). `iblUrl` points at a
   *  Filament KTX1 environment file. */
  setEnvironment(iblUrl: string): void;

  /** Apply environment-map lighting AND the matching skybox. */
  setEnvironmentWithSkybox(iblUrl: string, skyboxUrl: string): void;

  /** Set camera orbit in spherical coordinates.
   *  @param theta horizontal angle, radians
   *  @param phi vertical angle, radians
   *  @param distance metres from target */
  setCameraOrbit(theta: number, phi: number, distance: number): void;

  /** Look-at point in world space. */
  setCameraTarget(x: number, y: number, z: number): void;

  /** Turn auto-rotation on/off at runtime. */
  setAutoRotate(enabled: boolean): void;

  /** Auto-rotate angular speed in **radians per second** — the controller
   *  integrates it against the time elapsed since the previous
   *  `requestAnimationFrame` tick, so the turntable turns at the same speed on
   *  a 60 Hz and on a 120 Hz display. Default `30 * Math.PI / 180 ≈ 0.5236`
   *  rad/s (30°/s, a revolution every 12 s).
   *
   *  BREAKING (was radians per *frame*): multiply a value tuned against the
   *  old unit by 60. */
  setAutoRotateSpeed(speed: number): void;

  /** Constrain pinch-zoom to `[min, max]` metres from the target. */
  setZoomLimits(min: number, max: number): void;

  /** Begin the render loop. Idempotent. */
  startRendering(): void;

  /** Request a repaint on the next render-loop tick. Repeated requests coalesce. */
  requestRender(): void;

  /** Stop the render loop. Idempotent. */
  stopRendering(): void;

  /** Resize the underlying canvas. */
  resize(width: number, height: number): void;

  /** Background colour, components `0..1` — the exact colour on screen, never
   *  tone-mapped: `#EEF0F3` is `setBackgroundColor(0xEE / 255, 0xF0 / 255, 0xF3 / 255)`.
   *  `a < 1` lets the page behind the canvas show through (`0`: transparent canvas);
   *  omitted, it is `1`. A skybox, when set, covers it. Default `#333443`. */
  setBackgroundColor(r: number, g: number, b: number, a?: number): void;

  /** Frame the camera so every loaded model is fully visible.
   *  `margin` multiplies the fit distance (iOS `framingMargin` convention):
   *  `1.0` (default) keeps the historical fit, `< 1` frames tighter, `> 1`
   *  leaves more air. Clamped to `0.2…10`. Not Android's additive `padding`
   *  fraction — `margin == 1 + padding`. The models end up centred, the margin
   *  is kept by the automatic re-framing after a load (safe to call from the
   *  `loadModel` promise), and the clip planes follow the model size, so a 2 cm
   *  part renders whole. */
  fitToModels(margin?: number): void;

  /** Toggle library-level auto-centring of loaded content. When enabled
   *  (the default), content is translated so its bounding box is centred
   *  on the orbit-camera target the first frame it finishes loading.
   *  Pass `false` for narrative scenes with intentional off-centre
   *  placement. Port of iOS `autoCenterContent` (#1026). */
  setAutoCenterContent(enabled: boolean): void;

  // --- Node scene-graph ---
  // The first exported node surface: create a node, keep the returned
  // NodeHandle, and address it after `create()`. Node-created content is
  // framed via its own node transform (excluded from library auto-centring).

  /** Add an empty pivot node and return a handle to it. Parent other nodes
   *  under it (`handle.addChild`) to move them together. */
  addNode(): NodeHandle;

  /** Load a model as a node with the same formats and units as {@link loadModel}.
   *  Resolves with a handle when loaded. Call {@link fitToModels} to frame it.
   *  Rejects on load failure, node destruction or viewer disposal. */
  addModelNode(url: string, unit?: ModelUnit): Promise<NodeHandle>;

  /** Load a 3D Gaussian Splatting capture (INRIA `.ply`, Niantic `.spz` or `.splat`) as a
   *  node and return its handle. The Promise resolves once the splat cloud has
   *  been fetched, parsed, and rendered into the scene. Rejects on a fetch or parse
   *  failure, above 2^24 splats, or if the viewer is uninitialised or disposed. */
  addSplatNode(url: string): Promise<NodeHandle>;

  /** Add a cube primitive of the given edge size and return its handle. */
  addCubeNode(size: number): NodeHandle;

  /** Add a sphere primitive of the given radius and return its handle. */
  addSphereNode(radius: number): NodeHandle;

  /** Add a light node and return its handle. `type` is `"directional"`,
   *  `"point"`, or `"spot"`. */
  addLightNode(type: 'directional' | 'point' | 'spot'): NodeHandle;

  /** Remove a node (and its subtree) and free its Filament entity —
   *  equivalent to `handle.destroy()`. */
  removeNode(node: NodeHandle): void;

  /**
   * Screen-point picking on the retained node tree. Coordinates are canvas
   * pixels ((0,0) = top-left; scale `event.offsetX/Y` by
   * `canvas.width / canvas.clientWidth` on devicePixelRatio-scaled backing
   * stores). Returns the hit nodes' handles nearest-first — the SAME
   * instances the `add*Node` factories returned, so `===` works. Model
   * nodes are pickable once loaded; geometry/splat nodes immediately;
   * empty pivots, lights and cameras are never hit.
   */
  hitTest(x: number, y: number): NodeHandle[];

  /** Release Filament resources. The viewer is unusable after this. */
  dispose(): void;
}

/**
 * Cross-platform haptic facade (mirrors Android `SceneViewHaptic` and iOS
 * `SceneViewSwift.SceneViewHaptic`), backed by the Web Vibration API.
 * Browsers without `navigator.vibrate` (Safari, all iOS browsers) no-op
 * silently. Available as `sceneview.haptic.*`.
 */
export interface SceneViewHaptic {
  /** Light tap (10 ms) — taps, button presses, selections. */
  light(): void;
  /** Medium tap (20 ms) — placing an anchor, mode-change confirmation. */
  medium(): void;
  /** Heavy tap (40 ms) — boundary hit, drag-lock engagement. */
  heavy(): void;
  /** Success notification pattern (`[10, 50, 20]`). */
  success(): void;
  /** Warning notification pattern (`[30, 30, 30]`). */
  warning(): void;
  /** Error notification pattern (`[50, 30, 50]`). */
  error(): void;
  /** Selection tick (5 ms) — drag tick, picker scroll. */
  selection(): void;
  /** Continuous vibration for `durationMs` milliseconds. `intensity` is
   *  accepted for cross-platform API parity (Android/iOS) but **ignored** —
   *  the Web Vibration API exposes durations only, no amplitude. */
  continuous(intensity: number, durationMs: number): void;
  /** Custom vibrate/pause pattern in milliseconds, alternating on/off
   *  starting with on (e.g. `[100, 50, 100]`). Some browsers cap total
   *  duration or require a user-gesture handler. */
  pattern(durationsMs: number[] | Int32Array): void;
}

/** Shared haptic facade instance — `sceneview.haptic.light()` etc. */
export const haptic: SceneViewHaptic;

/** Create a viewer attached to the canvas with the given DOM id.
 *  Defaults: `autoRotate=true`, `cameraControls=true`. */
export function createViewer(canvasId: string): Promise<SceneViewer>;

/** Like {@link createViewer} with explicit auto-rotate override. */
export function createViewerAutoRotate(canvasId: string, autoRotate: boolean): Promise<SceneViewer>;

/** Full factory: every option in one call, by position. {@link ViewerOptions} explains each.
 *  Its `fov` controls every projection update and model-fit distance; invalid values use `45`. */
export function createViewerFull(
  canvasId: string,
  autoRotate: boolean,
  cameraControls: boolean,
  cameraX: number,
  cameraY: number,
  cameraZ: number,
  fov: number,
  lightIntensity: number
): Promise<SceneViewer>;

/** Opens the same formats as {@link SceneViewer.loadModel} with their default units.
 * Resolves after the initial model and its resources load.
 * On initial model load failure the promise rejects with the same error as `viewer.loadModel(url)`.
 * Its `viewer: SceneViewer` can retry with `loadModel(url)` or be released with `dispose()`.
 * Viewer initialization errors have no `viewer` property. */
export function modelViewer(canvasId: string, modelUrl: string): Promise<SceneViewer>;

/** Like {@link modelViewer} with explicit auto-rotate override. */
export function modelViewerAutoRotate(
  canvasId: string,
  modelUrl: string,
  autoRotate: boolean
): Promise<SceneViewer>;

/**
 * `true` when `bytes` is a **3MF** package — the format ChatGPT emits for a printable model,
 * and what every slicer reads and writes (#3482).
 *
 * Never throws: anything that is not a 3MF — a GLB, a plain ZIP, a truncated file — is `false`.
 * A payload without the ZIP magic costs a 4-byte comparison.
 * Detection can succeed for a model part that exceeds the web conversion limit.
 */
export function isThreeMf(bytes: ArrayBuffer | ArrayBufferView): boolean;

/** For a glTF-only renderer. Detect a mesh by content and convert it to GLB in meters.
 *  STL, OBJ and PLY default to millimeters. 3MF keeps its declared unit.
 *  The first STL, OBJ or PLY mesh loads sceneview-mesh.mjs beside the main script.
 *  Aborting the signal while the reader loads skips conversion and rejects the promise.
 *  Rejects on damaged or unsupported data, including Gaussian PLY. */
export function convertMesh(bytes: ArrayBuffer | ArrayBufferView, unit?: ModelUnit, signal?: AbortSignal): Promise<{
  format: '3MF' | 'STL' | 'OBJ' | 'PLY';
  glb: Uint8Array;
}>;

/**
 * Converts a **3MF** to a self-contained GLB: metres, Y-up, flat-shaded, one material per 3MF
 * colour. Throws for an unreadable 3MF or a model part larger than 128 MiB after
 * decompression, regardless of the downloaded archive size.
 *
 * You rarely need this: {@link modelViewer} and `SceneViewer.loadModel` already accept a `.3mf`
 * URL. Reach for it when the page holds the *bytes* — a dropped file, a fetch it made itself —
 * and wants the GLB, e.g. to build a `blob:` URL for another glTF viewer.
 *
 * ```js
 * const buf = await file.arrayBuffer();
 * if (sceneview.isThreeMf(buf)) {
 *   try {
 *     const glb = sceneview.threeMfToGlb(buf);
 *     // Use the GLB bytes in your viewer.
 *   } catch (error) {
 *     console.error('Could not convert 3MF', error);
 *   }
 * }
 * ```
 */
export function threeMfToGlb(bytes: ArrayBuffer | ArrayBufferView): Uint8Array;
