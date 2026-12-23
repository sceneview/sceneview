// TypeScript declarations for `sceneview-web/viewer`: the viewer of sceneview.dev, as an ES module.
// Hand-written; npm/viewer/viewer.test.mjs fails when a public method of
// website-static/js/sceneview.js is missing here, or the reverse.

export type Vec3 = [x: number, y: number, z: number];
/** Quaternion `[x, y, z, w]`. */
export type Quat = [x: number, y: number, z: number, w: number];
/** Color components from 0 to 1; each method says whether they are sRGB (as displayed) or linear. */
export type Rgb = [r: number, g: number, b: number];
export type Rgba = [r: number, g: number, b: number, a: number];

/** Handle to a text, image, video or light. Opaque: pass it back to the viewer. */
export type EntityHandle = object | number;

export interface StudioOptions {
  theme?: 'light' | 'dark';
  /** Floor reflection, 0 to 0.6. */
  reflection?: number;
  /** Contact shadow, 0 to 1. */
  shadow?: number;
  /** URL of a KTX1 environment; the theme brings its own. */
  environment?: string;
  /** The four backdrop colors: `'#RRGGBB'`, or `[r, g, b]` as displayed. */
  top?: string | Rgb;
  horizon?: string | Rgb;
  floor?: string | Rgb;
  pool?: string | Rgb;
}

export interface CreateOptions {
  /** Clear canvas: the page shows behind the model. Default `false`. */
  transparent?: boolean;
  /** `[r, g, b, a]` as displayed (sRGB, a hex byte / 255). Default `#333C57`, or clear with `transparent`. */
  backgroundColor?: Rgb | Rgba;
  /** `'onDemand'` draws only while something moves. Default `'continuous'`. */
  renderMode?: 'continuous' | 'onDemand';
  /** Orbit slowly until the visitor drags. Default `true`. */
  autoRotate?: boolean;
  /** Vertical field of view in degrees. Default `45`. */
  fov?: number;
  /** URL of a KTX1 environment (made by Filament's `cmgen`). By default, a neutral one from the package. */
  iblUrl?: string;
  /** Default `40000`. */
  iblIntensity?: number;
  /** Key light. Default `110000`. */
  lightIntensity?: number;
  /** Give up on starting the engine after this many milliseconds; `0` never does. Default `15000`. */
  initTimeoutMs?: number;
  /** Cover the canvas with a "3D preview unavailable" label on failure. Default `true`; the promise rejects either way. */
  fallback?: boolean;
  /** Stage the model in a lit photo studio from the first frame. See {@link SceneView.setStudio}. */
  studio?: boolean | 'light' | 'dark' | StudioOptions;
}

export interface CameraOrbit {
  /** Azimuth around the target, in radians. */
  angle: number;
  /** Height of the eye: an absolute world Y in meters, not an angle. */
  height: number;
  /** Horizontal distance from the target, in meters. */
  radius: number;
  /** The point the camera looks at. */
  target: Vec3;
  /** Vertical field of view in degrees. */
  fov: number;
}

export interface OrbitLimits {
  /** Absolute world Y; `null` removes the limit. */
  minHeight?: number | null;
  maxHeight?: number | null;
  minRadius?: number;
  maxRadius?: number;
}

export interface MaterialProps {
  /** `'#RRGGBB'` as displayed, or linear RGB(A). A texture stays, multiplied by it. */
  baseColor?: string | Rgb | Rgba;
  /** 0 is polished, 1 is matte. */
  roughness?: number;
  /** 0 or 1. */
  metallic?: number;
  /** `'#RRGGBB'` as displayed, or linear RGB. */
  emissive?: string | Rgb;
  /** Multiplies `emissive`; above 1 it blooms. */
  emissiveStrength?: number;
}

export interface LightOptions {
  /** Linear RGB. */
  color?: Rgb;
  /** Lux for a directional light, lumens for a point or a spot. */
  intensity?: number;
  direction?: Vec3;
  position?: Vec3;
  /** Meters. */
  falloff?: number;
  /** Spot: half-angles of the cone, in radians. */
  innerCone?: number;
  outerCone?: number;
}

export interface TransformOptions {
  /** Meters. */
  position?: Vec3;
  /** Euler degrees, or a quaternion. */
  rotation?: Vec3 | Quat;
  scale?: number | Vec3;
}

export interface AddModelOptions extends TransformOptions {
  /** `true` plays the first animation; otherwise its index or name. */
  animation?: boolean | number | string;
  loop?: boolean;
  /** Downscale embedded PNG and JPEG textures above this edge, in pixels. */
  maxTextureSize?: number;
  /** Reject with a `BudgetError` above this download size, or this many triangles. */
  maxBytes?: number;
  maxTriangles?: number;
  signal?: AbortSignal;
}

export type DeviceTier = 'low' | 'mid' | 'high';

export interface DeviceBudget {
  bytes: number;
  triangles: number;
  textureSize: number;
  pixelRatio: number;
  optional: boolean;
}

export interface DeviceTierInfo {
  tier: DeviceTier;
  detected: DeviceTier;
  mobile: boolean;
  reasons: string[];
  budget: DeviceBudget;
  signals: Record<string, unknown>;
}

/** One model added with `addModel()` or `loadScene()`. It stays until `remove()`. */
export interface SceneModel {
  readonly url: string;
  readonly id: string;
  readonly role: string;
  readonly lod: 'src' | 'mid' | 'low';
  readonly bytes: number;
  readonly triangles: number;
  readonly textures: { largest: number; resized: number; oversized: number };
  readonly animationNames: string[];
  readonly removed: boolean;
  /** Resolves once every texture is decoded, or the model is removed. */
  readonly ready: Promise<SceneModel>;
  /** World-space box; `null` once removed. */
  readonly boundingBox: { min: Vec3; max: Vec3 } | null;
  readonly playing: boolean;
  setTransform(transform: TransformOptions): this;
  playAnimation(which?: number | string, options?: { loop?: boolean }): this;
  /** Stops where it is. */
  stopAnimation(): this;
  remove(): void;
}

export interface SceneEntry extends TransformOptions {
  id?: string;
  src: string;
  lod?: { mid?: string; low?: string };
  animation?: boolean | number | string;
  loop?: boolean;
  role?: 'primary';
  /** Left out on the low tier. */
  optional?: boolean;
  /** Hints that let an entry over budget be skipped before it downloads. */
  bytes?: number;
  triangles?: number;
}

export interface SceneDescriptor {
  environment?: string | { url: string; intensity?: number };
  camera?: Partial<CameraOrbit>;
  models: SceneEntry[];
}

export interface LoadSceneOptions {
  tier?: DeviceTier;
  budget?: Partial<DeviceBudget>;
  when?: 'idle' | 'immediate';
  applyPixelRatio?: boolean;
  signal?: AbortSignal;
  onProgress?: (event: {
    type: 'environment' | 'model' | 'skipped' | 'failed' | 'complete';
    id?: string;
    model?: SceneModel;
    stats: Record<string, unknown>;
  }) => void;
}

export interface LoadedScene {
  readonly models: SceneModel[];
  readonly stats: Record<string, unknown>;
  /** The primary model once on screen, or `null` when it failed. */
  readonly primary: Promise<SceneModel | null>;
  /** Never rejects: every entry was loaded, skipped or failed. */
  readonly complete: Promise<Record<string, unknown>>;
  /** Stop loading; what is on screen stays. */
  abort(): void;
  /** Stop, and take the models of this scene off. */
  remove(): void;
}

/** A viewer on one canvas, from {@link create} or {@link modelViewer}. */
export interface SceneView {
  // --- Models ---
  /**
   * Show a glTF or GLB model. It **replaces** the model shown before. When calls overlap, the last
   * one wins and the promises of the others reject with an `AbortError`.
   * `frontYaw`: where the front of the model faces, in degrees from +Z (180 for one facing -Z).
   */
  loadModel(url: string, options?: { frontYaw?: number }): Promise<SceneView>;
  /** Add a model next to the others. */
  addModel(url: string, options?: AddModelOptions): Promise<SceneModel>;
  getModels(): SceneModel[];
  /** Load several models in the order a visitor sees them, within what the device can carry. */
  loadScene(descriptor: SceneDescriptor, options?: LoadSceneOptions): LoadedScene;
  /** Resolves once textures and environment are in: `loadModel()` resolves before, on the geometry. */
  whenReady(): Promise<SceneView>;
  /** Remove models, shapes, texts, images and videos. Lights and camera stay. */
  clearScene(): void;

  // --- Materials and animation of the model shown by loadModel() ---
  /** Material names, as in the glTF. */
  getMaterialNames(): string[];
  /** Change a material, by its glTF name or a pattern. Only the fields you pass change. */
  setMaterial(name: string | RegExp, props: MaterialProps): this;
  /** Animation names, as in the glTF. */
  getAnimationNames(): string[];
  /** Play one animation from its start, by index or name. Loops unless `loop` is `false`. */
  playAnimation(which?: number | string, loop?: boolean): this;
  /** Hold the current pose; `resumeAnimation()` goes on from there. */
  pauseAnimation(): this;
  resumeAnimation(): this;
  /** End the animation. The model keeps its pose. */
  stopAnimation(): this;

  // --- Camera ---
  setAutoRotate(enabled: boolean): this;
  getCameraOrbit(): CameraOrbit;
  /** Every field is optional; one left out keeps its value. */
  setCameraOrbit(orbit: Partial<CameraOrbit>): this;
  /** Frame the model: it covers at most `fill` (0 to 1) of the view, at every angle. */
  frameModel(options?: { fill?: number }): this;
  setOrbitLimits(limits: OrbitLimits): this;
  setCameraManipulator(type: 'orbit' | 'map' | 'freelook'): this;

  // --- Light, background, effects ---
  /** A seamless lit backdrop with a contact shadow and a floor reflection; `false` leaves it. */
  setStudio(options?: boolean | null | 'light' | 'dark' | StudioOptions): this;
  /** The color as displayed: sRGB from 0 to 1. */
  setBackgroundColor(r: number, g: number, b: number, a?: number): this;
  /** Go back to the default background. */
  setBackgroundColor(): this;
  /** Light the scene with a KTX1 environment. */
  loadEnvironment(url: string, intensity?: number): Promise<SceneView>;
  /** 27 spherical-harmonics coefficients: 9 bands of RGB. */
  setEnvironmentSH(bands: number[], intensity?: number): this;
  addLight(options: LightOptions & { type?: 'directional' | 'point' | 'spot'; castShadows?: boolean }): EntityHandle;
  setLight(light: EntityHandle, options: LightOptions): this;
  removeLight(light: EntityHandle): this;
  /** Removes the default lights too, and the environment unless `keepEnvironment`. */
  clearLights(options?: { keepEnvironment?: boolean }): this;
  setQuality(level: 'low' | 'medium' | 'high' | { ambientOcclusion?: boolean | 'low' | 'high'; antiAliasing?: boolean }): this;
  setBloom(options: boolean | { strength?: number; resolution?: number; threshold?: boolean; levels?: number }): this;
  setScreenSpaceReflections(options: boolean | { thickness?: number; bias?: number; maxDistance?: number; stride?: number }): this;
  setFog(options: boolean | {
    color?: Rgb; density?: number; distance?: number; height?: number; heightFalloff?: number;
    maximumOpacity?: number; cutOffDistance?: number; inScatteringStart?: number; inScatteringSize?: number;
  }): this;
  setVignette(options: boolean | { midPoint?: number; roundness?: number; feather?: number; color?: Rgba }): this;

  // --- Rendering ---
  setRenderMode(mode: 'continuous' | 'onDemand'): this;
  /** Draw one more frame in `'onDemand'` mode. */
  requestRender(): this;
  /** Called after each drawn frame, the moment to copy the canvas. Returns the unsubscribe function. */
  onFrame(callback: (canvas: HTMLCanvasElement) => void): () => void;
  /** Upper bound on the device pixel ratio, 0.5 to 3. The canvas follows the screen's own up to it. */
  setPixelRatio(ratio: number): this;
  /** Upper bound on the pixels drawn; `null` removes it. */
  setPixelBudget(pixels: number | null): this;
  deviceTier(options?: { tier?: DeviceTier }): DeviceTierInfo;

  // --- Shapes, text, images, videos ---
  /** Colors are linear `[r, g, b, a]`. */
  createBox(center: Vec3, size: Vec3, color: Rgba): object | null;
  createSphere(center: Vec3, radius: number, color: Rgba): object | null;
  createCylinder(center: Vec3, radius: number, height: number, color: Rgba): object | null;
  createText(options: {
    text: string; fontSize?: number; color?: string; backgroundColor?: string | null; position?: Vec3;
    billboard?: boolean; maxWidth?: number; fontFamily?: string; fontWeight?: string; fontStyle?: string; scale?: number;
  }): Promise<EntityHandle>;
  createImage(options: {
    url: string; position?: Vec3; size?: [width: number, height: number]; billboard?: boolean; opacity?: number;
  }): Promise<EntityHandle>;
  createVideo(options: {
    url: string; position?: Vec3; size?: [width: number, height: number]; loop?: boolean; autoplay?: boolean;
    chromaKey?: { color?: Rgb; threshold?: number } | null; billboard?: boolean;
  }): Promise<EntityHandle>;
  playVideo(video: EntityHandle): void;
  pauseVideo(video: EntityHandle): void;
  seekVideo(video: EntityHandle, seconds: number): void;
  getVideoState(video: EntityHandle): { currentTime: number; duration: number; paused: boolean; ended: boolean; loop: boolean } | null;
  setBillboard(entity: EntityHandle, enabled: boolean): void;
  /** A Filament texture from a 2D canvas. */
  createTexture(canvas: HTMLCanvasElement): object;
  updateTexture(entity: EntityHandle, canvas: HTMLCanvasElement): void;
  /** Remove a text, an image or a video. */
  removeNode(entity: EntityHandle): void;

  /** Release everything, the WebGL context included. The viewer is unusable afterwards. */
  dispose(): void;
}

export const version: string;

/** Create a viewer. `canvas` is the element or its id; it needs a size on the page. */
export function create(canvas: HTMLCanvasElement | string, options?: CreateOptions): Promise<SceneView>;

/** Create a viewer and show a model. */
export function modelViewer(canvas: HTMLCanvasElement | string, modelUrl: string, options?: CreateOptions): Promise<SceneView>;

/**
 * The folder that serves `filament.wasm` and the `.ktx` lighting, for a bundler that does not
 * emit them (Vite, webpack 5 and Next.js do; plain esbuild and Angular do not). Copy the `.wasm` and
 * `.ktx` files of `node_modules/sceneview-web/viewer/` there and call this before the first {@link create}.
 */
export function setAssetsUrl(folder: string): void;

/** What the device can carry, before any viewer exists. */
export function deviceTier(options?: { tier?: DeviceTier }): DeviceTierInfo;

declare const SceneViewNamespace: {
  version: typeof version;
  create: typeof create;
  modelViewer: typeof modelViewer;
  deviceTier: typeof deviceTier;
};
export default SceneViewNamespace;
