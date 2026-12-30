package io.github.sceneview.loaders

import android.content.Context
import android.os.Looper
import androidx.annotation.MainThread
import com.google.android.filament.Engine
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.gltfio.MaterialProvider.MaterialKey
import com.google.android.filament.gltfio.UbershaderProvider
import io.github.sceneview.isValid
import io.github.sceneview.material.handleOf
import io.github.sceneview.material.kMaterialDefaultMetallic
import io.github.sceneview.material.kMaterialDefaultReflectance
import io.github.sceneview.material.kMaterialDefaultRoughness
import io.github.sceneview.material.materialRegistry
import io.github.sceneview.material.setColor
import io.github.sceneview.material.setExternalTexture
import io.github.sceneview.material.setInvertFrontFaceWinding
import io.github.sceneview.material.setMetallic
import io.github.sceneview.material.setParameter
import io.github.sceneview.material.setReflectance
import io.github.sceneview.material.setRoughness
import io.github.sceneview.material.setSemanticsOpacity
import io.github.sceneview.material.setSemanticsTexture
import io.github.sceneview.material.setTexture
import io.github.sceneview.math.Color
import io.github.sceneview.math.colorOf
import io.github.sceneview.safeDestroyMaterial
import io.github.sceneview.safeDestroyMaterialInstance
import io.github.sceneview.splat.SplatBuffers
import io.github.sceneview.texture.TextureSampler2D
import io.github.sceneview.traceScene
import io.github.sceneview.utils.loadFileBuffer
import io.github.sceneview.utils.readBuffer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.Buffer

private const val TAG = "MaterialLoader"

/**
 * A Filament Material defines the visual appearance of an object.
 *
 * Materials function as a templates from which [MaterialInstance]s can be spawned.
 */
class MaterialLoader(
    val engine: Engine,
    val context: Context,
    private val coroutineScope: CoroutineScope = CoroutineScope(Dispatchers.IO)
) {

    data class UvCoordinate(val x: Int, val y: Int)

    val assets get() = context.assets

    // Models use ModelLoader's own provider. Bundled .filamat materials need neither one.
    // Keep the delegate so destroy() can skip an unused provider without creating it.
    private val ubershaderProviderDelegate = lazy {
        check(Looper.myLooper() == Looper.getMainLooper()) {
            "MaterialLoader must create its ubershader provider on the main thread"
        }
        traceScene("SceneView.materialProvider") { UbershaderProvider(engine) }
    }

    /**
     * Created on first access, including through [getUbershaderMaterial] or
     * [createUbershaderInstance]. This loader owns the provider and releases it in [destroy].
     *
     * @throws IllegalStateException on first access off the main thread or any access after [destroy].
     */
    val ubershaderProvider: UbershaderProvider
        get() {
            check(!isDestroyed) { "This MaterialLoader was destroyed" }
            return ubershaderProviderDelegate.value
        }

    private val opaqueColoredMaterial by bundledMaterial("opaque_colored")
    private val transparentColoredMaterial by bundledMaterial("transparent_colored")
    private val opaqueUnlitColoredMaterial by bundledMaterial("opaque_unlit_colored")
    private val transparentUnlitColoredMaterial by bundledMaterial("transparent_unlit_colored")
    private val opaqueTexturedMaterial by bundledMaterial("opaque_textured")
    private val transparentTexturedMaterial by bundledMaterial("transparent_textured")
    private val imageTextureMaterial by bundledMaterial("image_texture")
    private val videoTextureMaterial by bundledMaterial("video_texture")
    private val videoTextureChromaKeyMaterial by bundledMaterial("video_texture_chroma_key")

    private val viewTextureLitMaterial by bundledMaterial("view_texture_lit")
    private val viewTextureUnlitMaterial by bundledMaterial("view_texture_unlit")
    private val occlusionMaterial by bundledMaterial("occlusion")
    private val semanticsOverlayMaterial by bundledMaterial("semantics_overlay")
    private val splatMaterial by bundledMaterial("splat")

    private val materials = java.util.Collections.synchronizedList(mutableListOf<Material>())
    private val materialInstances = java.util.Collections.synchronizedList(mutableListOf<MaterialInstance>())
    private var isDestroyed = false

    /**
     * Creates and returns a [Material] object.
     *
     * A Filament Material defines the visual appearance of an object. Materials function as a
     * templates from which [MaterialInstance]s can be spawned.
     *
     * Documentation: [Filament Materials Guide](https://google.github.io/filament/Materials.html)
     *
     * @param payload Specifies the material data. The material data is a binary blob produced by
     * libfilamat or by matc.
     *
     * @see MaterialLoader.loadMaterial
     */
    @MainThread
    fun createMaterial(payload: Buffer): Material {
        check(!isDestroyed) { "This MaterialLoader was destroyed" }
        return Material.Builder()
            .payload(payload, payload.remaining())
            .build(engine)
            .also {
                materials += it
                // Its default instance reads back without its Material on Filament 1.77+ too.
                materialRegistry.register(it.defaultInstance, it)
            }
    }

    @MainThread
    fun getUbershaderMaterial(
        config: MaterialKey,
        uvMap: List<UvCoordinate> = listOf(
            // uv00
            UvCoordinate(0, 0),
            // uv01
            UvCoordinate(0, 1),
            // uv11
            UvCoordinate(1, 1),
            // uv10
            UvCoordinate(1, 0)
        ),
        label: String? = null
    ): Material? {
        return ubershaderProvider.getMaterial(
            config,
            uvMap.flatMap { listOf(it.x, it.y) }.toIntArray(),
            label
        )?.also {
            materials += it
        }
    }

    @MainThread
    fun createUbershaderInstance(
        config: MaterialKey,
        uvMap: List<UvCoordinate> = listOf(
            // uv00
            UvCoordinate(0, 0),
            // uv01
            UvCoordinate(0, 1),
            // uv11
            UvCoordinate(1, 1),
            // uv10
            UvCoordinate(1, 0)
        ),
        label: String? = null,
        extras: String? = null
    ): MaterialInstance? {
        val provider = ubershaderProvider
        val uvs = uvMap.flatMap { listOf(it.x, it.y) }.toIntArray()
        return provider.createMaterialInstance(config, uvs, label, extras)?.also {
            materialInstances += it
            // Filament 1.77 wraps the instance without its Material: record it for
            // `materialOrNull`. The key and UV map now hold the values the ubershader picked.
            provider.getMaterial(config, uvs.copyOf(), label)
                ?.let { material -> materialRegistry.register(it, material) }
        }
    }

    /** A material shipped in the SDK's own assets, created the first time an instance needs it. */
    private fun bundledMaterial(name: String) = lazy {
        traceScene("SceneView.bundledMaterial") { createMaterial("materials/$name.filamat") }
    }

    /**
     * Creates and returns a [Material] object from Filamat asset file.
     *
     * @param assetFileLocation the .filamat asset file location *materials/mymaterial.filamat*
     *
     * @see createMaterial
     */
    @MainThread
    fun createMaterial(assetFileLocation: String): Material =
        createMaterial(assets.readBuffer(assetFileLocation))

    /**
     * Loads a [Material] from the contents of a Filamat file.
     *
     * The material data is a binary blob produced by libfilamat or by matc.
     *
     * @param fileLocation the .filamat file location:
     * - A relative asset file location *materials/mymaterial.filamat*
     * - An Android resource from the res folder *context.getResourceUri(R.raw.mymaterial)*
     * - A File path *Uri.fromFile(myMaterialFile).path*
     * - An http or https url *https://mydomain.com/mymaterial.filamat*
     */
    suspend fun loadMaterial(fileLocation: String): Material? =
        context.loadFileBuffer(fileLocation)?.let { buffer ->
            buildOnMainUnlessGone(
                isEngineValid = { engine.isValid },
                canBuild = { !isDestroyed },
                destroy = ::destroyMaterial,
            ) {
                createMaterial(buffer)
            }
        }

    /**
     * Loads a [Material] from the contents of a Filamat file within a created coroutine scope.
     *
     * The [onResult] callback is **always invoked on the main thread**, mirroring
     * [ModelLoader.loadModelAsync]. This guarantees Filament JNI calls inside the
     * callback (e.g. `materialLoader.createColorInstance(material)`,
     * `renderableManager.setMaterialInstanceAt(...)`) run on the correct thread —
     * Filament asserts on JNI thread mismatch.
     *
     * A load that fails reports `null` to [onResult] and is logged: a missing file, a network
     * error, or a `.filamat` Filament refuses (compiled for another Filament version, for
     * instance). Left to escape, the exception reached the thread's uncaught-exception handler (a
     * crash on Android) and cancelled the scope, so every later `loadMaterialAsync` on this loader
     * did nothing at all. A load cancelled meanwhile, by its [Job] or by [destroy], does not call
     * [onResult].
     *
     * @param fileLocation the .filamat file location:
     * - A relative asset file location *materials/mymaterial.filamat*
     * - An Android resource from the res folder *context.getResourceUri(R.raw.mymaterial)*
     * - A File path *Uri.fromFile(myMaterialFile).path*
     * - An http or https url *https://mydomain.com/mymaterial.filamat*
     *
     * @see loadMaterial
     */
    fun loadMaterialAsync(fileLocation: String, onResult: (Material?) -> Unit): Job =
        coroutineScope.launch {
            val material = loadOrNull(TAG, fileLocation) { loadMaterial(fileLocation) }
            withContext(Dispatchers.Main) { onResult(material) }
        }

    fun createInstance(material: Material): MaterialInstance {
        check(!isDestroyed) { "This MaterialLoader was destroyed" }
        return material.createInstance().also {
            materialInstances += it
            // Its own wrapper keeps the Material; a read-back one (`getMaterialInstanceAt`) does not.
            materialRegistry.register(it, material)
        }
    }

    /**
     * Creates an opaque or transparent [Material] depending on the color alpha with the [Color]
     * passed in.
     *
     * The [Color] can be modified by calling [MaterialInstance.setColor].
     * The metallicness, roughness, and reflectance can be modified using
     * [MaterialInstance.setMetallic], [MaterialInstance.setRoughness],
     * [MaterialInstance.setReflectance].
     *
     * For a flat color that ignores scene lighting (no PBR shading), use
     * [createUnlitColorInstance] instead.
     */
    @MainThread
    fun createColorInstance(
        color: androidx.compose.ui.graphics.Color,
        metallic: Float = kMaterialDefaultMetallic,
        roughness: Float = kMaterialDefaultRoughness,
        reflectance: Float = kMaterialDefaultReflectance
    ) = createColorInstance(colorOf(color), metallic, roughness, reflectance)

    /**
     * Creates an opaque or transparent [Material] depending on the color alpha with the [Color]
     * passed in.
     *
     * The [Color] can be modified by calling [MaterialInstance.setColor].
     * The metallicness, roughness, and reflectance can be modified using
     * [MaterialInstance.setMetallic], [MaterialInstance.setRoughness],
     * [MaterialInstance.setReflectance].
     *
     * For a flat color that ignores scene lighting (no PBR shading), use
     * [createUnlitColorInstance] instead.
     */
    @MainThread
    fun createColorInstance(
        color: Int,
        metallic: Float = kMaterialDefaultMetallic,
        roughness: Float = kMaterialDefaultRoughness,
        reflectance: Float = kMaterialDefaultReflectance
    ) = createColorInstance(colorOf(color), metallic, roughness, reflectance)

    /**
     * Creates an opaque or transparent [Material] depending on the color alpha with the [Color]
     * passed in.
     *
     * The [Color] can be modified by calling [MaterialInstance.setColor].
     * The metallicness, roughness, and reflectance can be modified using
     * [MaterialInstance.setMetallic], [MaterialInstance.setRoughness],
     * [MaterialInstance.setReflectance].
     *
     * For a flat color that ignores scene lighting (no PBR shading), use
     * [createUnlitColorInstance] instead.
     */
    @MainThread
    fun createColorInstance(
        color: Color,
        metallic: Float = kMaterialDefaultMetallic,
        roughness: Float = kMaterialDefaultRoughness,
        reflectance: Float = kMaterialDefaultReflectance
    ): MaterialInstance =
        createInstance(if (color.a == 1.0f) opaqueColoredMaterial else transparentColoredMaterial)
            .apply {
                setColor(color)
                setMetallic(metallic)
                setRoughness(roughness)
                setReflectance(reflectance)
            }

    /**
     * Creates an opaque or transparent unlit [Material] depending on the color alpha with the
     * [Color] passed in.
     *
     * The unlit shading model is independent of light: surfaces appear as flat colors and ignore
     * the scene lighting. Use this for HUD-like overlays, debug visualizations, billboards, or
     * stylized rendering where physically-based shading is not desired.
     *
     * The [Color] can be modified by calling [MaterialInstance.setColor].
     *
     * For physically-based shading with metallic/roughness/reflectance, use
     * [createColorInstance] instead.
     */
    @MainThread
    fun createUnlitColorInstance(color: androidx.compose.ui.graphics.Color) =
        createUnlitColorInstance(colorOf(color))

    /**
     * Creates an opaque or transparent unlit [Material] depending on the color alpha with the
     * [Color] passed in.
     *
     * The unlit shading model is independent of light: surfaces appear as flat colors and ignore
     * the scene lighting. Use this for HUD-like overlays, debug visualizations, billboards, or
     * stylized rendering where physically-based shading is not desired.
     *
     * The [Color] can be modified by calling [MaterialInstance.setColor].
     *
     * For physically-based shading with metallic/roughness/reflectance, use
     * [createColorInstance] instead.
     */
    @MainThread
    fun createUnlitColorInstance(color: Int) = createUnlitColorInstance(colorOf(color))

    /**
     * Creates an opaque or transparent unlit [Material] depending on the color alpha with the
     * [Color] passed in.
     *
     * The unlit shading model is independent of light: surfaces appear as flat colors and ignore
     * the scene lighting. Use this for HUD-like overlays, debug visualizations, billboards, or
     * stylized rendering where physically-based shading is not desired.
     *
     * The [Color] can be modified by calling [MaterialInstance.setColor].
     *
     * For physically-based shading with metallic/roughness/reflectance, use
     * [createColorInstance] instead.
     */
    @MainThread
    fun createUnlitColorInstance(color: Color): MaterialInstance =
        createInstance(
            if (color.a == 1.0f) opaqueUnlitColoredMaterial else transparentUnlitColoredMaterial
        ).apply {
            setColor(color)
        }

    /**
     * Creates an an opaque or transparent [Material] with the [Texture] passed in.
     *
     * The [Texture] can be modified by calling [MaterialInstance.setTexture].
     * The metallicness, roughness, and reflectance can be modified using
     * [MaterialInstance.setMetallic], [MaterialInstance.setRoughness],
     * [MaterialInstance.setReflectance].
     */
    @MainThread
    fun createTextureInstance(
        texture: Texture,
        isOpaque: Boolean = true,
        metallic: Float = kMaterialDefaultMetallic,
        roughness: Float = kMaterialDefaultRoughness,
        reflectance: Float = kMaterialDefaultReflectance
    ): MaterialInstance =
        createInstance(if (isOpaque) opaqueTexturedMaterial else transparentTexturedMaterial)
            .apply {
                setTexture(texture)
                setMetallic(metallic)
                setRoughness(roughness)
                setReflectance(reflectance)
            }

    @MainThread
    fun createImageInstance(imageTexture: Texture, sampler: TextureSampler = TextureSampler2D()) =
        createInstance(imageTextureMaterial).apply {
            setTexture(imageTexture, sampler)
        }

    @MainThread
    fun createVideoInstance(videoTexture: Texture, chromaKeyColor: Int? = null) =
        if (chromaKeyColor == null) {
            createInstance(videoTextureMaterial)
        } else {
            createInstance(videoTextureChromaKeyMaterial).apply {
                setParameter("chromaKeyColor", colorOf(chromaKeyColor))
            }
        }.apply {
            setExternalTexture(videoTexture)
        }

    @MainThread
    fun createViewInstance(
        viewTexture: Texture,
        unlit: Boolean = false,
        invertFrontFaceWinding: Boolean = false
    ) = createInstance(if (unlit) viewTextureUnlitMaterial else viewTextureLitMaterial).apply {
        setExternalTexture(viewTexture)
        setInvertFrontFaceWinding(invertFrontFaceWinding)
    }

    /**
     * Creates a [MaterialInstance] of the **occlusion material** — invisible, depth-writing.
     *
     * Geometry rendered with this material punches the depth buffer but emits no colour, so
     * any virtual node behind it is hidden by the depth test while the surface itself paints
     * zero pixels. This is the SceneView equivalent of:
     *
     * - RealityKit's [`OcclusionMaterial`](https://developer.apple.com/documentation/realitykit/occlusionmaterial)
     * - Sceneform legacy's `MaterialFactory.makeOcclusionMaterial(...)`
     *
     * **Use cases**
     *   * Virtual aquarium / shop-window walls — author the wall as a quad, then put fish
     *     behind it and they vanish at the wall plane like real depth occlusion.
     *   * Door / window cutouts on photogrammetry assets — paint the opening with the
     *     occlusion material to suppress everything visible through it.
     *   * "Real-world geometry stand-in" stubs in non-AR 3D scenes (proxy walls / props).
     *
     * For AR scenes that need to occlude virtual content against the **live depth camera**,
     * use `ARSceneView`'s built-in depth-aware camera stream
     * ([`ARCameraStream.isDepthOcclusionEnabled`][io.github.sceneview.ar.camera.ARCameraStream])
     * — that path samples ARCore's per-pixel depth image, not a static occluder mesh.
     *
     * **Caveats**
     *   * No colour parameters — the material has nothing to tint. Apply your scene's
     *     reflectance/highlight via lit nodes positioned in front of the occluder if you
     *     need the occluder surface to look like glass / a screen.
     *   * Draws as **opaque** so the renderable lands in the opaque pass — virtual
     *     transparents behind it skip their fragment shader entirely, which is usually the
     *     intent (an "invisible wall" shouldn't paint translucents through itself).
     *   * Double-sided — back-face culling is disabled so single-sided plane occluders work
     *     in either orientation. If you author a closed convex mesh as an occluder, that's
     *     still correct (the depth buffer only takes the nearest fragment per pixel).
     */
    @MainThread
    fun createOcclusionInstance(): MaterialInstance = createInstance(occlusionMaterial)

    /**
     * Creates a [MaterialInstance] of the **Scene Semantics overlay material** — a transparent,
     * unlit material that color-codes ARCore's per-pixel semantic segmentation (#1730 / #1868).
     *
     * The material samples a single-channel `R8` texture whose red channel is a
     * [`SemanticLabel`](https://developers.google.com/ar/reference/java/com/google/ar/core/SemanticLabel)
     * ordinal (`0..11`, scaled to `[0, 1]` — i.e. `ordinal / 255f` on upload). That is the byte
     * `Frame.semanticImage()` already holds, so its buffer uploads as is. Each pixel is mapped
     * to one of the fixed outdoor-class colours baked into the shader, in ARCore's own order:
     *
     * `0 UNLABELED` · `1 SKY` · `2 BUILDING` · `3 TREE` · `4 ROAD` · `5 SIDEWALK` · `6 TERRAIN` ·
     * `7 STRUCTURE` · `8 OBJECT` · `9 VEHICLE` · `10 PERSON` · `11 WATER`.
     *
     * `UNLABELED` pixels stay fully transparent so the live camera feed shows through any
     * un-classified region — only confident classes are tinted.
     *
     * **Usage** — upload `Frame.semanticImage()` (an `R8` raster) into a Filament [Texture],
     * then drive a full-screen quad with this instance. The [opacity] parameter blends the
     * overlay against the camera feed (`0f` = camera only, `1f` = full overlay):
     *
     * ```kotlin
     * val overlay = materialLoader.createSemanticsOverlayInstance(semanticTexture, opacity = 0.6f)
     * // each frame: re-upload the semantic raster into `semanticTexture`, then
     * overlay.setSemanticsOpacity(blendSlider)
     * ```
     *
     * **Colours.** Each class displays in the sRGB colour documented for it (`SKY` `#66B0F5`,
     * `WATER` `#00BDD4`…), so a legend built from those colours matches the overlay (#5102). The
     * material pre-distorts its palette by the inverse of the view's tone mapper: PBR Neutral
     * ([io.github.sceneview.createView], the default here) or Filmic
     * ([io.github.sceneview.createARView]). A node carrying the instance picks the right one when
     * it is added to a `SceneView` or `ARSceneView`; an instance drawn some other way keeps PBR Neutral.
     * Read back, every channel lands within 6 8-bit steps of its documented colour, and a
     * channel darker than `0x30` within 16 (in an AR view `VEHICLE`'s and `WATER`'s red would
     * need a negative value the colour buffer cannot hold).
     *
     * Android / ARCore only — the on-device Scene Semantics ML model has no iOS / Web
     * equivalent. Outdoor scenes only (the model has no indoor training data). See the
     * `ARSceneSemanticsDemo` sample for the full per-frame upload + blend wiring.
     *
     * @param semanticTexture single-channel `R8` texture holding the per-pixel label ordinal.
     * @param opacity global overlay alpha in `[0, 1]`; clamped in-shader.
     *
     * @see io.github.sceneview.material.setSemanticsTexture
     * @see io.github.sceneview.material.setSemanticsOpacity
     */
    @MainThread
    fun createSemanticsOverlayInstance(
        semanticTexture: Texture,
        opacity: Float = 1.0f
    ): MaterialInstance = createInstance(semanticsOverlayMaterial).apply {
        setSemanticsTexture(semanticTexture)
        setSemanticsOpacity(opacity)
        // createView's PBR Neutral; the node drawing it flips it for a Filmic (AR) view.
        setParameter("inverseFilmic", false)
    }

    /**
     * Creates a [MaterialInstance] of the **Gaussian Splatting material** (`splat.filamat`) —
     * one per instanced draw batch of an [io.github.sceneview.node.SplatNode] (#2646).
     *
     * The material draws one hardware-instanced quad per splat, shaped in the vertex shader as
     * the gaussian's projected screen-space ellipse. Instance `i` reads its splat index from
     * [orderTexture] at slot `i + instanceOffset`, then that splat's centre, colour, opacity,
     * rotation and per-axis scale from the three data textures. See
     * [io.github.sceneview.splat.SplatBuffers] for the exact texel layout contract.
     *
     * Every texture is sampled with `NEAREST` filtering and `CLAMP_TO_EDGE` wrapping: texels are
     * fetched by integer coordinate, and any interpolation would blend adjacent splats'
     * attributes into garbage.
     *
     * @param positionScaleTexture `RGBA16F`, per splat: `xyz = centre (model space), w = 3σ of the largest axis`.
     * @param colorOpacityTexture  `RGBA16F`, per splat: `rgb = colour, a = straight opacity`.
     * @param rotationScaleTexture `RGBA32UI`, per splat: rotation quaternion + per-axis scale as half floats.
     * @param orderTexture         `R32UI`, per draw slot: the splat index drawn there (back-to-front).
     * @param textureSize          width of the four textures (the shader's `texWidth`).
     * @param instanceOffset       draw slot of this batch's instance 0 — batches above the 32767
     *                             instances/draw cap share the textures and shift their
     *                             indexing by this offset.
     */
    @MainThread
    fun createSplatInstance(
        positionScaleTexture: Texture,
        colorOpacityTexture: Texture,
        rotationScaleTexture: Texture,
        orderTexture: Texture,
        textureSize: Int,
        instanceOffset: Int = 0
    ): MaterialInstance = splatInstance(
        textureSize, instanceOffset,
        "splatPositionScale" to positionScaleTexture,
        "splatColorOpacity" to colorOpacityTexture,
        "splatRotationScale" to rotationScaleTexture,
        "splatOrder" to orderTexture,
    )

    /**
     * The pre-anisotropic signature, kept for binary compatibility. Since the splat material
     * shapes each gaussian from its rotation and per-axis scale, and reads the draw order from
     * its own texture, an instance created here is missing two of its four textures and will
     * not render correctly. [io.github.sceneview.node.SplatNode] is the supported way to draw
     * splats; low-level callers should move to the overload taking all four textures.
     */
    @Deprecated(
        message = "The splat material now also needs a rotation/scale texture and a draw-order " +
            "texture. Use SplatNode, or the createSplatInstance overload that takes all four.",
        replaceWith = ReplaceWith(
            "createSplatInstance(positionScaleTexture, colorOpacityTexture, rotationScaleTexture, " +
                "orderTexture, textureSize, instanceOffset)"
        )
    )
    @MainThread
    fun createSplatInstance(
        positionScaleTexture: Texture,
        colorOpacityTexture: Texture,
        textureSize: Int,
        instanceOffset: Int = 0
    ): MaterialInstance = splatInstance(
        textureSize, instanceOffset,
        "splatPositionScale" to positionScaleTexture,
        "splatColorOpacity" to colorOpacityTexture,
    )

    private fun splatInstance(
        textureSize: Int, instanceOffset: Int, vararg data: Pair<String, Texture>
    ): MaterialInstance = createInstance(splatMaterial).apply {
        setSplatTextures(*data)
        setParameter("texWidth", textureSize)
        setParameter("instanceOffset", instanceOffset)
        // createView's PBR Neutral; SplatNode flips it for a Filmic (AR) view.
        setParameter("inverseFilmic", false)
        // The whole gaussian; SplatNode shortens it for a GPU that cannot fill as much.
        setParameter("reach", SplatBuffers.HALF_EXTENT_SIGMA)
    }

    fun destroyMaterial(material: Material) {
        claimAndDestroy(materials, material) {
            // Filament destroys the material's default instance along with the material.
            materialRegistry.forgetMaterial(it)
            engine.safeDestroyMaterial(it)
        }
    }

    /**
     * Destroys [materialInstance] if this loader created it, and stops tracking it.
     *
     * Any wrapper of a tracked instance is accepted, not only the object [createInstance]
     * returned. Filament builds a new Java wrapper each time an instance is read back, for example
     * through `RenderableComponent.materialInstance`, and those wrappers do not override `equals`.
     * Matching on identity alone made this call a silent no-op for them: the instance stayed
     * alive, and once its texture was freed the next frame aborted with `Invalid texture still
     * bound to MaterialInstance` (sceneview/sceneview#4285).
     *
     * A wrapper of an instance this loader does not track, or of one already destroyed, is
     * ignored.
     */
    fun destroyMaterialInstance(materialInstance: MaterialInstance) {
        // The lookup and the removal happen under the list's lock, so only ONE caller ever gets
        // the instance back. A non-atomic `if (mi in materialInstances) { ...; materialInstances
        // -= mi }` would let two threads (e.g. a VideoNode `materialInstance` setter on the main
        // thread + a `destroy()` sweep) both pass the guard and call
        // `Engine.destroyMaterialInstance` twice → native abort.
        val tracked = materialInstances.removeTracked(materialInstance) { it.nativeObject }
            ?: return
        materialRegistry.forget(tracked)
        // Destroy the tracked wrapper, not the caller's: Filament clears the native pointer of
        // the wrapper it is given, and the tracked one is the wrapper this loader hands out.
        engine.safeDestroyMaterialInstance(tracked)
    }

    /**
     * Whether this loader still holds the native instance behind [materialInstance], matched on
     * the native handle so a read-back wrapper answers for the one this loader handed out.
     *
     * The instrumented tests' probe for "destroyed": Filament 1.77 dropped
     * `Engine.isValidMaterialInstance`, and [destroyMaterialInstance] is the only path that
     * removes an instance from this list, right before it is destroyed.
     */
    internal fun tracks(materialInstance: MaterialInstance): Boolean {
        val handle = handleOf(materialInstance) { it.nativeObject } ?: return false
        return synchronized(materialInstances) {
            materialInstances.any { tracked -> handleOf(tracked) { it.nativeObject } == handle }
        }
    }

    /**
     * Destroys this loader and cancels its coroutine scope.
     *
     * Cancelling the scope stops any in-flight [loadMaterialAsync] job so it cannot touch a
     * destroyed [Engine] after disposal (#933). `rememberMaterialLoader` releases the loader
     * when its composition is forgotten or abandoned.
     */
    fun destroy() {
        if (isDestroyed) return
        isDestroyed = true
        coroutineScope.cancel()

        materialInstances.toList().forEach { destroyMaterialInstance(it) }
        materials.toList().forEach { destroyMaterial(it) }

        if (ubershaderProviderDelegate.isInitialized()) {
            val provider = ubershaderProviderDelegate.value
            provider.destroyMaterials()
            provider.destroy()
        }
    }
}

/**
 * Removes and returns the entry of this list that stands for the same native object as [target],
 * or returns `null` when there is none.
 *
 * Filament's Java wrappers (`MaterialInstance`, `Material`, …) do not override `equals`, and a
 * read-back such as `RenderableManager.getMaterialInstanceAt` builds a new wrapper on every call.
 * So the match is on identity first, then on the native handle that [nativeHandle] reads. It
 * returns `null` for a wrapper whose native object is already gone; Filament's getters throw in
 * that case, and the throw counts as no handle.
 *
 * Runs under the list's own lock, which is the lock of a `Collections.synchronizedList`. The
 * lookup and the removal are therefore one step: two concurrent callers can never both receive
 * the same entry.
 *
 * Filament-free so a JVM test can pin it; Filament wrappers cannot be built without the native
 * library.
 */
internal fun <T : Any> MutableList<T>.removeTracked(target: T, nativeHandle: (T) -> Long): T? {
    synchronized(this) {
        var index = indexOfFirst { it === target }
        if (index < 0) {
            val handle = handleOf(target, nativeHandle) ?: return null
            index = indexOfFirst { handleOf(it, nativeHandle) == handle }
        }
        return if (index < 0) null else removeAt(index)
    }
}

/** Fetch each texel by integer coordinates to avoid blending a splat with its neighbors. */
internal fun MaterialInstance.setSplatTextures(vararg textures: Pair<String, Texture>) {
    val sampler = TextureSampler(
        TextureSampler.MinFilter.NEAREST,
        TextureSampler.MagFilter.NEAREST,
        TextureSampler.WrapMode.CLAMP_TO_EDGE
    )
    textures.forEach { (name, texture) -> setTexture(name, texture, sampler) }
}
