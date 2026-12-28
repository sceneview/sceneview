// File renamed Scene.kt -> SceneView.kt (the primary composable is `SceneView`; the bare `Scene`
// is a deprecated backward-compat alias). `@file:JvmName("SceneKt")` pins the published JVM facade
// class name so the rename is SOURCE-only — pre-compiled Kotlin consumers that reference the
// `SceneKt` facade in their bytecode keep working without a recompile (no binary-compat break).
@file:JvmName("SceneKt")

package io.github.sceneview

import io.github.sceneview.camera.CameraPathPlayer
import io.github.sceneview.core.model.ModelUnit

import android.content.Context
import android.content.Context.WINDOW_SERVICE
import android.opengl.EGLContext
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.TextureView
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.filament.Engine
import com.google.android.filament.IndirectLight
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.View
import com.google.android.filament.View.BlendMode
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.collision.HitResult
import io.github.sceneview.environment.Environment
import io.github.sceneview.environment.rememberRetainedResource
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.gesture.CameraViewportSeed
import io.github.sceneview.gesture.GestureDetector
import io.github.sceneview.gesture.Inertia
import io.github.sceneview.gesture.MoveGestureDetector
import io.github.sceneview.gesture.RotateGestureDetector
import io.github.sceneview.gesture.ScaleGestureDetector
import io.github.sceneview.gesture.SceneTouchDispatcher
import io.github.sceneview.gesture.wakeOnMoves
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.loaders.loadOrNull
import io.github.sceneview.math.Direction
import io.github.sceneview.math.colorOf
import io.github.sceneview.math.Position
import io.github.sceneview.model.AnimationEnvelope
import io.github.sceneview.model.Model
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.model
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.LightNode
import io.github.sceneview.node.Node
import io.github.sceneview.node.ViewNode
import io.github.sceneview.utils.SurfaceMirrorer
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import dev.romainguy.kotlin.math.Float2
import io.github.sceneview.node.findActivity
import io.github.sceneview.node.releaseEnvironmentLight
import io.github.sceneview.node.setEnvironmentLight

/**
 * A Filament 3D scene declared as Compose UI.
 *
 * `SceneView` is a `@Composable` that embeds a Filament viewport. Its trailing [content] block is
 * a **[SceneScope]** DSL where every node — models, lights, cameras, geometry, Compose UI — is
 * itself a composable function. Nodes enter the scene on first composition and are automatically
 * destroyed when they leave, with no manual lifecycle management required.
 *
 * 3D content is reactive: pass Compose state into node parameters and the scene updates on the
 * next frame exactly like any other composable. A few parameters are read once, when the node is
 * created, such as `scaleToUnits` of `ModelNode`: the "Read once by" lines of `llms.txt` name them.
 *
 * ### Minimal usage
 * ```kotlin
 * SceneView(modifier = Modifier.fillMaxSize()) {
 *     rememberModelInstance(modelLoader, "models/moto_helmet.glb")?.let { instance ->
 *         ModelNode(modelInstance = instance, scaleToUnits = 0.5f)
 *     }
 * }
 * ```
 *
 * ### Composing nodes
 * ```kotlin
 * SceneView {
 *     // Nodes are composable functions — nest them to build a scene graph
 *     Node(position = Position(y = 0.5f)) {
 *         ModelNode(modelInstance = helmet)
 *         CubeNode(size = Size(0.05f))
 *     }
 *     LightNode(type = LightManager.Type.DIRECTIONAL)
 * }
 * ```
 *
 * ### AR variant
 * For AR use [io.github.sceneview.ar.ARSceneView] from the `arsceneview` module.
 *
 * @param modifier              Modifier for the underlying surface.
 * @param surfaceType           [SurfaceType.Surface] (SurfaceView, renders behind Compose layers,
 *                              best GPU performance) or [SurfaceType.TextureSurface] (TextureView,
 *                              renders inline, supports alpha blending). Default: [SurfaceType.Surface].
 * @param engine                Shared Filament [Engine]. Use [rememberEngine].
 * @param modelLoader           Loader for GLB, glTF, STL, OBJ, PLY and 3MF models. Use [rememberModelLoader].
 * @param materialLoader        Loader for Filament material templates. Use [rememberMaterialLoader].
 * @param environmentLoader     Loader for HDR/KTX environments. Use [rememberEnvironmentLoader].
 * @param view                  Filament [View] (one per window). Use [rememberView].
 * @param isOpaque              Whether the render target is opaque. Default `true`.
 * @param frameRatePolicy       How often the scene presents. Default [FrameRatePolicy.OnDemand]:
 *                              full cadence while anything moves, a short settle tail, then the
 *                              loop parks. [FrameRatePolicy.Continuous] restores the pre-1.0
 *                              "draw every vsync" behaviour, and [FrameRatePolicy.maxFps] caps
 *                              either of them. See the parameter's own KDoc.
 * @param renderInvalidator     Escape hatch for scene changes the library cannot observe — a
 *                              Filament material or texture written directly. Use
 *                              [rememberRenderInvalidator] and call `requestRender()` after.
 * @param renderQuality         Preset for [view]. Inherits [LocalRenderQuality] ([RenderQuality.Default]
 *                              unless provided). [RenderQuality.Adaptive] is experimental.
 * @param autoCenterContent     When `true` (default), the library translates all DSL [content]
 *                              nodes once — on the first frame their union bounding box is
 *                              non-empty — so the content centroid lands on the **world origin**
 *                              and renders centred in the viewport without each node needing
 *                              `ModelNode(centerOrigin = …)`. It lands on the origin, not on the
 *                              manipulator's `targetPosition`; the two coincide only for the
 *                              default target, which is why the camera-to-subject distance is
 *                              `|orbitHomePosition|` — see [rememberCameraManipulator]. Lights /
 *                              camera are passed as separate parameters, never DSL children, so
 *                              they are unaffected. Mirrors the iOS `autoCenterContent` feature
 *                              (#1026). Pass `false` for scenes with intentional off-centre
 *                              placement — authored world positions then survive.
 * @param autoFitContent        When `true`, the library moves [cameraNode] so the DSL [content]
 *                              fills the viewport — regardless of the model's intrinsic glTF size,
 *                              with no per-model `scaleToUnits` tuning (#1439). The pass re-frames
 *                              whenever an async model grows the content's union bounds and
 *                              latches once that union has settled, then leaves the camera alone
 *                              so subsequent user zoom / pan is never fought. Default `false` so
 *                              callers that position [cameraNode] explicitly keep full control;
 *                              opt in for model-viewer style scenes.
 * @param animationEnvelope   Optional world-space pose boxes for [autoFitContent]. In automatic
 *                            mode this overrides the computed envelope without changing mode
 *                            selection. Compute with `Model.animationEnvelope`, then transform by
 *                            the model node's world transform after centering/scaling.
 * @param fitMode              Points fitted by [autoFitContent]. Automatic (`null`) selects
 *                              [FitMode.Silhouette] and the playing clip's envelope (or all clips
 *                              sampled separately, up to eight, when none plays) when every
 *                              rendered model is fully skinned and animated and nothing else renders.
 *                              Retained or concurrent clip channels are sampled as a composed pose;
 *                              a fully overriding clip replaces the earlier one. Other content or
 *                              incomplete channel coverage uses [FitMode.Corners] while retaining
 *                              measured bounds. Pass [FitMode.Corners] to opt out.
 * @param framingPadding        Extra air the [autoFitContent] pass leaves around the content, as a
 *                              *fraction* of the fit distance — `0.15` (the default,
 *                              [DEFAULT_FRAMING_PADDING]) adds 15% of distance, `0` frames the
 *                              bounds exactly tangent. Clamped to `>= 0`. Per-scene counterpart of
 *                              `CameraNode.frameToContent(padding = …)` (#2946). Not the iOS
 *                              `framingMargin` *multiplier*: `margin == 1 + padding`, so iOS
 *                              `1.15` is `0.15` here. No effect when [autoFitContent] is `false`.
 * @param contentPadding        The part of this view covered by a sheet, a panel or a bar. The
 *                              camera projects into what is left — optical centre and field of
 *                              view — without resizing the surface or moving the camera, and
 *                              hit-testing follows. Animable. See the parameter's own KDoc.
 * @param clipToContentPadding  Opt in to rendering only the visible rectangle. Requires an opaque
 *                              cover over the padding; pixels outside it are undefined. Ignored by AR.
 * @param renderer              Filament [Renderer]. Use [rememberRenderer].
 * @param scene                 Filament [Scene] graph, shareable across views. Use [rememberScene].
 * @param environment           IBL + skybox environment. Use [rememberEnvironment].
 * @param mainLightNode         Primary directional light (required for shadows).
 * @param fillLightNode         Secondary fill light (softer ambient — opposite-side directional
 *                              at ~30% main intensity). Use [rememberFillLightNode] or pass `null`
 *                              for a single-light setup.
 * @param cameraNode            Active rendering camera. Use [rememberCameraNode]. Pass another one,
 *                              remembered as well, to change the view: gestures then move that one.
 *                              See [cameraManipulator]. Give each scene on screen its own camera: two
 *                              scenes that move the same one never come to rest.
 * @param collisionSystem       Hit-testing and collision system. Use [rememberCollisionSystem].
 * @param cameraManipulator     Orbit/pan/zoom camera controller. Use [rememberCameraManipulator].
 *                              The default one orbits the origin from where [cameraNode] stands.
 *                              Each camera has its own, and finds it again when it comes back, unless
 *                              you placed the camera elsewhere since. One that you pass moves whichever
 *                              camera is active. `null` leaves the camera where you placed it, or
 *                              where the animation of a glTF model moves it.
 *                              A camera pose written from [onFrame] is overwritten while a
 *                              manipulator is installed — see [onFrame].
 * @param viewNodeWindowManager Optional shared window for [SceneScope.ViewNode]. By default the first
 *                              panel creates one. The scene uses a supplied window while [lifecycle]
 *                              is resumed and leaves its destruction to the caller.
 * @param surfaceMirrorer       Mirrors every rendered frame to additional [android.view.Surface]s
 *                              — attach a `MediaRecorder` input surface for clean in-app video
 *                              recording (no MediaProjection). Use [rememberSurfaceMirrorer].
 * @param onTap                 One confirmed single tap, including a miss. [SceneTap.node] and
 *                              [SceneTap.worldPosition] come from the collision at finger down.
 *                              Runs after [onGestureListener]. See [SceneScope.ModelNode] for
 *                              picking a part of a mesh with `onPartTap`.
 * @param onGestureListener     Gesture callbacks — tap, double-tap, drag, pinch, etc.
 * @param onTouchEvent          Raw touch event callback with optional hit-test result.
 * @param activity              Host [ComponentActivity] (auto-resolved from [LocalContext]).
 * @param lifecycle             Lifecycle that drives rendering resume/pause.
 * @param onFrame               Called once per **presented** frame, right after it reached the
 *                              surface. A tick on which `Renderer.beginFrame` refused the frame —
 *                              which is most of them while the GPU warms a heavy material up — is
 *                              not a rendered frame and does not call this back (#3444), so "I was
 *                              called" is a sound signal that there are pixels on screen. Use it to
 *                              drop a loading cover or observe per-frame state; it does not fire
 *                              while the render loop is parked on a settled scene.
 *                              Subscribing does not keep the loop awake. A node, a light or a
 *                              material changed here asks for one more frame, but half a second
 *                              without a change parks the scene, and this callback with it. Use
 *                              [onAnimationFrame] to drive motion while keeping [FrameRatePolicy.OnDemand], or
 *                              [renderInvalidator] after a change the library cannot observe.
 *                              A write here lands in the next frame, since this one is presented.
 *
 *                              For a timeline pass [cameraPath]. For a manual pose, as in
 *                              [applyCinematicOrbit], pass `cameraManipulator = null`. Otherwise
 *                              the manipulator overwrites the pose on its next update.
 * @param onAnimationFrame      Animation driver, called on each render-loop tick with a ready
 *                              surface before scene updates, even if the GPU declines to present.
 *                              A non-null callback wakes a parked scene and keeps
 *                              [FrameRatePolicy.OnDemand] rendering; pass `null` to let it settle
 *                              again. Subscribing queues a frame even if the callback is cleared
 *                              before [FrameRatePolicy.maxFps] permits presentation. Use this
 *                              for animation clocks or simulations, and [onFrame] to observe
 *                              presented frames. A [cameraPath] has already advanced here.
 *                              Read its playhead to animate the rest of the scene in sync.
 * @param disallowParentIntercept Android View/Compose interop. Default `false`: a scrolling or
 *                              draggable parent (`verticalScroll`, `LazyColumn`, `HorizontalPager`,
 *                              a bottom sheet) may still intercept a drag that starts on the
 *                              scene, so an embedded viewer never traps page scrolling. Pass
 *                              `true` to keep every drag that starts on the scene with the scene,
 *                              for either [surfaceType]: it calls
 *                              `requestDisallowInterceptTouchEvent(true)` on `ACTION_DOWN` and
 *                              releases it after `ACTION_UP` or `ACTION_CANCEL`. A change applies
 *                              from the next touch stream. Touches on an `isEditable = true` node
 *                              still go to the node, not the camera; this option only governs the
 *                              parent.
 * @param stage                 Default [SceneStage.None]: nothing. [SceneStage.Studio] places the
 *                              scene in the app: the screen shows behind the content, a soft
 *                              shadow grounds it and a three-quarter view frames it. Your own
 *                              light, camera or background replaces that part of the stage and
 *                              leaves the others, see [SceneStage].
 * @param cameraState           Use one [rememberSceneCameraState] per view to call
 *                              [SceneCameraState.recenter] from a button or double tap.
 *                              This leaves stage framing enabled.
 * @param cameraPath            Drives this camera in world space, including on a paused seek.
 *                              While attached, the player owns the pose even at the end. Camera
 *                              gestures resume when you pass `null` and the camera glides back
 *                              to its orbit. For an intro followed by orbit controls, use
 *                              `cameraPath = player.takeUnless { it.isFinished }`.
 *                              Node gestures, lighting and stage shadows stay in place.
 * @param content               Declare 3D scene content using the [SceneScope] composable DSL.
 */
@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun SceneView(
    modifier: Modifier = Modifier,
    /**
     * Selects whether the backing surface is SurfaceView-based ([SurfaceType.Surface], renders
     * behind Compose, best performance) or TextureView-based ([SurfaceType.TextureSurface],
     * renders inline, supports alpha blending).
     *
     * `null`, the default, is a `SurfaceView`, or a `TextureView` when [stage] makes the view
     * see-through. With `isOpaque = false` and no stage it stays a `SurfaceView`, which then lies
     * over the window: the scene also covers what Compose draws in front of it.
     */
    surfaceType: SurfaceType? = null,
    /**
     * Provide your own instance if you want to share Filament resources between multiple views.
     */
    engine: Engine = rememberEngine(),
    /**
     * Consumes a blob of glTF 2.0 content (either JSON or GLB) and produces a [Model] object,
     * which is a bundle of Filament textures, vertex buffers, index buffers, etc.
     */
    modelLoader: ModelLoader = rememberModelLoader(engine),
    /**
     * A Filament Material defines the visual appearance of an object.
     * Materials function as templates from which [MaterialInstance]s can be spawned.
     */
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    /**
     * Utility for decoding an HDR file or consuming KTX1 files and producing Filament textures,
     * IBLs, and sky boxes.
     */
    environmentLoader: EnvironmentLoader = rememberEnvironmentLoader(engine),
    /**
     * Encompasses all the state needed for rendering a [Scene].
     * [View] instances are heavy objects that internally cache a lot of data needed for rendering.
     */
    view: View = rememberView(engine),
    /**
     * Controls whether the render target is opaque or not.
     *
     * `null`, the default, is opaque unless [stage] makes the view see-through. `true` keeps the
     * background black, or the sky of [environment], and leaves the rest of the [stage].
     */
    isOpaque: Boolean? = null,
    /**
     * How often the scene presents a frame. Default [FrameRatePolicy.OnDemand].
     *
     * **The default is render-on-demand, and that is a behaviour change**: a `SceneView` no longer
     * draws every vsync for as long as it is composed. It draws at the display's full cadence
     * while something is happening — a finger on the screen, a camera fling, a playing animation,
     * a video, a model still uploading its textures — then draws a short tail of settle frames and
     * parks the loop until the next change. An idle 3D screen then costs neither GPU frames nor a
     * periodic CPU wake-up (#3108), which on the reporting foldables was most of what made it run
     * hot. The loop *suspends*; it does not spin.
     *
     * Nothing is asked of the caller for this to be correct. The library invalidates itself from
     * every change it can observe: touch and gesture streams, every [Node] transform write (which
     * covers the camera manipulators, physics and glTF animation), nodes added to or removed from
     * the DSL, recomposition of this call, surface creation and resize, and lifecycle resume. A
     * change it *cannot* observe — a parameter written straight onto a Filament
     * `MaterialInstance`, a texture swapped behind its back — is what [renderInvalidator] is for.
     *
     * Choose another policy when the scene is driven from outside the library and a late frame is
     * worse than the power it saves:
     *
     * The two questions the type asks — *when may a frame be drawn* and *how fast at most* — are
     * independent, and [FrameRatePolicy.maxFps] answers the second one on either mode:
     *
     * ```kotlin
     * // The pre-1.0 default, verbatim:
     * SceneView(frameRatePolicy = FrameRatePolicy.Continuous()) { … }
     * // A background scene drawn every vsync but held at 30 fps while the UI runs at 120:
     * SceneView(frameRatePolicy = FrameRatePolicy.Continuous(maxFps = 30)) { … }
     * // Render-on-demand, and even when it wakes, never faster than 30 fps:
     * SceneView(frameRatePolicy = FrameRatePolicy.OnDemand(maxFps = 30)) { … }
     * ```
     */
    frameRatePolicy: FrameRatePolicy = FrameRatePolicy.OnDemand(),
    /**
     * Escape hatch for scene changes [frameRatePolicy] cannot observe. A no-op under
     * [FrameRatePolicy.Continuous], where every vsync is drawn anyway.
     *
     * Everything the library owns already invalidates itself — see [frameRatePolicy]. This is for
     * the frontier where you write to Filament directly: a `MaterialInstance` parameter, a texture
     * swapped under a renderable, a light edited through its Filament entity. Under
     * [FrameRatePolicy.OnDemand] such a write changes what *would* be drawn without touching
     * anything the library watches, so on a settled scene it would sit invisible until the next
     * touch. Call [RenderInvalidator.requestRender] after it.
     *
     * A call made before the scene is attached is not lost: it is replayed on attach.
     *
     * ```kotlin
     * val invalidator = rememberRenderInvalidator()
     * SceneView(renderInvalidator = invalidator) { … }
     *
     * materialInstance.setParameter("baseColorFactor", color)
     * invalidator.requestRender()
     * ```
     */
    renderInvalidator: RenderInvalidator? = null,
    /**
     * [RenderQuality.Default] unless provided by [LocalRenderQuality]. An explicit preset wins.
     * [RenderQuality.Adaptive] can lower resolution under the finger on a slow scene.
     */
    renderQuality: RenderQuality = LocalRenderQuality.current,
    /**
     * When `true` (default), all DSL [content] nodes are parented to an intermediate content-root
     * node which is translated once — on the first frame the content's union bounding box is
     * non-empty — so the content centroid lands on the **world origin** and renders centred. Not
     * on the manipulator's `targetPosition`: the two coincide only for the default target, which
     * is why the camera-to-subject distance is `|orbitHomePosition|` (see
     * [rememberCameraManipulator]). Mirrors the iOS library-level `autoCenterContent` feature
     * (#1026 / PR #1038). Pass `false` to keep strict per-node placement semantics for scenes with
     * intentional off-centre composition — authored world positions then survive.
     */
    autoCenterContent: Boolean = true,
    /**
     * When `true`, the library moves [cameraNode] each frame the DSL [content]'s union bounds
     * materially change so the content fills the viewport — regardless of the model's intrinsic
     * glTF size, no per-model `scaleToUnits` tuning (#1439). The auto-fit pass latches once the
     * content's union diagonal has settled across consecutive frames, then leaves the camera alone
     * so the user's zoom / pan is never fought. An async model that finishes loading after a
     * sibling already framed still triggers a re-frame. Default `false` so callers that position
     * [cameraNode] explicitly keep full control — opt in for model-viewer style scenes.
     */
    autoFitContent: Boolean = false,
    /**
     * Extra air the [autoFitContent] pass leaves around the content, as a *fraction* of the fit
     * distance: `0.15` (the default, [DEFAULT_FRAMING_PADDING]) adds 15% of distance, `0` frames
     * the bounds exactly tangent. Clamped to `>= 0`. Same unit as
     * `CameraNode.frameToContent(padding = …)` — and **not** the iOS `framingMargin` multiplier
     * (`margin == 1 + padding`, so iOS `1.15` is `0.15` here) (#2946). Ignored unless
     * [autoFitContent] is `true`.
     */
    framingPadding: Float = DEFAULT_FRAMING_PADDING,
    /**
     * `null` automatically uses silhouette fitting and sampled clip envelopes only when all
     * rendered content is fully skinned and animated and its channels can be sampled;
     * retained clip channels are composed. Otherwise it uses corners. Pass [FitMode.Corners]
     * to opt out of automatic selection.
     */
    fitMode: FitMode? = null,
    /** Overrides the computed world-space envelope without disabling automatic mode selection. */
    animationEnvelope: AnimationEnvelope? = null,
    /**
     * The part of this view that something else covers — a bottom sheet, a side panel, a toolbar —
     * measured inwards from its edges. **What is left is the camera's viewport**: the subject is
     * projected into the visible area, centred on it, while the scene keeps drawing on the whole
     * surface, under the panel too unless [clipToContentPadding] is enabled.
     *
     * To change the visible area, keep `SceneView(Modifier.fillMaxSize())` full size and animate
     * this padding; never resize the composable for a full-screen toggle or an animated bar.
     * Resizing rebuilds the surface/swap chain and can expose a black band for a frame.
     *
     * The surface is not resized and the camera is not moved: only the projection is offset, so
     * an orbit the user dragged to is kept and no bounds have to be known. Because the mapping is
     * linear, animating the padding on the curve the panel slides on moves the subject on that
     * same curve:
     *
     * ```kotlin
     * val cover by animateDpAsState(if (panelOpen) panelHeight else 0.dp)
     * SceneView(contentPadding = PaddingValues(bottom = cover)) { … }
     * ```
     *
     * Hit-testing follows: `View.screenToRay`, `viewToRay`, `worldToView` and the node gestures
     * take the offset into account, so a tap still lands on what is drawn under it. Framing
     * follows too — [autoFitContent], `frameToBounds` and [fitCameraToBounds] fit inside the
     * visible area.
     *
     * Written to [cameraNode] as [CameraNode.contentPadding], which says which projections it
     * rebuilds, and reset to nothing when the camera leaves this view. Left at its default, the
     * parameter writes nothing at all — a [CameraNode.contentPadding] set by hand is kept. The
     * unclipped visible area never goes below a tenth of the view on either axis. Clipping rounds
     * padding to whole pixels and clamps the remaining rectangle to at least 1 × 1.
     *
     * `ARSceneView` has no such parameter: an AR camera's projection is the device camera's and
     * is never re-framed.
     */
    contentPadding: PaddingValues = PaddingValues(0.dp),
    /**
     * Render only the rectangle left by [contentPadding], saving hidden fragment and
     * post-processing work. Dynamic resolution applies to that rectangle automatically.
     *
     * Keep this view full size, animate [contentPadding], and enable this only when the caller
     * covers every padded pixel with opaque UI. Outside pixels are undefined: do not use it
     * behind transparent sheets. No extra per-frame clear is added. `false` (the default) renders
     * the whole surface with camera scaling/shift; `true` uses a viewport with an unshifted lens.
     * Zero padding restores the whole viewport. AR cameras ignore both padding and clipping.
     */
    clipToContentPadding: Boolean = false,
    /**
     * A [Renderer] instance represents an operating system's window.
     * Typically, applications create a [Renderer] per window.
     */
    renderer: Renderer = rememberRenderer(engine),
    /**
     * Provide your own instance if you want to share [Node]s' scene between multiple views.
     */
    scene: Scene = rememberScene(engine),
    /**
     * Defines the lighting environment and the skybox of the scene.
     */
    environment: Environment = rememberEnvironment(environmentLoader, isOpaque = isOpaque ?: true),
    /**
     * Always add a direct light source since it is required for shadowing.
     * We highly recommend adding an [IndirectLight] as well.
     */
    mainLightNode: LightNode? = rememberEnvironmentMainLight(engine, environment),
    /**
     * Optional secondary "fill" directional light that softens the shadows produced by
     * [mainLightNode]. Default mirrors iOS RealityKit's two-light setup (main + fill at 30%).
     * Pass `null` for a single-light scene.
     */
    fillLightNode: LightNode? = rememberEnvironmentFillLight(engine, environment),
    /**
     * Represents a virtual camera, which determines the perspective through which the scene is
     * viewed.
     */
    cameraNode: CameraNode = rememberCameraNode(engine),
    /**
     * Physics system to handle collision between nodes, hit testing on nodes, etc.
     */
    collisionSystem: CollisionSystem = rememberCollisionSystem(view),
    /**
     * Helper that enables camera interaction similar to sketchfab or Google Maps.
     */
    cameraManipulator: CameraGestureDetector.CameraManipulator? =
        rememberStageCameraManipulator(cameraNode),
    /**
     * Optional override for the off-screen window shared by [SceneScope.ViewNode] composables.
     */
    viewNodeWindowManager: ViewNode.WindowManager? = null,
    /**
     * Mirrors every rendered frame to additional [android.view.Surface]s — the clean way to
     * video-record the scene in-app (attach a `MediaRecorder` input surface; no MediaProjection
     * consent dialog, no foreground service, no overlay UI in the frame).
     * Obtain with [rememberSurfaceMirrorer], then call
     * [SurfaceMirrorer.startMirroring][io.github.sceneview.utils.SurfaceMirrorer.startMirroring] /
     * [SurfaceMirrorer.stopMirroring][io.github.sceneview.utils.SurfaceMirrorer.stopMirroring].
     *
     * Wiring a non-null `surfaceMirrorer` costs nothing while nothing is being mirrored: the
     * window swap chain is untouched, and each mirrored surface is rendered a second time only
     * between `startMirroring` and `stopMirroring`. Pass it unconditionally.
     */
    surfaceMirrorer: SurfaceMirrorer? = null,
    /**
     * The listener invoked for all gesture detector callbacks.
     */
    onGestureListener: GestureDetector.OnGestureListener? = rememberOnGestureListener(),
    onTouchEvent: ((e: MotionEvent, hitResult: HitResult?) -> Boolean)? = null,
    activity: ComponentActivity? = LocalContext.current as? ComponentActivity,
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    /**
     * Observes each presented frame after rendering; does not keep the loop awake.
     */
    onFrame: ((frameTimeNanos: Long) -> Unit)? = null,
    /**
     * Drives animation before scene updates. A non-null callback keeps on-demand rendering awake;
     * pass `null` to stop. Unlike [onFrame], it also runs on ticks that are not presented.
     */
    onAnimationFrame: ((frameTimeNanos: Long) -> Unit)? = null,
    /**
     * When `true`, claims touches on either surface type from scrolling or draggable parents on
     * ACTION_DOWN and releases them after ACTION_UP or ACTION_CANCEL. Default `false`: the parent
     * keeps scrolling. Changes apply to the next touch stream. Editable nodes still absorb their
     * gestures instead of moving the camera.
     */
    disallowParentIntercept: Boolean = false,
    /**
     * [SceneStage.None], the default, sets nothing up. [SceneStage.Studio] gives the scene a
     * see-through view, a soft ground shadow and a three-quarter framing. What you pass yourself
     * replaces its part and leaves the others — see [SceneStage].
     */
    stage: SceneStage = SceneStage.None,
    /** Use [rememberSceneCameraState] to return to the starting view without rebuilding the scene. */
    cameraState: SceneCameraState? = null,
    /** Play and scrub a world-space camera path. Remove it to return to the manipulator. */
    cameraPath: CameraPathPlayer? = null,
    onTap: ((hit: SceneTap) -> Unit)? = null,
    /**
     * Declare scene nodes using the [SceneScope] DSL.
     */
    content: (@Composable SceneScope.() -> Unit)? = null
) {
    if (LocalInspectionMode.current) {
        ScenePreview(modifier)
        return
    }

    val context = LocalContext.current

    // ── Node DSL state ────────────────────────────────────────────────────────────────────────────

    val scopeChildNodes: SnapshotStateList<Node> = remember { mutableStateListOf() }

    // ── Scene / camera / environment setup ───────────────────────────────────────────────────────

    val nodeManager = remember(scene, collisionSystem) { SceneNodeManager(scene, collisionSystem) }

    // ── The render-on-demand gate ────────────────────────────────────────────────────────────────
    //
    // "Does the surface still owe a frame?", in one object shared by every invalidation source. Its
    // dirty flag is snapshot state, not a plain boolean, because the parked render loop suspends on
    // it — see [awaitRenderingEnabled] and the `shouldRender` gate below (#3108, #3109). Declared
    // first, above everything that writes Filament state, because every one of those writes is an
    // invalidation source and reaches the gate from here down.
    //
    // Why it starts dirty, and why it owes a *run* of frames rather than one: a swap chain holds
    // no pixels of its own. `SceneRenderer`'s `onNativeWindowChanged` creates a brand-new one and
    // presents nothing into it, so every surface generation — first attach, app foregrounded,
    // foldable folded or unfolded, split-screen resize — starts blank, and a gate that parked
    // straight away would leave it blank (black, or transparent with `isOpaque = false`) until
    // something unrelated woke it. One frame is not enough either: Filament finalises texture
    // uploads and compiles material variants from inside the frame loop, so the first frame after
    // a change is routinely not yet the finished picture — the Materials demo needs ~4 presented
    // frames over 6.3 s before the ToyCar's clearcoat variants are warm. [SETTLE_DURATION_NANOS] is
    // that tail, and it is what makes "stops drawing" mean "stops drawing the finished picture".
    val frameRateGate = remember(engine, view, renderer) { FrameRateGate() }

    // ── Stage ─────────────────────────────────────────────────────────────────────────────────────
    // Decided from the arguments as the caller wrote them; from here on the names below are what
    // the stage resolved them to, so the rest of this function reads one set of values.
    val callerManipulator = if (cameraPath == null) cameraManipulator else null
    @Suppress("NAME_SHADOWING")
    val autoFitContent = autoFitContent && cameraPath == null
    val stageState = rememberStageState(
        stage = stage,
        surfaceType = surfaceType,
        isOpaque = isOpaque,
        engine = engine,
        materialLoader = materialLoader,
        modelLoader = modelLoader,
        environment = environment,
        cameraNode = cameraNode,
        cameraManipulator = callerManipulator,
        allowFraming = cameraPath == null,
        nodeManager = nodeManager,
        requestRender = frameRateGate::requestRender,
    )
    val stagedSeeThrough = stageState.plan.seeThrough
    @Suppress("NAME_SHADOWING")
    val environment = if (stagedSeeThrough && !environment.hasSky) {
        // See-through: nothing is drawn behind the content, not even a transparent skybox.
        remember(environment) { environment.copy(skybox = null) }
    } else {
        environment
    }
    @Suppress("NAME_SHADOWING")
    val surfaceType = stageState.plan.surfaceType
    @Suppress("NAME_SHADOWING")
    val isOpaque = stageState.plan.isOpaque
    @Suppress("NAME_SHADOWING")
    val cameraManipulator = stageState.manipulatorOr(callerManipulator)
    BindSceneCameraState(cameraState, stageState, cameraManipulator, frameRateGate, cameraPath != null)

    // Publish the gate to every [Node] in this scene. Nodes reach it through a registry keyed on
    // the Filament [Scene] they are attached to (see [SceneRenderInvalidators]) rather than a
    // back-reference threaded down the tree, because glTF sub-nodes are created by the loader and
    // never see the composable — `Node.attachedScene` is the one handle they all have.
    val sceneInvalidator = remember(engine, view, renderer) { RenderInvalidator() }
    DisposableEffect(frameRateGate, sceneInvalidator, scene, modelLoader) {
        sceneInvalidator.attach(frameRateGate, view, modelLoader)
        SceneRenderInvalidators.register(scene, sceneInvalidator)
        // And by engine, for the one change no node announces: a geometry upload that had to
        // wait for the previous one and left from a Filament callback (#4365).
        EngineRenderInvalidators.register(engine, sceneInvalidator)
        onDispose {
            EngineRenderInvalidators.unregister(engine, sceneInvalidator)
            // Only this view's entry: another view may render the same scene (#3723).
            SceneRenderInvalidators.unregister(scene, sceneInvalidator)
            sceneInvalidator.detach(frameRateGate)
        }
    }
    // The caller's own escape hatch, wired to the same gate.
    DisposableEffect(frameRateGate, renderInvalidator) {
        renderInvalidator?.attach(frameRateGate)
        onDispose { renderInvalidator?.detach(frameRateGate) }
    }
    // A move started from outside the loop — a button, a `LaunchedEffect` — must wake a parked
    // scene: once parked, nothing polls `cameraManipulator.isFrameActive` (#4652).
    DisposableEffect(cameraManipulator, sceneInvalidator) {
        val stop = cameraManipulator?.wakeOnMoves(sceneInvalidator)
        onDispose { stop?.invoke() }
    }

    // ── Filament wiring — one keyed effect per parameter, each asking for the frame it needs ──────
    //
    // These six writes used to be a single *unkeyed* `SideEffect`, paired with an equally unkeyed
    // `SideEffect { frameRateGate.requestRender() }` a few hundred lines below. That pair is the
    // reason an idle scene stayed awake: it made "a recomposition happened" an invalidation source
    // in its own right, so any state change anywhere in the enclosing composition — a text field, a
    // slider label, a clock ticking in a corner — asked the scene for a frame whether or not
    // anything in it had moved. It also hid every genuinely missing invalidation behind itself,
    // which is why removing it is the correction and not merely an optimisation.
    //
    // The rule they now follow: **an invalidation comes from what changed, never from the fact that
    // a recomposition happened.** Each parameter that writes Filament state gets a `LaunchedEffect`
    // keyed on exactly that parameter (the pattern `renderQuality` already used since #1078), and
    // each asks for the frame its own write needs. Parameters that write nothing visible ask for
    // nothing, and are listed — with the reason — in the pull request's parameter table.
    //
    // The environment is the one exception to "a `LaunchedEffect` per parameter": it is a
    // `DisposableEffect`, because the scene has to let go of an environment before its owner
    // destroys it (#4330). `rememberEnvironment(key = …)` destroys the previous environment in the
    // same pass that hands this composable the next one; a `LaunchedEffect` only gave the scene
    // the new skybox a dispatch later, and Filament's `Scene.setSkybox` reads the skybox it
    // replaces — by then freed memory (SIGSEGV on a dark/light toggle). This effect is remembered
    // after the caller's, so its `onDispose` runs first: the scene is already empty-handed when
    // the old environment dies, and the swap completes before any frame can be drawn.
    DisposableEffect(scene, environment) {
        // Through the scene's probe registry: an active `ReflectionProbeNode` keeps the scene's
        // light, and this one comes back when the last probe lets go (#4928).
        scene.setEnvironmentLight(environment.indirectLight)
        scene.skybox = environment.skybox
        // The first frozen image anyone would have hit: a dark/light toggle that swaps the
        // environment while the scene is parked. The IBL and skybox are replaced in Filament and
        // nothing else reports it, so without this the old sky stays on screen until something
        // unrelated wakes the loop.
        frameRateGate.requestRender()
        onDispose {
            // Only what this effect put there: a `ReflectionProbeNode`, or the caller, may have
            // given the scene another light since.
            if (scene.skybox === environment.skybox) scene.skybox = null
            scene.releaseEnvironmentLight(environment.indirectLight)
        }
    }
    LaunchedEffect(view, scene) {
        view.scene = scene
        frameRateGate.requestRender()
    }
    DisposableEffect(view, cameraNode, collisionSystem) {
        view.camera = cameraNode.camera
        cameraNode.collisionSystem = collisionSystem
        cameraNode.setView(view)
        // A different camera is a different picture — and the swap happens without anyone moving
        // the new camera, so `onTransformChanged` never fires for it.
        frameRateGate.requestRender()
        onDispose { cameraNode.clipToContentPadding = false }
    }
    // The visible area, in the pixels of the surface. Keyed on the pixel values so an animated
    // padding writes the camera once per changed frame and an unrelated recomposition writes
    // nothing — `CameraNode.contentPadding` asks for the frame that shows it by itself. An
    // effect, not a coroutine: the write lands in the frame that composed the padding, and a
    // padding animated every frame launches nothing.
    val contentPaddingPx =
        contentPadding.toViewportPadding(LocalDensity.current, LocalLayoutDirection.current)
    val contentPaddingBinding = remember(cameraNode) {
        ContentPaddingBinding { cameraNode.contentPadding = it }
    }
    DisposableEffect(view, collisionSystem, contentPaddingBinding, contentPaddingPx, clipToContentPadding) {
        contentPaddingBinding.apply(contentPaddingPx)
        cameraNode.clipToContentPadding = clipToContentPadding
        frameRateGate.requestRender()
        onDispose { }
    }
    // A camera that leaves this view — swapped for another, or the view itself going away — gets
    // back the whole viewport: the padding belonged to this view's chrome, not to the camera.
    DisposableEffect(contentPaddingBinding) {
        onDispose { contentPaddingBinding.release() }
    }
    LaunchedEffect(view, isOpaque) {
        // Pair with `uiHelper.isOpaque` set in SceneRenderer.attachToSurfaceView/
        // TextureView (#1077). Without this, the fragment pipeline blends opaque
        // even when the swap chain is CONFIG_TRANSPARENT — nothing under the
        // SceneView shows through.
        view.blendMode = if (isOpaque) BlendMode.OPAQUE else BlendMode.TRANSLUCENT
        frameRateGate.requestRender()
    }
    val adaptive = rememberAdaptiveQuality(
        renderQuality, scene, view, stagedSeeThrough, frameRatePolicy, frameRateGate
    )
    // Keyed `LaunchedEffect` so the preset is reapplied ONLY when `renderQuality`
    // actually changes (#1078). The previous unkeyed `SideEffect` ran on every
    // recomposition and silently overwrote any post-Scene `view.colorGrading`,
    // `view.bloomOptions.strength`, etc. tweaks — breaking the contract documented
    // at `RenderQuality.kt`'s "Apply additional View tweaks AFTER calling this —
    // they will not be undone".
    LaunchedEffect(view, renderQuality, stagedSeeThrough) {
        // A scene its stage made see-through takes its silhouettes from multisampling: FXAA
        // reads the transparent black around the content, not the screen behind it.
        view.applyStagedRenderQuality(renderQuality, stagedSeeThrough = stagedSeeThrough)
        // MSAA, FXAA, bloom, dynamic resolution: the same scene renders differently from now on.
        frameRateGate.requestRender()
    }

    // Force a per-frame color-buffer clear so stale renderable pixels never survive
    // a scene change (#2400). Filament defaults to `Renderer.ClearOptions.clear =
    // false` and relies on the skybox to repaint the background every frame. A
    // SceneView whose environment has NO skybox (the model-viewer / gallery demos
    // use `createSkybox = false` so the model floats on the surface background) then
    // never clears the swap chain: when the rendered footprint SHRINKS — swapping a
    // large model for a smaller one in a single slot — the previously-rendered
    // pixels the new model does not cover are left on screen, so the old model
    // appears "stacked" behind the new one even though its renderable entities were
    // correctly removed from the Scene (verified on device: `Scene.getRenderableCount()`
    // drops to the new model's count, yet the old pixels linger). Clearing every
    // frame fixes it for both opaque (clear to opaque black) and translucent (clear
    // to transparent so the surface background shows through) views; when a skybox
    // IS present it simply overdraws the clear, so this is a no-op for skybox scenes.
    //
    // Keyed on (renderer, isOpaque) — the only inputs the clear depends on — so it
    // applies once per change instead of allocating a `ClearOptions` + issuing a JNI
    // `setClearOptions` on every recomposition (mirrors the `renderQuality` effect
    // above rather than the per-recomposition `view.*` SideEffect).
    LaunchedEffect(renderer, isOpaque) {
        renderer.clearOptions = Renderer.ClearOptions().apply {
            clear = true
            clearColor = doubleArrayOf(0.0, 0.0, 0.0, if (isOpaque) 1.0 else 0.0)
        }
    }

    // ── Camera node — registered so children (HUD nodes) are tracked by the scene manager ─────────
    //
    // The cameraNode entity itself has no renderable component so adding it to the Filament scene
    // is harmless. What matters is that nodeManager.addNode() wires onChildAdded → ::addNode so
    // any node parented to the camera (e.g. a compass arrow) is automatically added to the scene
    // and rendered in camera/HUD space via Filament's TransformManager hierarchy.
    //
    // DisposableEffect (NOT SideEffect) so the camera is removed from the Filament Scene
    // both on (a) key change and (b) composition disposal. See #1143 — same leak shape as
    // #1122 lights for the documented "share scene between views" use case.

    DisposableEffect(nodeManager, cameraNode) {
        nodeManager.addNode(cameraNode)
        frameRateGate.requestRender()
        onDispose {
            nodeManager.removeNode(cameraNode)
            frameRateGate.requestRender()
        }
    }

    // ── Main light node ───────────────────────────────────────────────────────────────────────────
    //
    // DisposableEffect (NOT SideEffect) so the light is removed from the Filament Scene
    // both on (a) key change and (b) composition disposal. Pre-#1122 used SideEffect which
    // only swapped on key change — a SceneView leaving composition cleanly would leak the
    // 2 lights into a shared `rememberScene(engine)`. See #1122.

    DisposableEffect(nodeManager, mainLightNode) {
        mainLightNode?.let { nodeManager.addNode(it) }
        // Adding or removing the sun relights every surface in the scene, and neither the node nor
        // Filament reports it — `addNode` moves no transform, so `onTransformChanged` never fires.
        frameRateGate.requestRender()
        onDispose {
            mainLightNode?.let { nodeManager.removeNode(it) }
            frameRateGate.requestRender()
        }
    }

    // ── Fill light node ───────────────────────────────────────────────────────────────────────────

    DisposableEffect(nodeManager, fillLightNode) {
        fillLightNode?.let { nodeManager.addNode(it) }
        frameRateGate.requestRender()
        onDispose {
            fillLightNode?.let { nodeManager.removeNode(it) }
            frameRateGate.requestRender()
        }
    }

    // ── Auto-center content (#1026 — port of the iOS library-level autoCenterContent) ────────────
    //
    // Intermediate content-root node. When `autoCenterContent` is on, every DSL `content` node is
    // parented to it instead of being added to the Filament scene directly — the `nodeManager`
    // propagates the children automatically via its `onChildAdded` hook. Translating this single
    // node once recentres the whole scene without touching lights / camera (those are separate
    // `SceneView` parameters, never DSL children, so they stay put — exactly like iOS keeping
    // lights on `entities.root` rather than `contentRoot`). When `autoCenterContent` is off the
    // content root is unused and nodes register directly, preserving pre-#1051 behaviour.

    val contentRoot = remember(engine) { Node(engine) }.releaseOnExit { root ->
        // The 2.x childNodes list can leave caller-owned nodes parented here.
        root.clearChildNodes()
        root.destroy()
    }
    val autoCenterState = remember { SceneAutoCenterState() }

    // ── Auto-fit camera framing (#1439 — drives the autoFitContent parameter) ────────────────────
    //
    // One-shot-per-content auto-fit: each frame the content's union bounds materially change the
    // camera is moved so the content fills the viewport, then the pass latches once that union has
    // settled (diagonal-stability gate — #1596). When `autoCenterContent` is on, framing measures
    // the single `contentRoot` subtree; when it is off the DSL nodes register directly so framing
    // unions every registered child node instead.
    val autoFitState = remember { SceneAutoFitState() }

    DisposableEffect(nodeManager, autoCenterContent, contentRoot) {
        if (autoCenterContent) {
            nodeManager.addNode(contentRoot)
        }
        // Turning centring on or off re-parents the whole content subtree and re-arms the framing
        // pass; either way the content is about to be somewhere else than it is on screen.
        autoCenterState.reset()
        frameRateGate.requestRender()
        onDispose {
            if (autoCenterContent) {
                nodeManager.removeNode(contentRoot)
            }
        }
    }

    // Enabling auto-fit at runtime has to wake the loop too: the fit pass only runs from inside a
    // presented frame, so a parked scene would keep the old framing until something else woke it.
    // A stage that takes the camera, or gives it back, changes the lens: the old fit is not one.
    LaunchedEffect(
        autoFitContent, framingPadding, fitMode, animationEnvelope, stageState.plan.framing
    ) {
        autoFitState.reset()
        frameRateGate.requestRender()
    }

    // ── DSL nodes → Filament scene sync ──────────────────────────────────────────────────────────

    val childNodesRef = remember { AtomicReference(emptyList<Node>()) }
    // Which of those nodes can ask for a frame, kept so the loop below does not re-walk the whole
    // tree every tick to find out (#3724). Fed the same list, at the same moment, as
    // `childNodesRef`; it survives a restart of the effect below and lets go of the nodes on exit.
    val frameActivity = remember { SceneFrameActivity() }
    DisposableEffect(frameActivity) { onDispose { frameActivity.clear() } }
    // Hands each frame to the nodes that have per-frame work, instead of walking the tree (#4451).
    val frameDispatch = remember { SceneFrameDispatch() }
    DisposableEffect(frameDispatch) { onDispose { frameDispatch.clear() } }

    LaunchedEffect(nodeManager, autoCenterContent, contentRoot) {
        var prevNodes = emptyList<Node>()
        snapshotFlow { scopeChildNodes.toList() }.collect { newNodes ->
            if (autoCenterContent) {
                // Parent / unparent under the content root — `nodeManager` follows via onChildAdded.
                (prevNodes - newNodes.toSet()).forEach { node ->
                    if (node.parent == contentRoot) node.parent = null
                }
                val removedAny = newNodes.toSet().let { kept -> prevNodes.any { it !in kept } }
                (newNodes - prevNodes.toSet()).forEach { node -> node.parent = contentRoot }
                // Content changed — re-arm centering / framing so a replaced (possibly smaller)
                // scene re-frames. A growing union already re-frames via the diagonal gate.
                // Nodes only ADDED to a scene already on screen keep that content: the
                // re-centre it causes glides instead of jumping the model the user is looking
                // at. Anything removed is a replacement, and a replacement snaps.
                if (!removedAny && prevNodes.isNotEmpty()) {
                    autoCenterState.resetKeepingContent()
                } else {
                    autoCenterState.reset()
                }
                autoFitState.reset()
            } else {
                (prevNodes - newNodes.toSet()).forEach { nodeManager.removeNode(it) }
                (newNodes - prevNodes.toSet()).forEach { nodeManager.addNode(it) }
                // Content changed — re-arm framing so a replaced scene re-frames.
                autoFitState.reset()
            }
            prevNodes = newNodes
            childNodesRef.set(newNodes)
            frameActivity.setRoots(newNodes)
            // A node was attached to (or detached from) the live scene — invalidate the same way
            // a surface resize does (#3560). Under [FrameRatePolicy.OnDemand] the frame loop below
            // parks on `shouldRender`, and only the gate can wake it. Before #3560 only
            // `onSurfaceResized`/`onSurfaceReady` did, so a node added to a parked scene loaded
            // and reported bounds but was never drawn until an unrelated resize (even 1px)
            // incidentally woke the loop — recomposition alone never reached `withFrameNanos`.
            frameRateGate.requestRender()
        }
    }

    // ── Lifecycle-aware rendering ─────────────────────────────────────────────────────────────────

    val currentCameraPath = rememberUpdatedState(cameraPath)
    CameraPathEffect(frameRateGate, cameraPath)

    // A StateFlow, not an AtomicBoolean: the render loop suspends on it while paused rather than
    // polling it (#5330), and reading `.value` never recomposes the call.
    val isResumed = remember {
        MutableStateFlow(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycle) {
        val observer = object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                currentCameraPath.value?.resetFrameClock()
                isResumed.value = true
                // Coming back to the foreground is a push invalidation, and it has to be written
                // here: `isResumed` is a plain StateFlow, deliberately not Compose state — the
                // loop parks on it, and it must not recompose the whole call on every flip.
                // So nothing about the resume reaches the gate on its own. The blanket
                // `SideEffect` used to cover this by accident (the activity usually recomposes on
                // resume) and the surface usually gets re-created on top, which is why it never
                // showed; on the paths where neither happens — a dialog dismissed over a still
                // -attached surface — the scene stayed parked on a stale frame.
                frameRateGate.requestRender()
            }
            override fun onPause(owner: LifecycleOwner) {
                isResumed.value = false
                // A paused scene is not on screen: no model waits for its shader programs (#3717).
                frameRateGate.restartPresenting()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
        }
    }

    // ── Gesture detection ────────────────────────────────────────────────────────────────────────

    val lastFrameTimeNanosRef = remember { AtomicLong(0L) }
    // Timestamp of the last frame that actually reached the surface — the phase reference for
    // [FrameRatePolicy.maxFps]. `0L` means "none yet". Distinct from `lastFrameTimeNanosRef`,
    // which tracks every *tick* and feeds the manipulator's delta.
    val lastPresentNanosRef = remember { AtomicLong(0L) }
    // Glides a runtime manipulator swap from the pose on screen instead of cutting to the new
    // manipulator's pose (see [CameraSwapContinuity]). Frame-thread confined.
    val cameraSwapContinuity = stageState.swapContinuity
    val gestureDetector = remember(context) { GestureDetector(context = context, listener = null) }
    val cameraGestureDetectorRef = remember { AtomicReference<CameraGestureDetector?>(null) }

    // Last surface size pushed to the manipulator, packed as (width.toLong() shl 32) or height.
    // `0L` means "not sized yet". A manipulator's pan math is only correct once it has the real
    // viewport (Filament's ORBIT pan divides screen pixels by the viewport: a stale 1×1 viewport
    // explodes the pan delta by ~3 orders of magnitude, throwing the model off-screen on the
    // slightest two-finger drag — #2514). The surface is sized once, but the manipulator can be
    // swapped at runtime (e.g. the demo Explore viewer rebuilds it on auto-fit after the model
    // loads). `onSurfaceResized` won't re-fire for a same-size surface, so a freshly-swapped
    // manipulator would never receive a `setViewport`. We cache the last size here and re-apply
    // it whenever the manipulator instance changes.
    val lastViewportRef = remember { AtomicLong(CameraViewportSeed.UNSET) }
    // The manipulator instance the cached viewport was last applied to. Used to re-seed only when
    // the manipulator actually changes, so the per-recomposition SideEffect doesn't make a
    // redundant JNI setViewport call every frame.
    val seededManipulatorRef = remember { AtomicReference<CameraGestureDetector.CameraManipulator?>(null) }
    fun sizeManipulator() {
        val manipulator = stageState.manipulatorOr(callerManipulator)
        val size = view.viewport.let { CameraViewportSeed.packViewport(it.width, it.height) }
        if (lastViewportRef.getAndSet(size) == size && seededManipulatorRef.get() === manipulator) return
        seededManipulatorRef.set(manipulator.takeIf { CameraViewportSeed.seed(it, size) })
    }

    // True between ACTION_DOWN and ACTION_UP/ACTION_CANCEL. A *pull* source for the frame gate
    // (see [isSceneFrameActive]): a finger held still on the screen sends no MotionEvent at all,
    // so the per-event `requestRender()` below would let the scene settle under a motionless
    // finger and then have to wake on the next move — visible as a hitch at the start of a drag.
    val gestureInFlightRef = remember { AtomicBoolean(false) }

    // The camera of the last composition, for the frame loop.
    val activeCameraRef = remember { AtomicReference(cameraNode) }
    // Who moves it: a camera path, the app or an orbit of the stage.
    val driverRef = remember { AtomicReference<Any?>(null) }
    // The one place where the scene goes from a camera or an orbit to another: before the next
    // touch and the next frame. Read from the stage again, which has just let go of the old camera.
    SideEffect {
        val manipulator = stageState.manipulatorOr(callerManipulator)
        if (activeCameraRef.getAndSet(cameraNode) !== cameraNode) {
            // Another camera starts as the first one did: fitted if the scene is, and at the pose
            // of its manipulator, without a glide between the two.
            autoFitState.reset()
            cameraSwapContinuity.cutTo(manipulator)
        }
        // On one camera, the app's manipulator can be the same orbit wrapped anew at every
        // recomposition, and a gesture goes on. An orbit of the stage always is another one.
        val driver = cameraPath ?: if (manipulator === callerManipulator) cameraNode else manipulator
        val handsOver = driverRef.getAndSet(driver) !== driver
        cameraGestureDetectorRef.get()?.also {
            if (handsOver) it.handOver(manipulator) else it.cameraManipulator = manipulator
            it.viewportCoordinates = { ClippedViewports.get(view) }
        }
        sizeManipulator()
        cameraNode.onViewportChanged = ::sizeManipulator
        gestureDetector.listener = onGestureListener
        gestureDetector.collisionSystem = collisionSystem
    }
    if (onTap != null) {
        SceneTapEffect(gestureDetector, lifecycle) { down, hit ->
            onTap(SceneTap(down.x, down.y, hit?.node, hit?.getWorldPosition()))
        }
    }
    DisposableEffect(cameraNode) {
        onDispose { cameraNode.onViewportChanged = null }
    }

    // A manipulator swapped at runtime (the Explore viewer rebuilds one after the model loads)
    // holds its own camera transform, and the loop only reads it from inside a frame — so a parked
    // scene would keep the old framing until a touch woke it. Keyed on the instance, not folded
    // into the `SideEffect` above: that block runs on every recomposition by design (it rewires
    // callbacks that are re-created each time), and asking for a frame from inside it would be the
    // removed blanket `SideEffect` under another name.
    LaunchedEffect(cameraManipulator) {
        // A manipulator suspends auto-fit. Drop its node references without re-arming the gate.
        // The staged orbit is the exception: it comes from a framing, it does not replace one.
        if (cameraManipulator != null && !stageState.plan.framing) {
            autoFitState.playbackTracker.clear()
        }
        frameRateGate.requestRender()
    }

    // Both surface listeners outlive changes to the collision system and the app's callback.
    val currentCollisionSystem = rememberUpdatedState(collisionSystem)
    val currentOnTouchEvent = rememberUpdatedState(onTouchEvent)
    val dispatchTouch = remember(gestureDetector) {
        SceneTouchDispatcher(
            gestureDetector,
            hitTest = { event -> currentCollisionSystem.value.hitTest(event).firstOrNull { it.node.isTouchable } },
            onTouchEvent = { event, hit -> currentOnTouchEvent.value?.invoke(event, hit) == true },
            camera = cameraGestureDetectorRef::get,
        )
    }
    val touchDispatcher: (MotionEvent) -> Unit = { event ->
        if (event.actionMasked == MotionEvent.ACTION_DOWN && stageState.plan.framing) {
            stageState.onTouch()
        }
        dispatchTouch(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> gestureInFlightRef.set(true)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> gestureInFlightRef.set(false)
        }
        // Every touch event invalidates, whatever it turned out to hit: the camera detector may
        // have started a fling, a node may have moved, a listener may have changed a material.
        // This is the cheapest possible over-approximation and it is the right one — a touch the
        // user made is never a frame worth saving.
        frameRateGate.requestRender()
    }

    // ── SceneRenderer — encapsulates surface lifecycle + swap chain + frame pipeline ─────────────

    @Suppress("DEPRECATION")
    val display = remember(context) {
        (context.getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay
    }

    val sceneRenderer = remember(engine, view, renderer) {
        SceneRenderer(engine, view, renderer)
    }

    // `frameRateGate` (the render-on-demand gate) is declared at the top of this function, above
    // everything that writes Filament state — see its doc comment there (#3108, #3560).

    // A mirrorer is a *pull* source (`isMirroring` in [isSceneFrameActive]), and a pull source is
    // only read from inside a frame. Attaching one to a parked scene therefore has to wake it once,
    // or the recording starts on a scene that is not drawing and never will.
    LaunchedEffect(surfaceMirrorer) { frameRateGate.requestRender() }

    // Wire resize and surface callbacks.
    SideEffect {
        sceneRenderer.viewportCamera = cameraNode
        sceneRenderer.surfaceMirrorer = surfaceMirrorer
        sceneRenderer.disallowParentIntercept = disallowParentIntercept
        sceneRenderer.onSurfaceResized = { _, _ ->
            sizeManipulator()
            cameraNode.updateProjection()
            // The viewport just changed: whatever was on screen is the wrong size, and a parked
            // loop would keep it. Both callbacks run on the main thread (UiHelper), so writing
            // snapshot state here is safe and wakes the park through the normal apply path.
            frameRateGate.requestRender()
        }
        sceneRenderer.onSurfaceReady = { viewHeight ->
            frameRateGate.requestRender()
            if (cameraGestureDetectorRef.get() == null) {
                cameraGestureDetectorRef.set(
                    CameraGestureDetector(
                        viewHeight = viewHeight,
                        cameraManipulator = cameraManipulator
                    ).apply {
                        viewportCoordinates = { ClippedViewports.get(view) }
                        // The same slop `gestureDetector` uses to tell a tap from a scroll, so a
                        // tap never starts an orbit that cancels its own double-tap zoom (#3641).
                        orbitTouchSlop =
                            ViewConfiguration.get(context).scaledTouchSlop.toFloat()
                    }
                )
            }
        }
        sceneRenderer.onSurfaceDestroyed = {
            currentCameraPath.value?.resetFrameClock()
            cameraGestureDetectorRef.set(null)
        }
    }

    DisposableEffect(sceneRenderer) {
        onDispose { sceneRenderer.destroy() }
    }

    // ── Render loop ───────────────────────────────────────────────────────────────────────────────

    // Keep the caller's onFrame lambda live across recompositions. LaunchedEffect captures its
    // body at launch time and never re-runs while (engine, renderer, view, scene) are stable, so
    // reading `onFrame` directly would pin the lambda from the very first composition — any caller
    // that reads Compose state inside it would see only the initial state. rememberUpdatedState solves this by
    // reading the ref inside the loop.
    val currentOnFrame = rememberUpdatedState(onFrame)
    val currentOnAnimationFrame = rememberUpdatedState(onAnimationFrame)
    AnimationFrameInvalidationEffect(frameRateGate, onAnimationFrame != null)
    // The frame loop captures `cameraManipulator` in its lambda. Without
    // [rememberUpdatedState] the closure freezes on the manipulator that was active
    // at LaunchedEffect launch time, so callers that swap manipulators at runtime
    // (e.g. AnimationDemo's scripted → Free hand-off, or any custom mode picker)
    // see grabBegin/grabUpdate land on the new manipulator via the gesture detector
    // SideEffect above, but `getTransform()` keeps reading the old one and the camera
    // never moves. Reading through a state ref here makes the frame loop pick up
    // every recomposition without restarting.
    // The caller's, not the stage's: the loop asks the stage for its own, which can have changed
    // since the last recomposition.
    val currentCameraManipulator = rememberUpdatedState(callerManipulator)
    // Read through a state ref so swapping `frameRatePolicy` at runtime is picked up by the
    // frame loop without restarting it.
    val currentFrameRatePolicy = rememberUpdatedState(frameRatePolicy)
    // Read through a state ref so toggling `autoCenterContent` at runtime is picked up by the
    // frame loop without restarting it (the loop's LaunchedEffect is keyed on engine/renderer/
    // view/scene only).
    val currentAutoCenterContent = rememberUpdatedState(autoCenterContent)
    // Same for `autoFitContent` — the auto-fit pass is read through this ref so toggling the
    // parameter at runtime is picked up by the frame loop without restarting it.
    val currentAutoFitContent = rememberUpdatedState(autoFitContent)
    // And `framingPadding` — a per-scene change re-arms the pass so the new air is applied
    // instead of staying latched on the previous framing.
    val currentFramingPadding = rememberUpdatedState(framingPadding)
    val currentFitMode = rememberUpdatedState(fitMode)
    val currentAnimationEnvelope = rememberUpdatedState(animationEnvelope)
    // The `reset()` and wake-up for these framing inputs live in one keyed effect next to the
    // auto-fit state above.

    // Wake on a continuous policy, an invalidation, or an animation driver being installed.
    // The observer is deliberately absent: watching frames must not prevent parking.
    //
    // Only the gate's *dirty* flag is snapshot state; its settle debt is a plain counter, read
    // directly at the park site below. That split is deliberate. The debt is written once per
    // frame from inside the loop, so making it observable would apply a snapshot 60 times a second
    // on every rendering scene — the exact per-frame cost this whole change exists to remove —
    // and it would buy nothing, because the loop is by definition awake while it owes frames.
    // Wake-ups also observe pending destroys: even a quiet scene must finish the queue's grace
    // frames before parking (#4436).
    val destroyQueue = remember(engine) { EngineDestroyQueue.of(engine) }
    val shouldRender = remember(
        currentFrameRatePolicy, frameRateGate, currentOnAnimationFrame, currentCameraPath, destroyQueue
    ) {
        derivedStateOf {
            isSceneRenderingEnabled(
                policy = currentFrameRatePolicy.value,
                isDirty = frameRateGate.isDirty,
                hasAnimationFrame = currentOnAnimationFrame.value != null ||
                    currentCameraPath.value?.needsFrames == true
            ) || destroyQueue.hasPending
        }
    }

    LaunchedEffect(engine, renderer, view, scene, adaptive) {
        while (true) {
            when {
                // Not resumed — withdraw the cadence vote, then park until the lifecycle observer
                // above flips the flag back. A paused view that is still attached never reaches
                // `onDetachedFromSurface`, so without the withdrawal its last vote — the display
                // maximum, if it paused while something was moving — would stay standing for as
                // long as the app is in the background. Park, don't poll: this used to be a
                // `delay(100)` loop, which woke the main thread 10x/s for the whole time the app
                // sat in the background (#5330). The loop re-enters from the top on resume.
                !isResumed.value -> {
                    sceneRenderer.setFrameRateVote(0f)
                    awaitLifecycleResumed(isResumed)
                }

                // Rendering paused and the surface is not owed a frame — park, don't poll. A
                // `delay(16)` spin would stop the GPU work and still wake the CPU ~60x/s on a
                // scene that is idle by definition: on the Samsung foldables in #3108 that wake-up
                // is a measurable share of the drain this parameter exists to remove, and it
                // survives even with the GPU work gone. Suspending on the snapshot instead lets
                // the thread idle until a recomposition flips the flag back — or until a new
                // surface arrives and sets the debt. Both gates re-enter the loop from the top, so
                // a park that lasts minutes still re-reads the lifecycle before the next frame.
                !shouldRender.value && frameRateGate.isSettled -> {
                    // Don't hand the first frame after a long park a delta covering the whole
                    // park: `manipulator.update()` reads this as elapsed time. Zero means "no
                    // previous frame", which is what a resumed loop actually has, and
                    // [frameDeltaSeconds] turns it into one nominal frame — not into the time
                    // since zero, which is what `intervalSeconds(null)` used to hand it.
                    lastFrameTimeNanosRef.set(0L)
                    awaitRenderingEnabled(shouldRender)
                }

                else -> withFrameNanos { frameTimeNanos ->
                    val policy = currentFrameRatePolicy.value
                    var cameraMoved = false
                    var cameraPending = false
                    @Suppress("NAME_SHADOWING")
                    val cameraNode = activeCameraRef.get()
                    val presented = sceneRenderer.renderFrame(
                        frameTimeNanos,
                        // Evaluated *after* the update block below has run, so every pull source
                        // reports post-tick state: an animation that ended on this very tick is
                        // already inactive, and the settle tail starts from here rather than one
                        // frame late. Gates the GPU submit only — `renderFrame` still drains the
                        // engine destroy queue when it returns false, and the update block above
                        // it always runs, so loads, node ticks and the manipulator keep advancing
                        // whether or not the frame reaches the screen.
                        shouldPresent = {
                            val touching = gestureInFlightRef.get()
                            val loading = modelLoader.isLoading
                            val active = isSceneFrameActive(
                                gestureInFlight = touching,
                                cameraMoved = cameraMoved,
                                // A node edit coasting after release moves the scene with no
                                // finger down and, in a scene with no manipulator, no camera.
                                cameraPending = cameraPending || gestureDetector.isCoasting,
                                hasActiveNode = frameActivity.hasActiveNode,
                                // Not `progress < 1f`: Filament reports 0 for a loader that was
                                // never asked for an async load, which read as "loading" for the
                                // lifetime of every procedural scene. See [isAsyncLoadPending].
                                isLoading = loading,
                                isMirroring = surfaceMirrorer?.mirroredSurfaces?.isNotEmpty() == true,
                                hasAnimationFrame = currentOnAnimationFrame.value != null ||
                                    currentCameraPath.value?.needsFrames == true,
                                // Exactly the condition of the work this guard waits for — the
                                // same `if`s the update block above runs the passes under. See
                                // [isFramingPending] for the two ways a looser guard held every
                                // default scene at full cadence with no visible symptom.
                                framingPending = isFramingPending(
                                    autoCenterContent = currentAutoCenterContent.value,
                                    autoCenterPending = autoCenterState.isFramingPending,
                                    autoFitContent = currentAutoFitContent.value,
                                    hasCameraManipulator = currentCameraManipulator.value != null,
                                    autoFitPending = autoFitState.isFramingPending,
                                    stageWantsFraming = stageState.wantsFraming
                                        .takeIf { stageState.plan.framing }
                                )
                            )
                            // The vote is a hint to the display, not a gate on this frame: it asks
                            // the panel for the cadence the next few frames will want. Recomputed
                            // every frame but only pushed across JNI on a change — see
                            // [SceneRenderer.setFrameRateVote].
                            sceneRenderer.setFrameRateVote(
                                frameRateVote(policy, active, sceneRenderer.maxRefreshRate)
                            )
                            // Both questions of [FrameRatePolicy] — the mode and the optional cap —
                            // in the order that keeps them independent. See [shouldPresentFrame].
                            val period = vsyncPeriodNanos(sceneRenderer.refreshRate)
                            val present = shouldPresentFrame(
                                policy = policy,
                                frameTimeNanos = frameTimeNanos,
                                lastPresentNanos = lastPresentNanosRef.get(),
                                // The panel's *current* mode, not a constant and not its
                                // ceiling: the cap can only be met on whole vsyncs, and on a
                                // VRR panel which vsyncs those are changes under us.
                                vsyncPeriodNanos = period
                            ) { frameRateGate.shouldRender(active, frameTimeNanos) }
                            // The stage can be baking a shadow, a path playing or an orbit waiting
                            // to resume. Only a touch tells us how this scene drags.
                            if (present) adaptive?.beforeFrame(touching, loading, frameRateGate.hasPresented, period)
                            present
                        }
                    ) {
                        // Advance before the app animates actors at the same playhead. Write the
                        // world pose after node updates, when a camera parent has finished moving.
                        val player = currentCameraPath.value
                        val pathPose = player?.sceneFrame(frameTimeNanos)
                        currentOnAnimationFrame.value?.invoke(frameTimeNanos)
                        // Before any node's onFrame: the animator commits this frame then find the
                        // TransformManager already sorted and reindex nothing (Engine.kt).
                        engine.sortTransformsIfUnsorted()
                        modelLoader.updateLoad()
                        frameDispatch.dispatch(childNodesRef.get(), frameTimeNanos)

                        // One time step for everything this loop advances itself: capped, so a
                        // stall does not spend an ease in one frame, and nominal after a park —
                        // `intervalSeconds(null)` measured from time zero and handed the
                        // manipulator the whole device uptime. See [frameDeltaSeconds].
                        val frameDelta = frameDeltaSeconds(
                            frameTimeNanos,
                            lastFrameTimeNanosRef.get().takeIf { it != 0L }
                        ).toFloat()

                        // A node drag / twist / pinch still coasting after release takes its step
                        // here, with the same capped time step as the camera.
                        gestureDetector.advanceInertia(frameDelta)

                        // Library-level auto-center (#1026). No-op once the content union has settled
                        // and the gate latched, and skipped while the content bounds are still empty
                        // (async model loads not finished). Runs here so it sees post-`updateLoad`
                        // geometry, on the main render thread — Filament transform / renderable reads
                        // require it. The diagonal-stability gate (#1596) re-runs the pass when an
                        // async model grows the union, so deferred models still re-centre.
                        if (currentAutoCenterContent.value) {
                            // A re-centre of content already on screen glides (a second model
                            // joined the scene); a first centring or a replacement snaps.
                            autoCenterState.advanceGlide(contentRoot, frameDelta)
                            autoCenterState.maybeCenter(contentRoot)
                        }

                        // Library-level auto-fit camera framing (#1439). Drives the `autoFitContent`
                        // parameter: moves the camera so the content fills the viewport. Only applied
                        // when there is NO camera manipulator — an active orbit manipulator owns the
                        // camera transform every frame (it is overwritten just below from
                        // `manipulator.getTransform()`), so a static auto-fit reposition cannot
                        // coexist with it without manipulator re-seeding. With no manipulator, this is
                        // the canonical model-viewer one-shot framing. Runs after auto-center so it
                        // frames the already-centred content; the diagonal-stability gate re-frames
                        // when a deferred async model grows the union (#1596).
                        // Not while a re-centre glide is moving the content: the fit gate latches
                        // on a stable diagonal within two frames and would frame a mid-glide pose.
                        val centreGliding =
                            currentAutoCenterContent.value && autoCenterState.isGliding
                        if (stageState.plan.framing) {
                            // An explicit return can come from the second DOWN of a double tap, and
                            // another camera under a finger that rests on the screen.
                            if (!centreGliding && (!gestureInFlightRef.get() ||
                                    stageState.recenterPending || stageState.attached)
                            ) {
                                val viewport = view.viewport
                                stageState.frame(
                                    fitState = autoFitState,
                                    cameraNode = cameraNode,
                                    contentRoots = if (currentAutoCenterContent.value) {
                                        listOf(contentRoot)
                                    } else {
                                        childNodesRef.get()
                                    },
                                    autoCentered = currentAutoCenterContent.value,
                                    framingPadding = currentFramingPadding.value,
                                    fitMode = currentFitMode.value,
                                    animationEnvelope = currentAnimationEnvelope.value,
                                    viewportWidth = viewport.width,
                                    viewportHeight = viewport.height,
                                )
                            }
                        } else if (currentAutoFitContent.value &&
                            currentCameraManipulator.value == null && !centreGliding
                        ) {
                            if (currentAutoCenterContent.value) {
                                autoFitState.maybeFitAutoCentered(
                                    cameraNode, contentRoot, padding = currentFramingPadding.value,
                                    fitMode = currentFitMode.value,
                                    animationEnvelope = currentAnimationEnvelope.value
                                )
                            } else {
                                autoFitState.maybeFit(
                                    cameraNode, childNodesRef.get(),
                                    padding = currentFramingPadding.value,
                                    fitMode = currentFitMode.value,
                                    animationEnvelope = currentAnimationEnvelope.value
                                )
                            }
                        }

                        // The shadow goes where the content is this frame, framed or not.
                        stageState.followGround(
                            if (currentAutoCenterContent.value) {
                                // Each object under the centring node has a shadow of its own.
                                contentRoot.childNodes
                            } else {
                                childNodesRef.get()
                            }
                        )

                        // Read from the stage, not from the last recomposition: the orbit it
                        // has just homed on the framing drives this very frame.
                        val manipulatorNow =
                            stageState.manipulatorOr(currentCameraManipulator.value)
                        if (manipulatorNow == null) cameraSwapContinuity.cutTo(player)
                        if (player != null && pathPose != null) {
                            val world = pathPose.transform()
                            val local = cameraNode.parent?.getLocalTransform(world) ?: world
                            cameraMoved = local != cameraNode.transform
                            if (cameraMoved) cameraNode.moveFor(player, local)
                        }
                        manipulatorNow?.let { manipulator ->
                            stageState.resumeOrbit(cameraNode, manipulator)
                            manipulator.update(frameDelta)
                            // A manipulator swapped in at runtime glides from the pose on screen
                            // onto its own live pose instead of cutting to it.
                            // Same instance as last frame and no glide in flight → the live pose.
                            val transform = cameraSwapContinuity.resolve(
                                manipulator = manipulator,
                                livePose = manipulator.getTransform(),
                                deltaSeconds = frameDelta,
                                canBlend = lastPresentNanosRef.get() != 0L,
                                shownPose = { cameraNode.worldTransform }
                            )
                            // A manipulator gives a pose in the world. A camera under another node, as
                            // those of a glTF model are, is written in the frame of that node.
                            val localTransform =
                                cameraNode.parent?.getLocalTransform(transform) ?: transform
                            // A fling sends no MotionEvent while it decelerates, and Filament's
                            // manipulator exposes no "is still moving". Comparing the transform it
                            // produces against the previous frame's is the only signal there is —
                            // and it is exact: the fling ends precisely when the camera stops
                            // moving. `cameraNode.transform` also invalidates the gate through
                            // `Node.onTransformChanged`, but that fires one frame *after* the
                            // motion it reports, so the settle tail is what keeps the last frame
                            // of a fling on screen rather than a frame behind.
                            cameraMoved = localTransform != cameraNode.transform
                            // The manipulator's own answer for what motion cannot show: an ease in
                            // flight, or a turntable counting down to take the camera back three
                            // seconds after the last gesture. That countdown advances from
                            // `update()` — which only runs while the loop runs — so without this
                            // the scene would settle at ~0.5 s, park, and the automatic orbit
                            // would never resume.
                            cameraPending = manipulator.isFrameActive ||
                                cameraSwapContinuity.isBlending
                            // Write only on a real change. `Node.transform`'s setter is itself a
                            // *push* invalidation source (`onTransformChanged` → `requestRender`),
                            // so re-writing an identical matrix every tick re-dirties the gate
                            // from inside the render loop: the gate re-arms its whole settle
                            // budget on the next tick, which writes again, forever. No scene
                            // holding a camera manipulator — i.e. the default scene — could
                            // settle, and render-on-demand degraded to render-always everywhere
                            // while every unit test still passed, because the loop that closes
                            // the cycle is the one thing they cannot run. Measured on
                            // emulator-5554 before this line: 1201 frames presented over 20.02 s
                            // of a scene nobody touched, on a screen whose turntable was paused
                            // (`dumpsys SurfaceFlinger --latency` on the Filament BLAST layer).
                            // Skipping the write also spares a `setTransform` JNI call and three
                            // decompositions per frame on a camera that is standing still.
                            if (cameraMoved) {
                                cameraNode.moveFor(manipulator, localTransform)
                            }
                        }
                    }

                    // `onFrame` fires only for a frame that actually reached the surface (#3444).
                    // Everything above runs on every tick — `updateLoad`, the node ticks, the
                    // framing passes and the manipulator must keep advancing or a stalled surface
                    // would never recover — but the CALLER's callback means "a frame was
                    // rendered", and `Renderer.beginFrame` refuses frames while the GPU is behind.
                    // On emulator-5554 the Materials demo presents 4 frames in its first 6.3 s
                    // (Filament warming the ToyCar's clearcoat / sheen / transmission variants)
                    // and then runs at 60 fps; firing `onFrame` on the refused attempts told the
                    // demo scaffold the scene was up while the surface was still black, so it
                    // dropped its loading cover and every capture in that window — the Maestro
                    // screenshot included — recorded a blank viewport.
                    if (presented) {
                        currentOnFrame.value?.let { frameRateGate.observe(it, frameTimeNanos) }
                    }

                    // Pay down the settle debt only if a frame was really presented. `renderFrame`
                    // returns early when no swap chain is ready, and `Renderer.beginFrame` can
                    // refuse a frame for pacing — settling on the *attempt* would park with a
                    // blank surface, which is the bug this guards (#3109).
                    if (presented) {
                        frameRateGate.didRender(frameTimeNanos)
                        adaptive?.presented(frameTimeNanos)
                        lastPresentNanosRef.set(frameTimeNanos)
                    }

                    lastFrameTimeNanosRef.set(frameTimeNanos)
                }
            }
        }
    }

    // ── Surface view ──────────────────────────────────────────────────────────────────────────────

    // Keep the content and any Compose overlays in the surface's bounds, including when
    // the caller places this view in a Row or sizes it with a modifier.
    Box(modifier) {
        when (surfaceType) {
            // Up to Android 11, a SurfaceView opens its hole in the window by clearing the whole
            // canvas, and Compose does not clip an AndroidView: without this clip, all that the app
            // drew before the scene is erased. It comes last, so the caller's modifier still draws
            // outside the bounds.
            SurfaceType.Surface -> AndroidView(
                modifier = Modifier.fillMaxSize().clipToBounds(),
                factory = { ctx ->
                    SurfaceView(ctx).also { sv ->
                        sceneRenderer.attachToSurfaceView(sv, isOpaque, ctx, display, touchDispatcher)
                    }
                },
                update = {}
            )

            SurfaceType.TextureSurface -> AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    TextureView(ctx).also { tv ->
                        sceneRenderer.attachToTextureView(tv, isOpaque, ctx, display, touchDispatcher)
                    }
                },
                update = {}
            )
        }

        // ── DSL content ───────────────────────────────────────────────────────────────────────────────

        ProvideViewNodeHost(viewNodeWindowManager, lifecycle, cameraNode) {
            if (content == null) return@ProvideViewNodeHost
            val scope = remember(engine, modelLoader, materialLoader, environmentLoader, nodeManager) {
                SceneScope(
                    engine = engine,
                    modelLoader = modelLoader,
                    materialLoader = materialLoader,
                    environmentLoader = environmentLoader,
                    _nodes = scopeChildNodes,
                    nodeRemover = nodeManager::removeNode
                )
            }
            Box(Modifier.matchParentSize()) {
                ProvideSceneStats(frameRateGate, frameActivity) {
                    sceneRenderer.ProvideSceneAudio(cameraNode, lifecycle) {
                        sceneRenderer.ProvideHotspots { scope.content() }
                    }
                }
            }
        }
    }
}

// ── Async resource helpers ────────────────────────────────────────────────────────────────────────

/**
 * Asynchronously loads a GLB, glTF, STL, OBJ, PLY or 3MF [ModelInstance] from [assetFileLocation].
 * Gaussian splats (`.ply`, `.spz`, `.splat`) load with [rememberSplatCloud].
 *
 * Keep this call and the scene in place when the user picks a different file. The same
 * [ModelInstance] stays on screen while the replacement loads and if it fails (logged).
 * Use [rememberModelLoadState] for progress and errors on a single request.
 *
 * ```kotlin
 * SceneView {
 *     rememberModelInstance(modelLoader, selectedPath)?.let { instance ->
 *         ModelNode(modelInstance = instance, scaleToUnits = 0.5f)
 *     }
 * }
 * ```
 *
 * This call owns the model. A switch briefly holds both models' buffers, materials and
 * textures. The old model is released after the swap, a superseded load is canceled, and
 * leaving composition or changing loaders releases everything this call owns. Each load
 * creates a separate model, even for the same path. Never keep a replaced instance.
 *
 * @param modelLoader       The [ModelLoader] to use.
 * @param assetFileLocation Path to the model file relative to the `assets` folder. A location
 *                          with a scheme (`https://…`, `file://…`, `content://…`) is loaded
 *                          from there instead, exactly as the `fileLocation` overload does.
 * @return The last successful load, or `null` until the first success.
 */
@Composable
fun rememberModelInstance(
    modelLoader: ModelLoader,
    assetFileLocation: String
): ModelInstance? = rememberModelInstance(modelLoader, assetFileLocation, unit = null)

/**
 * Creates and remembers a [ModelInstance] loaded from any file location including remote URLs.
 *
 * Supports:
 * - Asset paths: `"models/helmet.glb"`
 * - File URIs: `"file:///sdcard/model.glb"`
 * - HTTP/HTTPS URLs: `"https://example.com/model.glb"`
 *
 * The location can switch between assets and URLs at the same call site. As with the
 * asset overload, this call owns the instance and keeps it until a replacement succeeds.
 *
 * @param modelLoader  The [ModelLoader] to use.
 * @param fileLocation Path, URI, or URL to the GLB, glTF, STL, OBJ, PLY or 3MF file.
 * @return The last successful load, or `null` until the first success.
 */
@Composable
fun rememberModelInstance(
    modelLoader: ModelLoader,
    fileLocation: String,
    resourceResolver: (resourceFileName: String) -> String = {
        ModelLoader.getFolderPath(fileLocation, it)
    }
): ModelInstance? = rememberModelInstance(modelLoader, fileLocation, unit = null, resourceResolver = resourceResolver)

/**
 * Open a model at its real size. [unit] overrides unitless STL/OBJ/PLY only.
 * All overloads use the same composition slot, including when a location changes schemes.
 * [ModelLoader.loadModelInstance] logs unsupported glTF extensions and returns before textures
 * finish decoding. For a strict load with texture progress, use [rememberModelLoadState].
 */
@Composable
fun rememberModelInstance(
    modelLoader: ModelLoader,
    fileLocation: String,
    unit: ModelUnit?,
    resourceResolver: (String) -> String = { ModelLoader.getFolderPath(fileLocation, it) },
): ModelInstance? = rememberRetainedResource(
    owner = modelLoader,
    fileLocation,
    unit,
    release = { modelLoader.destroyModel(it.model) },
) {
    loadOrNull("rememberModelInstance", fileLocation) {
        modelLoader.loadModelInstance(fileLocation, unit, resourceResolver)
    }
}

// ── Engine / resource lifecycle helpers ──────────────────────────────────────────────────────────

/**
 * Acquires and remembers a Filament [Engine] and its backing EGL context.
 *
 * The engine is the root Filament object. It owns all other Filament resources and must outlive
 * them. With the default factories, all calls share one engine per process, created on first use
 * on the main thread. Disposal releases this composition's reference, but keeps the engine and
 * EGL context alive even with no scenes. Recreating a rendering context on each screen leaks
 * KGSL draw contexts on some Adreno drivers and eventually fails with "Couldn't create Engine"
 * (#5202). Scene resources (views, renderers, loaders, environments and nodes) are still released
 * by their own remember helpers on disposal. Do not destroy the shared engine yourself.
 *
 * Passing either custom factory opts out: that call owns its engine and EGL context, destroyed
 * on disposal once the backend has drained, without blocking the main thread (#3799, #4969).
 * For example, `rememberEngine(engineCreator = { createEngine(it) })` owns a separate engine.
 * Pass an engine explicitly to the other `remember*` helpers to share resources across scenes.
 *
 * To keep most of that work out of the composition, start [EngineWarmUp] before the 3D screen: it
 * prepares the EGL context on a background thread, the default [eglContextCreator] takes it, and the
 * composition only builds the [Engine] itself, which Filament ties to the main thread.
 *
 * @param eglContextCreator Factory for the EGL context. Override for custom EGL configurations.
 * @param engineCreator     Factory for the [Engine]. Override to customise engine flags. A custom
 * creator should keep the feature flag the default sets, without which destroying a renderer joins
 * a thread parked in a GPU fence wait and can block the main thread on disposal:
 * ```
 * Engine.Builder()
 *     .sharedContext(eglContext)
 *     .feature("engine.frame_info.disable_gpu_complete_metric", true)
 *     .build()
 * ```
 * @return The process-wide engine with default factories, or an owned engine with custom factories.
 */
@Composable
fun rememberEngine(
    eglContextCreator: () -> EGLContext = defaultEglContextCreator,
    engineCreator: (eglContext: EGLContext) -> Engine = defaultEngineCreator
): Engine = remember(eglContextCreator, engineCreator) {
    defaultEnginePool.acquire(eglContextCreator, engineCreator)
}.engine

/**
 * Creates and remembers a [Node] of type [T] using [creator], destroying it on disposal.
 *
 * Use this overload when you need a standalone node (e.g. a camera rig pivot) that lives
 * outside the `SceneView { }` content block and must be passed as a parameter to `SceneView`.
 *
 * ```kotlin
 * val centerNode = rememberNode(engine)
 * val cameraNode = rememberCameraNode(engine) {
 *     position = Position(z = 3.0f)
 *     centerNode.addChildNode(this)
 * }
 * SceneView(cameraNode = cameraNode) { ... }
 * ```
 *
 * @param creator Factory that produces the node. Called once and memoised.
 * @return The created node, destroyed when the composition leaves the tree.
 */
@Composable
inline fun <reified T : Node> rememberNode(crossinline creator: () -> T) =
    remember(creator).releaseOnExit { it.destroy() }

/**
 * Creates and remembers a base [Node] using the Filament [engine].
 *
 * @param engine  The Filament engine to create the node with.
 * @param creator Optional configuration block applied to the node after creation.
 * @return A [Node] destroyed on disposal.
 */
@Composable
fun rememberNode(engine: Engine, creator: Node.() -> Unit = {}) =
    rememberNode { Node(engine).apply(creator) }

/**
 * Creates and remembers a Filament [Scene].
 *
 * A `Scene` is a flat container of Filament entities (renderables, lights). It can be shared
 * across multiple [View]s. Destroyed on disposal.
 *
 * You rarely need to call this directly — `SceneView { }` creates one by default.
 * Provide your own if you want to share the same scene graph across multiple composables.
 *
 * @param engine  The Filament [Engine] that owns this scene.
 * @param creator Factory for the scene. Override for custom scene flags.
 */
@Composable
fun rememberScene(engine: Engine, creator: () -> Scene = { createScene(engine) }) =
    remember(engine, creator).releaseOnExit { engine.safeDestroyScene(it) }

/**
 * Creates and remembers a Filament [View].
 *
 * A `View` is a heavy object that holds all rendering state for a single viewport — anti-aliasing,
 * shadows, post-processing, etc. One per window is recommended. Destroyed on disposal.
 *
 * Disposal frees the view and the [com.google.android.filament.ColorGrading] that [createView]
 * built for it, even if you replaced it with `view.colorGrading = …`, so an [Engine] that outlives
 * the screen keeps nothing. A grading you set is yours to destroy, after this view. The SDK's
 * grading, read through `view.colorGrading`, is freed with this view: do not share it with a view
 * that outlives it.
 *
 * You rarely need to call this directly — `SceneView { }` creates one by default.
 * Provide your own if you want to share the view with a [CollisionSystem] that is declared
 * outside the `SceneView { }` block.
 *
 * @param engine  The Filament [Engine] that owns this view.
 * @param creator Factory for the view. Override for custom view flags.
 */
@Composable
fun rememberView(engine: Engine, creator: () -> View = { createView(engine) }) =
    remember(engine, creator).releaseOnExit { engine.destroyViewAndSdkGrading(it) }

/**
 * Creates and remembers a Filament [View] tuned for AR (used as the default in `ARSceneView`).
 *
 * Uses [createARView] instead of [createView] — the AR view keeps bloom and ambient occlusion off
 * so the camera background is not tinted, while still applying the luminance-scaled Filmic tone mapper
 * (`luminanceScaling(true)`) whose analytic inverse the camera-stream shader applies, so camera
 * pixels round-trip back to their original colors.
 *
 * Disposal frees the view and the [com.google.android.filament.ColorGrading] that [createARView]
 * built for it, even if you replaced it with `view.colorGrading = …`, so an [Engine] that outlives
 * the screen keeps nothing. A grading you set is yours to destroy, after this view. The SDK's
 * grading, read through `view.colorGrading`, is freed with this view: do not share it with a view
 * that outlives it.
 *
 * @see createARView for a full explanation of the AR camera-background tone-mapping pipeline.
 */
@Composable
fun rememberARView(engine: Engine, creator: () -> View = { createARView(engine) }) =
    remember(engine, creator).releaseOnExit { engine.destroyViewAndSdkGrading(it) }

/**
 * Creates and remembers a Filament [Renderer].
 *
 * A `Renderer` represents an operating system window and drives the frame pipeline —
 * `beginFrame`, `render`, `endFrame`. One per window is recommended. Destroyed on disposal —
 * right away when the backend is idle, otherwise as soon as it has drained the work already
 * queued, without blocking the main thread on that drain.
 *
 * You rarely need to call this directly — `SceneView { }` creates one by default.
 *
 * @param engine  The Filament [Engine] that owns this renderer.
 * @param creator Factory for the renderer.
 */
@Composable
fun rememberRenderer(
    engine: Engine,
    creator: () -> Renderer = { createRenderer(engine) }
) = remember(engine, creator).releaseOnExit { renderer ->
    // Renderer teardown waits for queued backend commands (#3799).
    engine.destroyRendererWhenBackendIdle(renderer)
}

/**
 * Creates and remembers a [ModelLoader] for loading GLB, glTF, STL, OBJ, PLY and 3MF models.
 *
 * `ModelLoader` consumes glTF 2.0 content (JSON or binary GLB) and produces Filament textures,
 * vertex buffers, index buffers, and material instances. It also drives incremental async
 * loading via `updateLoad()`, which is called automatically every frame inside `SceneView`.
 *
 * Use [rememberModelInstance] to load a specific model file.
 *
 * Cheap to create: gltfio's material provider, whose archive takes tens of milliseconds to
 * decompress, is built by the first model the loader creates, not here. The Basis Universal
 * tables its texture loader needs are built here once per process, unless [EngineWarmUp] already
 * built them off the main thread.
 *
 * @param engine  The Filament [Engine] that owns the loaded assets.
 * @param context Android context used to open asset files. Defaults to [LocalContext].
 * @param creator Factory for the loader.
 */
@Composable
fun rememberModelLoader(
    engine: Engine,
    context: Context = LocalContext.current,
    creator: () -> ModelLoader = {
        engine.createModelLoader(context)
    }
) = remember(engine, context, creator).releaseOnExit { engine.safeDestroyModelLoader(it) }

/**
 * Creates and remembers a [MaterialLoader] for building Filament material instances.
 *
 * `MaterialLoader` holds a set of compiled material templates (`.filamat` files bundled as
 * assets) and provides factory methods for creating `MaterialInstance`s — e.g.
 * `createColorInstance(color, metallic, roughness)` for a quick PBR material.
 *
 * For a colored shape, write `SphereNode(color = Color.Red)`. The scene supplies its own loader.
 *
 * @param engine  The Filament [Engine] that owns the material instances.
 * @param context Android context used to open bundled material assets. Defaults to [LocalContext].
 * @param creator Factory for the loader.
 */
@Composable
fun rememberMaterialLoader(
    engine: Engine,
    context: Context = LocalContext.current,
    creator: () -> MaterialLoader = {
        engine.createMaterialLoader(context)
    }
) = remember(engine, context, creator).releaseOnExit { engine.safeDestroyMaterialLoader(it) }

/**
 * Creates and remembers an [EnvironmentLoader] for decoding HDR and KTX1 environment assets.
 *
 * `EnvironmentLoader` turns an equirectangular HDR file (or a pair of pre-filtered KTX1 files)
 * into a Filament `IndirectLight` (image-based lighting) and optional `Skybox`. Use it with
 * [rememberEnvironment] to wire the result into a `SceneView`.
 *
 * @param engine  The Filament [Engine] that owns the produced textures.
 * @param context Android context used to open asset files. Defaults to [LocalContext].
 * @param creator Factory for the loader.
 */
@Composable
fun rememberEnvironmentLoader(
    engine: Engine,
    context: Context = LocalContext.current,
    creator: () -> EnvironmentLoader = {
        engine.createEnvironmentLoader(context)
    }
) = remember(engine, context, creator).releaseOnExit { loader ->
    // The IBL prefilter owns a renderer whose teardown can block on queued work (#3885).
    loader.destroyWhenBackendIdle()
}

/**
 * Creates and remembers the main rendering [CameraNode].
 *
 * The camera node determines the viewpoint and projection of the scene. Pass it to
 * `SceneView(cameraNode = ...)` to set it as the active camera.
 *
 * ```kotlin
 * val cameraNode = rememberCameraNode(engine) {
 *     position = Position(z = 4.0f)
 *     lookAt(Position(0f, 0f, 0f))
 * }
 * SceneView(cameraNode = cameraNode) { ... }
 * ```
 *
 * @param engine The Filament [Engine] that owns the camera.
 * @param apply  Configuration block applied to the node after creation (position, FOV, etc.).
 * @return A [CameraNode] destroyed on disposal.
 */
@Composable
fun rememberCameraNode(
    engine: Engine,
    apply: CameraNode.() -> Unit = {},
) = rememberNode {
    createCameraNode(engine).apply(apply)
}

/**
 * Creates and remembers the primary directional [LightNode] (the sun).
 *
 * A direct light source is required for shadows. The default configuration creates a
 * `LightManager.Type.DIRECTIONAL` light with intensity suitable for outdoor scenes.
 * Combine with [rememberEnvironment] (IBL) for physically-based lighting.
 *
 * ```kotlin
 * SceneView(
 *     mainLightNode = rememberMainLightNode(engine) {
 *         intensity = 100_000.0f
 *     }
 * )
 * ```
 *
 * The [apply] block is **reactive**: it is re-invoked on every recomposition, so light
 * properties driven by Compose state (e.g. `intensity = animatedIntensity`) propagate to the
 * Filament scene without re-keying the [remember]. This mirrors the iOS `RealityView.update:`
 * reactive light contract (#1031) and closes the cross-platform parity gap of #1306. The
 * underlying [LightComponent] setters write straight to Filament's `LightManager`, so the
 * re-apply only touches properties the caller actually mutated.
 *
 * @param engine The Filament [Engine] that owns the light.
 * @param apply  Configuration block applied after creation and re-applied on every recomposition
 *               (intensity, direction, color, etc.).
 * @return A [LightNode] destroyed on disposal.
 */
@Composable
fun rememberMainLightNode(
    engine: Engine,
    apply: LightNode.() -> Unit = {}
) = rememberNode {
    createMainLightNode(engine)
}.also { node ->
    // Re-apply on every recomposition so Compose-state-driven light properties stay reactive.
    // SideEffect runs on the composition applier (main) thread — required for Filament JNI.
    //
    // The re-apply writes straight to Filament's `LightManager`, which reports nothing, so under
    // [FrameRatePolicy.OnDemand] it has to ask for its own frame — a relit scene that is parked
    // keeps the old lighting on screen. It asks only when the block itself changed: Compose hands
    // back a *new* lambda instance exactly when the values it captures change, so a constant block
    // (`rememberMainLightNode(engine)` with no arguments, the common case) never invalidates and a
    // block reading an animated intensity invalidates once per value.
    val lastApply = remember { AtomicReference<(LightNode.() -> Unit)?>(null) }
    SideEffect {
        node.apply(apply)
        if (lastApply.getAndSet(apply) !== apply) {
            node.requestRender()
        }
    }
}

@Composable
internal fun rememberEnvironmentMainLight(engine: Engine, environment: Environment): LightNode? {
    if (!environment.isPanorama) return rememberMainLightNode(engine)
    val estimate = environment.panoramaLight
    // A broad overhead key gives diffuse panoramas a short, soft grounding shadow.
    val light = if (estimate == null) {
        rememberMainLightNode(engine) {
            lightDirection = Direction(0f, -1f, 0f)
            color = colorOf(1f, 1f, 1f)
            intensity = 1_500f
        }
    } else {
        rememberMainLightNode(engine) {
            lightDirection = estimate.direction
            color = estimate.color
            intensity = estimate.intensity
        }
    }
    DisposableEffect(light, estimate == null) {
        if (estimate == null) light.updateShadowOptions { shadowBulbRadius = 0.15f }
        onDispose {}
    }
    return light
}

/** The default fill light; none with a panorama, whose own light already fills the shadows. */
@Composable
internal fun rememberEnvironmentFillLight(engine: Engine, environment: Environment): LightNode? =
    if (environment.isPanorama) null else rememberFillLightNode(engine)

/**
 * Creates and remembers a secondary "fill" [LightNode] that softens shadows produced by the
 * main directional light.
 *
 * Mirrors iOS RealityKit's default two-light setup (one bright sun + one soft fill at ~30%
 * intensity from the opposite side). Combine with [rememberMainLightNode] for a balanced look
 * with less contrast on the shadow side of objects.
 *
 * ```kotlin
 * SceneView(
 *     mainLightNode = rememberMainLightNode(engine),
 *     fillLightNode = rememberFillLightNode(engine) {
 *         intensity = 5_000.0f  // brighter fill if scene needs it
 *     }
 * )
 * ```
 *
 * The [apply] block is **reactive**: it is re-invoked on every recomposition, so light
 * properties driven by Compose state propagate to the Filament scene without re-keying the
 * [remember] — matching [rememberMainLightNode] and the iOS reactive light contract (#1306).
 *
 * @param engine The Filament [Engine] that owns the light.
 * @param apply  Configuration block applied after creation and re-applied on every recomposition
 *               (intensity, direction, color, etc.).
 * @return A [LightNode] destroyed on disposal.
 */
@Composable
fun rememberFillLightNode(
    engine: Engine,
    apply: LightNode.() -> Unit = {}
) = rememberNode {
    createFillLightNode(engine)
}.also { node ->
    // Re-apply on every recomposition so Compose-state-driven light properties stay reactive.
    // SideEffect runs on the composition applier (main) thread — required for Filament JNI.
    //
    // The re-apply writes straight to Filament's `LightManager`, which reports nothing, so under
    // [FrameRatePolicy.OnDemand] it has to ask for its own frame — a relit scene that is parked
    // keeps the old lighting on screen. It asks only when the block itself changed: Compose hands
    // back a *new* lambda instance exactly when the values it captures change, so a constant block
    // (`rememberMainLightNode(engine)` with no arguments, the common case) never invalidates and a
    // block reading an animated intensity invalidates once per value.
    val lastApply = remember { AtomicReference<(LightNode.() -> Unit)?>(null) }
    SideEffect {
        node.apply(apply)
        if (lastApply.getAndSet(apply) !== apply) {
            node.requestRender()
        }
    }
}

/**
 * Creates and remembers an [Environment] from an [EnvironmentLoader].
 *
 * An `Environment` bundles a Filament `IndirectLight` (image-based lighting) with an optional
 * `Skybox`. Pass the result to `SceneView(environment = ...)`.
 *
 * The [environment] factory lambda runs once and is memoised. Use it to load an HDR file:
 * ```kotlin
 * val environment = rememberEnvironment(environmentLoader) {
 *     environmentLoader.createHDREnvironment("environments/sky_2k.hdr")
 *         ?: createEnvironment(environmentLoader)
 * }
 * ```
 *
 * The [environment] factory lambda is captured as a stable key by Compose, so a factory that
 * closes over a changing value (e.g. an HDR path that depends on a time-of-day slider) is **not**
 * re-run on its own. Pass that changing value as [key] so the [Environment] is rebuilt — and the
 * old one disposed — whenever the key changes:
 * ```kotlin
 * val environment = rememberEnvironment(environmentLoader, key = hdrPath) {
 *     environmentLoader.createHDREnvironment(hdrPath)!!
 * }
 * ```
 *
 * @param environmentLoader The loader that produced the IBL textures.
 * @param isOpaque          If `false`, the skybox is cleared so the surface background shows through.
 * @param key               Extra memoisation key. When it changes the [Environment] is rebuilt and
 *                          the previous one destroyed. Pass the value the [environment] factory
 *                          depends on (e.g. the HDR file path); leave `null` for a static environment.
 * @param environment       Factory that produces the [Environment]. Memoised by the loader + opacity + [key].
 * @return An [Environment] destroyed on disposal.
 */
@Composable
fun rememberEnvironment(
    environmentLoader: EnvironmentLoader,
    isOpaque: Boolean = true,
    key: Any? = null,
    environment: () -> Environment = {
        createEnvironment(environmentLoader, isOpaque)
    }
) = remember(environmentLoader, isOpaque, key, environment).releaseOnExit {
    environmentLoader.destroyEnvironment(it)
}

/**
 * A 360° photo as the sky and the light of the scene, in one line:
 *
 * ```kotlin
 * SceneView(environment = rememberEnvironment(environmentLoader, "environments/street.jpg")) {
 *     ShadowGround()
 *     // your model
 * }
 * ```
 *
 * [url] is an ordinary equirectangular JPEG, PNG or WebP, twice as wide as high, or a Radiance
 * `.hdr`: an asset path, a file, a content URI or an HTTPS URL. A photo also gives the default main
 * light its direction and strength, so shadows fall away from its sun or lamp (see
 * [EnvironmentLoader.loadEquirectEnvironment]).
 *
 * The file is read and decoded off the main thread. Until it is ready, this returns the default
 * neutral environment, so the scene is lit from the first frame, and keeps returning it when the
 * file cannot be read. When [url] changes, the current environment stays until the next one is
 * ready, and stays for good when the next one cannot be read: the log says why.
 */
@ExperimentalSceneViewApi
@Composable
fun rememberEnvironment(environmentLoader: EnvironmentLoader, url: String): Environment {
    val neutral = rememberEnvironment(environmentLoader)
    val loaded = rememberRetainedResource(
        owner = environmentLoader,
        url,
        release = environmentLoader::destroyEnvironment
    ) {
        environmentLoader.loadEnvironment(url)
    }
    return loaded ?: neutral
}

/**
 * Creates and remembers an [Environment] directly from a Filament [Engine].
 *
 * Use this overload when you want to construct the [Environment] manually (e.g. from KTX
 * assets) without an [EnvironmentLoader].
 *
 * @param engine      The Filament [Engine] that owns the IBL and skybox textures.
 * @param isOpaque    If `false`, the skybox is cleared so the surface background shows through.
 * @param key         Extra memoisation key. When it changes the [Environment] is rebuilt and the
 *                    previous one destroyed. Pass the value the [environment] factory depends on;
 *                    leave `null` for a static environment.
 * @param environment Factory that produces the [Environment]. Memoised by the engine + opacity + [key].
 * @return An [Environment] destroyed on disposal.
 */
@Composable
fun rememberEnvironment(
    engine: Engine,
    isOpaque: Boolean = true,
    key: Any? = null,
    environment: () -> Environment = {
        createEnvironment(engine, isOpaque)
    }
) = remember(engine, isOpaque, key, environment).releaseOnExit {
    engine.safeDestroyEnvironment(it)
}

/**
 * Creates and remembers a [CollisionSystem] for hit testing and node interaction.
 *
 * The collision system maps touch events to 3D nodes using the [View]'s projection and the
 * bounding boxes of all scene nodes. It is called automatically by the touch dispatcher inside
 * `SceneView`, so you only need to provide this explicitly if you declared the [View] yourself via
 * [rememberView].
 *
 * @param view    The Filament [View] whose projection is used for hit testing.
 * @param creator Factory for the collision system.
 * @return A [CollisionSystem] destroyed on disposal.
 */
@Composable
fun rememberCollisionSystem(
    view: View,
    creator: () -> CollisionSystem = {
        createCollisionSystem(view)
    }
) = remember(view, creator).releaseOnExit { it.destroy() }

/**
 * Creates and remembers a [GestureDetector.OnGestureListener] from individual lambda callbacks.
 *
 * Provides a composable-friendly way to listen for gestures on scene nodes. Each callback
 * receives the triggering [MotionEvent] and the [Node] that was hit (or `null` for empty-space
 * gestures). Pass the result to `SceneView(onGestureListener = ...)`.
 *
 * The most commonly used callbacks:
 * - [onSingleTapConfirmed] — reliable single-tap, fired after double-tap window expires
 * - [onDoubleTap] — double-tap on a node or empty space
 * - [onMove] / [onMoveBegin] / [onMoveEnd] — drag gesture on a node
 * - [onRotate] / [onRotateBegin] / [onRotateEnd] — two-finger rotate gesture
 * - [onScale] / [onScaleBegin] / [onScaleEnd] — pinch-to-scale gesture; `detector.scaleFactor` is
 *   the step since the previous call: multiply the current size by it, not the size at the start.
 *   To resize a node with a pinch, set `isEditable = true` and leave its scale alone here: SceneView
 *   already resizes the editable node, the touched one or a node above it, and every step would count
 *   twice
 *
 * ```kotlin
 * onGestureListener = rememberOnGestureListener(
 *     onDoubleTap  = { _, node -> node?.apply { scale *= 2.0f } },
 *     onMove       = { _, e, node -> node?.apply { position += ... } }
 * )
 * ```
 */
@Composable
fun rememberOnGestureListener(
    onDown: (e: MotionEvent, node: Node?) -> Unit = { _, _ -> },
    onShowPress: (e: MotionEvent, node: Node?) -> Unit = { _, _ -> },
    onSingleTapUp: (e: MotionEvent, node: Node?) -> Unit = { _, _ -> },
    onScroll: (e1: MotionEvent?, e2: MotionEvent, node: Node?, distance: Float2) -> Unit = { _, _, _, _ -> },
    onLongPress: (e: MotionEvent, node: Node?) -> Unit = { _, _ -> },
    onFling: (e1: MotionEvent?, e2: MotionEvent, node: Node?, velocity: Float2) -> Unit = { _, _, _, _ -> },
    onSingleTapConfirmed: (e: MotionEvent, node: Node?) -> Unit = { _, _ -> },
    onDoubleTap: (e: MotionEvent, node: Node?) -> Unit = { _, _ -> },
    onDoubleTapEvent: (e: MotionEvent, node: Node?) -> Unit = { _, _ -> },
    onContextClick: (e: MotionEvent, node: Node?) -> Unit = { _, _ -> },
    onMoveBegin: (detector: MoveGestureDetector, e: MotionEvent, node: Node?) -> Unit = { _, _, _ -> },
    onMove: (detector: MoveGestureDetector, e: MotionEvent, node: Node?) -> Unit = { _, _, _ -> },
    onMoveEnd: (detector: MoveGestureDetector, e: MotionEvent, node: Node?) -> Unit = { _, _, _ -> },
    onRotateBegin: (detector: RotateGestureDetector, e: MotionEvent, node: Node?) -> Unit = { _, _, _ -> },
    onRotate: (detector: RotateGestureDetector, e: MotionEvent, node: Node?) -> Unit = { _, _, _ -> },
    onRotateEnd: (detector: RotateGestureDetector, e: MotionEvent, node: Node?) -> Unit = { _, _, _ -> },
    onScaleBegin: (detector: ScaleGestureDetector, e: MotionEvent, node: Node?) -> Unit = { _, _, _ -> },
    onScale: (detector: ScaleGestureDetector, e: MotionEvent, node: Node?) -> Unit = { _, _, _ -> },
    onScaleEnd: (detector: ScaleGestureDetector, e: MotionEvent, node: Node?) -> Unit = { _, _, _ -> },
    creator: (() -> GestureDetector.OnGestureListener)? = null
): GestureDetector.OnGestureListener {
    // A custom `creator` is the explicit escape hatch — honour it verbatim (the caller owns the
    // listener instance and its capture semantics).
    if (creator != null) return remember(creator)

    // Default path: the listener instance must stay stable across recompositions (the
    // GestureDetector keeps a single reference), but the callbacks must NOT be frozen at first
    // composition. The historical `remember(creator)` captured every lambda once, so any caller
    // whose callback closed over a derived `val` got permanently-stale behaviour with no warning
    // (#2506 / #2476). Route each callback through `rememberUpdatedState` and let the remembered
    // object read the always-current snapshot — the idiomatic Compose pattern.
    val currentOnDown by rememberUpdatedState(onDown)
    val currentOnShowPress by rememberUpdatedState(onShowPress)
    val currentOnSingleTapUp by rememberUpdatedState(onSingleTapUp)
    val currentOnScroll by rememberUpdatedState(onScroll)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnFling by rememberUpdatedState(onFling)
    val currentOnSingleTapConfirmed by rememberUpdatedState(onSingleTapConfirmed)
    val currentOnDoubleTap by rememberUpdatedState(onDoubleTap)
    val currentOnDoubleTapEvent by rememberUpdatedState(onDoubleTapEvent)
    val currentOnContextClick by rememberUpdatedState(onContextClick)
    val currentOnMoveBegin by rememberUpdatedState(onMoveBegin)
    val currentOnMove by rememberUpdatedState(onMove)
    val currentOnMoveEnd by rememberUpdatedState(onMoveEnd)
    val currentOnRotateBegin by rememberUpdatedState(onRotateBegin)
    val currentOnRotate by rememberUpdatedState(onRotate)
    val currentOnRotateEnd by rememberUpdatedState(onRotateEnd)
    val currentOnScaleBegin by rememberUpdatedState(onScaleBegin)
    val currentOnScale by rememberUpdatedState(onScale)
    val currentOnScaleEnd by rememberUpdatedState(onScaleEnd)
    return remember {
        object : GestureDetector.OnGestureListener {
            override fun onDown(e: MotionEvent, node: Node?) = currentOnDown(e, node)
            override fun onShowPress(e: MotionEvent, node: Node?) = currentOnShowPress(e, node)
            override fun onSingleTapUp(e: MotionEvent, node: Node?) = currentOnSingleTapUp(e, node)
            override fun onScroll(
                e1: MotionEvent?,
                e2: MotionEvent,
                node: Node?,
                distance: Float2
            ) = currentOnScroll(e1, e2, node, distance)

            override fun onLongPress(e: MotionEvent, node: Node?) = currentOnLongPress(e, node)
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, node: Node?, velocity: Float2) =
                currentOnFling(e1, e2, node, velocity)

            override fun onSingleTapConfirmed(e: MotionEvent, node: Node?) =
                currentOnSingleTapConfirmed(e, node)

            override fun onDoubleTap(e: MotionEvent, node: Node?) = currentOnDoubleTap(e, node)
            override fun onDoubleTapEvent(e: MotionEvent, node: Node?) =
                currentOnDoubleTapEvent(e, node)

            override fun onContextClick(e: MotionEvent, node: Node?) = currentOnContextClick(e, node)
            override fun onMoveBegin(detector: MoveGestureDetector, e: MotionEvent, node: Node?) =
                currentOnMoveBegin(detector, e, node)

            override fun onMove(detector: MoveGestureDetector, e: MotionEvent, node: Node?) =
                currentOnMove(detector, e, node)

            override fun onMoveEnd(detector: MoveGestureDetector, e: MotionEvent, node: Node?) =
                currentOnMoveEnd(detector, e, node)

            override fun onRotateBegin(
                detector: RotateGestureDetector,
                e: MotionEvent,
                node: Node?
            ) = currentOnRotateBegin(detector, e, node)

            override fun onRotate(detector: RotateGestureDetector, e: MotionEvent, node: Node?) =
                currentOnRotate(detector, e, node)

            override fun onRotateEnd(detector: RotateGestureDetector, e: MotionEvent, node: Node?) =
                currentOnRotateEnd(detector, e, node)

            override fun onScaleBegin(detector: ScaleGestureDetector, e: MotionEvent, node: Node?) =
                currentOnScaleBegin(detector, e, node)

            override fun onScale(detector: ScaleGestureDetector, e: MotionEvent, node: Node?) =
                currentOnScale(detector, e, node)

            override fun onScaleEnd(detector: ScaleGestureDetector, e: MotionEvent, node: Node?) =
                currentOnScaleEnd(detector, e, node)
        }
    }
}

/**
 * Creates and remembers a [CameraGestureDetector.CameraManipulator] for orbit/pan/zoom control.
 *
 * The manipulator translates touch gestures into camera transform updates — one-finger drag to
 * orbit, two-finger drag to pan, pinch to zoom. It is updated automatically every frame inside
 * `SceneView`.
 *
 * Pass `null` to `SceneView(cameraManipulator = null)` to disable camera interaction entirely.
 *
 * `orbitHomePosition` is the camera's initial **eye position**, taken verbatim; the built-in
 * double-tap toggles close-up/home and restores that initial framing. For the common case of framing a subject from a known distance,
 * prefer [rememberCameraManipulator] with `orbitRadius` instead — it sidesteps the vector-length
 * reasoning below entirely.
 *
 * ```kotlin
 * val cameraManipulator = rememberCameraManipulator(
 *     // Eye 2.5 m from an auto-centred subject — it is the LENGTH of this vector that frames.
 *     orbitHomePosition = Position(x = 0f, y = 0.5f, z = 2.45f),
 *     targetPosition    = Position(x = 0f, y = 0f, z = 0f)
 * )
 * ```
 *
 * ### How far away the camera actually ends up
 *
 * `orbitHomePosition` is the eye's **absolute world position**: Filament's `OrbitManipulator`
 * assigns it verbatim (`mEye = mProps.orbitHomePosition`, defaulting to `(0, 0, 1)`) and never
 * re-bases it on `targetPosition`. `targetPosition` sets the orbit pivot and the direction the
 * camera initially looks in — it does not set the distance.
 *
 * What makes that easy to get wrong is the interaction with auto-centring. Under `SceneView`'s
 * default `autoCenterContent = true` the DSL content is translated so its bounding-box centre
 * lands on the **world origin**, so the distance your subject is framed from is
 * **`|orbitHomePosition|`** — the coordinates you gave your nodes do not survive, and
 * `targetPosition` does not enter into it:
 *
 * ```kotlin
 * // Nodes authored at z = -1.5 are auto-centred back onto the origin, so this frames the
 * // subject from |(0, 0.2, 1.2)| ≈ 1.22 m — NOT from |(0, 0.2, 1.2) − (0, 0, -1.5)| ≈ 2.7 m.
 * rememberCameraManipulator(
 *     orbitHomePosition = Position(0f, 0.2f, 1.2f),
 *     targetPosition    = Position(0f, 0f, -1.5f)
 * )
 * ```
 *
 * Aiming `targetPosition` at where the content was authored does not push the subject away from
 * the camera; it only tilts the view. Both readings coincide whenever the target is the origin,
 * which is why every doc example looks fine and why this cost issue #2873 its diagnosis (the demo
 * was framed from 1.22 m while its own comment claimed 2.7 m). Pass `autoCenterContent = false`
 * to `SceneView` when authored world positions should survive; the framing distance is then
 * `|orbitHomePosition − contentCentre|`. The `orbitRadius` overload sidesteps all of this for the
 * common case: with the default (origin) target its value *is* the subject distance (#2932).
 *
 * ### Changing the inputs
 *
 * The manipulator is keyed on [orbitHomePosition], [targetPosition] and [key], compared by value:
 * pass a new eye or target (a framing computed once the model has loaded, a viewpoint picker)
 * and a fresh manipulator is built from it, and `SceneView` glides the camera from the pose on
 * screen to the new one over ~0.6 s instead of cutting. Passing an equal value again — a
 * `Position(…)` literal re-created on every recomposition — changes nothing. A rebuild starts a
 * new orbit, so whatever the user did to the camera is replaced: derive the eye once from what
 * it depends on, don't animate it frame by frame.
 *
 * Never pass a *live* value such as `cameraNode.worldPosition`: the camera node follows the
 * manipulator, so that value changes on every orbit and each recomposition would rebuild the
 * manipulator under the user's finger. To start from the camera node's position, leave the
 * `cameraManipulator` argument out — `SceneView`'s default does exactly that, without rebuilding.
 *
 * [creator] is not a key: a lambda is a new instance whenever it captures a value that is
 * re-created on recomposition, which would rebuild the camera on every recomposition. A different
 * [creator] is picked up the next time the manipulator is rebuilt — change [key] to make that
 * happen now. [inertia] never rebuilds: it is written onto the live manipulator.
 *
 * ### Going back to the start
 *
 * Use [SceneCameraState.recenter] from a button or a double tap to keep the same orbit.
 *
 * ```kotlin
 * val camera = rememberSceneCameraState()
 * SceneView(
 *     cameraState = camera,
 *     cameraManipulator = rememberCameraManipulator(orbitHomePosition = Position(y = 0.5f, z = 2.45f)),
 *     onGestureListener = rememberOnGestureListener(onDoubleTap = { _, _ -> camera.recenter() }),
 * )
 * ```
 *
 * @param orbitHomePosition Camera's initial eye position in **world space** (optional). Its
 *                          *length* is the framing distance under the default
 *                          `autoCenterContent = true` — see above. Omitting it does **not** give
 *                          you Filament's `(0, 0, 1)`: `SceneView`'s own default manipulator
 *                          passes `cameraNode.worldPosition`, i.e. `(0, 0.4, 2.75)` ≈ 2.78 m for
 *                          the default [CameraNode]. The built-in double tap toggles between a
 *                          close-up and this position. Use [SceneCameraState.recenter] from code.
 *                          A new value rebuilds the manipulator (compared by value).
 * @param targetPosition    Point in world space the camera orbits around and initially looks at
 *                          (optional; defaults to the origin). Does not affect the distance.
 *                          A new value rebuilds the manipulator (compared by value).
 * @param inertia           How orbit, pan and pinch coast after the finger lifts.
 *                          [Inertia.Default] (the default) coasts like a native fling;
 *                          [Inertia.None] stops the camera dead on release. Applied to the
 *                          manipulator [creator] returns when it is a
 *                          [CameraGestureDetector.DefaultCameraManipulator]. Never rebuilds it.
 * @param key               Any value, like the key of `remember(key) { }`: when it changes, the
 *                          manipulator is rebuilt by [creator] at its starting pose and the camera
 *                          glides back there. Use it to make a new [creator] take effect.
 *                          `null` (the default) never triggers a rebuild on its own.
 * @param creator           Factory for the manipulator. Override to set a custom orbit speed, etc.
 *                          Called again whenever [orbitHomePosition], [targetPosition] or [key]
 *                          changes — not when only the lambda instance changes.
 */
@Composable
fun rememberCameraManipulator(
    orbitHomePosition: Position? = null,
    targetPosition: Position? = null,
    inertia: Inertia = Inertia.Default,
    key: Any? = null,
    creator: () -> CameraGestureDetector.CameraManipulator = {
        createDefaultCameraManipulator(orbitHomePosition, targetPosition)
    }
): CameraGestureDetector.CameraManipulator =
    // Keyed on what the caller passes (#4838): the keyless `remember(creator)` this replaces built
    // the manipulator once and ignored every later eye, target and creator. SceneView's own
    // default, which passes the camera's live position, goes through the keyless
    // `rememberDefaultCameraManipulator` instead.
    remember(orbitHomePosition, targetPosition, key) { creator() }.also { it.applyInertia(inertia) }

/**
 * [rememberCameraManipulator] without a `key`: same manipulator, same keys on
 * [orbitHomePosition] and [targetPosition], never rebuilt on demand. See the overload that
 * takes `key` for the full documentation.
 *
 * Kept visible on purpose, not only for binary compatibility. `key` sits before the trailing
 * [creator] lambda, so without this overload a positional call such as
 * `rememberCameraManipulator(eye, target, Inertia.None, factory)` would still compile but
 * silently pass `factory` as the key. With it, Kotlin resolves that call (and every call that
 * does not name `key`) here, where the fourth argument is the [creator] it always was.
 */
@Composable
fun rememberCameraManipulator(
    orbitHomePosition: Position? = null,
    targetPosition: Position? = null,
    inertia: Inertia = Inertia.Default,
    creator: () -> CameraGestureDetector.CameraManipulator = {
        createDefaultCameraManipulator(orbitHomePosition, targetPosition)
    }
): CameraGestureDetector.CameraManipulator = rememberCameraManipulator(
    orbitHomePosition = orbitHomePosition,
    targetPosition = targetPosition,
    inertia = inertia,
    key = null,
    creator = creator,
)

/**
 * Binary-compatibility shim for the pre-`inertia` descriptor of [rememberCameraManipulator]. The
 * Compose compiler puts every parameter in the JVM signature, so the new parameter retyped the
 * function: this keeps a library compiled against the old signature linking, with the default
 * [Inertia].
 */
@Deprecated(
    "Binary-compatibility overload. Use the rememberCameraManipulator overload that takes `inertia`.",
    level = DeprecationLevel.HIDDEN,
)
@Composable
fun rememberCameraManipulator(
    orbitHomePosition: Position? = null,
    targetPosition: Position? = null,
    creator: () -> CameraGestureDetector.CameraManipulator = {
        createDefaultCameraManipulator(orbitHomePosition, targetPosition)
    }
) = rememberCameraManipulator(
    orbitHomePosition = orbitHomePosition,
    targetPosition = targetPosition,
    inertia = Inertia.Default,
    creator = creator,
)

/**
 * Creates a separate off-screen window for [SceneScope.ViewNode]. Usually just write
 * `ViewNode { Button(onClick = onClick) { Text("Use gold") } }`. To share a custom manager,
 * pass it once to `SceneView(viewNodeWindowManager = manager)` or to `ARSceneView`.
 *
 * The deprecated `ViewNode(windowManager = manager)` overload keeps the pre-4.87 defaults.
 * This helper attaches the window to the activity and destroys it on disposal.
 *
 * @param context Android context used to attach the off-screen window. Defaults to [LocalContext].
 * @param creator Factory for the window manager.
 * @return A [ViewNode.WindowManager] destroyed on disposal.
 */
@Composable
fun rememberViewNodeManager(
    context: Context = LocalContext.current,
    creator: () -> ViewNode.WindowManager = {
        createViewNodeManager(context)
    }
): ViewNode.WindowManager {
    val activity = context.findActivity()
    val view = LocalView.current
    val windowManager = remember(context, creator) { creator() }

    LaunchedEffect(windowManager, activity, view) {
        activity?.lifecycle?.currentStateFlow?.collect { state ->
            when (state) {
                Lifecycle.State.RESUMED -> windowManager.resume(view)
                Lifecycle.State.CREATED -> windowManager.pause()
                else -> { /* STARTED, INITIALIZED, DESTROYED handled elsewhere */ }
            }
        }
    }

    DisposableEffect(windowManager) {
        onDispose {
            windowManager.destroy()
        }
    }

    return windowManager
}

/**
 * Placeholder displayed when [SceneView] is composed inside Android Studio's `@Preview` panel
 * (i.e. `LocalInspectionMode.current == true`).
 *
 * Filament's native libraries are Android-arch only and aren't loaded by AS LayoutLib, so we
 * cannot render the actual 3D scene in the IDE's preview pane. Instead we show a labelled
 * gradient panel with a hint pointing the developer at Android Studio's Live Edit feature —
 * which DOES iterate on the live device with the real Filament renderer.
 *
 * The placeholder also makes Robolectric tests of demos containing a [SceneView]
 * deterministic in pure JVM (Robolectric inspection mode = true) — they compose this panel
 * instead of crashing on the missing Filament JNI.
 */
@Composable
private fun ScenePreview(modifier: Modifier) {
    Box(
        modifier = modifier
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    colors = listOf(
                        androidx.compose.ui.graphics.Color(0xFF1F2937), // slate-800
                        androidx.compose.ui.graphics.Color(0xFF0F172A), // slate-900
                    ),
                ),
            ),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        androidx.compose.foundation.layout.Column(
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            androidx.compose.foundation.text.BasicText(
                text = "🧊  SceneView preview",
                style = androidx.compose.ui.text.TextStyle(
                    color = androidx.compose.ui.graphics.Color(0xFFE0E7FF),
                    fontSize = 16.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                ),
            )
            androidx.compose.foundation.text.BasicText(
                text = "3D rendering needs Filament JNI which AS LayoutLib does not load.\n" +
                    "Use Android Studio Live Edit on a connected device for the real scene.",
                style = androidx.compose.ui.text.TextStyle(
                    color = androidx.compose.ui.graphics.Color(0xFF94A3B8),
                    fontSize = 12.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    lineHeight = 16.sp,
                ),
            )
        }
    }
}

/** Keep the pre-onTap Compose descriptor and defaults for compiled callers. */
@Deprecated(
    "Binary-compatibility overload. Use the SceneView overload that takes `onTap`.",
    level = DeprecationLevel.HIDDEN,
)
@Suppress("LongParameterList")
@Composable
fun SceneView(
    modifier: Modifier = Modifier,
    surfaceType: SurfaceType? = null,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    environmentLoader: EnvironmentLoader = rememberEnvironmentLoader(engine),
    view: View = rememberView(engine),
    isOpaque: Boolean? = null,
    frameRatePolicy: FrameRatePolicy = FrameRatePolicy.OnDemand(),
    renderInvalidator: RenderInvalidator? = null,
    renderQuality: RenderQuality = RenderQuality.Default,
    autoCenterContent: Boolean = true,
    autoFitContent: Boolean = false,
    framingPadding: Float = DEFAULT_FRAMING_PADDING,
    fitMode: FitMode? = null,
    animationEnvelope: AnimationEnvelope? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    clipToContentPadding: Boolean = false,
    renderer: Renderer = rememberRenderer(engine),
    scene: Scene = rememberScene(engine),
    environment: Environment = rememberEnvironment(environmentLoader, isOpaque = isOpaque ?: true),
    mainLightNode: LightNode? = rememberEnvironmentMainLight(engine, environment),
    fillLightNode: LightNode? = rememberEnvironmentFillLight(engine, environment),
    cameraNode: CameraNode = rememberCameraNode(engine),
    collisionSystem: CollisionSystem = rememberCollisionSystem(view),
    cameraManipulator: CameraGestureDetector.CameraManipulator? =
        rememberStageCameraManipulator(cameraNode),
    viewNodeWindowManager: ViewNode.WindowManager? = null,
    surfaceMirrorer: SurfaceMirrorer? = null,
    onGestureListener: GestureDetector.OnGestureListener? = rememberOnGestureListener(),
    onTouchEvent: ((e: MotionEvent, hitResult: HitResult?) -> Boolean)? = null,
    activity: ComponentActivity? = LocalContext.current as? ComponentActivity,
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    onFrame: ((frameTimeNanos: Long) -> Unit)? = null,
    onAnimationFrame: ((frameTimeNanos: Long) -> Unit)? = null,
    disallowParentIntercept: Boolean = false,
    stage: SceneStage = SceneStage.None,
    cameraState: SceneCameraState? = null,
    cameraPath: CameraPathPlayer? = null,
    content: (@Composable SceneScope.() -> Unit)? = null
) = SceneView(
    modifier = modifier,
    surfaceType = surfaceType,
    engine = engine,
    modelLoader = modelLoader,
    materialLoader = materialLoader,
    environmentLoader = environmentLoader,
    view = view,
    isOpaque = isOpaque,
    frameRatePolicy = frameRatePolicy,
    renderInvalidator = renderInvalidator,
    renderQuality = renderQuality,
    autoCenterContent = autoCenterContent,
    autoFitContent = autoFitContent,
    framingPadding = framingPadding,
    fitMode = fitMode,
    animationEnvelope = animationEnvelope,
    contentPadding = contentPadding,
    clipToContentPadding = clipToContentPadding,
    renderer = renderer,
    scene = scene,
    environment = environment,
    mainLightNode = mainLightNode,
    fillLightNode = fillLightNode,
    cameraNode = cameraNode,
    collisionSystem = collisionSystem,
    cameraManipulator = cameraManipulator,
    viewNodeWindowManager = viewNodeWindowManager,
    surfaceMirrorer = surfaceMirrorer,
    onGestureListener = onGestureListener,
    onTouchEvent = onTouchEvent,
    activity = activity,
    lifecycle = lifecycle,
    onFrame = onFrame,
    onAnimationFrame = onAnimationFrame,
    disallowParentIntercept = disallowParentIntercept,
    stage = stage,
    cameraState = cameraState,
    cameraPath = cameraPath,
    onTap = null,
    content = content,
)

/** Keep calls compiled before `cameraPath` linking with their original defaults. */
@Deprecated(
    "Binary-compatibility overload. Use the SceneView overload that takes `cameraPath`.",
    level = DeprecationLevel.HIDDEN,
)
@Suppress("LongParameterList")
@Composable
fun SceneView(
    modifier: Modifier = Modifier,
    surfaceType: SurfaceType? = null,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    environmentLoader: EnvironmentLoader = rememberEnvironmentLoader(engine),
    view: View = rememberView(engine),
    isOpaque: Boolean? = null,
    frameRatePolicy: FrameRatePolicy = FrameRatePolicy.OnDemand(),
    renderInvalidator: RenderInvalidator? = null,
    renderQuality: RenderQuality = RenderQuality.Default,
    autoCenterContent: Boolean = true,
    autoFitContent: Boolean = false,
    framingPadding: Float = DEFAULT_FRAMING_PADDING,
    fitMode: FitMode? = null,
    animationEnvelope: AnimationEnvelope? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    clipToContentPadding: Boolean = false,
    renderer: Renderer = rememberRenderer(engine),
    scene: Scene = rememberScene(engine),
    environment: Environment = rememberEnvironment(environmentLoader, isOpaque = isOpaque ?: true),
    mainLightNode: LightNode? = rememberEnvironmentMainLight(engine, environment),
    fillLightNode: LightNode? = rememberEnvironmentFillLight(engine, environment),
    cameraNode: CameraNode = rememberCameraNode(engine),
    collisionSystem: CollisionSystem = rememberCollisionSystem(view),
    cameraManipulator: CameraGestureDetector.CameraManipulator? =
        rememberStageCameraManipulator(cameraNode),
    viewNodeWindowManager: ViewNode.WindowManager? = null,
    surfaceMirrorer: SurfaceMirrorer? = null,
    onGestureListener: GestureDetector.OnGestureListener? = rememberOnGestureListener(),
    onTouchEvent: ((e: MotionEvent, hitResult: HitResult?) -> Boolean)? = null,
    activity: ComponentActivity? = LocalContext.current as? ComponentActivity,
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    onFrame: ((frameTimeNanos: Long) -> Unit)? = null,
    onAnimationFrame: ((frameTimeNanos: Long) -> Unit)? = null,
    disallowParentIntercept: Boolean = false,
    stage: SceneStage = SceneStage.None,
    cameraState: SceneCameraState? = null,
    content: (@Composable SceneScope.() -> Unit)? = null
) = SceneView(
    modifier = modifier,
    surfaceType = surfaceType,
    engine = engine,
    modelLoader = modelLoader,
    materialLoader = materialLoader,
    environmentLoader = environmentLoader,
    view = view,
    isOpaque = isOpaque,
    frameRatePolicy = frameRatePolicy,
    renderInvalidator = renderInvalidator,
    renderQuality = renderQuality,
    autoCenterContent = autoCenterContent,
    autoFitContent = autoFitContent,
    framingPadding = framingPadding,
    fitMode = fitMode,
    animationEnvelope = animationEnvelope,
    contentPadding = contentPadding,
    clipToContentPadding = clipToContentPadding,
    renderer = renderer,
    scene = scene,
    environment = environment,
    mainLightNode = mainLightNode,
    fillLightNode = fillLightNode,
    cameraNode = cameraNode,
    collisionSystem = collisionSystem,
    cameraManipulator = cameraManipulator,
    viewNodeWindowManager = viewNodeWindowManager,
    surfaceMirrorer = surfaceMirrorer,
    onGestureListener = onGestureListener,
    onTouchEvent = onTouchEvent,
    activity = activity,
    lifecycle = lifecycle,
    onFrame = onFrame,
    onAnimationFrame = onAnimationFrame,
    disallowParentIntercept = disallowParentIntercept,
    stage = stage,
    cameraState = cameraState,
    cameraPath = null,
    content = content,
)

/** Keep calls compiled before [SceneCameraState] linking with their original defaults. */
@Deprecated(
    "Binary-compatibility overload. Use the SceneView overload that takes `cameraState`.",
    level = DeprecationLevel.HIDDEN,
)
@Suppress("LongParameterList")
@Composable
fun SceneView(
    modifier: Modifier = Modifier,
    surfaceType: SurfaceType? = null,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    environmentLoader: EnvironmentLoader = rememberEnvironmentLoader(engine),
    view: View = rememberView(engine),
    isOpaque: Boolean? = null,
    frameRatePolicy: FrameRatePolicy = FrameRatePolicy.OnDemand(),
    renderInvalidator: RenderInvalidator? = null,
    renderQuality: RenderQuality = RenderQuality.Default,
    autoCenterContent: Boolean = true,
    autoFitContent: Boolean = false,
    framingPadding: Float = DEFAULT_FRAMING_PADDING,
    fitMode: FitMode? = null,
    animationEnvelope: AnimationEnvelope? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    clipToContentPadding: Boolean = false,
    renderer: Renderer = rememberRenderer(engine),
    scene: Scene = rememberScene(engine),
    environment: Environment = rememberEnvironment(environmentLoader, isOpaque = isOpaque ?: true),
    mainLightNode: LightNode? = rememberEnvironmentMainLight(engine, environment),
    fillLightNode: LightNode? = rememberEnvironmentFillLight(engine, environment),
    cameraNode: CameraNode = rememberCameraNode(engine),
    collisionSystem: CollisionSystem = rememberCollisionSystem(view),
    cameraManipulator: CameraGestureDetector.CameraManipulator? =
        rememberStageCameraManipulator(cameraNode),
    viewNodeWindowManager: ViewNode.WindowManager? = null,
    surfaceMirrorer: SurfaceMirrorer? = null,
    onGestureListener: GestureDetector.OnGestureListener? = rememberOnGestureListener(),
    onTouchEvent: ((e: MotionEvent, hitResult: HitResult?) -> Boolean)? = null,
    activity: ComponentActivity? = LocalContext.current as? ComponentActivity,
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    onFrame: ((frameTimeNanos: Long) -> Unit)? = null,
    onAnimationFrame: ((frameTimeNanos: Long) -> Unit)? = null,
    disallowParentIntercept: Boolean = false,
    stage: SceneStage = SceneStage.None,
    content: (@Composable SceneScope.() -> Unit)? = null
) = SceneView(
    modifier = modifier,
    surfaceType = surfaceType,
    engine = engine,
    modelLoader = modelLoader,
    materialLoader = materialLoader,
    environmentLoader = environmentLoader,
    view = view,
    isOpaque = isOpaque,
    frameRatePolicy = frameRatePolicy,
    renderInvalidator = renderInvalidator,
    renderQuality = renderQuality,
    autoCenterContent = autoCenterContent,
    autoFitContent = autoFitContent,
    framingPadding = framingPadding,
    fitMode = fitMode,
    animationEnvelope = animationEnvelope,
    contentPadding = contentPadding,
    clipToContentPadding = clipToContentPadding,
    renderer = renderer,
    scene = scene,
    environment = environment,
    mainLightNode = mainLightNode,
    fillLightNode = fillLightNode,
    cameraNode = cameraNode,
    collisionSystem = collisionSystem,
    cameraManipulator = cameraManipulator,
    viewNodeWindowManager = viewNodeWindowManager,
    surfaceMirrorer = surfaceMirrorer,
    onGestureListener = onGestureListener,
    onTouchEvent = onTouchEvent,
    activity = activity,
    lifecycle = lifecycle,
    onFrame = onFrame,
    onAnimationFrame = onAnimationFrame,
    disallowParentIntercept = disallowParentIntercept,
    stage = stage,
    cameraState = null,
    content = content,
)

/**
 * The `SceneView` of the versions before [SceneStage]. A caller compiled against it keeps the
 * rendering it was built with: opaque black background, no ground, the camera where it is put.
 */
@Deprecated(
    "Binary-compatibility overload. Use the SceneView overload that takes `stage`.",
    level = DeprecationLevel.HIDDEN,
)
@Suppress("LongParameterList")
@Composable
fun SceneView(
    modifier: Modifier = Modifier,
    surfaceType: SurfaceType = SurfaceType.Surface,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    environmentLoader: EnvironmentLoader = rememberEnvironmentLoader(engine),
    view: View = rememberView(engine),
    isOpaque: Boolean = true,
    frameRatePolicy: FrameRatePolicy = FrameRatePolicy.OnDemand(),
    renderInvalidator: RenderInvalidator? = null,
    renderQuality: RenderQuality = RenderQuality.Default,
    autoCenterContent: Boolean = true,
    autoFitContent: Boolean = false,
    framingPadding: Float = DEFAULT_FRAMING_PADDING,
    fitMode: FitMode? = null,
    animationEnvelope: AnimationEnvelope? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    clipToContentPadding: Boolean = false,
    renderer: Renderer = rememberRenderer(engine),
    scene: Scene = rememberScene(engine),
    environment: Environment = rememberEnvironment(environmentLoader, isOpaque = isOpaque),
    mainLightNode: LightNode? = rememberEnvironmentMainLight(engine, environment),
    fillLightNode: LightNode? = rememberEnvironmentFillLight(engine, environment),
    cameraNode: CameraNode = rememberCameraNode(engine),
    collisionSystem: CollisionSystem = rememberCollisionSystem(view),
    cameraManipulator: CameraGestureDetector.CameraManipulator? = rememberDefaultCameraManipulator(cameraNode),
    viewNodeWindowManager: ViewNode.WindowManager? = null,
    surfaceMirrorer: SurfaceMirrorer? = null,
    onGestureListener: GestureDetector.OnGestureListener? = rememberOnGestureListener(),
    onTouchEvent: ((e: MotionEvent, hitResult: HitResult?) -> Boolean)? = null,
    activity: ComponentActivity? = LocalContext.current as? ComponentActivity,
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    onFrame: ((frameTimeNanos: Long) -> Unit)? = null,
    onAnimationFrame: ((frameTimeNanos: Long) -> Unit)? = null,
    disallowParentIntercept: Boolean = false,
    content: (@Composable SceneScope.() -> Unit)? = null
) = SceneView(
    modifier = modifier,
    surfaceType = surfaceType,
    engine = engine,
    modelLoader = modelLoader,
    materialLoader = materialLoader,
    environmentLoader = environmentLoader,
    view = view,
    isOpaque = isOpaque,
    frameRatePolicy = frameRatePolicy,
    renderInvalidator = renderInvalidator,
    renderQuality = renderQuality,
    autoCenterContent = autoCenterContent,
    autoFitContent = autoFitContent,
    framingPadding = framingPadding,
    fitMode = fitMode,
    animationEnvelope = animationEnvelope,
    contentPadding = contentPadding,
    clipToContentPadding = clipToContentPadding,
    renderer = renderer,
    scene = scene,
    environment = environment,
    mainLightNode = mainLightNode,
    fillLightNode = fillLightNode,
    cameraNode = cameraNode,
    collisionSystem = collisionSystem,
    cameraManipulator = cameraManipulator,
    viewNodeWindowManager = viewNodeWindowManager,
    surfaceMirrorer = surfaceMirrorer,
    onGestureListener = onGestureListener,
    onTouchEvent = onTouchEvent,
    activity = activity,
    lifecycle = lifecycle,
    onFrame = onFrame,
    onAnimationFrame = onAnimationFrame,
    disallowParentIntercept = disallowParentIntercept,
    stage = SceneStage.None,
    content = content,
)

/**
 * Binary-compatibility overload preserving the JVM descriptor published before `onAnimationFrame`
 * was added. Calls without an animation driver keep their existing cadence.
 */
@Deprecated(
    "Binary-compatibility overload. Use the SceneView overload that takes `onAnimationFrame`.",
    level = DeprecationLevel.HIDDEN,
)
@Suppress("DEPRECATION")
@Composable
fun SceneView(
    modifier: Modifier = Modifier,
    surfaceType: SurfaceType = SurfaceType.Surface,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    environmentLoader: EnvironmentLoader = rememberEnvironmentLoader(engine),
    view: View = rememberView(engine),
    isOpaque: Boolean = true,
    frameRatePolicy: FrameRatePolicy = FrameRatePolicy.OnDemand(),
    renderInvalidator: RenderInvalidator? = null,
    renderQuality: RenderQuality = RenderQuality.Default,
    autoCenterContent: Boolean = true,
    autoFitContent: Boolean = false,
    framingPadding: Float = DEFAULT_FRAMING_PADDING,
    fitMode: FitMode? = null,
    animationEnvelope: AnimationEnvelope? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    clipToContentPadding: Boolean = false,
    renderer: Renderer = rememberRenderer(engine),
    scene: Scene = rememberScene(engine),
    environment: Environment = rememberEnvironment(environmentLoader, isOpaque = isOpaque),
    mainLightNode: LightNode? = rememberEnvironmentMainLight(engine, environment),
    fillLightNode: LightNode? = rememberEnvironmentFillLight(engine, environment),
    cameraNode: CameraNode = rememberCameraNode(engine),
    collisionSystem: CollisionSystem = rememberCollisionSystem(view),
    cameraManipulator: CameraGestureDetector.CameraManipulator? = rememberDefaultCameraManipulator(cameraNode),
    viewNodeWindowManager: ViewNode.WindowManager? = null,
    surfaceMirrorer: SurfaceMirrorer? = null,
    onGestureListener: GestureDetector.OnGestureListener? = rememberOnGestureListener(),
    onTouchEvent: ((e: MotionEvent, hitResult: HitResult?) -> Boolean)? = null,
    activity: ComponentActivity? = LocalContext.current as? ComponentActivity,
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    onFrame: ((frameTimeNanos: Long) -> Unit)? = null,
    content: (@Composable SceneScope.() -> Unit)? = null
) = SceneView(
    modifier = modifier,
    surfaceType = surfaceType,
    engine = engine,
    modelLoader = modelLoader,
    materialLoader = materialLoader,
    environmentLoader = environmentLoader,
    view = view,
    isOpaque = isOpaque,
    frameRatePolicy = frameRatePolicy,
    renderInvalidator = renderInvalidator,
    renderQuality = renderQuality,
    autoCenterContent = autoCenterContent,
    autoFitContent = autoFitContent,
    framingPadding = framingPadding,
    fitMode = fitMode,
    animationEnvelope = animationEnvelope,
    contentPadding = contentPadding,
    clipToContentPadding = clipToContentPadding,
    renderer = renderer,
    scene = scene,
    environment = environment,
    mainLightNode = mainLightNode,
    fillLightNode = fillLightNode,
    cameraNode = cameraNode,
    collisionSystem = collisionSystem,
    cameraManipulator = cameraManipulator,
    viewNodeWindowManager = viewNodeWindowManager,
    surfaceMirrorer = surfaceMirrorer,
    onGestureListener = onGestureListener,
    onTouchEvent = onTouchEvent,
    activity = activity,
    lifecycle = lifecycle,
    onFrame = onFrame,
    content = content,
    onAnimationFrame = null,
)

/**
 * Binary-compatibility shim for the descriptor published before `disallowParentIntercept` was
 * added (#3898). The Compose compiler puts every parameter in the JVM signature, so the new
 * parameter retyped the function: this keeps a library compiled against the previous signature
 * linking, with parent interception allowed (`false`).
 */
@Deprecated(
    "Binary-compatibility overload. Use the SceneView overload that takes `disallowParentIntercept`.",
    level = DeprecationLevel.HIDDEN,
)
@Composable
fun SceneView(
    modifier: Modifier = Modifier,
    surfaceType: SurfaceType = SurfaceType.Surface,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    environmentLoader: EnvironmentLoader = rememberEnvironmentLoader(engine),
    view: View = rememberView(engine),
    isOpaque: Boolean = true,
    frameRatePolicy: FrameRatePolicy = FrameRatePolicy.OnDemand(),
    renderInvalidator: RenderInvalidator? = null,
    renderQuality: RenderQuality = RenderQuality.Default,
    autoCenterContent: Boolean = true,
    autoFitContent: Boolean = false,
    framingPadding: Float = DEFAULT_FRAMING_PADDING,
    fitMode: FitMode? = null,
    animationEnvelope: AnimationEnvelope? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    clipToContentPadding: Boolean = false,
    renderer: Renderer = rememberRenderer(engine),
    scene: Scene = rememberScene(engine),
    environment: Environment = rememberEnvironment(environmentLoader, isOpaque = isOpaque),
    mainLightNode: LightNode? = rememberEnvironmentMainLight(engine, environment),
    fillLightNode: LightNode? = rememberEnvironmentFillLight(engine, environment),
    cameraNode: CameraNode = rememberCameraNode(engine),
    collisionSystem: CollisionSystem = rememberCollisionSystem(view),
    cameraManipulator: CameraGestureDetector.CameraManipulator? = rememberDefaultCameraManipulator(cameraNode),
    viewNodeWindowManager: ViewNode.WindowManager? = null,
    surfaceMirrorer: SurfaceMirrorer? = null,
    onGestureListener: GestureDetector.OnGestureListener? = rememberOnGestureListener(),
    onTouchEvent: ((e: MotionEvent, hitResult: HitResult?) -> Boolean)? = null,
    activity: ComponentActivity? = LocalContext.current as? ComponentActivity,
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    onFrame: ((frameTimeNanos: Long) -> Unit)? = null,
    onAnimationFrame: ((frameTimeNanos: Long) -> Unit)? = null,
    content: (@Composable SceneScope.() -> Unit)? = null
) = SceneView(
    modifier = modifier,
    surfaceType = surfaceType,
    engine = engine,
    modelLoader = modelLoader,
    materialLoader = materialLoader,
    environmentLoader = environmentLoader,
    view = view,
    isOpaque = isOpaque,
    frameRatePolicy = frameRatePolicy,
    renderInvalidator = renderInvalidator,
    renderQuality = renderQuality,
    autoCenterContent = autoCenterContent,
    autoFitContent = autoFitContent,
    framingPadding = framingPadding,
    fitMode = fitMode,
    animationEnvelope = animationEnvelope,
    contentPadding = contentPadding,
    clipToContentPadding = clipToContentPadding,
    renderer = renderer,
    scene = scene,
    environment = environment,
    mainLightNode = mainLightNode,
    fillLightNode = fillLightNode,
    cameraNode = cameraNode,
    collisionSystem = collisionSystem,
    cameraManipulator = cameraManipulator,
    viewNodeWindowManager = viewNodeWindowManager,
    surfaceMirrorer = surfaceMirrorer,
    onGestureListener = onGestureListener,
    onTouchEvent = onTouchEvent,
    activity = activity,
    lifecycle = lifecycle,
    onFrame = onFrame,
    onAnimationFrame = onAnimationFrame,
    disallowParentIntercept = false,
    content = content,
)

/**
 * @deprecated Use [SceneView] instead. This function is a direct alias provided for backward
 * compatibility with code written against earlier SceneView versions.
 */
@Deprecated("Use SceneView instead", ReplaceWith("SceneView(modifier, surfaceType, engine, modelLoader, materialLoader, environmentLoader, view, isOpaque, renderer, scene, environment, mainLightNode, cameraNode, collisionSystem, cameraManipulator, viewNodeWindowManager, onGestureListener, onTouchEvent, activity, lifecycle, onFrame, content)"))
@Composable
fun Scene(
    modifier: Modifier = Modifier,
    surfaceType: SurfaceType = SurfaceType.Surface,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    environmentLoader: EnvironmentLoader = rememberEnvironmentLoader(engine),
    view: View = rememberView(engine),
    isOpaque: Boolean = true,
    frameRatePolicy: FrameRatePolicy = FrameRatePolicy.OnDemand(),
    renderQuality: RenderQuality = RenderQuality.Default,
    autoCenterContent: Boolean = true,
    autoFitContent: Boolean = false,
    framingPadding: Float = DEFAULT_FRAMING_PADDING,
    fitMode: FitMode? = null,
    animationEnvelope: AnimationEnvelope? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    clipToContentPadding: Boolean = false,
    renderer: Renderer = rememberRenderer(engine),
    scene: Scene = rememberScene(engine),
    environment: Environment = rememberEnvironment(environmentLoader, isOpaque = isOpaque),
    mainLightNode: LightNode? = rememberEnvironmentMainLight(engine, environment),
    fillLightNode: LightNode? = rememberEnvironmentFillLight(engine, environment),
    cameraNode: CameraNode = rememberCameraNode(engine),
    collisionSystem: CollisionSystem = rememberCollisionSystem(view),
    cameraManipulator: CameraGestureDetector.CameraManipulator? = rememberDefaultCameraManipulator(cameraNode),
    viewNodeWindowManager: ViewNode.WindowManager? = null,
    onGestureListener: GestureDetector.OnGestureListener? = rememberOnGestureListener(),
    onTouchEvent: ((e: MotionEvent, hitResult: HitResult?) -> Boolean)? = null,
    activity: ComponentActivity? = LocalContext.current as? ComponentActivity,
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    onFrame: ((frameTimeNanos: Long) -> Unit)? = null,
    content: (@Composable SceneScope.() -> Unit)? = null
) = SceneView(
    modifier = modifier,
    surfaceType = surfaceType,
    engine = engine,
    modelLoader = modelLoader,
    materialLoader = materialLoader,
    environmentLoader = environmentLoader,
    view = view,
    isOpaque = isOpaque,
    frameRatePolicy = frameRatePolicy,
    renderQuality = renderQuality,
    autoCenterContent = autoCenterContent,
    autoFitContent = autoFitContent,
    framingPadding = framingPadding,
    fitMode = fitMode,
    animationEnvelope = animationEnvelope,
    contentPadding = contentPadding,
    clipToContentPadding = clipToContentPadding,
    renderer = renderer,
    scene = scene,
    environment = environment,
    mainLightNode = mainLightNode,
    fillLightNode = fillLightNode,
    cameraNode = cameraNode,
    collisionSystem = collisionSystem,
    cameraManipulator = cameraManipulator,
    viewNodeWindowManager = viewNodeWindowManager,
    onGestureListener = onGestureListener,
    onTouchEvent = onTouchEvent,
    activity = activity,
    lifecycle = lifecycle,
    onFrame = onFrame,
    content = content
)
