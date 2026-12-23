package io.github.sceneview.ar.camera

import android.util.Log
import androidx.compose.ui.graphics.Color
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndexBuffer
import com.google.android.filament.IndexBuffer.Builder.IndexType
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene
import com.google.android.filament.Texture
import com.google.android.filament.Texture.PixelBufferDescriptor
import com.google.android.filament.TextureSampler
import com.google.android.filament.VertexBuffer
import com.google.ar.core.Config
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Coordinates3d
import com.google.ar.core.Frame
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import dev.romainguy.kotlin.math.Float3
import io.github.sceneview.ar.arcore.ARSession
import io.github.sceneview.ar.arcore.readableDepthMode
import io.github.sceneview.ar.arcore.semanticImage
import io.github.sceneview.ar.depth.DepthOcclusionFilter
import io.github.sceneview.ar.depth.GroundContacts
import io.github.sceneview.ar.node.ARFogConfig
import io.github.sceneview.components.RenderableComponent
import io.github.sceneview.components.RenderableInstance
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.material.materialOrNull
import io.github.sceneview.material.setExternalTexture
import io.github.sceneview.material.setParameter
import io.github.sceneview.material.setTexture
import io.github.sceneview.math.Transform
import io.github.sceneview.safeDestroyEntity
import io.github.sceneview.safeDestroyIndexBuffer
import io.github.sceneview.safeDestroyRenderable
import io.github.sceneview.safeDestroyTexture
import io.github.sceneview.safeDestroyVertexBuffer
import io.github.sceneview.safeRecycleEntity
import io.github.sceneview.texture.TextureSamplerExternal
import io.github.sceneview.utils.OpenGL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executor

const val kUVTransformParameter = "uvTransform"
const val kCameraTextureParameter = "cameraTexture"
const val kDepthTextureParameter = "depthTexture"

// People occlusion (issue #1761). The `personTexture` sampler holds the binary PERSON mask
// derived from ARCore Scene Semantics — see `camera_stream_person_occlusion.mat`.
const val kPersonTextureParameter = "personTexture"

// Environment-aware AR fog (issue #1717). Parameter names match the
// `camera_stream_depth.mat` declarations 1:1 so the Filament binding is a
// straight pass-through. Defaults mirror `FogNode`'s virtual-fog defaults so
// real + virtual fog visually align out of the box.
const val kFogEnabledParameter = "fogEnabled"
const val kFogColorParameter = "fogColor"
const val kFogDensityParameter = "fogDensity"
const val kFogStartParameter = "fogStart"
const val kFogEndParameter = "fogEnd"

// Contact grounding (occlusion rule 4, see `camera_stream_depth.mat`): the placed object's
// contact in view space. `groundNormal.w` is the 0/1 gate; 0, the default, turns it off.
internal const val kGroundContactParameter = "groundContact"
internal const val kGroundNormalParameter = "groundNormal"

// Electronic image stabilization (#2728): `true` makes the camera materials sample the
// homogeneous EIS coordinates in CUSTOM0 instead of UV0. Absent from custom legacy materials.
internal const val kImageStabilizationParameter = "imageStabilizationEnabled"

/**
 * Renders the live AR camera feed as the scene background using Filament.
 *
 * The camera stream owns OpenGL external textures that receive frames from ARCore, and a
 * full-screen Filament renderable that draws the active texture behind all scene content.
 * It also supports **depth occlusion** — when enabled, virtual objects are correctly hidden
 * behind real-world surfaces using the ARCore depth image — and **people occlusion**
 * ([isPersonOcclusionEnabled], #1761) — virtual content is hidden behind real people using
 * the ARCore Scene Semantics `PERSON`-class segmentation mask.
 * Electronic image stabilization uses ARCore's per-frame compensated geometry and homogeneous
 * camera texture coordinates, so live EIS configuration changes preserve registration (#2728).
 *
 * Typically created via [rememberARCameraStream] and passed to `ARSceneView(cameraStream = ...)`.
 *
 * @param materialLoader               [MaterialLoader] for creating the camera background materials.
 * @param standardMaterialFile         Asset path for the flat (non-depth) camera material.
 * @param depthOcclusionMaterialFile   Asset path for the depth-aware occlusion material.
 * @param personOcclusionMaterialFile  Asset path for the Scene Semantics people-occlusion material.
 */
open class ARCameraStream(
    private val materialLoader: MaterialLoader,
    standardMaterialFile: String = "materials/camera_stream_flat.filamat",
    depthOcclusionMaterialFile: String = "materials/camera_stream_depth.filamat",
    personOcclusionMaterialFile: String = "materials/camera_stream_person_occlusion.filamat",
) : RenderableComponent {

    final override val engine: Engine = materialLoader.engine

    final override val entity = EntityManager.get().create()

    /**
     * The Filament [Scene] this stream's [entity] is currently registered in, or `null` (#2877).
     *
     * Tracked by `ARSceneView` so [destroy] can un-register the entity before recycling its id.
     * Recycling an id the scene still holds would let Filament reissue it while the scene
     * renders whatever renderable is built on it next — the same hazard [io.github.sceneview
     * .node.Node.attachedScene] guards against (#2859 / #2872).
     */
    internal var attachedScene: Scene? = null

    // A native teardown or a direct Filament call can move the quad even without a SceneView
    // generation change (#5805). Resolve by entity before every component read or write.
    override val renderableInstance: RenderableInstance
        get() = renderableManager.getInstance(entity)

    /**
     * Passing multiple textures allows for a multithreaded rendering pipeline
     */
    val cameraTextureIds = IntArray(6) { OpenGL.createExternalTextureId() }

    /**
     * Textures buffer
     */
    var cameraTextures: Map<Int, Texture> = cameraTextureIds.associateWith { cameraTextureId ->
        Texture.Builder().sampler(Texture.Sampler.SAMPLER_EXTERNAL)
            .format(Texture.InternalFormat.RGB16F)
            .importTexture(cameraTextureId.toLong())
            .build(engine)
    }

    /**
     * The current ARCore frame texture. As ARCore rotates textures, the stream updates the
     * material bound to primitive 0 through [setMaterialInstanceAt] or [materialInstance].
     * A material bound directly via [RenderableManager.setMaterialInstanceAt] bypasses the
     * stream's cached binding and will not receive subsequent camera textures.
     */
    var cameraTexture: Texture = checkNotNull(cameraTextures[cameraTextureIds[0]]) {
            "Camera texture not found for ID ${cameraTextureIds[0]}"
        }
        set(value) {
            if (field != value) {
                cameraMaterial.setParameter(kCameraTextureParameter, value, cameraSampler)
                field = value
            }
        }

    /**
     * Extracted texture from the session depth image.
     *
     * Sized lazily — ARCore's depth resolution (typically 160×120 in
     * [Config.DepthMode.AUTOMATIC]) is not known until the first depth frame arrives, and a
     * Filament [Texture] is immutable-size. The texture is (re)built by [update] the first
     * time a depth image lands, and again if the resolution ever changes (display rotation,
     * camera-config switch), exactly like [personMaskTexture].
     *
     * Starts as a 1×1 placeholder so the occlusion materials always have a valid sampler
     * bound — a 1×1 RG8 texel of value 0 decodes to `depth_mm == 0`, which
     * `camera_stream_depth.mat` already treats as "no depth available", so occlusion is a
     * clean no-op until the first real depth image lands.
     *
     * ⚠️ The explicit `width`/`height` are load-bearing (#1617). Filament's `Texture.Builder`
     * defaults to 1×1, and the `setImage(engine, level, descriptor)` overload uploads
     * `getWidth(level)`×`getHeight(level)` texels — so an unsized texture silently consumed
     * only the depth image's FIRST texel and sampled that single value across the whole
     * screen. Every fragment got the same real-world depth, which is why "DEPTH ON" appeared
     * to do nothing: whichever side of that constant the virtual model fell on, it was
     * uniformly in front of (or behind) the entire real world.
     */
    var depthTexture: Texture =
        Texture.Builder().width(1).height(1)
            .sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.RG8)
            .levels(1).build(engine).also { it.clearDepthPixel() }
        private set

    // Current dimensions of [depthTexture]. (0, 0) means "still the 1×1 placeholder, never
    // had a real depth image yet". A resolution change rebuilds the texture.
    private var depthWidth = 0
    private var depthHeight = 0

    /** Temporal filter between ARCore's depth image and [depthTexture] — see [updateDepth]. */
    internal val depthFilter = DepthOcclusionFilter()

    // Upload buffers handed back by Filament's upload-completed callback (any thread).
    private val depthUploadBuffers = ConcurrentLinkedQueue<ByteBuffer>()

    /**
     * (Re)builds [depthTexture] at [width]×[height] when the depth resolution first becomes
     * known or later changes (display rotation, camera-config switch), and rebinds it on both
     * occlusion materials. A no-op when the size already matches, so [update] can call it on
     * every depth frame: in steady state this runs a handful of times per session, never
     * per-frame.
     *
     * A Filament [Texture] is immutable-size, hence destroy + rebuild rather than resize.
     * Both occlusion material instances sample `depthTexture`, so both must be rebound or one
     * of them keeps sampling the destroyed handle.
     *
     * `internal` rather than private so the regression test for #1617 can assert the resize
     * on a real Filament engine without an ARCore session — the bug was precisely that this
     * never happened and the texture stayed 1×1.
     */
    internal fun ensureDepthTexture(width: Int, height: Int) {
        if (depthWidth == width && depthHeight == height) return

        val previous = depthTexture
        depthTexture = Texture.Builder().width(width).height(height)
            .sampler(Texture.Sampler.SAMPLER_2D)
            .format(Texture.InternalFormat.RG8)
            .levels(1).build(engine)
        depthWidth = width
        depthHeight = height
        depthOcclusionMaterial.defaultInstance
            .setTexture(kDepthTextureParameter, depthTexture, depthSampler)
        personOcclusionMaterial.defaultInstance
            .setTexture(kDepthTextureParameter, depthTexture, depthSampler)
        engine.safeDestroyTexture(previous)
    }

    /**
     * ### Flat camera material
     */
    val standardMaterial = materialLoader.createMaterial(standardMaterialFile).apply {
        defaultInstance.apply {
            setParameter(kUVTransformParameter, Transform())
            setExternalTexture(kCameraTextureParameter, cameraTexture)
        }
    }

    // The material itself survives a component move. Reuse it and its sampler for the rotating
    // textures instead of allocating a Filament wrapper and a sampler on every frame.
    private var cameraMaterial = standardMaterial.defaultInstance
    private val cameraSampler = TextureSamplerExternal()

    /**
     * ### Depth occlusion material
     *
     * Also carries the environment-aware AR fog parameters (issue #1717).
     * Fog is initialised disabled with the same defaults as
     * [io.github.sceneview.node.FogNode] so the material is a strict superset
     * of the previous depth-only behaviour. Drive the fog from the public
     * [io.github.sceneview.ar.node.ARFogNode] composable, or set
     * [arFog] imperatively.
     */
    var depthOcclusionMaterial = materialLoader.createMaterial(depthOcclusionMaterialFile).apply {
        defaultInstance.apply {
            setParameter(kUVTransformParameter, Transform())
            setExternalTexture(kCameraTextureParameter, cameraTexture)
            setTexture(kDepthTextureParameter, depthTexture, depthSampler)
            // Fog defaults — match `FogNode`'s defaults for parameter parity.
            setParameter(kFogEnabledParameter, 0f)
            setParameter(kFogColorParameter, Float3(0.8f, 0.866f, 1.0f))
            setParameter(kFogDensityParameter, 0.05f)
            setParameter(kFogStartParameter, 0f)
            setParameter(kFogEndParameter, 30f)
        }
        disableGroundContact(this)
    }

    /**
     * Single-channel `R8` texture holding the binary PERSON occlusion mask (issue #1761).
     *
     * Re-uploaded every frame from [PersonMask.build] while [isPersonOcclusionEnabled] is
     * `true`: `255` where ARCore Scene Semantics classified the pixel as `PERSON`, `0`
     * elsewhere.
     *
     * Sized lazily — ARCore's semantic image resolution (typically 256×144) is not known
     * until the first frame, and a Filament [Texture] is immutable-size. The texture is
     * (re)built by [updatePersonMask] the first time a semantic image arrives, and again if
     * the resolution ever changes (display rotation, camera-config switch). Starts as a
     * 1×1 placeholder so the material always has a valid sampler bound. Its texel is written
     * to 0, "no person", so people occlusion hides nothing until the first real mask lands: a
     * texture that is never written holds whatever the GPU left there, and 255 would hide every
     * virtual object.
     */
    var personMaskTexture: Texture =
        Texture.Builder().width(1).height(1)
            .sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.R8)
            .levels(1).build(engine).also { it.clearPersonPixel() }
        private set

    // Current dimensions of [personMaskTexture]. (0, 0) means "still the 1×1 placeholder,
    // never had a real semantic image yet". A resolution change rebuilds the texture.
    private var personMaskWidth = 0
    private var personMaskHeight = 0

    /**
     * ### People occlusion material (issue #1761)
     *
     * Strict superset of [depthOcclusionMaterial]: keeps the ARCore depth-occlusion path and
     * the environment-aware fog verbatim, and additionally samples [personMaskTexture] — the
     * Scene Semantics `PERSON`-class mask — to push the camera fragment to the near plane
     * wherever a real person is detected, so virtual geometry behind the person is
     * depth-tested away.
     *
     * Selected over [depthOcclusionMaterial] when [isPersonOcclusionEnabled] is `true`.
     */
    var personOcclusionMaterial =
        materialLoader.createMaterial(personOcclusionMaterialFile).apply {
            defaultInstance.apply {
                setParameter(kUVTransformParameter, Transform())
                setExternalTexture(kCameraTextureParameter, cameraTexture)
                setTexture(kDepthTextureParameter, depthTexture, depthSampler)
                setTexture(kPersonTextureParameter, personMaskTexture)
                // Fog defaults — match `FogNode`'s defaults for parameter parity.
                setParameter(kFogEnabledParameter, 0f)
                setParameter(kFogColorParameter, Float3(0.8f, 0.866f, 1.0f))
                setParameter(kFogDensityParameter, 0.05f)
                setParameter(kFogStartParameter, 0f)
                setParameter(kFogEndParameter, 30f)
            }
            disableGroundContact(this)
        }

    /**
     * Environment-aware AR fog config (issue #1717).
     *
     * Set to a non-null value to fade distant real-world geometry into a
     * coloured haze using the ARCore depth image. Mirrors the parameter set of
     * [io.github.sceneview.node.FogNode] (`color`, `density`, `start`, `end`)
     * so the same numbers fog both the real world and virtual geometry
     * consistently.
     *
     * Requires [isDepthOcclusionEnabled] to be `true` — without depth pixels
     * we have nothing to drive the per-pixel fog factor. The setter does NOT
     * force depth occlusion on, since some callers may want to gate both
     * flags on the same user toggle; ensure both are set together.
     *
     * Default `null` keeps fog disabled at zero shader cost (the fog mix
     * collapses to a no-op via `fogEnabled = 0`).
     */
    var arFog: ARFogConfig? = null
        set(value) {
            field = value
            applyARFog(value)
        }

    private fun applyARFog(config: ARFogConfig?) {
        // Both the depth and the people-occlusion materials carry the identical fog
        // parameter set (`camera_stream_person_occlusion.mat` is a strict superset of
        // `camera_stream_depth.mat`). Drive both so fog stays consistent regardless of
        // which occlusion material is currently bound.
        for (instance in listOf(
            depthOcclusionMaterial.defaultInstance,
            personOcclusionMaterial.defaultInstance
        )) {
            instance.apply {
                if (config == null || !config.enabled) {
                    setParameter(kFogEnabledParameter, 0f)
                    return@apply
                }
                setParameter(kFogEnabledParameter, 1f)
                // Compose Color is sRGB; the shader does its haze blend in the
                // pre-tone-mapped space the shader decodes into with
                // `inverseViewTonemapSRGB(camera, true)` (#3338, #5219).
                // Use the linear components straight (`red`/`green`/`blue` on
                // Compose Color are already in the colour-space's component
                // domain) — matches how `FogNode` writes to `fogOptions.color`.
                setParameter(
                    kFogColorParameter,
                    Float3(config.color.red, config.color.green, config.color.blue)
                )
                setParameter(kFogDensityParameter, config.density.coerceIn(0f, 1f))
                setParameter(kFogStartParameter, config.start.coerceAtLeast(0f))
                setParameter(kFogEndParameter, config.end.coerceAtLeast(config.start + 0.001f))
            }
        }
    }

    /**
     * Depending on [isDepthOcclusionEnabled] and device Depth compatibility
     */
    override fun setMaterialInstances(materialInstance: MaterialInstance) {
        materialInstance.setExternalTexture(kCameraTextureParameter, cameraTexture)
        super.setMaterialInstances(materialInstance)
    }

    /**
     * Use this method or the stream's [materialInstance], [materialInstances] or
     * [setMaterialInstances] to keep [cameraTexture] and EIS updates on the bound instance.
     */
    override fun setMaterialInstanceAt(primitiveIndex: Int, materialInstance: MaterialInstance) {
        super.setMaterialInstanceAt(primitiveIndex, materialInstance)
        if (primitiveIndex == 0) {
            cameraMaterial = materialInstance
            stabilizationFlag.bind(materialInstance)
        }
    }

    /**
     * ### Enable the depth occlusion material
     *
     * This will process the incoming DepthImage to occlude virtual objects behind real world
     * objects.
     *
     * In ARSceneView, request [Config.DepthMode.AUTOMATIC] or [Config.DepthMode.RAW_DEPTH_ONLY]
     * explicitly via `depthMode` or `sessionConfiguration`. Depth requested implicitly for plane
     * marks leaves this flag intact and supplies no depth pixels to the camera material.
     *
     * Disable this value to apply the standard camera material to the CameraStream.
     *
     * Prefer [Config.DepthMode.AUTOMATIC]: its smoothed depth is dense, where raw depth leaves
     * holes on every untextured surface.
     *
     * ### What occludes, and what does not
     *
     *  - The depth is filtered over time ([DepthOcclusionFilter]): a frame with no new depth
     *    keeps the last one, one-image swings on thin or white occluders are ignored, noise on
     *    floors and walls is averaged.
     *  - The real world must be nearer than the virtual surface by a tolerance that grows with
     *    distance (3 cm + 2 % + 1 %/m, so 6 cm at 1 m, 27 cm at 4 m), a hard limit: a model
     *    standing on the floor, a shadow lying on it, is never cut by the floor's own noise.
     *  - Beyond 5 m the real world progressively stops occluding (dithered), and from 8 m it
     *    never does: phone depth that far is a guess.
     *  - Around an object placed with `AutoPlacementModel`, measured depth up to 10 cm nearer
     *    than the surface it stands on counts as that surface: the floor's noise never cuts its
     *    contact shadow or its placement ring, and a real object 30 cm in front still hides them.
     *  - Untextured surfaces (a white wall, a door frame) have little depth of their own: ARCore
     *    fills them from their edges, which is right on a flat wall and wrong on a bare one seen
     *    from too close. That is a limit of motion-stereo depth, not of this renderer.
     *
     * ### Depth buffer lifecycle (#1757)
     *
     * The ARCore depth [com.google.ar.core.Image] is copied into the filter and closed in the
     * same frame; Filament uploads from a buffer of our own, recycled by the upload-completed
     * callback. Toggling this property or [destroy] while an upload is in flight is safe: no
     * ARCore image is held by it.
     */
    var isDepthOcclusionEnabled = false
        set(value) {
            if (field != value) {
                field = value
                applyOcclusionMaterial()
                applyCameraStreamPriority()
            }
        }

    /**
     * ### Enable people occlusion (issue #1761)
     *
     * Occludes virtual objects behind **real people** using ARCore's Scene Semantics
     * `PERSON`-class segmentation mask. When a real person walks in front of a placed virtual
     * object, the object is correctly hidden — the flagship cross-ecosystem AR effect (ARKit
     * `ARFrame.segmentationBuffer`, AR Foundation `AROcclusionManager`, Niantic Lightship).
     *
     * Enabling this selects [personOcclusionMaterial], which is a strict superset of
     * [depthOcclusionMaterial]: it keeps the depth-occlusion path (static real-world geometry
     * still occludes correctly) and additionally pushes the camera fragment to the near
     * plane wherever the PERSON mask is set. People occlusion therefore **implies depth
     * occlusion** — when this is `true` the depth material is never selected even if
     * [isDepthOcclusionEnabled] is also `true`.
     *
     * ## Requirements
     *
     * Requires the ARCore [Session] to be configured with
     * [Config.SemanticMode.ENABLED] — without it [com.google.ar.core.Frame.acquireSemanticImage]
     * never produces a mask and the camera feed shows through un-occluded. SceneView does NOT
     * auto-enable `Config.SemanticMode`; set it in your `sessionConfiguration` block (or via
     * `ARSceneView(semanticMode = …)`).
     *
     * ## Caveats (be honest with users)
     *
     * Scene Semantics is ARCore's only segmentation surface and it carries real limits:
     *
     *  - **Outdoor scenes only.** The on-device ML model has no indoor training data — indoor
     *    people may not be classified at all. Devices without the model silently downgrade
     *    `SemanticMode` to `DISABLED` and this path is a no-op.
     *  - **Coarse resolution.** The semantic raster is typically 256×144 — the person cutout
     *    edge is blocky compared with ARKit's dedicated person-segmentation model.
     *  - **Latency.** The mask trails fast motion by a frame or two.
     *
     * For a hard cutout against authored geometry (window frames, virtual aquarium walls)
     * use [io.github.sceneview.loaders.MaterialLoader.createOcclusionInstance] instead.
     *
     * Disable this value (and [isDepthOcclusionEnabled]) to apply the standard flat camera
     * material.
     */
    var isPersonOcclusionEnabled = false
        set(value) {
            if (field != value) {
                field = value
                applyOcclusionMaterial()
                applyCameraStreamPriority()
            }
        }

    /**
     * ### Let occluder meshes cut into the camera feed
     *
     * Draws the camera feed **first** instead of last, so a mesh using
     * [io.github.sceneview.loaders.MaterialLoader.createOcclusionInstance] shows the camera
     * through it instead of a black hole.
     *
     * An occluder mesh is geometry you model yourself (a pool's hull, the frame of a hole in
     * a wall) — not the mesh ARKit reconstructs from the real world for its occlusion. It
     * writes depth and no colour. By default the flat camera feed is drawn
     * after everything else, at the far plane, so wherever an occluder mesh wrote depth the
     * feed fails the depth test and the pixel keeps the clear colour. With this flag on, the
     * feed is already on screen when the occluder mesh is drawn, and the mesh only hides the
     * virtual content behind it: a pool dug into the lawn, a hole cut into a wall, a crate
     * half-sunk into the floor.
     *
     * The occluder mesh itself needs:
     *  - `setPriority(ARCameraStream.OCCLUDER_PRIORITY)` — drawn after the camera feed and
     *    before the content it hides (default priority 4). Content drawn before an occluder
     *    mesh is not hidden by it;
     *  - `isTouchable = false`, so taps reach the ground behind it.
     *
     * ```kotlin
     * val cameraStream = rememberARCameraStream(materialLoader) {
     *     createARCameraStream(materialLoader).apply { isOccluderMeshEnabled = true }
     * }
     * MeshNode(
     *     primitiveType = RenderableManager.PrimitiveType.TRIANGLES,
     *     vertexBuffer = shell.vertexBuffer, indexBuffer = shell.indexBuffer,
     *     materialInstance = remember(materialLoader) { materialLoader.createOcclusionInstance() },
     *     apply = { setPriority(ARCameraStream.OCCLUDER_PRIORITY); isTouchable = false },
     * )
     * ```
     *
     * Leave [isDepthOcclusionEnabled] off for content meant to sit *below* the real ground:
     * the real ground's depth would hide it. Depth and people occlusion already draw the feed
     * first, so this flag changes nothing while either is on. Cost: the feed is no longer
     * skipped where virtual content covers it (one full-screen overdraw).
     */
    var isOccluderMeshEnabled = false
        set(value) {
            if (field != value) {
                field = value
                applyCameraStreamPriority()
            }
        }

    /**
     * Selects the camera-background material from the current [isPersonOcclusionEnabled] /
     * [isDepthOcclusionEnabled] flags. People occlusion wins because its material already
     * subsumes the depth-occlusion behaviour.
     */
    private fun applyOcclusionMaterial() {
        setMaterialInstances(
            when {
                isPersonOcclusionEnabled -> personOcclusionMaterial.defaultInstance
                isDepthOcclusionEnabled -> depthOcclusionMaterial.defaultInstance
                else -> standardMaterial.defaultInstance
            }
        )
    }

    /**
     * Coarse-level draw ordering for the camera-stream renderable (issue #1617).
     *
     * The two camera materials require **opposite** draw orders:
     *
     *  - **Flat** (`camera_stream_flat.mat`): an opaque background that does NOT
     *    write `gl_FragDepth`. Drawing it **last** ([CAMERA_PRIORITY_BACKGROUND])
     *    lets the early-Z reject every texel already covered by virtual geometry,
     *    so the camera feed only fills the uncovered pixels — minimal overdraw.
     *
     *  - **Depth / person occlusion** (`camera_stream_depth.mat`,
     *    `camera_stream_person_occlusion.mat`): writes the real-world per-pixel
     *    depth into the z-buffer via `gl_FragDepth`. For virtual geometry to be
     *    *occluded* by real surfaces (or by real people, #1761), that real-world
     *    depth MUST already be in the buffer when the virtual objects are
     *    depth-tested — i.e. the camera quad has to draw **first**
     *    ([CAMERA_PRIORITY_DEPTH_PRIME]). Drawing it last (the old fixed
     *    `priority(7)`) wrote the real-world depth *after* every virtual object
     *    had already passed its depth test against an empty buffer, so nothing
     *    was ever occluded — the user-visible symptom in #1617.
     *
     *  - **Occluder meshes** ([isOccluderMeshEnabled]): the flat material again, drawn
     *    **first** so it is already in the colour buffer when an occluder mesh writes
     *    depth over it.
     *
     * Filament's `RenderableManager` priority runs 0 (drawn first) … 7 (drawn
     * last); this is a JNI call so it must run on the main thread, which is
     * guaranteed because [isDepthOcclusionEnabled] / [isPersonOcclusionEnabled] /
     * [isOccluderMeshEnabled] are only ever set from the composable / main-thread
     * setup path.
     */
    private fun applyCameraStreamPriority() {
        setPriority(
            cameraStreamPriority(
                depthOcclusion = isDepthOcclusionEnabled,
                personOcclusion = isPersonOcclusionEnabled,
                occluderMesh = isOccluderMeshEnabled,
            )
        )
    }

    private val coordinates = CameraStreamCoordinates(CAMERA_VERTICES)
    private val coordinateUploads = CameraStreamUploadRing(VERTEX_COUNT)
    private var pendingDisplayGeometryChange = false

    // Whether the bound material declares the EIS flag is resolved when it is bound, never per
    // frame: since Filament 1.77 the `materialInstance` read back from the renderable has a null
    // `material`, and the per-frame `hasParameter` on it threw on every frame (#5091).
    private val stabilizationFlag = CameraStreamStabilizationFlag<MaterialInstance>(
        accepts = ::acceptsImageStabilizationFlag,
        write = { instance, enabled -> instance.setParameter(kImageStabilizationParameter, enabled) },
    )

    // Allocated once: [update] points them at the current frame instead of capturing it in two
    // new lambdas every frame.
    private var transformFrame: Frame? = null
    private val transform3d: (FloatBuffer, Coordinates3d, FloatBuffer) -> Unit =
        { input, outputType, output ->
            checkNotNull(transformFrame).transformCoordinates3d(
                Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, input, outputType, output
            )
        }
    private val transform2d: (Coordinates2d, FloatBuffer, FloatBuffer) -> Unit =
        { inputType, input, output ->
            checkNotNull(transformFrame).transformCoordinates2d(
                inputType, input, Coordinates2d.TEXTURE_NORMALIZED, output
            )
        }

    private val vertexBuffer: VertexBuffer =
        VertexBuffer.Builder().vertexCount(VERTEX_COUNT).bufferCount(3).attribute(
            VertexBuffer.VertexAttribute.POSITION,
            POSITION_BUFFER_INDEX,
            VertexBuffer.AttributeType.FLOAT3,
            0,
            CAMERA_VERTICES.size / VERTEX_COUNT * FLOAT_SIZE_IN_BYTES
        ).attribute(
            VertexBuffer.VertexAttribute.UV0,
            UV_BUFFER_INDEX,
            VertexBuffer.AttributeType.FLOAT2,
            0,
            CAMERA_UVS.size / VERTEX_COUNT * FLOAT_SIZE_IN_BYTES
        ).attribute(
            VertexBuffer.VertexAttribute.CUSTOM0,
            CAMERA_UV_BUFFER_INDEX,
            VertexBuffer.AttributeType.FLOAT3,
            0,
            3 * FLOAT_SIZE_IN_BYTES
        ).build(engine).apply {
            setBufferAt(engine, POSITION_BUFFER_INDEX, FloatBuffer.wrap(CAMERA_VERTICES))
            // Seed identity UVs at build time (#3373). `update()` overwrites these with the
            // ARCore display-transformed UVs on the first frame, but until that frame lands
            // buffer 1 would otherwise be unset, and Filament draws the quad every frame from
            // the moment the entity joins the scene — with undefined attribute data. On the
            // emulator (no ARCore, so `update()` never runs) that painted a garbage band across
            // the "AR couldn't start" fallback.
            setBufferAt(engine, UV_BUFFER_INDEX, FloatBuffer.wrap(CAMERA_UVS))
            // One immutable initialization snapshot; subsequent uploads use the bounded ring.
            setBufferAt(engine, CAMERA_UV_BUFFER_INDEX,
                FloatBuffer.wrap(FloatArray(coordinates.cameraUvs.capacity()) { coordinates.cameraUvs[it] }))
        }

    // Hoisted into a field so destroy() can free it — building it inline in the
    // RenderableManager.Builder.geometry(...) call dropped the reference and leaked
    // one IndexBuffer per ARSceneView lifecycle (#2039).
    private val indexBuffer: IndexBuffer =
        IndexBuffer.Builder()
            .indexCount(INDICES.size)
            .bufferType(IndexType.USHORT)
            .build(engine)
            .apply {
                // Create screen quad geometry to camera stream to
                setBuffer(engine, ShortBuffer.wrap(INDICES))
            }

    init {
        RenderableManager.Builder(1)
            .castShadows(false)
            .receiveShadows(false)
            .culling(false)
            // Initial priority matches the flat (non-depth) material — drawn
            // last to minimise overdraw. `isDepthOcclusionEnabled`'s setter
            // re-prioritises to `CAMERA_PRIORITY_DEPTH_PRIME` when occlusion is
            // turned on so the depth material draws first and primes the
            // z-buffer (issue #1617).
            .priority(CAMERA_PRIORITY_BACKGROUND)
            .geometry(0,
                RenderableManager.PrimitiveType.TRIANGLES,
                vertexBuffer,
                indexBuffer)
            .material(0, cameraMaterial)
            .build(engine, entity)
        stabilizationFlag.bind(cameraMaterial)

        // Hidden until the first ARCore frame (#3373). The external OES textures created above
        // have no image attached until ARCore writes into them, so sampling them is
        // driver-defined — on the emulator's host-GL translation it returns a constant colour.
        // Drawing the quad in that state paints an arbitrary background over the app's own
        // fallback UI. Stay invisible until `update()` has bound a real camera texture.
        setLayerVisible(false)
    }

    /**
     * Whether ARCore has delivered at least one camera frame, i.e. whether the quad is bound to
     * a real camera texture and real display-transformed UVs (#3373).
     *
     * The renderable is kept out of the render pass until this flips true — see [update].
     *
     * Internal: this is an implementation detail of the visibility gating, not a supported signal
     * for consumers. It is readable from the module's own instrumentation tests because Filament's
     * Java `RenderableManager` exposes `setLayerMask` but no reader for it.
     */
    internal var hasCameraFrame: Boolean = false
        private set

    /**
     * `Frame.timestamp` of the last camera image prepared for drawing; `0` before the first one.
     * `ARSceneView` uses it to wait for a fresh image after a pause or surface loss.
     */
    internal var boundFrameTimestamp: Long = 0L
        private set

    fun update(session: Session, frame: Frame) {
        // Latch a geometry change first: a frame skipped below must not swallow it.
        pendingDisplayGeometryChange = frame.hasDisplayGeometryChanged() || pendingDisplayGeometryChange
        // One JNI read for both uses below.
        val timestamp = frame.timestamp
        // Hot-path audit (#3157): the `cameraTextureName` JNI read is the floor for this surface,
        // not an oversight. `session.setCameraTextureNames(cameraTextureIds)` hands ARCore all 6
        // ids and ARCore rotates through them so the previous frame's texture stays readable while
        // the next one is written. Caching the name would pin one texture and tear. Read it every
        // frame.
        cameraTexture = cameraTextureForFrame(
            timestamp = timestamp,
            textureName = frame.cameraTextureName,
            textures = cameraTextures,
        ) ?: return

        // EIS transforms are valid only while EIS is configured. OFF retains main's 2D path.
        coordinateUploads.acquire()?.let { upload ->
            val mode = session.config.imageStabilizationMode
            transformFrame = frame
            val changed = try {
                coordinates.update(
                    mode = mode,
                    displayGeometryChanged = pendingDisplayGeometryChange,
                    transform3d = transform3d,
                    transform2d = transform2d,
                )
            } catch (e: RuntimeException) {
                upload.cancel()
                throw e
            } finally {
                transformFrame = null
            }
            pendingDisplayGeometryChange = false
            if (changed) {
                upload.copyFrom(coordinates)
                uploadCoordinates(engine, vertexBuffer, upload)
                // Written only when it flips, to the instance resolved at bind time (#5091).
                stabilizationFlag.enabled = mode == Config.ImageStabilizationMode.EIS
            } else {
                upload.cancel()
            }
        }

        // Both the real camera texture and the real UVs are now bound, so the quad is safe to
        // draw. Reveal it once (#3373).
        if (!hasCameraFrame) {
            setLayerVisible(true)
            hasCameraFrame = true
        }
        // A coordinate update failure can leave a newly bound texture with the previous UVs.
        // Keep the old timestamp in that case. The post-resume hold has a timeout.
        boundFrameTimestamp = timestamp

        // Both materials sample depth. Keep the public flags and the person mask intact when
        // only the plane renderer asked for depth. Clear any previous explicit frame as well.
        val planeOnly = (session as? ARSession)?.planeOnlyDepth == true
        if (usesModelDepth(isDepthOcclusionEnabled, isPersonOcclusionEnabled, planeOnly)) {
            updateDepth(session, frame)
        } else if (planeOnly) {
            clearModelDepth()
        } else if (depthFilter.width != 0) {
            // Keep the allocation across ordinary app toggles, but restart temporal filtering.
            depthFilter.reset()
        }

        if (isPersonOcclusionEnabled) {
            updatePersonMask(frame)
        }
    }

    /**
     * The contacts of the placed objects that ground the occlusion around them (rule 4 in
     * `camera_stream_depth.mat`). Set by `ARSceneView`; `null` grounds nothing.
     */
    internal var groundContacts: GroundContacts? = null

    private val groundViewMatrix = FloatArray(16)
    private val groundParameters = FloatArray(8)
    private var groundContactWritten = false

    /**
     * Hands the nearest placed object's contact, in this frame's view space, to both occlusion
     * materials. Called by `ARSceneView` once the frame's anchors and nodes have moved, so the
     * contact is this frame's. ARCore's view matrix is the one
     * [io.github.sceneview.ar.node.ARCameraNode] applies this frame (both read
     * `displayOrientedPose`), so the plane never lags the camera either.
     */
    internal fun updateGroundContact(frame: Frame) {
        val occluding = isDepthOcclusionEnabled || isPersonOcclusionEnabled
        val camera = frame.camera
        val grounded = groundContacts?.takeIf { occluding }?.let { contacts ->
            camera.trackingState == TrackingState.TRACKING &&
                contacts.viewParameters(groundViewMatrix.also { camera.getViewMatrix(it, 0) }, groundParameters)
        } ?: false
        // Nothing to ground two frames in a row: the materials already hold the off state.
        if (!grounded && !groundContactWritten) return
        if (!grounded) groundParameters.fill(0f)
        writeGroundContact(depthOcclusionMaterial)
        writeGroundContact(personOcclusionMaterial)
        groundContactWritten = grounded
    }

    private fun writeGroundContact(material: com.google.android.filament.Material) {
        // A custom occlusion material may not carry the parameters; Filament throws on a miss.
        if (!material.hasParameter(kGroundContactParameter)) return
        val p = groundParameters
        material.defaultInstance.setParameter(kGroundContactParameter, p[0], p[1], p[2], p[3])
        material.defaultInstance.setParameter(kGroundNormalParameter, p[4], p[5], p[6], p[7])
    }

    /**
     * Feeds this frame's ARCore depth through [depthFilter] and uploads the result to
     * [depthTexture].
     *
     * ### Never clear, never reset
     *
     * A frame with no depth (`NotYetAvailableException`, a full image pool) and a frame that
     * hands back the depth image already uploaded (same `Image.timestamp`, the norm on a 60 Hz
     * display in front of a 30 Hz depth stream) upload nothing: the texture keeps the last
     * valid depth. Only a new depth image is filtered and uploaded.
     *
     * ### Lifecycle (#1757)
     *
     * The ARCore image is read once by [DepthOcclusionFilter.update] — a copy into the filter's
     * own state — and closed right here, so ARCore's small depth-image pool is never held by an
     * in-flight GPU upload. Filament uploads asynchronously from a buffer of our own, taken from
     * [depthUploadBuffers] and handed back by the upload-completed callback.
     */
    private fun updateDepth(session: Session, frame: Frame) {
        var isRaw = false
        val depthImage = runCatching {
            when (session.readableDepthMode(session.config)) {
                Config.DepthMode.AUTOMATIC -> frame.acquireDepthImage16Bits()
                Config.DepthMode.RAW_DEPTH_ONLY -> frame.acquireRawDepthImage16Bits().also { isRaw = true }
                else -> {
                    clearModelDepth()
                    return
                }
            }
        }.getOrNull() ?: return
        val changed = depthImage.use { image ->
            val plane = image.planes[0]
            image.width > 0 && image.height > 0 &&
                depthFilter.update(
                    // ARCore reprojects raw depth, measured about ten times a second, to each camera
                    // image: it is as recent as that image. Automatic depth keeps its own time.
                    if (isRaw) frame.timestamp else image.timestamp,
                    plane.buffer, image.width, image.height, plane.rowStride,
                    measurementTimestampNs = image.timestamp,
                )
        }
        if (!changed) return
        logDepthStats(frame.timestamp)

        ensureDepthTexture(depthFilter.width, depthFilter.height)
        val filtered = depthFilter.output
        val upload = depthUploadBuffers.poll()?.takeIf { it.capacity() == filtered.capacity() }
            ?: ByteBuffer.allocateDirect(filtered.capacity()).order(ByteOrder.LITTLE_ENDIAN)
        upload.clear()
        upload.put(filtered.duplicate().apply { clear() })
        upload.flip()
        depthTexture.setImage(
            engine, 0,
            PixelBufferDescriptor(upload, Texture.Format.RG, Texture.Type.UBYTE, 1, 0, 0, 0, null) {
                depthUploadBuffers.offer(upload)
            }
        )
    }

    private fun clearModelDepth() {
        if (depthFilter.width != 0) depthFilter.reset()
        if (depthWidth <= 1) return
        ensureDepthTexture(1, 1)
        depthTexture.clearDepthPixel()
    }

    // Filament 1.77.3 still requires the nested descriptor for Texture.setImage.
    @Suppress("DEPRECATION")
    private fun Texture.clearDepthPixel() {
        setImage(
            engine, 0,
            PixelBufferDescriptor(ByteBuffer.allocateDirect(2), Texture.Format.RG, Texture.Type.UBYTE, 1),
        )
    }

    /** Writes "no person" to the 1×1 placeholder: a new texture's content is undefined. */
    @Suppress("DEPRECATION")
    private fun Texture.clearPersonPixel() {
        setImage(
            engine, 0,
            PixelBufferDescriptor(ByteBuffer.allocateDirect(1), Texture.Format.R, Texture.Type.UBYTE, 1),
        )
    }

    private var lastDepthLogNs = 0L

    /**
     * One debug line per second while `adb shell setprop log.tag.SceneViewDepth DEBUG` is set:
     * the share of the depth map with no depth, and how far the depth image lags the frame.
     */
    private fun logDepthStats(frameTimestampNs: Long) {
        if (!Log.isLoggable(DEPTH_LOG_TAG, Log.DEBUG)) return
        val now = System.nanoTime()
        if (now - lastDepthLogNs < DEPTH_LOG_PERIOD_NS) return
        lastDepthLogNs = now
        Log.d(
            DEPTH_LOG_TAG,
            "depth ${depthFilter.width}x${depthFilter.height} " +
                "holes=${"%.3f".format(depthFilter.holeFraction)} " +
                "lagMs=${(frameTimestampNs - depthFilter.lastTimestampNs) / NS_PER_MS}"
        )
    }

    /**
     * Acquires the ARCore Scene Semantics raster for [frame], bakes it into a binary PERSON
     * mask via [PersonMask.build], and uploads it to [personMaskTexture] (issue #1761).
     *
     * Lifecycle: the semantic [com.google.ar.core.Image] is **caller-owned** — unlike the
     * depth path it is closed immediately after the mask is built, because [PersonMask.build]
     * fully copies the data into a freshly-allocated packed buffer (it must, to drop the row
     * stride and binarise). The packed buffer — not the ARCore image — is what Filament holds
     * until the upload completes, so there is no use-after-close hazard and the ARCore
     * semantic-image pool (only 2–3 slots deep) is freed promptly.
     *
     * Returns silently when semantics are not yet available (first frame after resume, or
     * `Config.SemanticMode.DISABLED`) — the camera feed simply shows through un-occluded.
     */
    private fun updatePersonMask(frame: Frame) {
        val image = frame.semanticImage() ?: return
        val mask: ByteBuffer
        val width: Int
        val height: Int
        try {
            width = image.width
            height = image.height
            if (width <= 0 || height <= 0) return
            val plane = image.planes[0]
            mask = PersonMask.build(
                source = plane.buffer,
                width = width,
                height = height,
                rowStrideBytes = plane.rowStride
            )
        } finally {
            // The ARCore semantic image is fully consumed by `PersonMask.build` above —
            // close it now so the shallow semantic-image pool does not exhaust.
            image.close()
        }

        // (Re)build the texture when the semantic resolution first becomes known or changes
        // (display rotation, camera-config switch). A Filament Texture is immutable-size, so
        // a size change means a destroy + rebuild + rebind on the material instance. This
        // happens at most a handful of times in a session, never per-frame in steady state.
        if (personMaskWidth != width || personMaskHeight != height) {
            engine.safeDestroyTexture(personMaskTexture)
            personMaskTexture = Texture.Builder().width(width).height(height)
                .sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.R8)
                .levels(1).build(engine)
            personMaskWidth = width
            personMaskHeight = height
            personOcclusionMaterial.defaultInstance
                .setTexture(kPersonTextureParameter, personMaskTexture)
        }

        // `mask` is a fresh DirectByteBuffer owned by us — Filament holds it until the
        // upload completes; nothing else references it, so no close/clear coordination is
        // needed beyond letting it go out of scope after the GPU drains it.
        personMaskTexture.setImage(
            engine, 0,
            PixelBufferDescriptor(mask, Texture.Format.R, Texture.Type.UBYTE)
        )
    }

    fun destroy() {
        // Destruction order is constrained by two separate Filament preconditions:
        //
        //   1. "MaterialInstance still in use by Renderable" — destroy the renderable first.
        //   2. "Invalid texture still bound to MaterialInstance" — the texture must be
        //      destroyed AFTER the MaterialInstance that samples it. `Engine.destroyMaterial`
        //      cascades to the material's defaultInstance, which unbinds all its textures,
        //      so the correct order is: renderable → material → textures.
        //
        // Go through `materialLoader.destroyMaterial` (guarded) rather than
        // `engine.safeDestroyMaterial` directly so the Material is also removed from
        // MaterialLoader's tracking list. Otherwise the outer MaterialLoader.destroy()
        // would walk a stale list and call Engine.destroyMaterial on an already-reclaimed
        // native object.
        //
        // See: https://github.com/sceneview/sceneview/issues/773
        // Un-register before the id is recycled (#2877): a Scene holding a reissued id would
        // render whatever renderable is built on it next. No-op when `ARSceneView` already
        // removed the entity on a camera-stream swap.
        attachedScene?.let { runCatching { it.remove(entity) } }
        attachedScene = null
        engine.safeDestroyRenderable(entity)
        engine.safeDestroyVertexBuffer(vertexBuffer)
        engine.safeDestroyIndexBuffer(indexBuffer)
        materialLoader.destroyMaterial(standardMaterial)
        materialLoader.destroyMaterial(depthOcclusionMaterial)
        materialLoader.destroyMaterial(personOcclusionMaterial)
        cameraTextures.values.forEach { engine.safeDestroyTexture(it) }
        engine.safeDestroyTexture(depthTexture)
        engine.safeDestroyTexture(personMaskTexture)
        // Filament gave the entity a transform with its renderable. Left on a recycled id, it is
        // collected frames later and moves other nodes' transforms (see `safeDestroyModel`, Engine.kt).
        engine.safeDestroyEntity(entity)
        // Return the self-allocated entity id to the EntityManager (#2877). The stream always
        // owns its entity — it is created in the constructor above, never handed in — so there
        // is no borrowed-entity case to guard, unlike `Node.ownsEntity`.
        engine.safeRecycleEntity(entity)
        Log.d("Sceneview", "CameraStream destroyed")
    }

    companion object {
        // Filament only delivers completion callbacks with a non-null Handler or Executor.
        // Completion only decrements an atomic counter, so it can run on the notifying thread.
        private val coordinateUploadExecutor = Executor { it.run() }

        internal fun uploadCoordinates(engine: Engine, vertexBuffer: VertexBuffer, upload: CameraStreamUploadRing.Slot) {
            vertexBuffer.setBufferAt(
                engine, POSITION_BUFFER_INDEX, upload.positions, 0, 0, coordinateUploadExecutor, upload.onConsumed
            )
            vertexBuffer.setBufferAt(
                engine, UV_BUFFER_INDEX, upload.imageUvs, 0, 0, coordinateUploadExecutor, upload.onConsumed
            )
            vertexBuffer.setBufferAt(
                engine, CAMERA_UV_BUFFER_INDEX, upload.cameraUvs, 0, 0, coordinateUploadExecutor, upload.onConsumed
            )
        }

        /**
         * Camera-stream draw priority while depth occlusion is OFF (issue #1617).
         *
         * Filament priority 7 = drawn **last**. The flat camera material is an
         * opaque background, so drawing it last lets early-Z skip every texel
         * already covered by virtual geometry — minimal overdraw.
         */
        const val CAMERA_PRIORITY_BACKGROUND = 7

        /**
         * Camera-stream draw priority while depth occlusion is ON (issue #1617).
         *
         * Filament priority 0 = drawn **first**. The depth camera material writes
         * the real-world per-pixel depth via `gl_FragDepth`; it must run before
         * any virtual geometry so those objects are depth-tested against the
         * real world and correctly occluded.
         */
        const val CAMERA_PRIORITY_DEPTH_PRIME = 0

        /**
         * Draw priority for an occluder mesh in an AR scene — see [isOccluderMeshEnabled].
         *
         * One step after the camera feed ([CAMERA_PRIORITY_DEPTH_PRIME]) and before the
         * default priority of everything else (4), so the mesh writes its depth over the feed
         * before the content it must hide is drawn.
         */
        const val OCCLUDER_PRIORITY = 1

        private const val DEPTH_LOG_TAG = "SceneViewDepth"
        private const val DEPTH_LOG_PERIOD_NS = 1_000_000_000L
        private const val NS_PER_MS = 1_000_000L

        /**
         * Bilinear, clamped, no mipmaps: the 160×120 depth map is magnified ~15× on screen, so
         * an occluder's edge is interpolated between texels instead of drawn as 15-pixel steps,
         * and the clamp keeps the top row from blending with the bottom one (the default
         * `REPEAT` sampler did). Packed millimetres stay exact under linear filtering: the
         * decoded depth is a linear function of the two channels.
         */
        private val depthSampler = TextureSampler(
            TextureSampler.MinFilter.LINEAR,
            TextureSampler.MagFilter.LINEAR,
            TextureSampler.WrapMode.CLAMP_TO_EDGE,
        )

        private const val VERTEX_COUNT = 3
        private const val POSITION_BUFFER_INDEX = 0
        private val CAMERA_VERTICES = floatArrayOf(
            -1.0f, 1.0f, 1.0f, -1.0f, -3.0f, 1.0f, 3.0f, 1.0f, 1.0f
        )
        private const val UV_BUFFER_INDEX = 1
        private const val CAMERA_UV_BUFFER_INDEX = 2
        private val CAMERA_UVS = floatArrayOf(
            0.0f, 0.0f, 0.0f, 2.0f, 2.0f, 0.0f
        )

        private val INDICES = shortArrayOf(0, 1, 2)
        private const val FLOAT_SIZE_IN_BYTES = java.lang.Float.SIZE / 8
    }
}

/**
 * Draw priority of the camera feed for the given occlusion flags.
 *
 * Any occlusion mode draws the feed first ([ARCameraStream.CAMERA_PRIORITY_DEPTH_PRIME]) so
 * depth written over it hides virtual content; with none on it is drawn last
 * ([ARCameraStream.CAMERA_PRIORITY_BACKGROUND]) so early-Z skips the texels already covered.
 * Kept outside the class so the decision is unit-testable without Filament or ARCore.
 */
/**
 * Whether [instance]'s material declares the EIS flag. Read through [materialOrNull], so a wrapper
 * Filament built from a native pointer (null `material` since Filament 1.77) reads as "no flag"
 * instead of throwing (#5091). Called at bind time only, never per frame. Top-level, like
 * [cameraStreamPriority], so a JVM test can call it without the companion's native samplers.
 */
internal fun acceptsImageStabilizationFlag(instance: MaterialInstance): Boolean =
    instance.materialOrNull?.hasParameter(kImageStabilizationParameter) == true

internal fun cameraStreamPriority(
    depthOcclusion: Boolean,
    personOcclusion: Boolean,
    occluderMesh: Boolean,
): Int = if (depthOcclusion || personOcclusion || occluderMesh) {
    ARCameraStream.CAMERA_PRIORITY_DEPTH_PRIME
} else {
    ARCameraStream.CAMERA_PRIORITY_BACKGROUND
}

/** Turns occlusion rule 4 off on [material], if it carries its parameters (a custom one may not). */
private fun disableGroundContact(material: com.google.android.filament.Material) {
    if (!material.hasParameter(kGroundContactParameter)) return
    material.defaultInstance.setParameter(kGroundContactParameter, 0f, 0f, 0f, 0f)
    material.defaultInstance.setParameter(kGroundNormalParameter, 0f, 0f, 0f, 0f)
}

internal fun usesModelDepth(depth: Boolean, people: Boolean, planeOnly: Boolean): Boolean =
    (depth || people) && !planeOnly
