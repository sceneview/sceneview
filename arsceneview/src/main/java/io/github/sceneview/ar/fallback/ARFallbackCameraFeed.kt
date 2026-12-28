package io.github.sceneview.ar.fallback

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
import androidx.compose.runtime.RememberObserver
import android.hardware.camera2.CameraAccessException
import android.os.SystemClock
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
import io.github.sceneview.releaseWhenBackendIdle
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
import io.github.sceneview.utils.detachedSurfaceTexture
import java.nio.FloatBuffer
import java.nio.ShortBuffer

/**
 * The back camera's preview drawn behind a scene, without ARCore: Camera2 writes into a
 * `SurfaceTexture`, Filament reads it as an external stream (what `VideoNode` does with a video)
 * and draws it with the material ARSceneView already uses for its camera image
 * (`camera_stream_flat`), on the same full-screen triangle.
 *
 * Main thread, except the camera itself, which lives on its own thread.
 */
internal class ARFallbackCameraFeed(
    context: Context,
    private val materialLoader: MaterialLoader,
    private val scene: Scene,
    /**
     * Main thread. `Running` once images arrive, `Unavailable` when the camera stops or cannot
     * start after a second try, `NoCamera` when there is none to open.
     */
    private val onState: (ARFallbackCameraState) -> Unit,
) : RememberObserver {
    private val context = context.applicationContext
    private val engine: Engine = materialLoader.engine
    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("SceneViewFallbackCamera").apply { start() }
    private val worker = Handler(thread.looper)

    private val surfaceTexture = detachedSurfaceTexture()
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
    private var hasRetried = false
    private var viewWidth = 0
    private var viewHeight = 0

    /** What the open camera says about its lens and the stream it sends. Written once per open. */
    @Volatile private var lens: ARFallbackLens? = null
    @Volatile private var streamWidth = 0
    @Volatile private var streamHeight = 0

    /**
     * When the newest picture reached this process, on the sensors' clock; 0 before the first.
     * The next frame drawn shows that picture. Main thread.
     */
    var imageArrivalNanos = 0L
        private set

    /** The camera's own timestamp of the picture last drawn, 0 while none is. Main thread. */
    val imageTimestampNanos: Long get() = if (isDestroyed || !isShown) 0L else stream.timestamp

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
            if (isDestroyed) return@setOnFrameAvailableListener
            imageArrivalNanos = SystemClock.elapsedRealtimeNanos()
            if (!isShown) {
                setShown(true)
                onState(ARFallbackCameraState.Running)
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
    fun mapping(displayRotationDegrees: Int, viewWidth: Int, viewHeight: Int): ARFallbackImageMapping? {
        val lens = lens ?: return null
        if (streamWidth <= 0 || streamHeight <= 0 || viewWidth <= 0 || viewHeight <= 0) return null
        return fallbackImageMapping(lens, streamWidth, streamHeight, displayRotationDegrees, viewWidth, viewHeight)
    }

    /** Draws the buffer through [mapping]. Main thread. */
    fun apply(mapping: ARFallbackImageMapping) {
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
        hasRetried = false
        this.viewWidth = viewWidth
        this.viewHeight = viewHeight
        tryOpen()
    }

    /** Camera thread. */
    private fun tryOpen() {
        if (isDestroyed || !isWanted || device != null || isOpening) return
        isOpening = true
        try {
            openCamera(viewWidth, viewHeight)
        } catch (e: Exception) {
            isOpening = false
            // No back camera, or a device policy that turned the camera off: trying again
            // would change nothing, and the app may want to show a plain 3D view instead.
            if (e is NoCameraException ||
                (e is CameraAccessException && e.reason == CameraAccessException.CAMERA_DISABLED)
            ) {
                report(ARFallbackCameraState.NoCamera)
            } else {
                // A CameraAccessException, a SecurityException from a permission revoked
                // meanwhile, or the IllegalArgumentException some camera services throw for
                // a camera that left.
                fail(null)
            }
        }
    }

    private class NoCameraException : Exception()

    @SuppressLint("MissingPermission") // Checked by ARFallbackSceneView before it calls open().
    private fun openCamera(viewWidth: Int, viewHeight: Int) {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = manager.cameraIdList.firstOrNull {
            manager.getCameraCharacteristics(it)[CameraCharacteristics.LENS_FACING] ==
                CameraCharacteristics.LENS_FACING_BACK
        } ?: throw NoCameraException()
        val info = manager.getCameraCharacteristics(id)
        val sizes = info[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP]
            ?.getOutputSizes(SurfaceTexture::class.java)?.map { it.width to it.height }.orEmpty()
        val (width, height) = chooseStreamSize(sizes, maxOf(viewWidth, viewHeight), minOf(viewWidth, viewHeight))
            ?: throw NoCameraException()
        surfaceTexture.setDefaultBufferSize(width, height)
        streamWidth = width
        streamHeight = height
        val read = readLens(info)
        lens = plausibleLens(read)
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
        main.post {
            if (isDestroyed) return@post
            setShown(false)
            // No picture is on screen any more: the pose follows the sensors until the next one.
            imageArrivalNanos = 0L
        }
    }

    /**
     * Camera thread. The camera stopped on its own, or would not start. It is tried once more
     * before anything is said: the camera of a screen that is just closing, or of another app
     * that is leaving, is free a moment later.
     */
    private fun fail(camera: CameraDevice? = device) {
        stop(camera)
        if (isWanted && !hasRetried) {
            hasRetried = true
            worker.postDelayed(::tryOpen, RETRY_MILLIS)
        } else {
            report(ARFallbackCameraState.Unavailable)
        }
    }

    private fun report(state: ARFallbackCameraState) {
        main.post { if (!isDestroyed) onState(state) }
    }

    /** Releases the camera, at the caller's request: [onState] is not called. */
    fun close() = worker.post {
        isWanted = false
        stop()
    }

    // The feed owns a thread, a SurfaceTexture and Filament objects from its construction: a
    // composition that is abandoned before it is applied must free them too.
    override fun onRemembered() = Unit
    override fun onForgotten() = destroy()
    override fun onAbandoned() = destroy()

    /**
     * Stops the camera, then frees everything, in the order Filament needs: the renderable, the
     * material that samples the texture, the texture, the stream, and the `SurfaceTexture` last.
     */
    fun destroy() {
        if (isDestroyed) return
        isDestroyed = true
        surfaceTexture.setOnFrameAvailableListener(null)
        // Two things hold the SurfaceTexture: the camera, which writes into it until it is
        // closed, and Filament, whose stream reads it. Neither is waited for on this thread
        // (closing a camera takes hundreds of milliseconds, a backend fence has no bound):
        // each side lets go in its own time and the last one releases it. Same order as
        // `VideoNode.destroy()`.
        var holders = 2
        val letGo = { if (--holders == 0) surfaceTexture.release() }
        worker.post {
            runCatching { session?.close() }
            runCatching { device?.close() }
            session = null
            device = null
            surface.release()
            main.post(letGo)
            thread.quitSafely()
        }
        runCatching { scene.remove(entity) }
        engine.safeDestroyRenderable(entity)
        engine.safeDestroyVertexBuffer(vertexBuffer)
        engine.safeDestroyIndexBuffer(indexBuffer)
        materialLoader.destroyMaterial(material)
        engine.safeDestroyEntity(entity)
        engine.safeRecycleEntity(entity)
        // The backend must have run the material's destruction before the texture it sampled
        // goes: Filament aborts on a texture freed under a live instance.
        engine.releaseWhenBackendIdle(onEngineGone = letGo) {
            engine.safeDestroyTexture(texture)
            engine.safeDestroyStream(stream)
            letGo()
        }
    }

    private fun readLens(info: CameraCharacteristics): ARFallbackLens? {
        val focal = info[CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS]?.firstOrNull() ?: return null
        val size = info[CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE] ?: return null
        val pixels = info[CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE]
        val active = info[CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE]
        return ARFallbackLens(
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

    private companion object {
        const val RETRY_MILLIS = 500L
    }
}
