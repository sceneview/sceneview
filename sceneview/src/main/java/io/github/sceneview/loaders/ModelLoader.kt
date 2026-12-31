package io.github.sceneview.loaders

import android.content.Context
import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.annotation.MainThread
import androidx.annotation.RawRes
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Fence
import com.google.android.filament.Texture
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.google.android.filament.gltfio.isReleased
import com.google.android.filament.gltfio.releaseSourceDataIfAlive
import io.github.sceneview.Aabb
import io.github.sceneview.BuildConfig
import io.github.sceneview.EngineRenderInvalidators
import io.github.sceneview.FrameRateGate
import io.github.sceneview.FramingShape
import io.github.sceneview.core.model.ModelConverter
import io.github.sceneview.core.model.ModelFormat
import io.github.sceneview.core.model.ModelUnit
import io.github.sceneview.core.model.UnsupportedModelFormat
import io.github.sceneview.core.obj.ObjParseException
import io.github.sceneview.core.ply.PlyParseException
import io.github.sceneview.core.stl.StlParseException
import io.github.sceneview.core.threemf.ThreeMfParseException
import io.github.sceneview.GltfioTextureTables
import io.github.sceneview.isAsyncLoadPending
import io.github.sceneview.isBackendBusy
import io.github.sceneview.isValid
import io.github.sceneview.math.Position
import io.github.sceneview.model.Model
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.AnimationEnvelopes
import io.github.sceneview.model.PickGeometries
import io.github.sceneview.model.RestPoseBounds
import io.github.sceneview.model.model
import io.github.sceneview.loaders.ModelLoadProgress.Stage
import io.github.sceneview.loaders.WebPTextureTranscoder.PlatformTranscoder
import io.github.sceneview.material.EmissiveScale
import io.github.sceneview.material.PartMaterials
import io.github.sceneview.node.ModelNode
import io.github.sceneview.onScreenFor
import io.github.sceneview.safeDestroyModel
import io.github.sceneview.traceScene
import io.github.sceneview.utils.FileCache
import io.github.sceneview.utils.FileLoader
import io.github.sceneview.utils.fileCacheDir
import io.github.sceneview.utils.getResourceUri
import io.github.sceneview.utils.loadFileBuffer
import io.github.sceneview.utils.readBuffer
import io.github.sceneview.utils.readFailureReason
import io.github.sceneview.utils.redactUrlSuffixes
import io.github.sceneview.utils.withoutQueryOrFragment
import io.github.sceneview.whenIdle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.lang.ref.WeakReference
import java.nio.Buffer
import java.nio.ByteBuffer

/**
 * Loads a GLB, glTF, STL, OBJ, PLY or 3MF file and produces a [Model] object, which is a bundle of
 * Filament textures, vertex buffers, index buffers, etc.
 *
 * A [Model] is composed of 1 or more [ModelInstance] objects which contain entities and components.
 *
 * Every format in [supportedFormats] loads through the same entry points. [ModelFormat.sniff]
 * identifies the bytes and [ModelConverter] converts mesh formats to GLB before Filament sees them.
 * 3MF retains its declared unit; GLB/glTF use metres; STL/OBJ/PLY default to millimetres.
 * The overloads with [ModelUnit] override unitless mesh units. Splats require `SplatNode` instead.
 * Any other format is refused before any native parse: the [createModel] family and
 * [awaitModelInstance] throw [UnsupportedModelFormat], while the `null`-returning [loadModel],
 * [loadModelInstance] and [loadInstancedModel] log it and return `null` (an empty list).
 *
 * The `suspend` [loadModel] converts off the main thread; the [createModel] overloads convert on
 * the calling (main) thread, like the rest of their work.
 *
 * **A failed `load*Async` reports `null` (an empty list for [loadInstancedModelAsync]) and is
 * logged**: a missing file, an unreachable URL or an unparsable payload never reaches the app's
 * uncaught-exception handler (nor a `CoroutineExceptionHandler` in [coroutineScope]), and the
 * loader keeps loading. The suspend [loadModel], [loadModelInstance] and [loadInstancedModel]
 * report read failures the same way. [awaitModelInstance] rethrows the main file's read exception. A
 * `.gltf` whose external `.bin` buffer cannot be read fails to load (`null`, logged, its model
 * destroyed): gltfio would otherwise return a model with no geometry. A texture that cannot be
 * read is logged and skipped: the model loads without it.
 *
 * @param coroutineScope the scope the `load*Async` calls run in, inside a child scope of the
 * loader's own: [clear] cancels the loads it started there and nothing else, and [destroy] ends
 * that child scope, never [coroutineScope] itself.
 */
class ModelLoader(
    val engine: Engine,
    private val context: Context,
    private val coroutineScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {

    // Where the `load*Async` calls run: a supervisor child of [coroutineScope], so a failed load
    // never cancels its siblings, and `clear()` / `destroy()` reach this loader's loads only — not
    // the other coroutines of a scope the app passed in (a `lifecycleScope`, say).
    private val loadScope = CoroutineScope(
        coroutineScope.coroutineContext + SupervisorJob(coroutineScope.coroutineContext[Job])
    )

    // gltfio's material provider and asset loader, created by the first model, on the main thread
    // like every model. Building the UbershaderProvider decompresses gltfio's whole material
    // archive, tens of milliseconds, and a loader that never creates a model — `SceneView {}` makes
    // one by default — never needs it. Out of `rememberModelLoader`, it no longer lands in the
    // composition a 3D screen opens with.
    private val gltfLoaders = lazy {
        // A JNI call into the engine, like every model: a first read on another thread would race
        // the main thread's Filament calls.
        check(Looper.myLooper() == Looper.getMainLooper()) {
            "ModelLoader creates gltfio's material provider on first use, on the main thread: read " +
                "materialProvider or assetLoader there first, or create a model first"
        }
        lifecycle.checkCanCreate("create gltfio's material provider")
        val provider = traceScene("SceneView.modelProvider") { UbershaderProvider(engine) }
        recordingProvider.attach(provider)
        provider to AssetLoader(engine, recordingProvider, EntityManager.get())
    }

    // gltfio gets the ubershader through a recorder of each instance's Material, which Filament
    // 1.77 no longer keeps (see `materialOrNull`). It exists before the ubershader so that release
    // paths can use its ownership records without creating gltfio's loaders.
    private val recordingProvider = RecordingMaterialProvider()

    /**
     * gltfio's ubershader material provider, shared by every model of this loader. Created on first
     * use — by the first model, or by reading this — which must happen on the main thread: a first
     * read anywhere else throws an [IllegalStateException].
     */
    val materialProvider: UbershaderProvider get() = gltfLoaders.value.first

    /** gltfio's asset loader. Created with [materialProvider], on first use. */
    val assetLoader: AssetLoader get() = gltfLoaders.value.second

    /** Whether [materialProvider] and [assetLoader] exist yet. */
    internal val hasGltfLoaders: Boolean get() = gltfLoaders.isInitialized()

    // gltfio keeps the JNIEnv of the thread that first created its material provider and calls
    // back into Java through it (AssetLoader.cpp), so a model created on another thread aborts
    // natively with no message. Fail loudly in debug instead; dead code in release.
    private fun checkMainThread(call: String) {
        if (BuildConfig.DEBUG) {
            check(Looper.myLooper() == Looper.getMainLooper()) {
                "ModelLoader.$call must be called on the main thread (Filament JNI is main-thread-only)."
            }
        }
    }

    // Not `assetLoader::createAsset`: a bound reference reads `assetLoader` where it is written, on
    // the suspend load's own thread, and the first read creates the material provider.
    private fun createAsset(buffer: Buffer): Model? =
        traceScene("SceneView.createAsset") { assetLoader.createAsset(buffer) }

    @Volatile
    private var activeResourceLoader: ResourceLoader? = null

    // Never while EngineWarmUp builds Basis's tables on its own thread: see GltfioTextureTables.
    private fun getOrCreateResourceLoader(): ResourceLoader {
        activeResourceLoader?.let { return it }
        check(Looper.myLooper() == Looper.getMainLooper()) {
            "ModelLoader.resourceLoader must first be read on the main thread"
        }
        lifecycle.checkCanCreate("create gltfio's resource loader")
        return traceScene("SceneView.resourceLoader") {
            GltfioTextureTables.creating {
                traceScene("SceneView.createResourceLoader") { ResourceLoader(engine, true) }
            }
        }.also { activeResourceLoader = it }
    }

    /**
     * The gltfio loader that finalises every model's textures, pumped by [updateLoad].
     * The first model or direct read creates the loader. [destroyModel] can retire it when
     * the last model is destroyed or a texture load is interrupted. The next model or read
     * creates a fresh loader. The previous one stays valid until [destroy].
     *
     * Read this property on the main thread each time. A background read throws
     * [IllegalStateException] whenever it would create a loader, including after retirement.
     */
    var resourceLoader: ResourceLoader
        get() = getOrCreateResourceLoader()
        set(value) {
            activeResourceLoader = value
        }

    // Loaders detached after a finish or cancel (see `asyncLoad`), kept alive until `destroy()`:
    // gltfio's Java `ResourceLoader.destroy()` does not zero its native handle, so any caller still
    // holding the old reference (an app, a progress read on another thread) would otherwise call
    // into freed memory.
    private val retiredResourceLoaders = mutableListOf<ResourceLoader>()

    private val models = java.util.Collections.synchronizedList(mutableListOf<Model>())
//    private val modelInstances = mutableListOf<ModelInstance>()

    /**
     * Gets the status of an asynchronous resource load as a percentage in [0,1].
     *
     * **This is not a "still loading?" flag.** It reports Filament's progress over the resources of
     * the last [asyncBeginLoad][com.google.android.filament.gltfio.ResourceLoader.asyncBeginLoad],
     * and a loader that was never asked for one reports `0`, not `1`. Ask [isLoading] instead.
     *
     * Read on the main thread, it asks gltfio. Read on any other thread, it is the value the main
     * thread last read — at the latest, the render loop's last [updateLoad] — because gltfio's
     * loader can be freed on the main thread between a check and the call. `0` once this loader or
     * its engine is destroyed.
     */
    val progress: Float get() = if (Looper.myLooper() == Looper.getMainLooper()) readProgress() else lastProgress

    // `progress` as the main thread last read it, for the readers on other threads.
    @Volatile
    private var lastProgress = 0f

    /** gltfio's progress, cached for the other threads. Main thread only. */
    private fun readProgress(): Float {
        val loader = activeResourceLoader
        lastProgress = if (loader != null && lifecycle.canTouchNatives) loader.asyncGetLoadProgress() else 0f
        return lastProgress
    }

    // Written on the main thread only (both `asyncBeginLoad` call sites hop to it, and `updateLoad`
    // is the render loop). Volatile because `isLoading` is public: a progress UI reading it from a
    // composition on another dispatcher must not see a stale `true` forever.
    @Volatile
    private var asyncLoadStarted = false

    private fun retireResourceLoader() {
        retiredResourceLoaders += checkNotNull(activeResourceLoader)
        activeResourceLoader = null
    }

    // The model gltfio's ResourceLoader last began an async load for, i.e. the only one whose
    // textures can still be decoding (#3868). Every destroy path goes through `destroyModel`, which
    // cancels that load before freeing the model. Main thread only, like both callbacks.
    private val asyncLoad = AsyncLoadSlot<Model>(
        beginLoad = { model ->
            asyncLoadStarted = true
            // `false` when the asset's resources were already loaded, or when its meshopt
            // compressed buffers fail to decode (ResourceLoader.cpp, `loadResources`). Both return
            // before any texture is queued. A missing buffer still returns `true`, see
            // GltfBufferUris: that is why every load checks the buffers itself before beginning.
            traceScene("SceneView.asyncBeginLoad") { checkNotNull(activeResourceLoader).asyncBeginLoad(model) }
                .also { readProgress() }
        },
        restoreLoad = { previous ->
            // A refused begin left the native load pointing at the refused asset, while
            // `previous` may still be decoding on this same loader (no cancel or swap happens with
            // an item in flight). Begin it again: it stores the pointer first, then returns
            // `false` at once because its resources are already loaded, with no other effect.
            checkNotNull(activeResourceLoader).asyncBeginLoad(previous)
        },
        cancelLoad = { inFlight ->
            // `asyncCancelLoad` drops the asset pointer `updateLoad` would otherwise keep
            // dereferencing, after waiting for the decoder jobs already running (stb cannot
            // interrupt one), then flushes the engine. When it interrupted a load, the providers
            // retire the unfinished textures without counting them as finalised: progress could
            // never reach 1 again on this loader and `isLoading` would hold the render loop awake
            // forever. The next load gets a fresh loader.
            val loader = checkNotNull(activeResourceLoader)
            val interrupted = inFlight != null && loader.asyncGetLoadProgress() < 1f
            loader.asyncCancelLoad()
            if (interrupted) {
                loader.evictResourceData()
                retireResourceLoader()
            }
            asyncLoadStarted = false
            readProgress()
        },
        finishLoad = {
            // The load is done (#3981), or it was refused with no earlier load in flight, which
            // queued no texture: `asyncCancelLoad` would join no decoder and only `flushAndWait`
            // the engine, a backend round trip on the main thread. Its one other
            // effect, dropping the asset pointer before the asset is freed, comes from retiring
            // this loader instead: nothing of it is left to finalise.
            retireResourceLoader()
            asyncLoadStarted = false
            readProgress()
        },
    )

    // Model destroys waiting for their load to settle (#3981): the loader's own natives outlive them.
    private val settlingDestroys = SettlingDestroys(engine)

    // Builds a model's shader programs before a suspending load hands it out.
    private val shaders = ModelShaders(engine, this)

    // Device tests cancel at these boundaries without racing the decoder or GPU callbacks.
    internal var onWebPStoredForTest: ((StoredPng.Budget) -> Unit)? = null
    internal var onShadersSubmittedForTest: (() -> Unit)? = null

    // Asked before every call into gltfio that a destroyed loader or engine would turn into a
    // native abort (see LoaderLifecycle).
    private val lifecycle = LoaderLifecycle(isEngineAlive = { engine.isValid })

    // The GPU's largest texture side, which GltfLimits holds every model's textures to: a larger
    // one is a PreconditionPanic in gltfio's texture providers. Read here, on the engine's thread.
    private val maxTextureSize = Texture.getMaxTextureSize(engine, Texture.Sampler.SAMPLER_2D)

    /**
     * Whether an asynchronous resource load is in flight — i.e. one was started and Filament has
     * not finished finalising its textures.
     *
     * This is the honest form of "is this scene still loading?", and the one `SceneView` renders
     * on: texture finalisation happens inside the frame loop, so a scene that parked while a load
     * was outstanding would sit there untextured. [progress] alone cannot answer it, because `0`
     * means both "nothing started" and "started, nothing done yet" — see
     * [io.github.sceneview.isAsyncLoadPending]. Off the main thread it reads [progress] as the
     * main thread last saw it, see there.
     */
    val isLoading: Boolean get() = lifecycle.canTouchNatives && isAsyncLoadPending(asyncLoadStarted, progress)

    /**
     * Whether each model keeps its triangles as it loads, for the part of it a finger will tap
     * (`ModelNode.onPartTap`, `CollisionSystem.nearestPart`).
     *
     * `false` by default, and right for most apps: the file of a model is read again, in the
     * background, once it is given an `onPartTap`, or a finger or a ray that looks for a part may be on
     * it. Without either, a model costs nothing. Some models cannot be read again: one created from a
     * [Buffer], one whose buffers a `resourceResolver` of yours reads, one from a URL no longer in
     * `FileCache`. Their parts are then told by their boxes, and the log says why. Set this to `true`
     * before loading them:
     *
     * ```kotlin
     * val modelLoader = rememberModelLoader(engine).apply { keepPartTriangles = true }
     * ```
     *
     * It costs every model loaded from then on about 1.3 MB of Java heap for 100,000 triangles, 24 MB
     * at most for all those of the app, and the time to read them: on the calling thread in
     * [createModel], [createModelInstance] and [createInstancedModel], off the main thread in the others.
     */
    var keepPartTriangles: Boolean = false

    /**
     * Whether a model asked for while its scene is on screen is handed out once its shader programs
     * are built, so that its first frame does not hold the picture to build them.
     *
     * `true` by default. Set it to `false` where the driver is not to be trusted to build programs
     * beside the frames, on a GPU your crash reports name for instance: they are then built at the
     * first draw of the model, which holds the picture for as long as that takes. It is read by each
     * load as it begins:
     *
     * ```kotlin
     * val modelLoader = rememberModelLoader(engine).apply { compileShadersAhead = false }
     * ```
     */
    var compileShadersAhead: Boolean
        get() = shaders.enabled
        set(value) {
            shaders.enabled = value
        }

    /**
     * The model-space bounds of an animated GLB or glTF at time zero with default playback.
     * `firstFrameBounds("models/train.glb")?.extents` is its size, in the units of the file.
     *
     * Reads [fileLocation] and any sibling buffers off the main thread on each call. Applies
     * every clip in file order and measures the indexed vertices after morphing and skinning.
     * This creates no Filament asset and leaves playback and rest-pose sizing alone.
     *
     * Returns `null` for a file without animation, unreadable geometry (including Draco, meshopt
     * or embedded data URI buffers), or a measurement over budget (two million vertices,
     * counting repeated meshes and active position targets).
     */
    suspend fun firstFrameBounds(fileLocation: String): Aabb? =
        loadOrNull(TAG, fileLocation, "Could not measure") {
            withContext(Dispatchers.Default) {
                val file = readModelFile(fileLocation, null) ?: return@withContext null
                val gltf = GltfLimits.parse(file)
                val json = gltf.json ?: return@withContext null
                if (!json.has("animations")) return@withContext null
                gltf.check(maxTextureSize = 0)
                val buffers = json.getJSONArray("buffers")
                val resources = mutableMapOf<String, Buffer>()
                for (i in 0 until buffers.length()) {
                    val uri = buffers.getJSONObject(i).optString("uri")
                    if (uri.isEmpty() || uri.startsWith("data:") || uri in resources) continue
                    resources[uri] = readModelFile(getFolderPath(fileLocation, uri), null) ?: return@withContext null
                }
                val box = gltf.firstFrameBounds(resources::get) ?: return@withContext null
                Aabb.fromMinMax(Position(box[0], box[1], box[2]), Position(box[3], box[4], box[5]))
            }
        }

    /**
     * Creates a [Model] from the contents of a GLB or GLTF [Buffer].
     *
     * @param buffer             The binary glTF/GLB data.
     * @param releaseSourceData  When `true` (default), calls [FilamentAsset.releaseSourceData]
     *                           after resource loading to free the glTF hierarchy. Set to `false`
     *                           if you need to call [createInstance] on this model later.
     * @param resourceResolver   Resolves GLTF external resource file names to buffers.
     * @return The loaded [Model].
     * @throws IllegalArgumentException if the buffer cannot be parsed, or if one of its external
     * `.bin` buffers cannot be resolved (the model is destroyed and the miss logged). A texture the
     * resolver cannot read is logged and skipped. Also when the glTF is one Filament's release
     * build would crash on rather than refuse — an accessor or buffer view past its data, an
     * external buffer shorter than it declares, a skinned mesh of more than 256 joints, a texture
     * larger than the GPU's largest, morph weights animated past 256 targets: the message names
     * each one, and a model already created for it is destroyed.
     * A model that requires an extension gltfio cannot load (see [SUPPORTED_GLTF_EXTENSIONS]) is
     * logged and loaded anyway, without what the extension carries, as it always was; only
     * [awaitModelInstance] refuses it.
     * @throws UnsupportedModelFormat when the buffer is none of [supportedFormats], before any
     * native parse; a mesh its converter cannot parse throws that converter's exception.
     * @throws IllegalStateException once this loader, or its engine, is destroyed; or if
     * [resourceResolver] destroys the model it is resolving, by a `clear()`, `destroy()` or
     * `destroyModel` on this loader: nothing more is asked of gltfio.
     *
     * WebP glTF textures (`EXT_texture_webp`) embedded in the payload are re-encoded to PNG first,
     * because Filament's Android build registers no `image/webp` decoder and would otherwise render
     * the model untextured (#2305); separate `.webp` files are converted once [resourceResolver]
     * has read them. That costs one decode and a lossless PNG write per WebP texture, **on the
     * calling thread** here; the `suspend` [loadModel] does it off the main thread instead. A model
     * without WebP textures is untouched. The same goes for the one parse of the glTF JSON that
     * checks it against Filament's limits: proportional to the JSON, never to the images.
     *
     * @see AssetLoader.createAsset
     */
    @MainThread
    fun createModel(
        buffer: Buffer,
        releaseSourceData: Boolean = true,
        resourceResolver: (resourceFileName: String) -> Buffer? = { null }
    ): Model = createModel(buffer, null, releaseSourceData, resourceResolver)

    /** Create a model, choosing the unit for STL/OBJ/PLY; declared units always win. */
    @MainThread
    fun createModel(
        buffer: Buffer,
        unit: ModelUnit?,
        releaseSourceData: Boolean = true,
        resourceResolver: (resourceFileName: String) -> Buffer? = { null }
    ): Model = createModel(buffer, null, unit, releaseSourceData, resourceResolver)

    /** The body of every `createModel`: [location] is where the loader read [buffer], `null` when the app gave it. */
    @MainThread
    private fun createModel(
        buffer: Buffer,
        location: String?,
        unit: ModelUnit?,
        releaseSourceData: Boolean,
        resourceResolver: (resourceFileName: String) -> Buffer?,
    ): Model = PlatformTranscoder().use { transcoder ->
        lifecycle.checkCanCreate("create a model")
        checkMainThread("createModel")
        val byteCount = buffer.remaining()
        val source = buffer.toFilamentModelSource(transcoder, location, unit)
        val gltf = source.gltf.also { it.check(maxTextureSize, source.embedded::get) }
        val model = createAsset(source.buffer)
            .also { recordingProvider.ownership.claim(it) }
            ?: throw IllegalArgumentException("Failed to parse glTF model from buffer")
        models += model
        val resolved = loadResources(model, source, gltf, resourceResolver)
        recordParts(model, gltf, resolved, location, unit, byteCount, resourceResolver)
        if (releaseSourceData) {
            model.releaseSourceDataIfAlive()
        }
        model
    }

    /**
     * Creates a [Model] from the contents of a GLB or GLTF asset file.
     *
     * @see createModel
     */
    @MainThread
    fun createModel(
        assetFileLocation: String,
        releaseSourceData: Boolean = true,
        resourceResolver: (resourceFileName: String) -> Buffer? = filesNextTo(assetFileLocation)
    ): Model = createModel(context.assets.readBuffer(assetFileLocation), assetFileLocation, null, releaseSourceData, resourceResolver)

    /**
     * Creates a [Model] from the contents of a GLB or GLTF raw file.
     *
     * @see createModel
     */
    @MainThread
    fun createModel(
        @RawRes rawResId: Int,
        releaseSourceData: Boolean = true,
        resourceResolver: (resourceFileName: String) -> Buffer? = { null }
    ): Model = createModel(rawResId, null, releaseSourceData, resourceResolver)

    /**
     * Creates a [Model] from the contents of a GLB or GLTF file.
     *
     * @see createModel
     */
    @MainThread
    fun createModel(
        file: File,
        releaseSourceData: Boolean = true,
        resourceResolver: (resourceFileName: String) -> Buffer? = filesNextTo(file)
    ): Model = createModel(file.readBuffer(), file.absolutePath, null, releaseSourceData, resourceResolver)

    /** File formats accepted by this mesh loader; splats use their own renderer. */
    val supportedFormats: Set<ModelFormat> get() = ModelConverter.supportedFormats

    /** Create a model using [unit] for unitless mesh files. */
    @MainThread
    fun createModel(
        assetFileLocation: String,
        unit: ModelUnit?,
        releaseSourceData: Boolean = true,
        resourceResolver: (String) -> Buffer? = filesNextTo(assetFileLocation),
    ): Model = createModel(context.assets.readBuffer(assetFileLocation), assetFileLocation, unit, releaseSourceData, resourceResolver)

    /** Create a model using [unit] for unitless mesh files. */
    @MainThread
    fun createModel(
        @RawRes rawResId: Int,
        unit: ModelUnit?,
        releaseSourceData: Boolean = true,
        resourceResolver: (String) -> Buffer? = { null },
    ): Model =
        createModel(context.resources.readBuffer(rawResId), context.getResourceUri(rawResId), unit, releaseSourceData, resourceResolver)

    /** Create a model using [unit] for unitless mesh files. */
    @MainThread
    fun createModel(
        file: File,
        unit: ModelUnit?,
        releaseSourceData: Boolean = true,
        resourceResolver: (String) -> Buffer? = filesNextTo(file),
    ): Model = createModel(file.readBuffer(), file.absolutePath, unit, releaseSourceData, resourceResolver)

    /** Create an instance using [unit] for unitless mesh files. */
    @MainThread
    fun createModelInstance(
        buffer: Buffer,
        unit: ModelUnit?,
        resourceResolver: (String) -> Buffer? = { null },
    ): ModelInstance = createModel(buffer, unit, true, resourceResolver).instance

    /** Create an instance using [unit] for unitless mesh files. */
    @MainThread
    fun createModelInstance(
        assetFileLocation: String,
        unit: ModelUnit?,
        resourceResolver: (String) -> Buffer? = filesNextTo(assetFileLocation),
    ): ModelInstance = createModel(assetFileLocation, unit, true, resourceResolver).instance

    /** Create an instance using [unit] for unitless mesh files. */
    @MainThread
    fun createModelInstance(
        @RawRes rawResId: Int,
        unit: ModelUnit?,
        resourceResolver: (String) -> Buffer? = { null },
    ): ModelInstance = createModel(rawResId, unit, true, resourceResolver).instance

    /** Create an instance using [unit] for unitless mesh files. */
    @MainThread
    fun createModelInstance(
        file: File,
        unit: ModelUnit?,
        resourceResolver: (String) -> Buffer? = filesNextTo(file),
    ): ModelInstance = createModel(file, unit, true, resourceResolver).instance

    /** Create instances using [unit] for unitless mesh files. */
    @MainThread
    fun createInstancedModel(
        assetFileLocation: String,
        unit: ModelUnit?,
        count: Int,
        resourceResolver: (String) -> Buffer? = filesNextTo(assetFileLocation),
    ): List<ModelInstance> = createInstancedModel(context.assets.readBuffer(assetFileLocation), assetFileLocation, unit, count, resourceResolver)

    /** Create instances using [unit] for unitless mesh files. */
    @MainThread
    fun createInstancedModel(
        @RawRes rawResId: Int,
        unit: ModelUnit?,
        count: Int,
        resourceResolver: (String) -> Buffer? = { null },
    ): List<ModelInstance> =
        createInstancedModel(context.resources.readBuffer(rawResId), context.getResourceUri(rawResId), unit, count, resourceResolver)

    /** Create instances using [unit] for unitless mesh files. */
    @MainThread
    fun createInstancedModel(
        file: File,
        unit: ModelUnit?,
        count: Int,
        resourceResolver: (String) -> Buffer? = filesNextTo(file),
    ): List<ModelInstance> = createInstancedModel(file.readBuffer(), file.absolutePath, unit, count, resourceResolver)

    /**
     * Loads a [Model] from the contents of a GLB or GLTF file.
     *
     * @param fileLocation the .glb or .gltf file location:
     * - A relative asset file location *models/mymodel.glb*
     * - An android resource from the res folder *context.getResourceUri(R.raw.mymodel)*
     * - A File path *Uri.fromFile(myModelFile).path*
     * - An http or https url *https://mydomain.com/mymodel.glb*
     * @return the model, or `null` when the file cannot be read or parsed; the reason is logged. A
     * model that requires an extension gltfio cannot load (see [SUPPORTED_GLTF_EXTENSIONS]) is
     * logged and loaded anyway, without what the extension carries; to refuse it with an
     * [UnsupportedGltfExtensionException] instead, see [awaitModelInstance].
     * A file that is none of [supportedFormats] (STEP, FBX, USDZ, a Gaussian-splat PLY or SPZ, or
     * bytes and an extension both unrecognised), or that its mesh converter cannot parse (an HTML
     * error page saved as `.stl`), is logged and returns `null` too, before any native parse; for
     * the typed [UnsupportedModelFormat], see [awaitModelInstance].
     *
     * @see createModel
     */
    suspend fun loadModel(
        fileLocation: String,
        resourceResolver: (resourceFileName: String) -> String = { getFolderPath(fileLocation, it) }
    ): Model? = loadModel(fileLocation, null, resourceResolver)

    /**
     * Load a supported format with [unit] for STL/OBJ/PLY. Returns `null` and logs, as the
     * overload without [unit] does, for an unsupported or unparseable file.
     */
    suspend fun loadModel(
        fileLocation: String,
        unit: ModelUnit?,
        resourceResolver: (resourceFileName: String) -> String = { getFolderPath(fileLocation, it) }
    ): Model? = loadModelThen(fileLocation, resourceResolver, ::createAsset, unit = unit) { it }

    /** Let the snapshot queue report the read error. The renderer handles texture uploads itself. */
    internal suspend fun loadModelForSnapshot(fileLocation: String): Model? = loadModelThen(
        fileLocation,
        resourceResolver = { getFolderPath(fileLocation, it) },
        create = ::createAsset,
        onReadFailed = { throw it },
    ) { it }

    /**
     * Shared body of every suspend load: reads and converts the file off the main thread, creates
     * the asset with [create] on the main thread, fetches its external resources, then begins its
     * async load and runs [onLoadBegun] in **one** main-thread hop.
     *
     * That hop feeds the resources and begins the load together, so an interrupted cancel (which
     * swaps [resourceLoader], see `asyncLoad`) can never split a model's resources across two
     * loaders. It also checks the model is still alive first: `clear()` can destroy it while its
     * resources are fetched, and `asyncBeginLoad` or any JNI call on a freed asset is a native
     * crash (#3868). The result is `null` when the file, the parse or the model itself is gone,
     * and when one of the model's external buffers cannot be read: that model is destroyed rather
     * than handed out with no geometry (see [GltfBufferUris]). Each of these is logged.
     *
     * A model that requires an extension gltfio cannot load is found before any Filament call and
     * handed to [onUnsupported]: by default logged, the model then loading as it always did
     * (without what the extension carries), while [awaitModelInstance] throws the
     * [UnsupportedGltfExtensionException] there instead.
     *
     * A glTF Filament's release build would crash on (see [GltfLimits]) is refused, logged, and
     * handed to [onRefused]: by default nothing more, the result being `null`, while
     * [awaitModelInstance] throws the [GltfLimitException] there instead (a model already created
     * for it is destroyed first).
     *
     * A file that is none of [supportedFormats] ([UnsupportedModelFormat]), or that a mesh
     * converter cannot parse (`StlParseException` and its siblings), is logged and handed to
     * [onUnreadable] the same way: `null` by default, thrown by [awaitModelInstance].
     *
     * A failed read of the main file is logged and handed to [onReadFailed]. The default returns `null`.
     * [awaitModelInstance] and [loadModelForSnapshot] rethrow the original exception.
     * [onFailure] lets a node keep the cause of a failed load without changing the loader's
     * policy on unsupported extensions or waiting for texture uploads.
     *
     * [onProgress] gets the [Stage.Reading] and [Stage.Creating] steps, from whichever thread
     * reached them (see [awaitModelInstance], which hands them to the main thread).
     */
    private suspend fun <R : Any> loadModelThen(
        fileLocation: String,
        resourceResolver: (resourceFileName: String) -> String,
        create: (Buffer) -> Model?,
        onProgress: ((ModelLoadProgress) -> Unit)? = null,
        onFailure: (Throwable) -> Unit = {},
        onDestroyedMeanwhile: () -> Unit = {
            Log.w(TAG, "${fileLocation.withoutQueryOrFragment()} was destroyed while it loaded")
            onFailure(IllegalStateException("The model was destroyed while it loaded"))
        },
        onUnsupported: (UnsupportedGltfExtensionException) -> Unit = ::logUnsupported,
        onRefused: (GltfLimitException) -> Unit = onFailure,
        onUnreadable: (RuntimeException) -> Unit = onFailure,
        onReadFailed: (Exception) -> Unit = onFailure,
        unit: ModelUnit? = null,
        onLoadBegun: (Model) -> R,
    ): R? = ModelLoadsInFlight.track {
        PlatformTranscoder(onWebPStoredForTest).use { transcoder ->
            loadModelThenTracked(
                fileLocation, resourceResolver, create, onProgress, onDestroyedMeanwhile,
                onUnsupported, onFailure, onRefused, onUnreadable, onReadFailed, unit, transcoder, onLoadBegun,
            )
        }
    }

    /** The body of [loadModelThen], registered in [ModelLoadsInFlight] while it runs. */
    private suspend fun <R : Any> loadModelThenTracked(
        fileLocation: String,
        resourceResolver: (resourceFileName: String) -> String,
        create: (Buffer) -> Model?,
        onProgress: ((ModelLoadProgress) -> Unit)?,
        onDestroyedMeanwhile: () -> Unit,
        onUnsupported: (UnsupportedGltfExtensionException) -> Unit,
        onFailure: (Throwable) -> Unit,
        onRefused: (GltfLimitException) -> Unit,
        onUnreadable: (RuntimeException) -> Unit,
        onReadFailed: (Exception) -> Unit,
        unit: ModelUnit?,
        transcoder: PlatformTranscoder,
        onLoadBegun: (Model) -> R,
    ): R? {
        // What is on screen now is what building the model's programs at its first draw would hold.
        val onScreen = shaders.viewsOnScreen()
        val logPath = fileLocation.withoutQueryOrFragment()
        // As it is set when the load starts, not once the file is there.
        val keepsTriangles = keepPartTriangles
        onProgress?.invoke(ModelLoadProgress(Stage.Reading, 0f))
        val buffer = try {
            readModelFile(
                fileLocation,
                onProgress?.let { report -> { read: Float -> report(ModelLoadProgress(Stage.Reading, READING_END * read)) } },
                onFailure,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failed: Exception) {
            // Closing a cancelled request's socket can surface as an IO error.
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Could not read $logPath: ${failed.readFailureReason()}")
            onReadFailed(failed)
            return null
        } ?: run {
            Log.w(TAG, "Could not read $logPath")
            onFailure(IOException("Could not read $logPath"))
            return null
        }
        // A load abandoned while it read (its screen rotated away) stops here and frees the file,
        // rather than holding it through the conversions next to the new screen's load (#5271).
        // `loadFileBuffer`'s own `withContext` already throws on return; this states it.
        currentCoroutineContext().ensureActive()
        val byteCount = buffer.remaining()
        onProgress?.invoke(ModelLoadProgress(Stage.Creating, READING_END))
        // The extension check scans the JSON of what can be a 60 MB generated model, transcoding
        // decodes and re-encodes images, and the limits check parses the JSON: all stay off the
        // main thread. The extension check runs first, so its typed refusal comes before any other.
        val source = try {
            // A GLB that has to be copied to drop an extension (see GltfMaterialCompatibility) needs
            // a second array of its size: the same heap as the read, the same recovery.
            afterAbandonedLoadsOnOutOfMemory(fileLocation, "prepare", onFailure) {
                // A failed prepare may already have mapped images against both budgets.
                transcoder.reset()
                withContext(Dispatchers.Default) {
                    // The loader read these bytes itself: nobody else holds them.
                    // No step suspends: an abandoned load would otherwise run them all, holding the file.
                    buffer.toFilamentModelSource(transcoder, fileLocation, unit, onUnsupported, ownsSource = true) { ensureActive() }
                }
            } ?: return null
        } catch (unreadable: RuntimeException) {
            // An unsupported format, or a file its extension sent to a converter that cannot parse
            // it (an HTML error page saved as `.stl`): logged, then the result is `null`.
            val reason = unreadable.modelRefusalReason() ?: throw unreadable
            Log.w(TAG, "Could not load $logPath: $reason")
            if (unreadable !is GltfLimitException) discardUnreadableDownload(fileLocation)
            onUnreadable(unreadable)
            return null
        }
        val gltf = source.gltf
        val embedded = source.embedded
        val violations = withContext(Dispatchers.Default) { gltf.violations(maxTextureSize, embedded::get) }
        if (violations.isNotEmpty()) {
            val refusal = GltfLimitException(violations)
            Log.w(TAG, "Could not load $logPath: ${refusal.message}")
            if (gltf.malformedJson) discardUnreadableDownload(fileLocation)
            onRefused(refusal)
            return null
        }
        // Registering into `models` happens *inside* the create block, in the same
        // uninterrupted hop onto `dispatcher` as the asset creation itself (#3523): that is
        // what guarantees a cancellation landing right after creation still finds the model
        // in the registry, so createOrDestroyOnCancel's own destroy(created) call below goes
        // through the same claim-then-destroy path as every other destroyModel() caller
        // instead of racing it.
        val model = createOrDestroyOnCancel(::destroyModel) {
            // A plain `loadModel` runs in its caller's scope, which `destroy()` does not cancel.
            if (!lifecycle.canCreate) return@createOrDestroyOnCancel null
            create(source.buffer).also { recordingProvider.ownership.claim(it) }?.also { models += it }
        } ?: run {
            if (lifecycle.canCreate) {
                Log.w(TAG, "Could not parse $logPath")
                discardUnreadableDownload(fileLocation)
                onFailure(IllegalArgumentException("Could not parse $logPath"))
            } else {
                Log.w(TAG, "Not loading $logPath: this ModelLoader or its Engine was destroyed")
                onFailure(IllegalStateException("The ModelLoader or its Engine was destroyed"))
            }
            return null
        }
        // Whatever stops the load from here on — a cancellation, a resource resolver that throws,
        // a missing buffer — destroys the model: it is registered, but no caller will ever hold it.
        return try {
            destroyOnFailure(model, ::destroyModel) {
                // `data:` URIs are decoded by gltfio itself; only the others are fetched here.
                val uris = withContext(Dispatchers.Main) {
                    model.takeIf { it in models }?.resourceUris
                }?.filterNot { it.startsWith("data:") || it in embedded } ?: run {
                    onDestroyedMeanwhile()
                    return@destroyOnFailure null
                }
                val kinds = withContext(Dispatchers.Default) { GltfBufferUris.kinds(source.buffer, uris) }
                val bufferUris = kinds.buffers
                val locations = uris.associateWith(resourceResolver)
                val convertedImages = mutableMapOf<String, Buffer>()
                val resources = uris.mapNotNull { uri ->
                    loadResourceOrNull(logPath, locations.getValue(uri), isBuffer = uri in bufferUris, onFailure)
                        ?.let { data ->
                            // Only an external WebP image is converted, off the main thread; never
                            // a buffer, even one whose bytes start with a WebP of their own.
                            if (source.isExternalWebP(uri) && uri !in bufferUris) {
                                val png = withContext(Dispatchers.Default) {
                                    WebPTextureTranscoder.transcodeResource(uri, data, transcoder)
                                }
                                if (png !== data) convertedImages[uri] = png
                                uri to png
                            } else {
                                uri to data
                            }
                        }
                }
                val supplied = resources.mapTo(HashSet()) { it.first }
                val missing = bufferUris - supplied
                // Only an image the JSON declares is fed the stand-in: gltfio would read anything
                // else (a buffer it was not recognised as) as 1 byte, out of bounds.
                val missingTextures = uris.filter { it !in supplied && it in kinds.images }
                if (missing.isNotEmpty()) {
                    val names = missing.joinToString { it.withoutQueryOrFragment() }
                    throw UnloadableModelException("Could not load $logPath without $names")
                }
                val cgltfKeys = withContext(Dispatchers.Default) { cgltfKeys(source.buffer, uris) }
                // Every vertex of a skinned mesh is moved by its joints: off the main thread.
                val (restPose, animationData, shapes) = withContext(Dispatchers.Default) {
                    val loaded = resources.toMap()
                    gltf.framingData(loaded::get, offMain = true)
                }
                val pickGeometry =
                    if (keepsTriangles) withContext(Dispatchers.Default) { gltf.pickGeometry(resources.toMap()::get) } else null
                val pickFile = PickFile(fileLocation, unit, byteCount, locations.filterKeys { it in bufferUris }, readAgain)
                val hasSkins = gltf.hasSkins
                // Read now, detached: the Main block below then holds neither `gltf` nor `source`,
                // which both keep the whole GLB (its BIN chunk included) reachable (#5271).
                val emissiveStrengths = gltf.emissiveStrengths()
                if (resources.isNotEmpty()) {
                    // The converted bytes (a PNG for an external WebP image), as gltfio gets them.
                    val loaded = resources.toMap()
                    // A buffer shorter than it says, or a texture too large: measured once read.
                    val unloadable = withContext(Dispatchers.Default) { gltf.violations(maxTextureSize, loaded::get) }
                    if (unloadable.isNotEmpty()) {
                        val refusal = GltfLimitException(unloadable)
                        // Thrown by awaitModelInstance's hook: destroyOnFailure destroys the model.
                        onRefused(refusal)
                        throw UnloadableModelException(
                            "Could not load $logPath: ${refusal.message}",
                        )
                    }
                }
                withContext(Dispatchers.Main) {
                    // `destroy()` frees the resource loader once the models settle: none to feed.
                    if (model !in models || !lifecycle.canCreate) {
                        onDestroyedMeanwhile()
                        return@withContext null
                    }
                    getOrCreateResourceLoader()
                    resources.forEach { (uri, data) ->
                        if (uri !in convertedImages) addResource(uri, data, cgltfKeys[uri])
                    }
                    // Images only, which cgltfKeys never names: fed under their `uri` as written.
                    missingTextures.forEach { addResource(it, unreadableTexture(), cgltfKeys[it]) }
                    if (!beginWithImages(model, embedded + convertedImages)) {
                        // A fresh asset is refused only when its meshopt buffers fail to decode,
                        // before gltfio queues any texture. `asyncLoad.begin` already handed the
                        // slot back to the earlier load if one is in flight, so the destroy that
                        // follows the throw is immediate; otherwise it detaches this load through
                        // `finishLoad`, without `asyncCancelLoad`'s `flushAndWait`.
                        // Dropping the resources fed above is safe even with an earlier load still
                        // decoding: in Filament 1.72.1 the texture providers copy their source
                        // bytes when a texture is pushed, and the buffers were already uploaded.
                        activeResourceLoader?.evictResourceData()
                        throw UnloadableModelException(
                            "gltfio refused to begin the resource load of $logPath " +
                                "(its meshopt-compressed data could not be decoded)",
                        )
                    }
                    // StbProvider copied the images and beginWithImages cleared their cache entries.
                    // Return the shared budget before shader preparation can suspend.
                    transcoder.reset()
                    // The authored glow AR scales from (#4950): Filament cannot read it back.
                    EmissiveScale.record(model, emissiveStrengths)
                    recordFraming(model, restPose, hasSkins, animationData, shapes)
                    if (keepsTriangles) PickGeometries.read(model) { pickGeometry } else PickGeometries.record(model, pickFile)
                    val loaded = onLoadBegun(model)
                    // The textures decode meanwhile. The first frame that draws the model then
                    // finds its programs built, rather than holding the picture to build them.
                    shaders.prepare(model, onScreen)
                    if (model !in models) {
                        onDestroyedMeanwhile()
                        return@withContext null
                    }
                    loaded
                }
            }
        } catch (failure: UnloadableModelException) {
            Log.w(TAG, "${failure.message}; the model was destroyed")
            onFailure(failure)
            null
        }
    }

    // HTTP 200 can be an error page. Evict before reporting the failure, since the callback
    // may retry immediately. A missing side file or a device limit says nothing about these bytes.
    private suspend fun discardUnreadableDownload(fileLocation: String) {
        if (!FileCache.enabled) return
        when (Uri.parse(fileLocation).scheme) {
            "http", "https" -> withContext(Dispatchers.IO) {
                FileCache.remove(context.fileCacheDir, fileLocation)
            }
        }
    }

    /**
     * Reads [fileLocation] for [loadModelThen], with the recovery of [afterAbandonedLoadsOnOutOfMemory].
     */
    private suspend fun readModelFile(
        fileLocation: String,
        onRead: ((Float) -> Unit)?,
        onFailure: (Throwable) -> Unit = {},
    ): Buffer? =
        afterAbandonedLoadsOnOutOfMemory(fileLocation, "read", onFailure) {
            FileLoader.loadFileBuffer(context, fileLocation, onRead)
        }

    /**
     * Runs [step], one of the large allocations of a load ([what]: reading the file, or copying
     * it). When the Java heap has no room for it, as on a 16 MiB Android 8 heap while the previous
     * screen's abandoned load still holds its own copy (#5271), it waits for the abandoned loads
     * to end, then runs [step] once more. A second failure is logged and the load fails (`null`):
     * the model does not show, and the app keeps running. [step] must be safe to run twice.
     */
    private suspend fun <T : Any> afterAbandonedLoadsOnOutOfMemory(
        fileLocation: String,
        what: String,
        onFailure: (Throwable) -> Unit,
        step: suspend () -> T?,
    ): T? {
        try {
            return step()
        } catch (_: OutOfMemoryError) {
            // An abandoned load unwinds here: it has nothing to retry for.
            currentCoroutineContext().ensureActive()
        }
        val logPath = fileLocation.withoutQueryOrFragment()
        Log.w(
            TAG,
            "OutOfMemoryError trying to $what $logPath. Waiting for " +
                "${ModelLoadsInFlight.abandonedCount} abandoned load(s), then trying again",
        )
        val settled = ModelLoadsInFlight.awaitAbandoned(ABANDONED_LOAD_WAIT_MS)
        currentCoroutineContext().ensureActive()
        if (!settled) {
            Log.w(TAG, "Abandoned loads still running after $ABANDONED_LOAD_WAIT_MS ms. Retrying $logPath")
        }
        // What the abandoned loads held is unreachable now. No explicit GC: ART runs a full
        // collection itself before it throws OutOfMemoryError on the retry's allocation.
        return try {
            step()
        } catch (error: OutOfMemoryError) {
            currentCoroutineContext().ensureActive()
            Log.e(
                TAG,
                "OutOfMemoryError trying to $what $logPath (heap limit ${Runtime.getRuntime().maxMemory() shr 20} MiB)",
            )
            onFailure(error)
            null
        }
    }

    /** A load that cannot go on (a buffer missing, a texture too large); [loadModelThen] destroys its model. */
    private class UnloadableModelException(message: String) : Exception(message)

    /**
     * Reads one external resource. On failure, logs the resource and the model's [logPath]
     * and returns `null`.
     *
     * A missing texture only leaves the model without it. A missing buffer ([isBuffer]) fails the
     * whole load instead (see [loadModelThen]): gltfio would begin it anyway and hand back a model
     * with no geometry.
     */
    private suspend fun loadResourceOrNull(
        logPath: String,
        resourceLocation: String,
        isBuffer: Boolean,
        onFailure: (Throwable) -> Unit,
    ): Buffer? {
        val outcome = if (isBuffer) "the model cannot load without it" else "loading the model without it"
        fun warn(error: Exception? = null) {
            val detail = error?.let { ": ${it.readFailureReason()}" }.orEmpty()
            Log.w(TAG, "Could not read ${resourceLocation.withoutQueryOrFragment()} for $logPath$detail ($outcome)")
        }
        return try {
            context.loadFileBuffer(resourceLocation) ?: null.also { warn() }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            warn(error)
            if (isBuffer) onFailure(error)
            null
        }
    }

    /**
     * Loads a [Model] from the contents of a GLB or GLTF file within a self owned coroutine scope.
     *
     * @param fileLocation the .glb or .gltf file location:
     * - A relative asset file location *models/mymodel.glb*
     * - An android resource from the res folder *context.getResourceUri(R.raw.mymodel)*
     * - A File path *Uri.fromFile(myModelFile).path*
     * - An http or https url *https://mydomain.com/mymodel.glb*
     * @param onResult called on the main thread with the result, or `null` if the load failed (the
     * failure is logged). Not called when the load is cancelled ([clear], [destroy] or the
     * returned [Job]).
     *
     * @see createModel
     */
    fun loadModelAsync(
        fileLocation: String,
        resourceResolver: (resourceFileName: String) -> String = {
            getFolderPath(fileLocation, it)
        },
        onResult: (Model?) -> Unit
    ): Job = launchLoad(fileLocation, failed = null, onResult) {
        loadModel(fileLocation, resourceResolver)
    }

    /** Load a supported format asynchronously, choosing the unit for STL/OBJ/PLY. */
    fun loadModelAsync(
        fileLocation: String,
        unit: ModelUnit?,
        resourceResolver: (resourceFileName: String) -> String = {
            getFolderPath(fileLocation, it)
        },
        onResult: (Model?) -> Unit
    ): Job = launchLoad(fileLocation, failed = null, onResult) {
        loadModel(fileLocation, unit, resourceResolver)
    }

    /**
     * Creates a single [ModelInstance] from the contents of a GLB or GLTF [Buffer].
     *
     * Source data is released immediately since the model will not be re-instantiated.
     *
     * Throws as [createModel] does; a model that requires an extension gltfio cannot load is
     * logged and loaded anyway, as there.
     *
     * @see createModel
     */
    @MainThread
    fun createModelInstance(
        buffer: Buffer,
        resourceResolver: (resourceFileName: String) -> Buffer? = { null }
    ): ModelInstance = createModel(buffer, releaseSourceData = true, resourceResolver).instance

    /**
     * Creates a single [ModelInstance] from the contents of a GLB or GLTF asset file.
     *
     * Source data is released immediately since the model will not be re-instantiated.
     *
     * @see createModel
     */
    @MainThread
    fun createModelInstance(
        assetFileLocation: String,
        resourceResolver: (resourceFileName: String) -> Buffer? = filesNextTo(assetFileLocation)
    ): ModelInstance = createModel(assetFileLocation, releaseSourceData = true, resourceResolver).instance

    /**
     * Creates a single [ModelInstance] from the contents of a GLB or GLTF raw resource.
     *
     * Source data is released immediately since the model will not be re-instantiated.
     *
     * @see createModel
     */
    @MainThread
    fun createModelInstance(
        @RawRes rawResId: Int,
        resourceResolver: (resourceFileName: String) -> Buffer? = { null }
    ): ModelInstance = createModel(rawResId, releaseSourceData = true, resourceResolver).instance

    /**
     * Creates a single [ModelInstance] from the contents of a GLB or GLTF file.
     *
     * Source data is released immediately since the model will not be re-instantiated.
     *
     * @see createModel
     */
    @MainThread
    fun createModelInstance(
        file: File,
        resourceResolver: (resourceFileName: String) -> Buffer? = filesNextTo(file)
    ): ModelInstance = createModel(file, releaseSourceData = true, resourceResolver).instance

    /**
     * Loads a single [ModelInstance] from the contents of a GLB or GLTF file.
     *
     * Source data is released immediately since the model will not be re-instantiated.
     *
     * Returns as soon as the asset exists: its textures are still decoding, and are finalised by
     * the frame loop. To wait for them and follow the load, see [awaitModelInstance].
     *
     * @return the instance, or `null` when the file cannot be read or parsed; the reason is logged.
     * A model that requires an extension gltfio cannot load (see [SUPPORTED_GLTF_EXTENSIONS]) is
     * logged and loaded anyway, as in [loadModel].
     * A file in no supported format, or one its mesh converter cannot parse, is logged and returns
     * `null`, as in [loadModel].
     *
     * @see loadModel
     */
    suspend fun loadModelInstance(
        fileLocation: String,
        resourceResolver: (resourceFileName: String) -> String = { getFolderPath(fileLocation, it) }
    ): ModelInstance? = loadModelInstance(fileLocation, null, resourceResolver)

    /**
     * Load a supported format with [unit] for STL/OBJ/PLY. Returns `null` and logs, as the
     * overload without [unit] does, for an unsupported or unparseable file.
     */
    suspend fun loadModelInstance(
        fileLocation: String,
        unit: ModelUnit?,
        resourceResolver: (resourceFileName: String) -> String = { getFolderPath(fileLocation, it) }
    ): ModelInstance? = loadModelInstanceForNode(fileLocation, unit, resourceResolver) {}

    internal suspend fun loadModelInstanceForNode(
        fileLocation: String,
        unit: ModelUnit?,
        resourceResolver: (String) -> String,
        onFailure: (Throwable) -> Unit,
    ): ModelInstance? = loadModelThen(
        fileLocation, resourceResolver, ::createAsset, unit = unit, onFailure = onFailure,
        onLoadBegun = ::releasedInstance,
    )

    private fun releasedInstance(model: Model): ModelInstance {
        // On the main thread, before anything else can destroy the model: releasing it after the
        // caller resumed (on the caller's thread) raced `clear()` into a JNI call on a freed
        // asset (#3868).
        model.releaseSourceDataIfAlive()
        return model.instance
    }

    /**
     * Loads a single [ModelInstance] and returns once its textures are final, reporting progress
     * along the way — for the large, texture-heavy models generation services produce (tens of
     * MB, 4K textures), where a load takes long enough to show a progress bar.
     *
     * The file is read and converted off the main thread, and the textures decode on Filament's
     * job system; only Filament's own calls (creating the asset, beginning the load, finalising
     * each texture) run on the main thread. While it waits it finalises textures itself, so it
     * also completes in a scene that renders no frame meanwhile. That wait polls every 16 ms on
     * the main thread, suspending in between: each poll is one `asyncUpdateLoad` (it uploads the
     * textures decoded since the last one), so the thread stays free for frames and input. Several
     * calls can run at once on the same loader: each follows, and waits for, its own model's
     * textures. Beginning a second load while a first one still decodes **blocks the main thread**
     * until the first one's texture decoders have finished: that is gltfio's `asyncBeginLoad`,
     * which drains the previous load's decoders before it queues new ones (the same holds for
     * [loadModelInstance] and every other async load on this loader).
     *
     * A texture that cannot be read (missing file, failed download) is logged and skipped: the
     * model loads without it. As a last resort, textures that make no progress for 10 seconds stop
     * the wait: the instance is returned with what is loaded, a texture possibly still decoding,
     * and the stall is logged, rather than failing a model whose geometry is there.
     *
     * A model that requires an extension gltfio cannot load is refused here, with an
     * [UnsupportedGltfExtensionException]; every other load on this class logs it and loads the
     * model anyway.
     *
     * @param onProgress called **on the main thread**, with a [ModelLoadProgress] whose `fraction`
     * never goes back and that never repeats a step, ending with `Textures` at `1` (below `1` only
     * after such a stall).
     * @return the instance, its textures finalised, or after a 10 s stall possibly not all of them
     * (logged).
     * @throws UnsupportedGltfExtensionException if the model requires an extension gltfio cannot
     * load (see [SUPPORTED_GLTF_EXTENSIONS]), before anything is created.
     * @throws UnsupportedModelFormat when the file is none of [supportedFormats] (STEP, FBX, USDZ,
     * a Gaussian-splat PLY or SPZ, or bytes and an extension both unrecognised), before anything
     * is created; the other loads log it and return `null`. A file its mesh converter cannot
     * parse throws that converter's exception (`StlParseException` and its siblings).
     * @throws IOException if reading the main file fails, including a missing asset or HTTP error.
     * @throws SecurityException if Android denies access to the model.
     * @throws android.content.res.Resources.NotFoundException if the Android resource no longer exists.
     * @throws IllegalArgumentException if the loader gets no data, cannot parse the model, cannot
     * resolve an external buffer or detects a glTF that would crash Filament (see [createModel]).
     * A missing external buffer's read exception is logged by type and is not retained as a cause.
     * @throws IllegalStateException if the model was destroyed meanwhile ([clear], [destroy]).
     *
     * Cancelling the call destroys the model, unless it had already returned.
     *
     * @see loadModelInstance
     * @see io.github.sceneview.rememberModelLoadState
     */
    suspend fun awaitModelInstance(
        fileLocation: String,
        resourceResolver: (resourceFileName: String) -> String = { getFolderPath(fileLocation, it) },
        onProgress: (ModelLoadProgress) -> Unit = {},
    ): ModelInstance = awaitModelInstance(fileLocation, null, resourceResolver, onProgress)

    /** Load a supported format with [unit] for STL/OBJ/PLY. */
    suspend fun awaitModelInstance(
        fileLocation: String,
        unit: ModelUnit?,
        resourceResolver: (resourceFileName: String) -> String = { getFolderPath(fileLocation, it) },
        onProgress: (ModelLoadProgress) -> Unit = {},
    ): ModelInstance {
        // Called on the main thread only: by the reporter below and by the texture loop.
        var last: ModelLoadProgress? = null
        fun report(next: ModelLoadProgress) {
            val previous = last
            // Never back, and never the same step twice (the texture loop polls every frame).
            if (previous != null && (next == previous || next.fraction < previous.fraction || next.stage < previous.stage)) return
            last = next
            onProgress(next)
        }
        // Set once the model exists, until this call returns it: whatever stops the call in between
        // (a cancellation, at any suspension point, or a failure) destroys the model, which no
        // caller will ever hold. `destroyModel` claims first, so a model `clear()` already
        // destroyed is not destroyed twice.
        var loaded: ModelInstance? = null
        try {
            return coroutineScope {
                // Reading and creating report from the IO and Default threads: hand the latest step
                // to the main thread, where `onProgress` runs. Conflated, so a fast read cannot
                // flood it.
                val steps = MutableStateFlow<ModelLoadProgress?>(null)
                val reporter = launch(Dispatchers.Main) { steps.filterNotNull().collect(::report) }
                val instance = try {
                    loadModelThen(
                        fileLocation,
                        resourceResolver,
                        ::createAsset,
                        onProgress = { steps.value = it },
                        onDestroyedMeanwhile = { throw IllegalStateException("$fileLocation was destroyed while it loaded") },
                        // The only load that throws it: the others keep their `null`-and-log contract.
                        onUnsupported = { throw it },
                        // Same for a glTF Filament's release build would crash on: the caller gets
                        // its reasons, not a generic "reason logged".
                        onRefused = { throw it },
                        // And for a file in no supported format, or one its converter cannot parse.
                        onUnreadable = { throw it },
                        onReadFailed = { throw it },
                        unit = unit,
                        onLoadBegun = { model -> releasedInstance(model).also { loaded = it } },
                    )
                } finally {
                    // Not `cancelAndJoin`: joining throws when this call is cancelled. The reporter
                    // runs on the main thread like everything below, so once cancelled it can no
                    // longer interleave with the texture steps.
                    reporter.cancel()
                } ?: throw IllegalArgumentException("Could not load $fileLocation (the reason is logged)")
                withContext(Dispatchers.Main) {
                    val available = awaitTextures(instance.model, fileLocation) { textures ->
                        report(ModelLoadProgress(Stage.Textures, TEXTURES_START + (1 - TEXTURES_START) * textures))
                    }
                    // The last report may have cleared or destroyed it: never hand out a dead model.
                    check(available && holds(instance.model)) { "$fileLocation was destroyed while its textures loaded" }
                }
                instance
            }
        } catch (failure: Throwable) {
            loaded?.let { withContext(NonCancellable + Dispatchers.Main) { destroyModel(it.model) } }
            throw failure
        }
    }

    // Main thread only, created with the first node.
    // A view can submit many empty frames before its first file arrives.
    private var attachedModels: MutableMap<ModelNode, FrameRateGate?>? = null

    @MainThread
    internal fun onModelAttached(node: ModelNode, gate: FrameRateGate?) {
        val models = attachedModels ?: mutableMapOf<ModelNode, FrameRateGate?>().also { attachedModels = it }
        models[node] = gate
    }

    @MainThread
    internal fun onModelDetached(node: ModelNode) {
        attachedModels?.remove(node)
    }

    @MainThread
    internal fun hasVisibleModel(gate: FrameRateGate?): Boolean {
        // rememberModelInstance can also run outside the scene, with only the loader in scope.
        val models = attachedModels ?: return false
        if (gate != null && !gate.hasPresented) return false
        if (gate == null && EngineRenderInvalidators.views(engine).onScreenFor(this).isEmpty()) return false
        return models.any { (node, owner) ->
            (gate == null || owner === gate) && owner?.hasPresented != false &&
                !node.isDestroyed && !node.isModelDestroyed && node.isVisible
        }
    }

    /** Pump uploads even in a parked scene. Return false if the model went away while waiting. */
    @MainThread
    internal suspend fun awaitTextures(
        model: Model,
        fileLocation: String,
        report: (Float) -> Unit = {},
    ): Boolean {
        val stall = ProgressStall(LOAD_SETTLE_STALL_MS, SystemClock::uptimeMillis)
        while (holds(model) && lifecycle.canTouchNatives) {
            updateLoad()
            val textures = textureProgress(model)
            report(textures)
            if (textures >= 1f) return true
            if (stall.stalled(textures)) {
                val path = fileLocation.withoutQueryOrFragment()
                Log.w(TAG, "Textures stalled for $LOAD_SETTLE_STALL_MS ms. Returning $path as loaded")
                return true
            }
            delay(TEXTURE_POLL_MS)
        }
        return false
    }

    /**
     * How far [model]'s own textures are, in [0, 1], right after an [updateLoad] — not the
     * loader-wide [isLoading], which another load begun meanwhile keeps `true`.
     *
     * gltfio counts textures per [resourceLoader], over every load it began: while [model] is the
     * load in flight, the loader's progress reaches `1` exactly when [model]'s textures (and any
     * left from earlier loads) are uploaded. A model with no texture reads `1` at once. Once
     * another load has begun, [model] is final: gltfio's begin waits for the previous load's
     * decoders, and the [updateLoad] that precedes this call uploaded what they produced.
     */
    @MainThread
    internal fun textureProgress(model: Model): Float =
        if (asyncLoad.inFlight === model) checkNotNull(activeResourceLoader).asyncGetLoadProgress() else 1f

    /**
     * Loads a single [ModelInstance] asynchronously from the contents of a GLB or GLTF file.
     *
     * Source data is released immediately since the model will not be re-instantiated.
     *
     * @param onResult called on the main thread with the result, or `null` if the load failed (the
     * failure is logged). Not called when the load is cancelled ([clear], [destroy] or the
     * returned [Job]).
     *
     * @see loadModel
     */
    fun loadModelInstanceAsync(
        fileLocation: String,
        resourceResolver: (resourceFileName: String) -> String = {
            getFolderPath(fileLocation, it)
        },
        onResult: (ModelInstance?) -> Unit
    ): Job = launchLoad(fileLocation, failed = null, onResult) {
        loadModelInstance(fileLocation, resourceResolver)
    }

    /** Load a supported format asynchronously, choosing the unit for STL/OBJ/PLY. */
    fun loadModelInstanceAsync(
        fileLocation: String,
        unit: ModelUnit?,
        resourceResolver: (resourceFileName: String) -> String = {
            getFolderPath(fileLocation, it)
        },
        onResult: (ModelInstance?) -> Unit
    ): Job = launchLoad(fileLocation, failed = null, onResult) {
        loadModelInstance(fileLocation, unit, resourceResolver)
    }

    /**
     * Creates a [Model] with one or more [ModelInstance]s from the contents of a GLB or GLTF file.
     *
     * Consumes the contents of a glTF 2.0 file and produces a primary asset with one or more
     * instances.
     *
     * @param count must be sized to the desired number of instances. If successful, this method
     * will populate the array with secondary instances whose resources are shared with the primary
     * asset.
     *
     * WebP glTF textures, embedded or resolved, are re-encoded to PNG on the calling thread first,
     * as in [createModel].
     *
     * @throws IllegalArgumentException if the buffer cannot be parsed, or if one of its external
     * `.bin` buffers cannot be resolved (the model is destroyed and the miss logged). A texture the
     * resolver cannot read is logged and skipped. Also when the glTF is one Filament's release
     * build would crash on rather than refuse — an accessor or buffer view past its data, an
     * external buffer shorter than it declares, a skinned mesh of more than 256 joints, a texture
     * larger than the GPU's largest, morph weights animated past 256 targets: the message names
     * each one, and a model already created for it is destroyed. A model that requires an
     * extension gltfio cannot load (see [SUPPORTED_GLTF_EXTENSIONS]) is logged and loaded anyway,
     * as in [createModel].
     * @throws IllegalStateException once this loader, or its engine, is destroyed; or if
     * [resourceResolver] destroys the model it is resolving, by a `clear()`, `destroy()` or
     * `destroyModel` on this loader: nothing more is asked of gltfio.
     *
     * @see AssetLoader.createInstancedAsset
     */
    @MainThread
    fun createInstancedModel(
        buffer: Buffer,
        count: Int,
        resourceResolver: (resourceFileName: String) -> Buffer? = { null }
    ): List<ModelInstance> = createInstancedModel(buffer, null, count, resourceResolver)

    /** Create instances with the chosen unit for STL/OBJ/PLY. */
    @MainThread
    fun createInstancedModel(
        buffer: Buffer,
        unit: ModelUnit?,
        count: Int,
        resourceResolver: (resourceFileName: String) -> Buffer? = { null }
    ): List<ModelInstance> = createInstancedModel(buffer, null, unit, count, resourceResolver)

    /** The body of every `createInstancedModel`: [location], as in [createModel]. */
    @MainThread
    private fun createInstancedModel(
        buffer: Buffer,
        location: String?,
        unit: ModelUnit?,
        count: Int,
        resourceResolver: (resourceFileName: String) -> Buffer?,
    ): List<ModelInstance> = PlatformTranscoder().use { transcoder ->
        arrayOfNulls<ModelInstance>(count).apply {
            lifecycle.checkCanCreate("create a model")
            val byteCount = buffer.remaining()
            val source = buffer.toFilamentModelSource(transcoder, location, unit)
            val gltf = source.gltf.also { it.check(maxTextureSize, source.embedded::get) }
            (assetLoader.createInstancedAsset(source.buffer, this)
                .also { recordingProvider.ownership.claim(it) }
                ?: throw IllegalArgumentException("Failed to parse glTF model from buffer")).also { model ->
                models += model
                val resolved = loadResources(model, source, gltf, resourceResolver)
                recordParts(model, gltf, resolved, location, unit, byteCount, resourceResolver)
                model.releaseSourceDataIfAlive()
            }
        }.filterNotNull()
    }

    /**
     * Creates a primary [Model] with one or more [ModelInstance]s from the contents of a GLB or
     * GLTF file.
     *
     * @param count must be sized to the desired number of instances. If successful, this method
     * will populate the array with secondary instances whose resources are shared with the primary
     * asset.
     *
     * @see createInstancedModel
     */
    @MainThread
    fun createInstancedModel(
        assetFileLocation: String,
        count: Int,
        resourceResolver: (resourceFileName: String) -> Buffer? = filesNextTo(assetFileLocation)
    ) = createInstancedModel(
        context.assets.readBuffer(assetFileLocation),
        assetFileLocation,
        null,
        count,
        resourceResolver,
    )

    /**
     * Creates a primary [Model] with one or more [ModelInstance]s from the contents of a GLB or
     * GLTF file.
     *
     * @param count must be sized to the desired number of instances. If successful, this method
     * will populate the array with secondary instances whose resources are shared with the primary
     * asset.
     *
     * @see createInstancedModel
     */
    @MainThread
    fun createInstancedModel(
        @RawRes rawResId: Int,
        count: Int,
        resourceResolver: (resourceFileName: String) -> Buffer? = { null }
    ) = createInstancedModel(rawResId, null, count, resourceResolver)


    /**
     * Creates a primary [Model] with one or more [ModelInstance]s from the contents of a GLB or
     * GLTF file.
     *
     * @param count must be sized to the desired number of instances. If successful, this method
     * will populate the array with secondary instances whose resources are shared with the primary
     * asset.
     *
     * @see createInstancedModel
     */
    @MainThread
    fun createInstancedModel(
        file: File,
        count: Int,
        resourceResolver: (resourceFileName: String) -> Buffer? = filesNextTo(file)
    ) = createInstancedModel(file.readBuffer(), file.absolutePath, null, count, resourceResolver)

    /**
     * Loads a primary [Model] with one or more [ModelInstance]s from the contents of a GLB or
     * GLTF file.
     *
     * @param fileLocation the .glb or .gltf file location:
     * - A relative asset file location *models/mymodel.glb*
     * - An android resource from the res folder *context.getResourceUri(R.raw.mymodel)*
     * - A File path *Uri.fromFile(myModelFile).path*
     * - An http or https url *https://mydomain.com/mymodel.glb*
     * @param count must be sized to the desired number of instances. If successful, this method
     * will populate the array with secondary instances whose resources are shared with the primary
     * asset.
     * @return the instances, or an empty list when the file cannot be read or parsed; the reason is
     * logged. A model that requires an extension gltfio cannot load (see
     * [SUPPORTED_GLTF_EXTENSIONS]) is logged and loaded anyway, as in [loadModel].
     * A file in no supported format, or one its mesh converter cannot parse, is logged and returns
     * an empty list, as [loadModel] returns `null`.
     *
     * @see createInstancedModel
     */
    suspend fun loadInstancedModel(
        fileLocation: String,
        count: Int,
        resourceResolver: (resourceFileName: String) -> String = { getFolderPath(fileLocation, it) }
    ): List<ModelInstance> = loadInstancedModel(fileLocation, null, count, resourceResolver)

    /** Load a supported format with [unit] for STL/OBJ/PLY. */
    suspend fun loadInstancedModel(
        fileLocation: String,
        unit: ModelUnit?,
        count: Int,
        resourceResolver: (resourceFileName: String) -> String = { getFolderPath(fileLocation, it) }
    ): List<ModelInstance> {
        val instances = arrayOfNulls<ModelInstance>(count)
        return loadModelThen(
            fileLocation,
            resourceResolver,
            create = { source ->
                assetLoader.createInstancedAsset(source, instances)
            },
            unit = unit,
            onLoadBegun = { instances.filterNotNull() },
        ) ?: listOf()
    }

    /**
     * Loads a primary [Model] with one or more [ModelInstance]s from the contents of a GLB or
     * GLTF file.
     *
     * @param fileLocation the .glb or .gltf file location:
     * - A relative asset file location *models/mymodel.glb*
     * - An android resource from the res folder *context.getResourceUri(R.raw.mymodel)*
     * - A File path *Uri.fromFile(myModelFile).path*
     * - An http or https url *https://mydomain.com/mymodel.glb*
     * @param count must be sized to the desired number of instances. If successful, this method
     * will populate the array with secondary instances whose resources are shared with the primary
     * asset.
     * @param onResult called on the main thread with the result, or an empty list if the load failed (the
     * failure is logged). Not called when the load is cancelled ([clear], [destroy] or the
     * returned [Job]).
     *
     * @see loadInstancedModel
     */
    fun loadInstancedModelAsync(
        fileLocation: String,
        count: Int,
        resourceResolver: (resourceFileName: String) -> String = {
            getFolderPath(fileLocation, it)
        },
        onResult: (List<ModelInstance>) -> Unit
    ): Job = launchLoad(fileLocation, failed = listOf(), onResult) {
        loadInstancedModel(fileLocation, count, resourceResolver)
    }

    /** Load a supported format asynchronously, choosing the unit for STL/OBJ/PLY. */
    fun loadInstancedModelAsync(
        fileLocation: String,
        unit: ModelUnit?,
        count: Int,
        resourceResolver: (resourceFileName: String) -> String = {
            getFolderPath(fileLocation, it)
        },
        onResult: (List<ModelInstance>) -> Unit
    ): Job = launchLoad(fileLocation, failed = listOf(), onResult) {
        loadInstancedModel(fileLocation, unit, count, resourceResolver)
    }

    /**
     * Runs [load] in this loader's scope and hands its result to [onResult] on the main thread.
     *
     * A load that throws reports [failed] instead, and is logged: left to escape, the exception
     * reached the thread's uncaught-exception handler (a crash on Android) and, with a plain `Job`,
     * cancelled the scope, so every later `load*Async` on this loader did nothing at all.
     */
    private fun <T> launchLoad(
        fileLocation: String,
        failed: T,
        onResult: (T) -> Unit,
        load: suspend () -> T,
    ): Job = loadScope.launch {
        val result = loadOrNull(TAG, fileLocation) { load() } ?: failed
        withContext(Dispatchers.Main) { onResult(result) }
    }

    /**
     * Adds a new instance to the asset.
     *
     * Use this with caution. It is more efficient to pre-allocate a max number of instances, and
     * gradually add them to the scene as needed. Instances can also be "recycled" by removing and
     * re-adding them to the scene.
     *
     * NOTE: destroyInstance() does not exist because gltfio favors flat arrays for storage of
     * entity lists and instance lists, which would be slow to shift. We also wish to discourage
     * create/destroy churn, as noted above.
     *
     * This cannot be called after FilamentAsset#releaseSourceData().
     * Animation is not supported in new instances.
     *
     * [model] may come from another [ModelLoader] over the same engine.
     *
     * @throws IllegalStateException once this loader or its engine is destroyed, and when [model]
     * is destroyed — or this loader's `destroyModel` is waiting for its textures to finish decoding.
     * @see AssetLoader.createInstance
     */
    @MainThread
    fun createInstance(model: Model): ModelInstance? {
        lifecycle.checkCanCreate("create an instance")
        checkMainThread("createInstance")
        // gltfio reads the asset's native pointer without checking it: 0 once the asset is freed.
        // A model of another ModelLoader is fine, as it always was; one destroyed (by any loader),
        // or this loader's model whose destroy waits for its textures to decode, is not.
        val beingDestroyed = asyncLoad.inFlight === model && model !in models
        check(!model.isReleased && !beingDestroyed) { "Cannot create an instance of a destroyed model" }
        return assetLoader.createInstance(model)
            .also { recordingProvider.ownership.claim(if (it != null) model else null) }
    }

    /**
     * Destroys [model]'s native resources — a no-op if [model] is not (or is no longer)
     * registered in [models].
     *
     * Goes through [claimAndDestroy] so every destroy path — this call, a cancelled
     * [loadModel]/[loadInstancedModel] coroutine's cleanup, [clear] — shares the same
     * synchronized claim on [models]. That closes #3523: a `destroyOnFailure` continuation
     * resuming after [clear] already tore this same model down (or the reverse) now finds it
     * already gone and returns instead of double-freeing the native asset — the segfault
     * `runCatching` could never have caught in the first place. See [safeDestroyModel] for why
     * "at most once" has to be enforced here rather than there.
     *
     * Safe at any point of the model's load (#3868): if gltfio is still decoding this model's
     * textures, that async load is cancelled first, so the per-frame [updateLoad] never writes into
     * the freed textures. Destroying an older model cancels nothing.
     *
     * **Never blocks the calling thread** (#3981): gltfio's cancel waits for the decoder jobs
     * already running and then for the engine's whole backend queue, seconds on a slow device — an
     * ANR when a scene is left mid-load. A load whose textures are all finalised is detached
     * without that cancel, so the model is destroyed before this call returns, as every other
     * model is. A model whose textures are still decoding is destroyed once they are done (the
     * load is pumped from the main looper meanwhile); until then its asset stays alive, off the
     * registry.
     */
    fun destroyModel(model: Model) {
        // Its material instances are forgotten only where the model is actually claimed: a model
        // this loader does not own (or already destroyed) keeps its owner's records intact.
        // The engine went first, or this loader is released: the model's natives went with them,
        // and every gltfio call below would reach into freed memory. Forget the model, nothing else.
        if (!lifecycle.canTouchNatives) {
            claimAndDestroy(models, model) {
                recordingProvider.ownership.release(it)
                AnimationEnvelopes.forget(it)
                PickGeometries.forget(it)
                PartMaterials.forget(it)
            }
            return
        }
        destroyAfterCancellingLoad(
            models,
            model,
            asyncLoad,
            // Pumped first: pops whatever gltfio finished since the last frame, so no texture of
            // the model is left queued to be marked ready after it is freed.
            isLoadFinished = { pumpedProgress() >= 1f },
            whenLoadSettles = { inFlight, cancelThenDestroy ->
                settlingDestroys.defer(
                    isInFlight = { asyncLoad.inFlight === inFlight },
                    pumpedProgress = ::pumpedProgress,
                    // The engine may be gone by the time the load settles: then so is the model.
                    destroy = {
                        if (lifecycle.canTouchNatives) cancelThenDestroy()
                        else {
                            recordingProvider.ownership.release(model)
                            AnimationEnvelopes.forget(model)
                            PickGeometries.forget(model)
                            PartMaterials.forget(model)
                        }
                    },
                )
            },
        ) {
            // Its material instances go with it, whether or not there are natives left to free.
            recordingProvider.ownership.release(it)
            EmissiveScale.forget(it)
            RestPoseBounds.forget(it)
            AnimationEnvelopes.forget(it)
            PickGeometries.forget(it)
            if (!lifecycle.canTouchNatives) {
                PartMaterials.forget(it)
                return@destroyAfterCancellingLoad
            }
            // Before the textures they sample, which go with the asset.
            PartMaterials.destroy(it)
            assetLoader.safeDestroyModel(it)
        }
    }

    /**
     * Cancels every load still running on this loader's scope and destroys every model it made.
     * The model whose textures are still decoding is destroyed once they are done, without
     * blocking the calling thread (see [destroyModel]).
     *
     * The loader stays usable: loads started afterwards run as usual. [destroy] is the end of it.
     */
    fun clear() {
        // The running loads only: cancelling the scope itself left every later `load*Async` a
        // job that was already cancelled, whose `onResult` never came.
        loadScope.coroutineContext.cancelChildren()

        // No blanket `asyncLoad.cancel()` here any more: the only load it could interrupt belongs
        // to a model in `models`, whose destroyModel below cancels it — once doing so is instant
        // (#3981). With nothing in flight it was a pure `flushAndWait` on the main thread.
        if (lifecycle.canTouchNatives) activeResourceLoader?.evictResourceData()

        // A cancelled load's own cleanup (destroyOnFailure/createOrDestroyOnCancel, both wired
        // to destroyModel) may still be queued behind this call on the main dispatcher. That is
        // no longer a race to win: destroyModel's claim-then-destroy means whichever of the two
        // calls on a given model runs first destroys it, and the other finds it already removed
        // from `models` and does nothing (#3523).
        models.toList().forEach { destroyModel(it) }
    }

    /**
     * Destroys every model, then the loader's own gltfio objects.
     *
     * Never blocks the calling thread (#3981): when a model is still decoding its textures, both
     * it and the loader's natives are released once the decoders are done, polled from the main
     * looper. The engine outlives them — its own deferred destroy waits for them.
     */
    fun destroy() {
        // A second call (a DisposableEffect and an explicit destroy both running) would free the
        // gltfio objects twice.
        if (!lifecycle.requestDestroy()) return
        clear()
        loadScope.cancel()

        settlingDestroys.afterAll {
            // From here on, the render loop's next `updateLoad` and any `progress` read do nothing.
            // An engine destroyed first freed the materials and textures it owned, but not these
            // loaders: freeing the material provider's materials would call into the dead engine,
            // so they are all left to leak (a few small objects) rather than freed.
            if (!lifecycle.release()) return@afterAll
            if (gltfLoaders.isInitialized()) {
                val (provider, loader) = gltfLoaders.value
                loader.destroy()
                provider.destroyMaterials()
                provider.destroy()
            }
            recordingProvider.detach()
            activeResourceLoader?.destroy()
            retiredResourceLoaders.forEach { it.destroy() }
            retiredResourceLoaders.clear()
        }
    }

    /** [updateLoad], then the progress it left; `1` once the natives are gone, nothing left to wait for. */
    private fun pumpedProgress(): Float {
        updateLoad()
        return if (lifecycle.canTouchNatives) readProgress() else 1f
    }

    /**
     * Whether [model] is still this loader's: not destroyed since by [destroyModel], [clear] or
     * [destroy]. A model that left the registry has a zeroed native handle: no call on it is safe.
     * Main thread.
     */
    internal fun holds(model: Model): Boolean = model in models

    /**
     * `false` once [destroy] was called (it cancels the load scope), or once this loader's gltfio
     * objects or its [Engine] are gone: no load may start on it.
     */
    internal val isLoadable: Boolean get() = lifecycle.canTouchNatives && loadScope.isActive

    fun updateLoad() {
        // The render loop can run one more frame after a view disposed its loader, or after the
        // engine went first: gltfio's ResourceLoader keeps its native handle once destroyed.
        if (!lifecycle.canTouchNatives) return
        // Allow the resource loader to finalize textures that have become ready.
        activeResourceLoader?.asyncUpdateLoad() ?: return
        // Drop the latch as soon as Filament says the outstanding set is finalised, so `isLoading`
        // stops holding the render loop awake. `asyncGetLoadProgress()` is global over the
        // outstanding set, so one boolean is the right shape here, not a counter. Asked only while
        // a load is pending: every frame of a loaded scene would otherwise cross the JNI for it.
        if (asyncLoadStarted && readProgress() >= 1f) {
            asyncLoadStarted = false
        }
    }

    /**
     * Feeds [data] to gltfio under [uri], and also under [cgltfKey], the name cgltf looks a
     * percent-encoded buffer up by: without it, a `my%20model.bin` buffer is never found and keeps
     * no data.
     */
    @MainThread
    private fun addResource(uri: String, data: Buffer, cgltfKey: String?) {
        resourceLoader.addResourceData(uri, data)
        cgltfKey?.let { resourceLoader.addResourceData(it, data) }
    }

    /**
     * StbProvider copies an image in pushTexture, before asyncBeginLoad returns (Filament 1.77.3,
     * StbProvider.cpp:118). Drop its reference before unmapping. The URI cache also holds external
     * geometry that may still be uploading, so replace only our image entries. gltfio exposes no
     * single-key eviction. All images are supplied before begin, including missing-image stand-ins.
     */
    @MainThread
    private fun beginWithImages(model: Model, images: Map<String, Buffer>): Boolean {
        if (images.isEmpty()) return asyncLoad.begin(model)
        val empty = unreadableTexture()
        return try {
            images.forEach { (uri, png) -> resourceLoader.addResourceData(uri, png) }
            asyncLoad.begin(model)
        } finally {
            images.keys.forEach { resourceLoader.addResourceData(it, empty) }
        }
    }

    /**
     * The name cgltf looks each percent-encoded buffer among [uris] up by, when it is not [uris]'s
     * own. Buffers only: gltfio looks images up by their `uri` as written. And never a name among
     * [uris]: gltfio replaces a resource fed twice under one name, so feeding `a%20b.bin` under
     * `a b.bin` would hand cgltf its bytes for a buffer that has a file of its own. Nor a name two
     * buffers decode to (`a%20b.bin` and `a%20%62.bin`): cgltf would get the last one fed for
     * both, and [GltfLimits] refuses such a buffer. The JSON is read only when some `uri` decodes.
     */
    private fun cgltfKeys(source: Buffer, uris: Collection<String>): Map<String, String> {
        val names = uris.toSet()
        val keys = names.mapNotNull { uri -> GltfBufferUris.cgltfKey(uri)?.takeIf { it !in names }?.let { uri to it } }
        if (keys.isEmpty()) return emptyMap()
        val buffers = GltfBufferUris.of(source, keys.map { it.first })
        return keys.filter { it.first in buffers }
            .groupBy { it.second }
            .values.mapNotNull { it.singleOrNull() }
            .toMap()
    }

    /**
     * The synchronous counterpart of [loadModelThen]'s resource step, same rule: a missing texture
     * is logged and skipped, a missing buffer (or a begin gltfio refuses) destroys [model] and
     * throws an `IllegalArgumentException`, rather than handing out a model with no geometry. Its
     * cause is the resolver's `IOException` for that buffer, when there was one. A resolver that
     * throws anything other than an `IOException` also destroys [model], then the error is
     * rethrown.
     *
     * A resolver that destroys [model] itself (`clear()`, `destroy()`, `destroyModel`) ends the
     * loop at once, with no further gltfio call on the model or the loader, in an
     * [IllegalStateException].
     *
     * This runs on the main thread, like the whole synchronous `createModel`, so the glTF JSON is
     * parsed (to tell buffers from textures) only once a resource is missing, a `uri` is
     * percent-encoded, or for a model with an external WebP image: any other model whose
     * resources all resolve never pays for it. [loadModelThen] does that parse off the main thread.
     * The resolved resources (converted, for a WebP image) are checked against [gltf], the parse
     * `createModel` already made.
     *
     * @return those resources, by their URI.
     */
    @MainThread
    @Suppress("TooGenericExceptionCaught") // Destroy on any failure, then rethrow it unchanged.
    private fun loadResources(
        model: Model,
        source: FilamentModelSource,
        gltf: GltfLimits.Parsed,
        resourceResolver: (String) -> Buffer?,
    ): Map<String, Buffer> {
        // `data:` URIs are decoded by gltfio itself; only the others are resolved here.
        val uris = model.resourceUris.filterNot { it.startsWith("data:") || it in source.embedded }
        // Parsed only for a model with an external WebP image, to keep its buffers unconverted.
        val buffers by lazy { GltfBufferUris.of(source.buffer, uris) }
        // Each resource the resolver could not supply, with the IOException it threw if it did.
        val unresolved = LinkedHashMap<String, IOException?>()
        // Each resource it did supply (converted, for a WebP image), for GltfLimits to measure
        // the external textures in.
        val resolved = HashMap<String, Buffer>()
        val convertedImages = mutableMapOf<String, Buffer>()
        // The resolver is the caller's code, run on the main thread: a `clear()`, `destroy()` or
        // `destroyModel` in it frees this model (and, for `destroy()`, the loader's gltfio
        // objects), and every later gltfio call on them would read freed memory.
        var destroyedByResolver = false
        // The missing buffers, among them.
        val missing: Map<String, IOException?> = try {
            val cgltfKeys = cgltfKeys(source.buffer, uris)
            for (uri in uris) {
                var error: IOException? = null
                val data = try {
                    resourceResolver(uri)
                } catch (failure: IOException) {
                    error = failure
                    null
                }
                if (model !in models) {
                    destroyedByResolver = true
                    break
                }
                if (data != null) {
                    val fed = if (source.isExternalWebP(uri) && uri !in buffers) {
                        WebPTextureTranscoder.transcodeResource(uri, data, source.transcoder)
                    } else {
                        data
                    }
                    // Feed mapped images only after the last user resolver has returned.
                    if (fed === data) addResource(uri, fed, cgltfKeys[uri]) else convertedImages[uri] = fed
                    resolved[uri] = fed
                } else {
                    unresolved[uri] = error
                }
            }
            if (destroyedByResolver) {
                // A bare destroyModel leaves the data already added in the loader, where the next
                // load of the same URI would find it; destroy() cancelled loadScope, and frees the
                // gltfio objects once the models settle: evict only while they are there.
                if (lifecycle.canTouchNatives) activeResourceLoader?.evictResourceData()
                emptyMap()
            } else {
                val kinds = GltfBufferUris.kinds(source.buffer, unresolved.keys)
                val bufferUris = kinds.buffers
                // Logged once each: a missing texture here, a missing buffer with the failure below.
                unresolved.forEach { (uri, error) ->
                    if (uri !in bufferUris) {
                        val detail = error?.let { ": ${it.readFailureReason()}" }.orEmpty()
                        Log.w(TAG, "Could not read ${uri.withoutQueryOrFragment()}$detail (loading the model without it)")
                        // Only a declared image gets the stand-in: see loadModelThen.
                        if (uri in kinds.images) resourceLoader.addResourceData(uri, unreadableTexture())
                    }
                }
                // Even a self-contained model needs a loader before the slot records it.
                val missingBuffers = unresolved.filterKeys { it in bufferUris }
                if (missingBuffers.isEmpty()) getOrCreateResourceLoader()
                missingBuffers
            }
        } catch (failure: Throwable) {
            // Not begun yet, so nothing is decoding: the destroy is immediate. A resolver that
            // destroyed the model itself before throwing already took it, and maybe the loader.
            if (model in models) {
                activeResourceLoader?.evictResourceData()
                destroyModel(model)
            }
            Log.w(TAG, "Could not resolve glTF resources (${failure.javaClass.simpleName}). The model was destroyed")
            throw failure
        }
        check(!destroyedByResolver) {
            "The resource resolver destroyed the glTF model it was resolving (clear(), destroy() or " +
                "destroyModel on its ModelLoader): resolve the resources without destroying the model"
        }
        // The external buffers and textures, checked now that they are read (everything in the
        // file itself was, before the asset was created). Never on a model the resolver destroyed:
        // the check above already left.
        val unloadable = if (missing.isEmpty() && resolved.isNotEmpty()) {
            gltf.violations(maxTextureSize, resolved::get)
        } else {
            emptyList()
        }
        val failure = when {
            missing.isNotEmpty() -> {
                val causes = missing.values.filterNotNull()
                IllegalArgumentException(
                    "Could not load a glTF model without ${missing.keys.joinToString { it.withoutQueryOrFragment() }}",
                    causes.firstOrNull(),
                ).apply { causes.drop(1).forEach(::addSuppressed) }
            }
            // A buffer shorter than it says, or a texture too large for the GPU, would crash the app
            // inside asyncBeginLoad.
            unloadable.isNotEmpty() -> GltfLimitException(unloadable)
            // A freshly created asset is refused only when its meshopt-compressed buffers fail to
            // decode (its resources were never loaded before), and before gltfio queues any texture.
            !beginWithImages(model, source.embedded + convertedImages) -> IllegalArgumentException(
                "gltfio refused to begin the resource load of a glTF model " +
                    "(its meshopt-compressed data could not be decoded)",
            )
            else -> null
        }
        activeResourceLoader?.evictResourceData()
        if (failure != null) {
            // A refused begin queued no texture. `asyncLoad.begin` handed the slot back to an
            // earlier load still in flight, so this destroy is immediate and leaves that load's
            // decoding alone; with none, destroyModel detaches the load through `finishLoad`,
            // without `asyncCancelLoad`'s `flushAndWait` on the main thread. The eviction above is
            // safe either way: in Filament 1.72.1 the texture providers copy their source bytes.
            destroyModel(model)
            val detail = failure.cause?.let { ": ${it.readFailureReason()}" }.orEmpty()
            Log.w(TAG, "${failure.message}$detail; the model was destroyed")
            throw failure
        }
        // The authored glow AR scales from (#4950): Filament cannot read a parameter back.
        EmissiveScale.record(model, gltf.emissiveStrengths())
        // Read before `releaseSourceData`, while the external buffers are at hand.
        val (restPose, animationData, shapes) = gltf.framingData(resolved::get)
        recordFraming(model, restPose, gltf.hasSkins, animationData, shapes)
        return resolved
    }

    /**
     * Records where the parts of [model] can be read from once one is asked for: [location], `null`
     * for a buffer of the app, and where [resourceResolver] found what it [resolved]. With
     * [keepPartTriangles] they are read now, while all of it is at hand.
     */
    private fun recordParts(
        model: Model,
        gltf: GltfLimits.Parsed,
        resolved: Map<String, Buffer>,
        location: String?,
        unit: ModelUnit?,
        byteCount: Int,
        resourceResolver: (String) -> Buffer?,
    ) {
        if (keepPartTriangles) {
            PickGeometries.read(model) { gltf.pickGeometry(resolved::get) }
        } else if (location == null) {
            PickGeometries.record(model) {
                throw UnreadablePartsException("the app created it from a Buffer, which may have changed since")
            }
        } else {
            val locations = resolved.keys.associateWith { (resourceResolver as? FilesNextTo)?.locate?.invoke(it) }
            PickGeometries.record(model, PickFile(location, unit, byteCount, locations, readAgain))
        }
    }

    // For as long as a model lives: it must hold neither the context, which can be an activity, nor this loader.
    private val readAgain: (String) -> ByteBuffer? = WeakReference(context).let { reference ->
        { location: String ->
            val context = reference.get() ?: throw UnreadablePartsException("the context of its ModelLoader is gone")
            FileLoader.readAgain(context, location)
        }
    }

    /** The default resolver of an asset or a file: what is next to it, which has a location of its own. */
    private class FilesNextTo(val locate: (String) -> String, private val read: (String) -> Buffer) : (String) -> Buffer? {
        override fun invoke(resourceFileName: String): Buffer = read(locate(resourceFileName))
    }

    private fun filesNextTo(assetFileLocation: String) =
        FilesNextTo({ getFolderPath(assetFileLocation, it) }, context.assets::readBuffer)

    private fun filesNextTo(file: File) =
        FilesNextTo({ File(file.absoluteFile.parent, it).path }, { File(it).readBuffer() })

    /**
     * Records what [model] is framed from. Without skins, [restPose] is its vertices measured in
     * place of gltfio's corners, which can but tighten the box: outside gltfio's, it is dropped.
     */
    private fun recordFraming(
        model: Model,
        restPose: FloatArray?,
        hasSkins: Boolean,
        animationData: GltfAnimationData?,
        shapes: Map<Aabb, FramingShape>,
    ) {
        val trusted = restPose?.takeIf {
            hasSkins || model.boundingBox.let { gltfio -> GltfRestPose.within(it, gltfio.center, gltfio.halfExtent) }
        }
        RestPoseBounds.record(model, trusted, shapes)
        AnimationEnvelopes.record(model, animationData)
    }

    companion object {
        // Shares of the whole load in `ModelLoadProgress.fraction` (see its KDoc).
        private const val READING_END = 0.4f
        private const val TEXTURES_START = 0.5f
        private const val TEXTURE_POLL_MS = 16L

        private const val TAG = "ModelLoader"

        /** How long a load out of heap waits for the abandoned ones to end (#5271). */
        private const val ABANDONED_LOAD_WAIT_MS = 30_000L

        /**
         * The glTF extensions SceneView's Android loader can honour. A model whose
         * `extensionsRequired` names any other is found before any Filament call: [awaitModelInstance]
         * (and so `rememberModelLoadState`) refuses it with [UnsupportedGltfExtensionException],
         * every other load logs it and loads the model anyway, without what the extension carries.
         * Extensions that are only *used* (`extensionsUsed`) do not trigger this check. SceneView
         * strips `KHR_materials_dispersion`, `KHR_materials_specular` and `KHR_materials_volume`
         * before passing the model to Filament. Sheen, IOR and transmission depend on the material
         * combination. [awaitModelInstance] also refuses a required feature lost on any material.
         */
        val SUPPORTED_GLTF_EXTENSIONS: Set<String> get() = GltfRequiredExtensions.SUPPORTED

        /**
         * The location of [resourceFileName], a resource a glTF names relative to itself, next to
         * [baseFileName]. A file at the root of `assets/` (no folder) gets the bare name.
         */
        fun getFolderPath(baseFileName: String, resourceFileName: String): String {
            val folder = baseFileName.substringBeforeLast('/', missingDelimiterValue = "")
            // FileLoader tries the literal path first. Strip URI suffixes before decoding
            // the glTF reference so escaped '?' and '#' remain part of the file name.
            if (baseFileName.startsWith('/') && !baseFileName.startsWith("/android_asset/")) {
                val path = resourceFileName.withoutQueryOrFragment()
                return "$folder/${Uri.decode(path)}"
            }
            return if (folder.isEmpty()) resourceFileName else "$folder/$resourceFileName"
        }
    }
}

/**
 * Removes [item] from [registry] and, only if it was actually present, runs [destroy] on it.
 *
 * The membership check and the removal are the same call — `MutableList.remove` on the
 * `Collections.synchronizedList` every [ModelLoader] registry is — so of any number of
 * concurrent callers passing the same [item], exactly one sees `true` and runs [destroy]; every
 * other caller finds [item] already gone and returns without touching it (#3523). This is the
 * claim-then-destroy pattern [ModelLoader.destroyModel] relies on to stay safe under a
 * cancelled-coroutine cleanup racing [ModelLoader.clear]: a native double-free is a `SIGSEGV`
 * that crashes the process before any `try`/`catch` runs, so the guard has to sit here, in front
 * of the call into `gltfio`, not wrapped around it.
 */
internal fun <T> claimAndDestroy(registry: MutableList<T>, item: T, destroy: (T) -> Unit) {
    if (registry.remove(item)) destroy(item)
}

/**
 * Tracks the one item a gltfio `ResourceLoader` is running an async load for (#3868).
 *
 * `asyncBeginLoad` keeps a single raw asset pointer, and a load it accepts first drains the
 * previous load's decoder jobs, so only the item of the latest accepted [begin] can still have
 * textures decoding. Destroying that item without cancelling lets the next `asyncUpdateLoad`
 * upload into freed textures: a native crash. Destroying any older item must *not* cancel, because
 * that would abort the newer item's decoding and leave it untextured.
 *
 * A begin gltfio refuses drains nothing: Filament 1.72.1 returns before the drain when meshopt
 * decompression fails (`ResourceLoader.cpp`, `loadResources`). The previous item, whose textures
 * may still be decoding, therefore stays the one in flight: [begin] puts it back in the slot and
 * re-points the native load at it through [restoreLoad].
 *
 * Filament-free so the ordering can be pinned in a JVM test; [ModelLoader] wires [beginLoad] and
 * [restoreLoad] to `ResourceLoader.asyncBeginLoad` and [cancelLoad] to
 * `ResourceLoader.asyncCancelLoad`. Main thread only, like every gltfio call.
 */
internal class AsyncLoadSlot<T : Any>(
    private val beginLoad: (T) -> Boolean,
    private val cancelLoad: (inFlight: T?) -> Unit,
    private val finishLoad: () -> Unit = {},
    private val restoreLoad: (previous: T) -> Unit = {},
) {

    /** The item whose load was begun last and not cancelled since, or `null`. */
    var inFlight: T? = null
        private set

    /**
     * Records [item] as in flight, then begins its load. The slot is filled first: the native
     * begin stores the asset pointer before anything else, whatever it then returns. Returns what
     * [beginLoad] returned: whether the load was accepted.
     *
     * A refused begin with a previous item in flight hands the slot back to that item, through
     * [restoreLoad], so destroying it still waits for or cancels its decoding, and [item] can be
     * destroyed at once. With nothing in flight before, [item] stays in the slot, so its destroy
     * clears the native pointer the refused begin left on it.
     */
    fun begin(item: T): Boolean {
        val previous = inFlight
        inFlight = item
        val accepted = beginLoad(item)
        if (!accepted && previous != null) {
            inFlight = previous
            restoreLoad(previous)
        }
        return accepted
    }

    /** Cancels whatever load is running, then empties the slot. */
    fun cancel() {
        cancelLoad(inFlight)
        inFlight = null
    }

    /** Cancels the running load only if it belongs to [item]. Returns whether it did. */
    fun cancelIfInFlight(item: T): Boolean {
        if (inFlight !== item) return false
        cancel()
        return true
    }

    /**
     * Empties the slot through [finishLoad] instead of a cancel, if [item]'s load is the one in
     * flight — for a load whose textures are all finalised, which has nothing left to cancel
     * (#3981). Returns whether it did.
     */
    fun finishIfInFlight(item: T): Boolean {
        if (inFlight !== item) return false
        finishLoad()
        inFlight = null
        return true
    }
}

/**
 * [claimAndDestroy], with [item]'s async load cancelled first when it is still the one in flight:
 * the order Filament's own `ModelViewer` uses, applied to every single destroy (#3868). The cancel
 * sits inside the claim, so a second destroy of the same item finds it gone and cancels nothing.
 *
 * The item in flight whose load [isLoadFinished] is detached rather than cancelled and destroyed
 * right away. Otherwise its cancel-then-destroy goes through [whenLoadSettles], which may run it
 * later (#3981): the item is off the registry from this call on, so nothing else destroys it in
 * the meantime — and by then the load may have finished, which again skips the cancel. Any other
 * item is destroyed right away.
 */
internal fun <T : Any> destroyAfterCancellingLoad(
    registry: MutableList<T>,
    item: T,
    asyncLoad: AsyncLoadSlot<T>,
    isLoadFinished: () -> Boolean = { false },
    whenLoadSettles: (item: T, cancelThenDestroy: () -> Unit) -> Unit = { _, run -> run() },
    destroy: (T) -> Unit,
) = claimAndDestroy(registry, item) {
    // Only an unfinished load in flight has something to cancel, and so a reason to wait (#3981).
    when {
        asyncLoad.inFlight !== it -> destroy(it)
        isLoadFinished() -> {
            asyncLoad.finishIfInFlight(it)
            destroy(it)
        }
        else -> whenLoadSettles(it) {
            if (!(isLoadFinished() && asyncLoad.finishIfInFlight(it))) asyncLoad.cancelIfInFlight(it)
            destroy(it)
        }
    }
}

/** How long a load may make no progress before [AsyncLoadSettleGate] stops waiting for it. */
internal const val LOAD_SETTLE_STALL_MS = 10_000L

/**
 * The model destroys a [ModelLoader] holds back until their load settles (#3981), polled from the
 * main looper. `asyncCancelLoad` waits for every decoder job still running, then `flushAndWait`s
 * the engine: [defer] runs its destroy once an [AsyncLoadSettleGate] says the load has finished,
 * or stalled with the backend drained. [afterAll] runs the loader's own release after every
 * destroy still pending, since they need its natives — at once when there is none.
 *
 * Main thread only.
 */
private class SettlingDestroys(private val engine: Engine) {
    private var pending = 0

    fun defer(isInFlight: () -> Boolean, pumpedProgress: () -> Float, destroy: () -> Unit) {
        // Share the engine's probe: freshness while shared, a reached fence once retiring.
        val gate = AsyncLoadSettleGate(
            isInFlight = isInFlight,
            pumpedProgress = pumpedProgress,
            isBackendBusy = engine::isBackendBusy,
            now = SystemClock::uptimeMillis,
        )
        pending++
        engine.whenIdle(isBusy = gate::isBusy, onEngineGone = { pending-- }) {
            pending--
            destroy()
        }
    }

    fun afterAll(release: () -> Unit) {
        if (pending == 0) release() else engine.whenIdle(isBusy = { pending > 0 }) { release() }
    }
}

/**
 * Answers, poll after poll, "would gltfio's `asyncCancelLoad` still block right now?" for the
 * model a destroy is waiting on (#3981).
 *
 * `asyncCancelLoad` joins every texture decoder job still running (stb cannot interrupt one), then
 * `flushAndWait`s the engine. So it is busy while the model is still the load in flight and its
 * progress is below 1 — pumped by [pumpedProgress], which finalises the decoded textures. At 1 the
 * load is detached without a cancel ([destroyAfterCancellingLoad]), so nothing waits on the
 * backend. A model another load has replaced is never busy: `asyncBeginLoad` already joined its
 * decoders and there is nothing of it left to cancel.
 *
 * Progress can stay below 1 for good — a texture whose external file never arrived counts as
 * pending forever, with no job running for it — so a load that has not advanced for
 * [stallTimeoutMs] stops holding the destroy. That one is cancelled for real, so the gate then
 * waits for [isBackendBusy] to say the backend recently caught up: the cancel's `flushAndWait`
 * then only waits for what the main thread queued since. [isBackendBusy] is first asked at that
 * point, sharing the engine's probe and diagnostic delay with other pending releases. A retiring
 * engine only needs a reached fence; elapsed time alone never authorizes the cancel.
 *
 * Filament-free so the ordering can be pinned in a JVM test. Main thread only.
 */
internal class AsyncLoadSettleGate(
    private val isInFlight: () -> Boolean,
    private val pumpedProgress: () -> Float,
    private val isBackendBusy: () -> Boolean,
    private val now: () -> Long,
    private val stallTimeoutMs: Long = LOAD_SETTLE_STALL_MS,
) {
    private var lastProgress = Float.NaN
    private var lastAdvanceAt = 0L

    fun isBusy(): Boolean {
        if (!isInFlight()) return false
        val progress = pumpedProgress()
        if (progress >= 1f) return false
        val at = now()
        if (progress != lastProgress) {
            lastProgress = progress
            lastAdvanceAt = at
        }
        return at - lastAdvanceAt < stallTimeoutMs || isBackendBusy()
    }
}

/**
 * Says when a progress value has not changed for [timeoutMs]: the last-resort guard on
 * [ModelLoader.awaitModelInstance]'s texture wait. Filament-free, so it is pinned in a JVM test.
 */
internal class ProgressStall(private val timeoutMs: Long, private val now: () -> Long) {
    private var last = Float.NaN
    private var since = 0L

    /** Records [progress]; returns whether it has stayed the same for [timeoutMs] or more. */
    fun stalled(progress: Float): Boolean {
        val at = now()
        if (progress != last) {
            last = progress
            since = at
        }
        return at - since >= timeoutMs
    }
}

/**
 * Runs [create] on [dispatcher] and returns its result — unless the caller was cancelled
 * in the meantime, in which case the result is handed to [destroy] before the
 * [CancellationException] propagates.
 *
 * This closes the window described in #3051: `withContext` delivers its result through
 * a cancellable resume, so a coroutine cancelled while the main-thread block is running
 * (or while the hop back is queued) resumes with [CancellationException] and the value
 * the block returned is dropped on the floor. For a Filament asset that value is a live
 * GPU-side model nothing else references — `rememberModelInstance` in `sceneview-compose`
 * swaps sources by cancelling the producer, which is exactly this sequence. The block
 * itself never starts once the caller is cancelled, so [created] is either unset or
 * holds the one value that would otherwise leak.
 *
 * The dispatcher is a parameter only so the mechanism can be pinned in a JVM unit test;
 * production callers leave it on [Dispatchers.Main], the Filament JNI contract.
 */
internal suspend fun <T : Any> createOrDestroyOnCancel(
    destroy: (T) -> Unit,
    dispatcher: CoroutineDispatcher = Dispatchers.Main,
    create: () -> T?,
): T? {
    var created: T? = null
    try {
        return withContext(dispatcher) { create()?.also { created = it } }
    } catch (cancellation: CancellationException) {
        created?.let { withContext(NonCancellable + dispatcher) { destroy(it) } }
        throw cancellation
    }
}

/**
 * Runs [block] and, if it fails or is cancelled, destroys [created] — the model a load has
 * already built but not yet returned to the caller — before rethrowing.
 *
 * Resource loading suspends once per external buffer; a source swap that lands there, or a
 * resource that cannot be fetched, would otherwise leave the half-loaded model in
 * [ModelLoader]'s list until the loader is destroyed, with no caller holding a handle to free it
 * earlier — one more GPU-resident model at every retry.
 */
internal suspend fun <T : Any, R> destroyOnFailure(
    created: T,
    destroy: (T) -> Unit,
    dispatcher: CoroutineDispatcher = Dispatchers.Main,
    block: suspend () -> R,
): R {
    try {
        return block()
    } catch (failure: Throwable) {
        withContext(NonCancellable + dispatcher) { destroy(created) }
        throw failure
    }
}

/**
 * What a model's texture is fed with when it could not be read, so the load skips it instead of
 * waiting for it forever.
 *
 * gltfio's Android build has no file system fallback (`GLTFIO_USE_FILESYSTEM` is off): a texture
 * URI the app never feeds through `addResourceData` counts as "still downloading", so
 * `asyncGetLoadProgress` never reaches `1` and the load never ends ([ModelLoader.isLoading] stays
 * `true`, [ModelLoader.awaitModelInstance] waits). Fed this byte instead, gltfio's texture provider
 * fails to parse it, logs "Unable to create texture" and leaves the material without that texture,
 * as the desktop build does for a file that is not there. A fresh buffer each time: gltfio holds it
 * until the resource data is evicted.
 *
 * Fed only for a URI the glTF JSON declares as an image ([GltfBufferUris.kinds]): a buffer would be
 * read as these 1 byte, out of bounds. A URI it cannot place is logged and left unfed.
 */
private fun unreadableTexture(): ByteBuffer = ByteBuffer.allocateDirect(1)

/**
 * What gltfio is handed: the model [buffer], its JSON as [GltfLimits] checks it ([gltf]), and the
 * URIs of its external WebP images, declared `image/png` by [WebPTextureTranscoder.transcodeModel]
 * and converted as they are fed.
 */
private class FilamentModelSource(
    val buffer: Buffer,
    val gltf: GltfLimits.Parsed,
    private val externalWebP: Set<String>,
    val embedded: Map<String, ByteBuffer>,
    val transcoder: PlatformTranscoder,
) {
    /**
     * Whether [uri] (raw, as gltfio reports it) is one of those images. The caller still rules out
     * a URI the same JSON also declares as a buffer.
     */
    fun isExternalWebP(uri: String): Boolean =
        externalWebP.isNotEmpty() && GltfBufferUris.decodedUri(uri) in externalWebP
}

/**
 * Normalises whatever the caller handed us into something Filament's glTF loader accepts: 3MF,
 * STL, OBJ and PLY are converted to GLB, then WebP textures are transcoded (#2305): Filament's
 * Android build registers no `image/webp` texture provider and would otherwise render the model
 * untextured. The JSON is then parsed, once for every later step, after [beforeParse] has had its
 * chance to stop an abandoned load. What gltfio would abort on is removed or realigned last (see
 * [GltfMaterialCompatibility]).
 */
private fun Buffer.toFilamentModelSource(
    transcoder: PlatformTranscoder,
    fileName: String? = null,
    unit: ModelUnit? = null,
    onUnsupported: (UnsupportedGltfExtensionException) -> Unit = ::logUnsupported,
    ownsSource: Boolean = false,
    beforeParse: () -> Unit = {},
): FilamentModelSource {
    val converted = toModelGlb(fileName, unit)
    // Before the transcode: a model refused here is not worth decoding its images.
    GltfRequiredExtensions.unsupported(converted)
        .takeIf { it.isNotEmpty() }
        ?.let { onUnsupported(UnsupportedGltfExtensionException(it)) }
    // A buffer this function made (a converted mesh, a transcoded GLB) is nobody else's either:
    // the material fix may rewrite it in place instead of copying it.
    val source = this
    fun prepare(buffer: Buffer, webP: WebPTextureTranscoder.Transcoded?): FilamentModelSource {
        beforeParse()
        // Only the loader's own reads try again, once the abandoned loads have freed their file.
        val gltf = GltfLimits.parse(
            buffer,
            throwOutOfMemory = ownsSource && ModelLoadsInFlight.abandonedCount > 0,
            expectGltf = true,
        )
        val prepared = GltfMaterialCompatibility.prepare(buffer, ownsSource || buffer !== source, gltf)
        return FilamentModelSource(
            prepared, if (prepared === buffer) gltf else gltf.movedTo(prepared),
            webP?.externalWebP.orEmpty(), webP?.embedded.orEmpty(), transcoder,
        )
    }
    val webP = (converted as? ByteBuffer)?.let { WebPTextureTranscoder.transcodeModel(it, transcoder) }
    return prepare(webP?.buffer ?: converted, webP)
}

/**
 * What every load but [ModelLoader.awaitModelInstance] does with a model that requires an extension
 * gltfio cannot load: log it and load the model anyway, as gltfio always did (it renders without
 * what the extension carries, an `EXT_texture_avif` model untextured).
 */
private fun logUnsupported(unsupported: UnsupportedGltfExtensionException) {
    Log.w("ModelLoader", "${unsupported.message}; loading it without them")
}

/** What [ModelLoader]'s `null`-returning loads log and turn into `null` rather than throw. */
private fun RuntimeException.modelRefusalReason(): String? = when (this) {
    is GltfLimitException -> message
    is UnsupportedModelFormat, is StlParseException, is ObjParseException, is PlyParseException,
    is ThreeMfParseException -> message?.redactUrlSuffixes()
    else -> null
}
