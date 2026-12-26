package io.github.sceneview.ar.room

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.Surface
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndexBuffer
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene
import com.google.android.filament.Stream
import com.google.android.filament.Texture
import com.google.android.filament.VertexBuffer
import com.google.android.filament.android.StreamHelper
import dev.romainguy.kotlin.math.Float4
import dev.romainguy.kotlin.math.Mat4
import io.github.sceneview.ar.camera.kCameraTextureParameter
import io.github.sceneview.ar.camera.kUVTransformParameter
import io.github.sceneview.drainFramePipeline
import io.github.sceneview.isValid
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.material.setExternalTexture
import io.github.sceneview.material.setParameter
import io.github.sceneview.safeDestroyEntity
import io.github.sceneview.safeDestroyIndexBuffer
import io.github.sceneview.safeDestroyRenderable
import io.github.sceneview.safeDestroyStream
import io.github.sceneview.safeDestroyTexture
import io.github.sceneview.safeDestroyVertexBuffer
import io.github.sceneview.safeRecycleEntity
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The back camera's preview drawn behind a scene, without ARCore: Camera2 writes into a
 * `SurfaceTexture`, Filament reads it as an external stream (what `VideoNode` does with a video)
 * and draws it with the material ARSceneView already uses for its camera image
 * (`camera_stream_flat`), on the same full-screen triangle.
 *
 * Main thread, except the camera itself, which lives on its own thread.
 */
internal class RoomCameraFeed(
    context: Context,
    private val materialLoader: MaterialLoader,
    private val scene: Scene,
    /** Main thread. `true` once images arrive, `false` when the camera stops or cannot start. */
    private val onRunning: (Boolean) -> Unit,
) {
    private val context = context.applicationContext
    private val engine: Engine = materialLoader.engine
    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("SceneViewRoomCamera").apply { start() }
    private val worker = Handler(thread.looper)

    private val surfaceTexture = SurfaceTexture(0).apply { detachFromGLContext() }
    private val surface = Surface(surfaceTexture)
    private val stream: Stream =
        StreamHelper.setStreamSource(Stream.Builder(), surfaceTexture).build(engine)
    private val texture: Texture = Texture.Builder()
        .sampler(Texture.Sampler.SAMPLER_EXTERNAL)
        .format(Texture.InternalFormat.RGB8)
        .build(engine)
        .apply { setExternalStream(engine, stream) }
    private val material = materialLoader.createMaterial("materials/camera_stream_flat.filamat").apply {
        defaultInstance.setParameter(kUVTransformParameter, Mat4())
        defaultInstance.setParameter("imageStabilizationEnabled", false)
        defaultInstance.setExternalTexture(kCameraTextureParameter, texture)
    }

    // One triangle that covers the screen. UV0 is (sx, 1 - sy): Filament flips V on the way in,
    // so the material receives the view point (sx, sy), 0 at the top left, and `uvTransform`
    // turns it into the camera buffer point. CUSTOM0 only matters to image stabilization, off here.
    private val vertexBuffer: VertexBuffer = VertexBuffer.Builder().vertexCount(3).bufferCount(3)
        .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12)
        .attribute(VertexBuffer.VertexAttribute.UV0, 1, VertexBuffer.AttributeType.FLOAT2, 0, 8)
        .attribute(VertexBuffer.VertexAttribute.CUSTOM0, 2, VertexBuffer.AttributeType.FLOAT3, 0, 12)
        .build(engine).apply {
            setBufferAt(engine, 0, FloatBuffer.wrap(floatArrayOf(-1f, 1f, 1f, -1f, -3f, 1f, 3f, 1f, 1f)))
            setBufferAt(engine, 1, FloatBuffer.wrap(floatArrayOf(0f, 1f, 0f, -1f, 2f, 1f)))
            setBufferAt(engine, 2, FloatBuffer.wrap(floatArrayOf(0f, 0f, 1f, 0f, 2f, 1f, 2f, 0f, 1f)))
        }
    private val indexBuffer: IndexBuffer = IndexBuffer.Builder().indexCount(3)
        .bufferType(IndexBuffer.Builder.IndexType.USHORT).build(engine)
        .apply { setBuffer(engine, ShortBuffer.wrap(shortArrayOf(0, 1, 2))) }
    private val entity = EntityManager.get().create()

    @Volatile private var isDestroyed = false
    private var isShown = false

    // Camera thread only.
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var isOpening = false
    private var isWanted = false

    /** What the open camera says about its lens and the stream it sends. Written once per open. */
    @Volatile private var lens: RoomLens? = null
    @Volatile private var streamWidth = 0
    @Volatile private var streamHeight = 0

    /**
     * The camera's own timestamp of the picture last drawn, 0 while none is. Main thread.
     *
     * Read from the `SurfaceTexture`: Filament's `Stream.timestamp` stays at 0 for a stream fed
     * this way (Android emulator, API 30).
     */
    val imageTimestampNanos: Long get() = if (isDestroyed || !isShown) 0L else surfaceTexture.timestamp

    /** What Filament says of the same picture, for the debug log only. */
    internal val streamTimestampNanos: Long get() = if (isDestroyed) 0L else stream.timestamp

    /** How many cameras were opened so far: a new one may send another size. */
    @Volatile var openCount = 0
        private set

    init {
        RenderableManager.Builder(1)
            .castShadows(false)
            .receiveShadows(false)
            .culling(false)
            // Drawn last, like ARSceneView's camera image: the model's pixels are skipped.
            .priority(7)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vertexBuffer, indexBuffer)
            .material(0, material.defaultInstance)
            .build(engine, entity)
        // An external texture nothing was written to is undefined: stay out of the picture
        // until the camera has delivered an image.
        setShown(false)
        scene.addEntity(entity)
        surfaceTexture.setOnFrameAvailableListener({
            if (!isDestroyed && !isShown) {
                setShown(true)
                onRunning(true)
            }
        }, main)
    }

    private fun setShown(shown: Boolean) {
        isShown = shown
        val renderables = engine.renderableManager
        renderables.setLayerMask(renderables.getInstance(entity), 0xff, if (shown) 0xff else 0x00)
    }

    /**
     * How the stream fills a [viewWidth] × [viewHeight] view, or `null` while no camera is open.
     * Also points the material at the right part of the buffer.
     */
    fun mapping(displayRotationDegrees: Int, viewWidth: Int, viewHeight: Int): RoomImageMapping? {
        val lens = lens ?: return null
        if (streamWidth <= 0 || streamHeight <= 0 || viewWidth <= 0 || viewHeight <= 0) return null
        return roomImageMapping(lens, streamWidth, streamHeight, displayRotationDegrees, viewWidth, viewHeight)
    }

    /** Draws the buffer through [mapping]. Main thread. */
    fun apply(mapping: RoomImageMapping) {
        if (isDestroyed) return
        val uv = mapping.uv
        // Columns: the buffer point is uv[0..2] · (sx, sy, 1) and uv[3..5] · (sx, sy, 1).
        material.defaultInstance.setParameter(
            kUVTransformParameter,
            Mat4(
                Float4(uv[0], uv[3], 0f, 0f),
                Float4(uv[1], uv[4], 0f, 0f),
                Float4(0f, 0f, 1f, 0f),
                Float4(uv[2], uv[5], 0f, 1f),
            ),
        )
    }

    /**
     * Opens the back camera for a view of [viewWidth] × [viewHeight] pixels. The camera
     * permission must be granted. Does nothing while a camera is open or opening.
     */
    fun open(viewWidth: Int, viewHeight: Int) = worker.post {
        isWanted = true
        if (isDestroyed || device != null || isOpening) return@post
        isOpening = true
        try {
            openCamera(viewWidth, viewHeight)
        } catch (_: Exception) {
            // CameraAccessException, a SecurityException from a permission revoked meanwhile, or
            // the IllegalArgumentException some camera services throw for a camera that left.
            isOpening = false
            report(false)
        }
    }

    @SuppressLint("MissingPermission") // Checked by RoomSceneView before it calls open().
    private fun openCamera(viewWidth: Int, viewHeight: Int) {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = manager.cameraIdList.firstOrNull {
            manager.getCameraCharacteristics(it)[CameraCharacteristics.LENS_FACING] ==
                CameraCharacteristics.LENS_FACING_BACK
        } ?: throw IllegalStateException("No back camera")
        val info = manager.getCameraCharacteristics(id)
        val sizes = info[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP]
            ?.getOutputSizes(SurfaceTexture::class.java)?.map { it.width to it.height }.orEmpty()
        val (width, height) = chooseStreamSize(sizes, maxOf(viewWidth, viewHeight), minOf(viewWidth, viewHeight))
            ?: throw IllegalStateException("No preview size")
        surfaceTexture.setDefaultBufferSize(width, height)
        streamWidth = width
        streamHeight = height
        val read = readLens(info)
        lens = plausibleLens(read)
        // `adb shell setprop log.tag.SceneViewRoom DEBUG`: what this phone's camera says of itself.
        if (Log.isLoggable("SceneViewRoom", Log.DEBUG)) {
            Log.d("SceneViewRoom", "camera $id stream ${width}x$height lens $read used $lens sizes $sizes")
        }
        openCount++
        manager.openCamera(id, object : CameraDevice.StateCallback() {
            override fun onOpened(camera: CameraDevice) {
                isOpening = false
                // Closed while it was opening: nobody is waiting for this camera any more.
                if (isDestroyed || !isWanted) return camera.close()
                device = camera
                try {
                    startPreview(camera)
                } catch (_: Exception) {
                    fail()
                }
            }

            override fun onDisconnected(camera: CameraDevice) = lost(camera)
            override fun onError(camera: CameraDevice, error: Int) = lost(camera)

            private fun lost(camera: CameraDevice) {
                isOpening = false
                if (device == null || device === camera) fail(camera) else camera.close()
            }
        }, worker)
    }

    @Suppress("DEPRECATION") // The SessionConfiguration overload needs API 28; minSdk is 24.
    private fun startPreview(camera: CameraDevice) {
        val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
            addTarget(surface)
            // A stabilized preview is cropped and warped: the measured field of view would be wrong.
            set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF)
        }.build()
        camera.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(configured: CameraCaptureSession) {
                if (isDestroyed || device !== camera) return configured.close()
                session = configured
                try {
                    configured.setRepeatingRequest(request, null, worker)
                } catch (_: Exception) {
                    fail()
                }
            }

            override fun onConfigureFailed(failed: CameraCaptureSession) {
                if (device === camera) fail()
            }
        }, worker)
    }

    /** Camera thread. Releases the camera: the last image is no longer drawn. */
    private fun stop(camera: CameraDevice? = device) {
        runCatching { session?.close() }
        session = null
        runCatching { camera?.close() }
        if (camera === device) device = null
        main.post { if (!isDestroyed) setShown(false) }
    }

    /** Camera thread. The camera stopped on its own, or would not start. */
    private fun fail(camera: CameraDevice? = device) {
        stop(camera)
        report(false)
    }

    private fun report(running: Boolean) {
        main.post { if (!isDestroyed) onRunning(running) }
    }

    /** Releases the camera, at the caller's request: [onRunning] is not called. */
    fun close() = worker.post {
        isWanted = false
        stop()
    }

    /**
     * Stops the camera, then frees everything, in the order Filament needs: the renderable, the
     * material that samples the texture, the texture, the stream, and the `SurfaceTexture` last.
     */
    fun destroy() {
        if (isDestroyed) return
        isDestroyed = true
        surfaceTexture.setOnFrameAvailableListener(null)
        // The camera must let go of the surface before it is released. Closing a camera takes a
        // few hundred milliseconds on a slow phone; do not hold the main thread longer than that.
        val closed = CountDownLatch(1)
        worker.post {
            runCatching { session?.close() }
            runCatching { device?.close() }
            session = null
            device = null
            closed.countDown()
        }
        runCatching { closed.await(800, TimeUnit.MILLISECONDS) }
        thread.quitSafely()

        runCatching { scene.remove(entity) }
        engine.safeDestroyRenderable(entity)
        engine.safeDestroyVertexBuffer(vertexBuffer)
        engine.safeDestroyIndexBuffer(indexBuffer)
        materialLoader.destroyMaterial(material)
        if (engine.isValid) {
            // The backend must have run the material's destruction before the texture it
            // sampled goes: Filament aborts on a texture freed under a live instance.
            engine.drainFramePipeline()
            engine.safeDestroyTexture(texture)
            engine.safeDestroyStream(stream)
        }
        engine.safeDestroyEntity(entity)
        engine.safeRecycleEntity(entity)
        surface.release()
        surfaceTexture.release()
    }

    private fun readLens(info: CameraCharacteristics): RoomLens? {
        val focal = info[CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS]?.firstOrNull() ?: return null
        val size = info[CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE] ?: return null
        val pixels = info[CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE]
        val active = info[CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE]
        return RoomLens(
            focalLengthMm = focal,
            sensorWidthMm = size.width,
            sensorHeightMm = size.height,
            pixelArrayWidth = pixels?.width ?: 0,
            pixelArrayHeight = pixels?.height ?: 0,
            activeArrayWidth = active?.width() ?: 0,
            activeArrayHeight = active?.height() ?: 0,
            sensorOrientation = info[CameraCharacteristics.SENSOR_ORIENTATION] ?: 90,
        )
    }
}
