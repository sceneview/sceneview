package io.github.sceneview.loaders

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import androidx.annotation.RawRes
import com.google.android.filament.Engine
import com.google.android.filament.IndirectLight
import com.google.android.filament.Skybox
import com.google.android.filament.Texture
import com.google.android.filament.utils.HDRLoader
import com.google.android.filament.utils.KTX1Loader
import io.github.sceneview.environment.Environment
import io.github.sceneview.environment.IBLPrefilter
import io.github.sceneview.isValid
import io.github.sceneview.logDeferredTeardown
import io.github.sceneview.safeDestroyEnvironment
import io.github.sceneview.safeDestroyIndirectLight
import io.github.sceneview.safeDestroySkybox
import io.github.sceneview.safeDestroyTexture
import io.github.sceneview.texture.use
import io.github.sceneview.utils.FileCache
import io.github.sceneview.utils.fileCacheDir
import io.github.sceneview.utils.loadFileBuffer
import io.github.sceneview.utils.readBuffer
import io.github.sceneview.utils.readFailureReason
import io.github.sceneview.utils.withoutQueryOrFragment
import io.github.sceneview.whenBackendIdle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.Buffer
import java.nio.ByteBuffer

/** `Texture.Builder.levels` value Filament clamps to the full mip chain, as HDRLoader does. */
private const val ALL_MIP_LEVELS = 0xff
private const val TAG = "EnvironmentLoader"

/**
 * Utility for decoding an HDR file or consuming KTX1 files and producing Filament textures, IBLs,
 * and sky boxes.
 *
 * KTX is a simple container format that makes it easy to bundle miplevels and cubemap faces into a
 * single file.
 *
 * Consuming the content of an HDR file produces a [Texture] object and generates a prefiltered
 * indirect light cubemap. The specular filter is a GPU-based implementation of the specular
 * probe pre-integration filter.
 * ** Launch the heavier computation. Expect 100-200ms on the GPU.**
 */
class EnvironmentLoader(
    val engine: Engine,
    internal val context: Context,
    private val coroutineScope: CoroutineScope = CoroutineScope(Dispatchers.IO)
) {

    val iblPrefilter = IBLPrefilter(engine)

    private val environments = mutableListOf<Environment>()
    private var isDestroyed = false

    fun createEnvironment(
        indirectLight: IndirectLight? = null,
        skybox: Skybox? = null,
        sphericalHarmonics: FloatArray? = null
    ): Environment {
        // Like the loaders below: a destroyed loader would never release what it lists, and the
        // shared default engine keeps it on the GPU until the process ends (#5202).
        check(!isDestroyed) { "This EnvironmentLoader was destroyed" }
        return createEnvironment(indirectLight, skybox, sphericalHarmonics, emptyList())
    }

    private fun createEnvironment(
        indirectLight: IndirectLight? = null,
        skybox: Skybox? = null,
        sphericalHarmonics: FloatArray? = null,
        textures: List<Texture>,
    ) = Environment(
        indirectLight = indirectLight,
        skybox = skybox,
        sphericalHarmonics = sphericalHarmonics?.toList()
    ).also {
        it.ownTextures(textures)
        environments += it
    }

    /**
     * Utility for decoding and producing environment resources from an HDR file.
     *
     * Consumes the content of an HDR file and produces an [IndirectLight] and a [Skybox].
     *
     * @param buffer The content of the HDR File.
     * @param indirectLightSpecularFilter Generates a prefiltered indirect light cubemap.
     * SpecularFilter is a GPU based implementation of the specular probe pre-integration filter.
     * ** Launch the heavier computation. Expect 100-200ms on the GPU.**
     * @param indirectLightApply Builder hook applied AFTER the v4.1.0-balanced 10k default
     * (see #1075). Use it to override the IBL intensity (e.g. bright outdoor HDRIs may want
     * 30k+) or rotation without copying the buffer-loading boilerplate.
     * @param textureOptions texture loader options
     * @param createSkybox Disable the skybox creation if you don't need it.
     *
     * @return the generated environment indirect light and skybox from the hdr.
     *
     * @see HDRLoader.createTexture
     */
    fun createHDREnvironment(
        buffer: Buffer,
        indirectLightSpecularFilter: Boolean = true,
        indirectLightApply: IndirectLight.Builder.() -> Unit = {},
        textureOptions: HDRLoader.Options = HDRLoader.Options(),
        createSkybox: Boolean = true
    ): Environment? {
        check(!isDestroyed) { "This EnvironmentLoader was destroyed" }
        // HDRLoader decodes and uploads in a single JNI call, so this overload has to run its
        // decode on the calling (main) thread. [loadHDREnvironment] decodes off it instead.
        val equirect = HDRLoader.createTexture(
            engine = engine,
            buffer = buffer,
            options = textureOptions
        ) ?: return null
        return prefilterHDREnvironment(
            equirect = equirect,
            indirectLightSpecularFilter = indirectLightSpecularFilter,
            indirectLightApply = indirectLightApply,
            createSkybox = createSkybox
        )
    }

    /**
     * Uploads an HDR [image] already decoded off the main thread, as the texture
     * `HDRLoader.createTexture` builds: full mip chain, mipmappable usage,
     * [HDRLoader.Options.desiredFormat], mipmaps generated for the equirect-to-cubemap pass.
     */
    private fun uploadEquirect(image: RgbeImage, textureOptions: HDRLoader.Options): Texture {
        val equirect = Texture.Builder()
            .width(image.width)
            .height(image.height)
            .levels(ALL_MIP_LEVELS)
            .sampler(Texture.Sampler.SAMPLER_2D)
            .usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE)
            .format(textureOptions.desiredFormat)
            .build(engine)
        equirect.setImage(
            engine,
            0,
            Texture.PixelBufferDescriptor(image.pixels, Texture.Format.RGB, Texture.Type.FLOAT)
        )
        equirect.generateMipmaps(engine)
        return equirect
    }

    /** Filament asserts on JNI thread mismatch: the build half of every `load…` runs on Main. */
    private suspend fun buildOnMain(build: () -> Environment?): Environment? = buildOnMainUnlessGone(
        isEngineValid = { engine.isValid },
        canBuild = { !isDestroyed },
        destroy = ::destroyEnvironment,
        build = build,
    )

    /**
     * [RgbeDecoder.decode] on the calling dispatcher, checking for cancellation as it goes;
     * `null` (so `HDRLoader` takes over) when the decoder cannot read the file.
     */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun decodeRgbeOrNull(buffer: ByteBuffer): RgbeImage? {
        val callerContext = currentCoroutineContext()
        return try {
            RgbeDecoder.decode(buffer) { callerContext.ensureActive() }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: RuntimeException) {
            Log.w(TAG, "RGBE decode failed, falling back to HDRLoader", error)
            null
        } catch (outOfMemory: OutOfMemoryError) {
            Log.w(TAG, "RGBE decode out of memory, falling back to HDRLoader", outOfMemory)
            null
        }
    }

    /** Prefilters a 2D HDR [equirect] into an IBL (and skybox), consuming the equirect. */
    private fun prefilterHDREnvironment(
        equirect: Texture,
        indirectLightSpecularFilter: Boolean,
        indirectLightApply: IndirectLight.Builder.() -> Unit,
        createSkybox: Boolean
    ): Environment {
        // Since we directly destroy the texture we call the `use` function and so don't pass lifecycle
        // to createTexture because it can be destroyed immediately.
        val textureCubemap = equirect.use(engine) { hdrTexture ->
            iblPrefilter.equirectangularToCubemap(equirect = hdrTexture)
        }

        val reflections = if (indirectLightSpecularFilter) {
            iblPrefilter.specularFilter(textureCubemap).also {
                if (!createSkybox) {
                    engine.safeDestroyTexture(textureCubemap)
                }
            }
        } else {
            textureCubemap
        }
        val indirectLight = IndirectLight.Builder()
            .reflections(reflections)
            // Sensible default — Filament's hardcoded 30k drowns the v4.1.0 main+fill
            // (10k+3k) in ambient. Set BEFORE `apply` so callers can override (#1075).
            .intensity(io.github.sceneview.DEFAULT_IBL_INTENSITY)
            .apply(indirectLightApply)
            .build(engine)

        val skybox = textureCubemap.takeIf { createSkybox }?.let {
            Skybox.Builder()
                .environment(it)
                .build(engine)
        }
        return createEnvironment(
            indirectLight = indirectLight,
            skybox = skybox,
            textures = buildList {
                add(reflections)
                if (createSkybox && textureCubemap !== reflections) add(textureCubemap)
            },
        )
    }

    /**
     * Utility for decoding and producing environment resources from an HDR file.
     *
     * Consumes the content of an HDR file and produces an [IndirectLight] and a [Skybox].
     *
     * @param assetFileLocation The HDR asset file location.
     * @param indirectLightSpecularFilter Generates a prefiltered indirect light cubemap.
     * SpecularFilter is a GPU based implementation of the specular probe pre-integration filter.
     * ** Launch the heavier computation. Expect 100-200ms on the GPU.**
     * @param indirectLightApply Builder hook applied AFTER the v4.1.0-balanced 10k default
     * (see #1075). Use it to override the IBL intensity (e.g. bright outdoor HDRIs may want
     * 30k+) or rotation without copying the buffer-loading boilerplate.
     * @param textureOptions texture loader options
     * @param createSkybox Disable the skybox creation if you don't need it.
     *
     * @return the generated environment indirect light and skybox from the hdr.
     *
     * @see HDRLoader.createTexture
     */
    fun createHDREnvironment(
        assetFileLocation: String,
        indirectLightSpecularFilter: Boolean = true,
        indirectLightApply: IndirectLight.Builder.() -> Unit = {},
        textureOptions: HDRLoader.Options = HDRLoader.Options(),
        createSkybox: Boolean = true,
    ): Environment? = createHDREnvironment(
        buffer = context.assets.readBuffer(assetFileLocation),
        indirectLightSpecularFilter = indirectLightSpecularFilter,
        indirectLightApply = indirectLightApply,
        textureOptions = textureOptions,
        createSkybox = createSkybox
    )

    /**
     * Utility for decoding and producing environment resources from an HDR file.
     *
     * Consumes the content of an HDR file and produces an [IndirectLight] and a [Skybox].
     *
     * @param rawResId The HDR File raw resource id.
     * @param indirectLightSpecularFilter Generates a prefiltered indirect light cubemap.
     * SpecularFilter is a GPU based implementation of the specular probe pre-integration filter.
     * ** Launch the heavier computation. Expect 100-200ms on the GPU.**
     * @param indirectLightApply Builder hook applied AFTER the v4.1.0-balanced 10k default
     * (see #1075). Use it to override the IBL intensity (e.g. bright outdoor HDRIs may want
     * 30k+) or rotation without copying the buffer-loading boilerplate.
     * @param textureOptions texture loader options
     * @param createSkybox Disable the skybox creation if you don't need it.
     *
     * @return the generated environment indirect light and skybox from the hdr.
     *
     * @see HDRLoader.createTexture
     */
    fun createHDREnvironment(
        @RawRes rawResId: Int,
        indirectLightSpecularFilter: Boolean = true,
        indirectLightApply: IndirectLight.Builder.() -> Unit = {},
        textureOptions: HDRLoader.Options = HDRLoader.Options(),
        createSkybox: Boolean = true,
    ): Environment? = createHDREnvironment(
        buffer = context.resources.readBuffer(rawResId),
        indirectLightSpecularFilter = indirectLightSpecularFilter,
        indirectLightApply = indirectLightApply,
        textureOptions = textureOptions,
        createSkybox = createSkybox
    )

    /**
     * Utility for decoding and producing environment resources from an HDR file.
     *
     * Consumes the content of an HDR file and produces an [IndirectLight] and a [Skybox].
     *
     * @param file The HDR File.
     * @param indirectLightSpecularFilter Generates a prefiltered indirect light cubemap.
     * SpecularFilter is a GPU based implementation of the specular probe pre-integration filter.
     * ** Launch the heavier computation. Expect 100-200ms on the GPU.**
     * @param indirectLightApply Builder hook applied AFTER the v4.1.0-balanced 10k default
     * (see #1075). Use it to override the IBL intensity (e.g. bright outdoor HDRIs may want
     * 30k+) or rotation without copying the buffer-loading boilerplate.
     * @param textureOptions texture loader options
     * @param createSkybox Disable the skybox creation if you don't need it.
     *
     * @return the generated environment indirect light and skybox from the hdr.
     *
     * @see HDRLoader.createTexture
     */
    fun createHDREnvironment(
        file: File,
        indirectLightSpecularFilter: Boolean = true,
        indirectLightApply: IndirectLight.Builder.() -> Unit = {},
        textureOptions: HDRLoader.Options = HDRLoader.Options(),
        createSkybox: Boolean = true,
    ): Environment? = createHDREnvironment(
        buffer = file.readBuffer(),
        indirectLightSpecularFilter = indirectLightSpecularFilter,
        indirectLightApply = indirectLightApply,
        textureOptions = textureOptions,
        createSkybox = createSkybox
    )

    /**
     * Utility for decoding and producing environment resources from an HDR file.
     *
     * Consumes the content of an HDR file and produces an [IndirectLight] and a [Skybox].
     *
     * Prefer this over the synchronous `createHDREnvironment` overloads from UI code: the file
     * read and the RGBE decode run off the main thread, and only the Filament calls (texture
     * upload, cubemap and specular prefilter) run on [Dispatchers.Main].
     *
     * @param url The HDR File url, or a relative asset file location (`environments/sky_2k.hdr`).
     * @param indirectLightSpecularFilter Generates a prefiltered indirect light cubemap.
     * SpecularFilter is a GPU based implementation of the specular probe pre-integration filter.
     * ** Launch the heavier computation. Expect 100-200ms on the GPU.**
     * @param indirectLightApply Builder hook applied AFTER the v4.1.0-balanced 10k default
     * (see #1075). Use it to override the IBL intensity (e.g. bright outdoor HDRIs may want
     * 30k+) or rotation without copying the buffer-loading boilerplate.
     * @param textureOptions texture loader options
     * @param createSkybox Disable the skybox creation if you don't need it.
     *
     * @return the generated environment indirect light and skybox from the hdr.
     *
     * @see HDRLoader.createTexture
     */
    suspend fun loadHDREnvironment(
        url: String,
        indirectLightSpecularFilter: Boolean = true,
        indirectLightApply: IndirectLight.Builder.() -> Unit = {},
        textureOptions: HDRLoader.Options = HDRLoader.Options(),
        createSkybox: Boolean = true,
    ): Environment? {
        val buffer = context.loadFileBuffer(url) ?: return null
        return loadHDREnvironment(buffer, indirectLightSpecularFilter, indirectLightApply, textureOptions, createSkybox)
    }

    /** The HDR file already read: the half [loadHDREnvironment] and [loadEnvironment] share. */
    private suspend fun loadHDREnvironment(
        buffer: ByteBuffer,
        indirectLightSpecularFilter: Boolean,
        indirectLightApply: IndirectLight.Builder.() -> Unit,
        textureOptions: HDRLoader.Options,
        createSkybox: Boolean,
    ): Environment? {
        // The RGBE decode is pure CPU work: run it off the main thread. A file the Kotlin decoder
        // does not support falls back to HDRLoader, which decodes on Main with the upload.
        val image = withContext(Dispatchers.Default) { decodeRgbeOrNull(buffer) }
        return buildOnMain {
            val equirect = if (image != null) {
                uploadEquirect(image, textureOptions)
            } else {
                HDRLoader.createTexture(engine = engine, buffer = buffer, options = textureOptions)
            }
            equirect?.let {
                prefilterHDREnvironment(
                    equirect = it,
                    indirectLightSpecularFilter = indirectLightSpecularFilter,
                    indirectLightApply = indirectLightApply,
                    createSkybox = createSkybox
                )
            }
        }
    }

    /**
     * Loads a sky and its lighting from one file, whatever it is: an ordinary 360° JPEG, PNG or
     * WebP photo (as [loadEquirectEnvironment] does) or a Radiance `.hdr` (as [loadHDREnvironment]
     * does). The content of the file decides, not its name. A KTX1 file is read as an indirect
     * light, as [createKTX1Environment] does. `null`, with a log line that says why, when the file
     * cannot be read or is none of these (an `.exr`, a KTX2).
     */
    @io.github.sceneview.ExperimentalSceneViewApi
    suspend fun loadEnvironment(url: String): Environment? = panoramaOrNull(url) {
        val buffer = context.loadFileBuffer(url) ?: run {
            Log.w(TAG, "Environment not loaded, the file cannot be read: ${url.withoutQueryOrFragment()}")
            return@panoramaOrNull null
        }
        if (buffer.isKtx1()) return@panoramaOrNull buildOnMain { createKTX1Environment(iblBuffer = buffer) }
        // Radiance files start with "#?RADIANCE" or "#?RGBE".
        val isHdr = buffer.remaining() > 2 && buffer.get(buffer.position()) == '#'.code.toByte() &&
            buffer.get(buffer.position() + 1) == '?'.code.toByte()
        if (isHdr) {
            loadHDREnvironment(buffer, true, {}, HDRLoader.Options(), true)
        } else {
            loadEquirectEnvironment(buffer)
        }
    }

    /**
     * Loads an ordinary JPEG, PNG or WebP panorama from an asset, file, content URI or URL.
     *
     * The image must be a full equirectangular panorama, twice as wide as high (within 5 %): a
     * partial or cylindrical one gives `null` and a log line, because nothing says which part of
     * the sphere it covers. Its centre is at +Z, behind the default camera: where a `.hdr` of the
     * same panorama has it (in 4.83 it was at -Z).
     *
     * [Environment.panoramaLight] is an estimate, not a measure: the strongest source of the
     * photo gives its direction, raised to at least 15° above the horizon, and a source the photo
     * burnt to white is given the light its ground received and its visible sky did not send. When
     * that source is wide without a burnt core, or below the horizon, it is `null`, a weaker one is
     * never used instead, and the default main light is a soft overhead one.
     */
    @io.github.sceneview.ExperimentalSceneViewApi
    suspend fun loadEquirectEnvironment(url: String): Environment? = panoramaOrNull(url) {
        val buffer = context.loadFileBuffer(url) ?: return@panoramaOrNull null
        loadEquirectEnvironment(buffer)
    }

    /** Decodes a 2:1 panorama off Main and creates its sky and lighting on Main. `null` for any other shape. */
    @io.github.sceneview.ExperimentalSceneViewApi
    suspend fun loadEquirectEnvironment(buffer: ByteBuffer): Environment? = panoramaOrNull {
        val image = withContext(Dispatchers.Default) {
            fun decode(options: BitmapFactory.Options): Bitmap? =
                if (buffer.hasArray()) {
                    BitmapFactory.decodeByteArray(buffer.array(), buffer.arrayOffset() + buffer.position(),
                        buffer.remaining(), options)
                } else {
                    val input = buffer.duplicate()
                    BitmapFactory.decodeStream(object : java.io.InputStream() {
                        override fun read(): Int = if (input.hasRemaining()) input.get().toInt() and 255 else -1
                        override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
                            if (length == 0) return 0
                            if (!input.hasRemaining()) return -1
                            val count = minOf(length, input.remaining())
                            input.get(bytes, offset, count)
                            return count
                        }
                    }, null, options)
                }
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            decode(options)
            if (options.outWidth <= 0 || options.outHeight <= 0) {
                Log.w(TAG, "Panorama not loaded: not a JPEG, PNG or WebP image this device can decode")
                return@withContext null
            }
            requireFullPanorama(options.outWidth, options.outHeight)
            options.inJustDecodeBounds = false
            options.inPreferredConfig = Bitmap.Config.ARGB_8888
            options.inSampleSize = 1
            while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 4096) {
                options.inSampleSize *= 2
            }
            val bitmap = decode(options) ?: run {
                Log.w(TAG, "Panorama not loaded: its ${options.outWidth} x ${options.outHeight} image did not decode")
                return@withContext null
            }
            try {
                val caller = currentCoroutineContext()
                prepareEquirectImage(bitmap, recycleBitmap = true) { caller.ensureActive() }
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        } ?: return@panoramaOrNull null
        buildPanorama(image)
    }

    /**
     * Uses a caller-owned 2:1 bitmap; `null` for any other shape. The bitmap must remain valid until
     * this call returns.
     */
    @io.github.sceneview.ExperimentalSceneViewApi
    suspend fun loadEquirectEnvironment(bitmap: Bitmap): Environment? = panoramaOrNull {
        requireFullPanorama(bitmap.width, bitmap.height)
        val image = withContext(Dispatchers.Default) {
            val caller = currentCoroutineContext()
            prepareEquirectImage(bitmap) { caller.ensureActive() }
        }
        buildPanorama(image)
    }

    private suspend fun panoramaOrNull(url: String? = null, block: suspend () -> Environment?): Environment? =
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: OutOfMemoryError) {
            logPanoramaFailure("Panorama ran out of memory", url, error)
            null
        } catch (error: Exception) {
            logPanoramaFailure("Panorama load failed", url, error)
            null
        }

    private fun logPanoramaFailure(message: String, url: String?, error: Throwable) {
        // Decoding an in-memory bitmap or buffer can report its dimensions. A fetcher can echo a signed URL.
        if (url == null) Log.w(TAG, message, error)
        else Log.w(TAG, "$message for ${url.withoutQueryOrFragment()}: ${error.readFailureReason()}")
    }

    private suspend fun buildPanorama(image: EquirectImage): Environment? = buildOnMain {
        fun cubemap(source: PanoramaCube, mipmaps: Boolean): Texture {
            val texture = Texture.Builder().width(source.size).height(source.size)
                .levels(if (mipmaps) ALL_MIP_LEVELS else 1).sampler(Texture.Sampler.SAMPLER_CUBEMAP)
                .usage(if (mipmaps) Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE else Texture.Usage.DEFAULT)
                .format(Texture.InternalFormat.R11F_G11F_B10F).build(engine)
            try {
                texture.setImage(engine, 0, 0, 0, 0, source.size, source.size, 6,
                    Texture.PixelBufferDescriptor(source.pixels, Texture.Format.RGB,
                        Texture.Type.UINT_10F_11F_11F_REV))
                if (mipmaps) texture.generateMipmaps(engine)
                return texture
            } catch (error: Throwable) {
                engine.safeDestroyTexture(texture)
                throw error
            }
        }
        val lighting = cubemap(image.lighting, true)
        val reflections = try {
            iblPrefilter.specularFilter(lighting)
        } finally {
            engine.safeDestroyTexture(lighting)
        }
        var sky: Texture? = null
        var indirectLight: IndirectLight? = null
        var skybox: Skybox? = null
        try {
            sky = cubemap(image.sky, false)
            indirectLight = IndirectLight.Builder().reflections(reflections)
                .intensity(PANORAMA_IBL_INTENSITY).build(engine)
            skybox = Skybox.Builder().environment(sky).intensity(PANORAMA_IBL_INTENSITY).build(engine)
            createEnvironment(
                indirectLight = indirectLight,
                skybox = skybox,
                textures = listOf(reflections, sky)
            ).also {
                it.markPanorama(image.light)
            }
        } catch (error: Throwable) {
            indirectLight?.let { engine.safeDestroyIndirectLight(it) }
            skybox?.let { engine.safeDestroySkybox(it) }
            sky?.let { engine.safeDestroyTexture(it) }
            engine.safeDestroyTexture(reflections)
            throw error
        }
    }

    /**
     * Utility for producing environment resources from precompiled cmgen generated KTX files.
     *
     * Consumes the content of KTX files and produces an [IndirectLight], SphericalHarmonics and a
     * [Skybox]
     *
     * You can generate ktx ibl and skybox files using:
     *
     * `cmgen --deploy ./output --format=ktx --size=256 --extract-blur=0.1 environment.hdr`
     *
     * Documentation: [Filament - Bake environment map](https://github.com/google/filament/blob/main/web/docs/tutorial_redball.md#bake-environment-map)
     *
     * @param iblBuffer The content of the ibl KTX File.
     * @param skyboxBuffer The content of the skybox KTX File.
     *
     * @return the generated environment indirect light, sphericalHarmonics and skybox from the ktxs.
     */
    fun createKTX1Environment(
        iblBuffer: Buffer? = null,
        skyboxBuffer: Buffer? = null
    ): Environment {
        check(!isDestroyed) { "This EnvironmentLoader was destroyed" }
        iblBuffer?.let { requireKtx1(it, "indirect light") }
        skyboxBuffer?.let { requireKtx1(it, "skybox") }
        val indirectLightBundle = iblBuffer?.let { KTX1Loader.createIndirectLight(engine, it) }
        val skyboxBundle = skyboxBuffer?.let { KTX1Loader.createSkybox(engine, it) }
        return createEnvironment(
            // Apply the v4.1.0-balanced IBL intensity (#1075) so callers don't need to
            // remember it; the KTX1Loader-built IBL otherwise inherits Filament's 30k
            // default which dominates the 10k main + 3k fill light setup.
            indirectLight = indirectLightBundle?.indirectLight
                ?.also { ibl -> ibl.intensity = io.github.sceneview.DEFAULT_IBL_INTENSITY },
            skybox = skyboxBundle?.skybox,
            sphericalHarmonics = iblBuffer?.rewind()?.let { KTX1Loader.getSphericalHarmonics(it) },
            textures = listOfNotNull(indirectLightBundle?.cubemap, skyboxBundle?.cubemap),
        )
    }

    /**
     * Utility for producing environment resources from precompiled cmgen generated KTX files.
     *
     * Consumes the content of KTX files and produces an [IndirectLight], SphericalHarmonics and a
     * [Skybox]
     *
     * You can generate ktx ibl and skybox files using:
     *
     * `cmgen --deploy ./output --format=ktx --size=256 --extract-blur=0.1 environment.hdr`
     *
     * Documentation: [Filament - Bake environment map](https://github.com/google/filament/blob/main/web/docs/tutorial_redball.md#bake-environment-map)
     *
     * @param iblAssetFile The ibl KTX asset file location.
     * @param skyboxAssetFile The skybox KTX asset file location.
     *
     * @return the generated environment indirect light, sphericalHarmonics and skybox from the ktxs.
     */
    fun createKTX1Environment(
        iblAssetFile: String? = null,
        skyboxAssetFile: String? = null
    ): Environment = createKTX1Environment(
        iblBuffer = iblAssetFile?.let { context.assets.readBuffer(it) },
        skyboxBuffer = skyboxAssetFile?.let { context.assets.readBuffer(it) },
    )

    /**
     * Utility for producing environment resources from precompiled cmgen generated KTX files.
     *
     * Consumes the content of KTX files and produces an [IndirectLight], SphericalHarmonics and a
     * [Skybox]
     *
     * You can generate ktx ibl and skybox files using:
     *
     * `cmgen --deploy ./output --format=ktx --size=256 --extract-blur=0.1 environment.hdr`
     *
     * Documentation: [Filament - Bake environment map](https://github.com/google/filament/blob/main/web/docs/tutorial_redball.md#bake-environment-map)
     *
     * @param iblRawResId The ibl KTX file raw resource id.
     * @param skyboxRawResId The skybox KTX file raw resource id.
     *
     * @return the generated environment indirect light, sphericalHarmonics and skybox from the ktxs.
     */
    fun createKTX1Environment(
        iblRawResId: Int? = null,
        skyboxRawResId: Int? = null
    ): Environment = createKTX1Environment(
        iblBuffer = iblRawResId?.let { context.resources.readBuffer(it) },
        skyboxBuffer = skyboxRawResId?.let { context.resources.readBuffer(it) },
    )

    /**
     * Utility for producing environment resources from precompiled cmgen generated KTX files.
     *
     * Consumes the content of KTX files and produces an [IndirectLight], SphericalHarmonics and a
     * [Skybox]
     *
     * You can generate ktx ibl and skybox files using:
     *
     * `cmgen --deploy ./output --format=ktx --size=256 --extract-blur=0.1 environment.hdr`
     *
     * Documentation: [Filament - Bake environment map](https://github.com/google/filament/blob/main/web/docs/tutorial_redball.md#bake-environment-map)
     *
     * @param iblFile The ibl KTX File.
     * @param skyboxFile The skybox KTX File.
     *
     * @return the generated environment indirect light, sphericalHarmonics and skybox from the ktxs.
     */
    fun createKTX1Environment(
        iblFile: File? = null,
        skyboxFile: File? = null
    ): Environment = createKTX1Environment(
        iblBuffer = iblFile?.let { it.readBuffer() },
        skyboxBuffer = skyboxFile?.let { it.readBuffer() },
    )

    /**
     * Utility for producing environment resources from precompiled cmgen generated KTX files.
     *
     * Consumes the content of KTX files and produces an [IndirectLight], SphericalHarmonics and a
     * [Skybox]
     *
     * You can generate ktx ibl and skybox files using:
     *
     * `cmgen --deploy ./output --format=ktx --size=256 --extract-blur=0.1 environment.hdr`
     *
     * Documentation: [Filament - Bake environment map](https://github.com/google/filament/blob/main/web/docs/tutorial_redball.md#bake-environment-map)
     *
     * @param iblUrl The ibl KTX file url.
     * @param skyboxUrl The skybox KTX file url.
     *
     * @return the generated environment indirect light, sphericalHarmonics and skybox from the ktxs.
     */
    suspend fun loadKTX1Environment(
        iblUrl: String? = null,
        skyboxUrl: String? = null
    ): Environment {
        // Load both buffers on the caller's (IO) dispatcher first, then build on Main —
        // Filament asserts on JNI thread mismatch (same pattern as MaterialLoader.loadMaterial).
        val iblBuffer = iblUrl?.let { context.loadFileBuffer(iblUrl) }
        val skyboxBuffer = skyboxUrl?.let { context.loadFileBuffer(skyboxUrl) }
        // A server that answers 200 with something else (an error page, a Git LFS pointer) was
        // cached like a file. Forget it, so the next load asks the server again.
        // Deleting a file: off the main thread, which this function may be called on.
        withContext(Dispatchers.IO) {
            if (iblUrl != null && iblBuffer?.isKtx1() == false) FileCache.remove(context.fileCacheDir, iblUrl)
            if (skyboxUrl != null && skyboxBuffer?.isKtx1() == false) FileCache.remove(context.fileCacheDir, skyboxUrl)
        }
        val environment = buildOnMain { createKTX1Environment(iblBuffer, skyboxBuffer) }
        return checkNotNull(environment) {
            "EnvironmentLoader or Engine destroyed while the KTX environment loaded"
        }
    }

    /**
     * Utility for decoding and producing environment resources from an HDR file.
     *
     * Consumes the content of an HDR file and produces an [IndirectLight] and a [Skybox].
     *
     * @param url The HDR File url.
     * @param indirectLightSpecularFilter Generates a prefiltered indirect light cubemap.
     * SpecularFilter is a GPU based implementation of the specular probe pre-integration filter.
     * ** Launch the heavier computation. Expect 100-200ms on the GPU.**
     * @param textureOptions texture loader options
     * @param createSkybox Disable the skybox creation if you don't need it.
     *
     * @return the generated environment indirect light and skybox from the hdr.
     *
     * @see HDRLoader.createTexture
     */
    suspend fun loadKTX1Environment(
        url: String,
        indirectLightSpecularFilter: Boolean = true,
        indirectLightApply: IndirectLight.Builder.() -> Unit = {},
        textureOptions: HDRLoader.Options = HDRLoader.Options(),
        createSkybox: Boolean = true,
    ): Environment? = loadHDREnvironment(
        url = url,
        indirectLightSpecularFilter = indirectLightSpecularFilter,
        indirectLightApply = indirectLightApply,
        textureOptions = textureOptions,
        createSkybox = createSkybox
    )

    fun destroyEnvironment(environment: Environment) {
        // Identity, not data-class equality: a `copy()` sharing these handles is a different
        // owner record. An environment this loader never registered — `createEnvironment(loader)`
        // builds one directly, and so can any caller — still has its handles destroyed here; the
        // safe destroys make a second call for the same handles a no-op.
        environments.removeAll { it === environment }
        // Light and skybox first, then the cubemaps they sample: one implementation, shared with
        // every caller of `Engine.safeDestroyEnvironment`.
        engine.safeDestroyEnvironment(environment)
    }

    /**
     * Releases every [Environment] produced by this loader.
     *
     * Does **not** cancel the loader's coroutine scope — the loader stays usable and a
     * subsequent `loadHDREnvironment`/`loadKTX1Environment` still launches correctly.
     * Scope cancellation happens only in [destroy] (#933), so calling `clear()` to drop
     * environments mid-life never leaves the loader with a dead scope.
     */
    fun clear() {
        environments.toList().forEach { destroyEnvironment(it) }
    }

    /**
     * Destroys this loader and cancels its coroutine scope.
     *
     * [loadHDREnvironment] and [loadKTX1Environment] run in the caller's coroutine. Cancel
     * that coroutine to stop a pending load. If the loader is already destroyed when the
     * data arrives, it skips GPU creation.
     */
    fun destroy() {
        if (isDestroyed) return
        isDestroyed = true
        runCatching { coroutineScope.cancel() }
        clear()

        iblPrefilter.destroy()
    }

    /**
     * [destroy] for a loader leaving the composition: the scope and the environments are released
     * right away, the [iblPrefilter]'s GPU state once the engine's backend has drained what was
     * already queued — without blocking the calling thread on that drain (#3885).
     *
     * The prefilter context's destructor destroys its own `Renderer`, and `FRenderer::terminate`
     * waits for every queued backend command. A scene left right after it appeared still has its
     * shader links and HDR prefilter passes queued: seconds on the main thread, an ANR. When the
     * prefilter was never used, nothing is deferred; otherwise its release runs once the backend
     * has caught up, one poll later on an idle backend. The engine's own teardown
     * ([io.github.sceneview.safeDestroy]) runs a release still pending first.
     */
    internal fun destroyWhenBackendIdle() {
        if (isDestroyed) return
        isDestroyed = true
        runCatching { coroutineScope.cancel() }
        clear()

        if (!iblPrefilter.hasGpuState) return
        val startedAt = SystemClock.uptimeMillis()
        engine.whenBackendIdle { deferred ->
            iblPrefilter.destroy()
            if (deferred) logDeferredTeardown("IBL prefilter", startedAt)
        }
    }
}

/**
 * [createOrDestroyOnCancel] for a loader that can leave while a file is read or decoded (#4174):
 * [build] is skipped once [canBuild] rejects it or the engine is gone.
 *
 * [canBuild] is checked only before creation: a loader may leave while a caller in another scope
 * reads the file, even though a shared engine remains alive. Orphan cleanup still checks the
 * engine alone so rejecting new work cannot suppress a release.
 */
internal suspend fun <T : Any> buildOnMainUnlessGone(
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
    isEngineValid: () -> Boolean,
    canBuild: () -> Boolean = { true },
    destroy: (T) -> Unit,
    build: () -> T?,
): T? = createOrDestroyOnCancel(
    destroy = { orphan -> if (isEngineValid()) destroy(orphan) },
    dispatcher = mainDispatcher,
) { if (canBuild() && isEngineValid()) build() else null }

/** What [load] returns, or `null` once its failure is logged. A cancellation is rethrown. */
internal inline fun <T> loadOrNull(
    tag: String,
    location: String? = null,
    failure: String = "Could not load",
    onFailure: (Throwable) -> Unit = {},
    load: () -> T?,
): T? = try {
    load()
} catch (cancellation: CancellationException) {
    throw cancellation
} catch (error: Exception) {
    // Keep the call site of a failing app callback. Its message, causes and suppressed errors can contain credentials.
    val frames = Throwable("It failed here").apply { stackTrace = error.stackTrace }
    val path = location?.let { " ${it.withoutQueryOrFragment()}" }.orEmpty()
    Log.w(tag, "$failure$path: ${error.readFailureReason()}", frames)
    onFailure(error)
    null
}

/** The 12 bytes every KTX1 file starts with. */
private val KTX1_IDENTIFIER = byteArrayOf(
    0xAB.toByte(), 0x4B, 0x54, 0x58, 0x20, 0x31, 0x31, 0xBB.toByte(), 0x0D, 0x0A, 0x1A, 0x0A
)

/** The identifier, then 13 fields of 4 bytes. */
private const val KTX1_HEADER_SIZE = 64

/**
 * Whether this buffer starts as a KTX1 file does. Its position is left where it is. A buffer that
 * cannot be read as bytes is taken as one.
 */
internal fun Buffer.isKtx1(): Boolean {
    val bytes = this as? ByteBuffer ?: return true
    if (bytes.remaining() < KTX1_HEADER_SIZE) return false
    val start = bytes.position()
    return KTX1_IDENTIFIER.indices.all { bytes.get(start + it) == KTX1_IDENTIFIER[it] }
}

/**
 * Refuses a buffer that is not a KTX1 file before Filament reads it.
 *
 * Filament checks the same two things, the size of the header and its identifier, and ends the
 * process when one fails. Nothing can catch that, and an exception can be caught.
 */
internal fun requireKtx1(buffer: Buffer, what: String) {
    require(buffer.isKtx1()) {
        "The $what is not a KTX1 file (${buffer.remaining()} bytes). " +
            "Check that the file, or what the server answers for its URL, is a .ktx built by cmgen."
    }
}
