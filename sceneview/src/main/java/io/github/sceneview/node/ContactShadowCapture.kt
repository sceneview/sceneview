package io.github.sceneview.node

import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.Material
import com.google.android.filament.RenderTarget
import com.google.android.filament.Renderer
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.Viewport
import dev.romainguy.kotlin.math.Float4
import dev.romainguy.kotlin.math.Mat4
import dev.romainguy.kotlin.math.length
import io.github.sceneview.EngineDestroyQueue
import io.github.sceneview.createCamera
import io.github.sceneview.destroyRendererWhenBackendIdle
import io.github.sceneview.isValid
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.material.materialOrNull
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.model.renderableEntities
import io.github.sceneview.safeDestroyCamera
import io.github.sceneview.safeRecycleEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.ByteBuffer
import kotlin.coroutines.resume

/** One isolated, bottom-up orthographic capture. All Filament work runs on the main thread. */
internal object ContactShadowCapture {
    const val MATERIAL = "materials/contact_shadow_map.filamat"
    private const val SIZE = ContactShadowHeightMap.CAPTURE_SIZE

    /**
     * The first capture may still wait for the backend to compile the model's shaders, several
     * seconds on a cold cache where [compileShaders] cannot do it in parallel. The rounded
     * rectangle is on screen meanwhile, and leaving the scene cancels the wait: this only bounds
     * an answer that never comes.
     */
    private const val BACKEND_TIMEOUT_MS = 20_000L

    /** The rounded rectangle stays: say why, so a missing footprint can be explained from a log. */
    fun unavailable(reason: String): Nothing? {
        Log.d("ContactShadowNode", "No model footprint: $reason")
        return null
    }

    /**
     * Has the driver compile, beside the frames, the shaders [capture] is about to draw with. The
     * capture lights nothing, and no visible frame uses that variant: compiled on first use, it
     * would hold the camera feed for as long as it takes. A driver without parallel compilation
     * answers at once.
     */
    suspend fun compileShaders(model: ModelNode, decoder: Material) {
        val engine = model.engine
        val renderables = engine.renderableManager
        val materials = model.modelInstance.renderableEntities.flatMap { entity ->
            val instance = renderables.getInstance(entity)
            if (instance == 0) return@flatMap emptyList()
            (0 until renderables.getPrimitiveCount(instance)).mapNotNull {
                renderables.getMaterialInstanceAt(instance, it).materialOrNull
            }
        }.distinctBy { it.nativeObject }
        withTimeoutOrNull(BACKEND_TIMEOUT_MS) {
            awaitCallback(engine) { handler, callback ->
                materials.forEach { it.compile(Material.CompilerPriorityQueue.LOW, UNLIT, null, null) }
                // Same queue, last in: it answers once the others are compiled too.
                decoder.compile(Material.CompilerPriorityQueue.LOW, UNLIT, handler, callback)
            }
        }
    }

    /** Queues [submit]'s work, then suspends until the backend calls back, on the main thread. */
    suspend fun awaitCallback(engine: Engine, submit: (Handler, Runnable) -> Unit): Unit =
        suspendCancellableCoroutine { continuation ->
            submit(Handler(Looper.getMainLooper()), Runnable {
                if (continuation.isActive) continuation.resume(Unit)
            })
            engine.flush()
        }

    /** No light, no shadow, no fog, no skinning: the only variant the capture draws. */
    private const val UNLIT = 0

    /** [decoder] is [MATERIAL], owned by the caller. */
    suspend fun capture(model: ModelNode, loader: MaterialLoader, decoder: Material): ContactShadowHeightMap? {
        val engine = model.engine
        if (!engine.isValid || model.isDestroyed || model.isModelDestroyed ||
            engine.activeFeatureLevel == Engine.FeatureLevel.FEATURE_LEVEL_0 ||
            !Texture.isTextureFormatSupported(engine, Texture.InternalFormat.DEPTH16)) {
            return unavailable("the engine or the model cannot be captured")
        }
        if (model.animationCount > 0 || model.skinCount > 0) return unavailable("the model is animated or skinned")
        val parent = model.parent ?: return unavailable("the model has no parent")
        val frame = parent.worldTransform
        val scale = length(frame.y.xyz)
        if (!scale.isFinite() || scale < 0.001f) return unavailable("scale $scale")
        // Where `centerOrigin` moved the model inside its node: `position` places the node's origin.
        val boxCenter = model.originShift?.let { model.center + it } ?: model.center
        val corners = buildList {
            for (x in listOf(-1f, 1f)) for (y in listOf(-1f, 1f)) for (z in listOf(-1f, 1f)) {
                val corner = boxCenter + Position(x * model.halfExtent.x, y * model.halfExtent.y, z * model.halfExtent.z)
                add(model.quaternion * (corner * model.scale) + model.position)
            }
        }
        if (corners.any { !it.x.isFinite() || !it.y.isFinite() || !it.z.isFinite() }) {
            return unavailable("the model has no finite bounds")
        }
        val minX = corners.minOf { it.x }
        val maxX = corners.maxOf { it.x }
        val minZ = corners.minOf { it.z }
        val maxZ = corners.maxOf { it.z }
        return captureRegion(
            engine, model.modelInstance.renderableEntities, frame, scale, minX, maxX, minZ, maxZ,
            corners.minOf { it.y }, corners.maxOf { it.y }, loader, decoder, requireContact = true,
        )
    }

    /**
     * The lowest surfaces of [candidates] over the rectangle `minX..maxX` by `minZ..maxZ`, between
     * [groundY] and [topY], all in the units of [frame], whose uniform scale is [scale]. Without
     * [requireContact], a capture that holds a surface is kept even when none of it is near the
     * ground: a wire, a floating object.
     */
    suspend fun captureRegion(
        engine: Engine, candidates: List<Int>, frame: Mat4, scale: Float,
        minX: Float, maxX: Float, minZ: Float, maxZ: Float, groundY: Float, topY: Float,
        loader: MaterialLoader, decoder: Material, requireContact: Boolean,
    ): ContactShadowHeightMap? {
        val width = maxOf(maxX - minX, 0.02f)
        val depth = maxOf(maxZ - minZ, 0.02f)
        val eyeY = groundY - 0.02f
        val near = 0.01f
        val far = maxOf(near + 0.02f, topY - eyeY + 0.02f)
        if (!(width * scale).isFinite() || !(depth * scale).isFinite() || !(far * scale).isFinite()) {
            return unavailable("the model is too large")
        }
        val eye = (frame * Float4((minX + maxX) / 2f, eyeY, (minZ + maxZ) / 2f, 1f)).xyz
        val up = frame.z.xyz / scale
        val target = eye + frame.y.xyz / scale
        if (listOf(eye, up, target).any { !it.x.isFinite() || !it.y.isFinite() || !it.z.isFinite() }) {
            return unavailable("the model has no finite position")
        }
        val renderables = engine.renderableManager
        // Ordinary glTF BLEND primitives do not write depth. Keep opaque and masked
        // primitives even when the same renderable contains a transparent primitive.
        val entities = candidates.filter { entity ->
            val instance = renderables.getInstance(entity)
            if (instance == 0 || renderables.getLayerMask(instance) == 0) return@filter false
            if (renderables.getMorphTargetCount(instance) > 0) return unavailable("the model has morph targets")
            var hasContactGeometry = false
            var hasBlendedDepthWriter = false
            for (primitive in 0 until renderables.getPrimitiveCount(instance)) {
                val materialInstance = renderables.getMaterialInstanceAt(instance, primitive)
                val material = materialInstance.materialOrNull ?: return unavailable("a surface has no material")
                val solid = material.blendingMode == Material.BlendingMode.OPAQUE ||
                    material.blendingMode == Material.BlendingMode.MASKED
                if (solid && materialInstance.isDepthWriteEnabled) hasContactGeometry = true
                // Custom transparent depth writers cannot safely share the capture pass.
                if (!solid && materialInstance.isDepthWriteEnabled) hasBlendedDepthWriter = true
            }
            if (hasContactGeometry && hasBlendedDepthWriter) return unavailable("a transparent surface writes depth")
            hasContactGeometry
        }.toIntArray()
        if (entities.isEmpty()) return unavailable("no opaque surface")

        // The temporary scene borrows the model's renderables without altering their materials,
        // layers, transforms, lights or membership in the visible scene. Remove them before
        // suspending, so a model swap can immediately release its asset.
        val releases = ArrayDeque<() -> Unit>()
        val frontEnd = ArrayDeque<() -> Unit>()
        fun <T> own(value: T, release: (T) -> Unit): T = value.also { releases.addFirst { release(it) } }
        fun <T> ownFront(value: T, release: (T) -> Unit): T = value.also { frontEnd.addFirst { release(it) } }
        fun releaseFront() {
            while (frontEnd.isNotEmpty()) runCatching(frontEnd.removeFirst())
        }
        fun texture(format: Texture.InternalFormat, usage: Int) = own(
            Texture.Builder().width(SIZE).height(SIZE).levels(1).format(format).usage(usage).build(engine),
            engine::destroyTexture,
        )
        fun color() = texture(Texture.InternalFormat.RGBA8,
            Texture.Usage.COLOR_ATTACHMENT or Texture.Usage.SAMPLEABLE or Texture.Usage.BLIT_SRC)
        fun camera() = own(engine.createCamera()) {
            val entity = it.entity
            engine.safeDestroyCamera(it)
            engine.safeRecycleEntity(entity)
        }
        fun view(camera: Camera, scene: com.google.android.filament.Scene, target: RenderTarget) =
            own(engine.createView(), engine::destroyView).apply {
                this.camera = camera
                this.scene = scene
                renderTarget = target
                viewport = Viewport(0, 0, SIZE, SIZE)
                isPostProcessingEnabled = false
                isShadowingEnabled = false
                setScreenSpaceRefractionEnabled(false)
                setVisibleLayers(0xff, 0xff)
            }
        try {
            val renderer = own(engine.createRenderer(), engine::destroyRendererWhenBackendIdle)
            renderer.clearOptions = Renderer.ClearOptions().apply { clear = true; discard = true }
            val heightTexture = texture(Texture.InternalFormat.DEPTH16,
                Texture.Usage.DEPTH_ATTACHMENT or Texture.Usage.SAMPLEABLE)
            val heightTarget = own(RenderTarget.Builder()
                .texture(RenderTarget.AttachmentPoint.COLOR, color())
                .texture(RenderTarget.AttachmentPoint.DEPTH, heightTexture).build(engine), engine::destroyRenderTarget)
            val heightCamera = camera().apply {
                setProjection(Camera.Projection.ORTHO, -width * scale / 2.0, width * scale / 2.0,
                    -depth * scale / 2.0, depth * scale / 2.0, (near * scale).toDouble(), (far * scale).toDouble())
                lookAt(eye.x.toDouble(), eye.y.toDouble(), eye.z.toDouble(),
                    target.x.toDouble(), target.y.toDouble(), target.z.toDouble(),
                    up.x.toDouble(), up.y.toDouble(), up.z.toDouble())
            }
            val heightScene = own(engine.createScene(), engine::destroyScene)
            val heightView = view(heightCamera, heightScene, heightTarget)
            heightScene.addEntities(entities)
            try {
                renderer.renderStandaloneView(heightView)
            } finally {
                heightScene.removeEntities(entities)
            }

            val readTarget = own(RenderTarget.Builder()
                .texture(RenderTarget.AttachmentPoint.COLOR, color()).build(engine), engine::destroyRenderTarget)
            val readCamera = camera().apply {
                setProjection(Camera.Projection.ORTHO, -1.0, 1.0, -1.0, 1.0, 0.1, 2.0)
                lookAt(0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0)
            }
            val decodeInstance = ownFront(loader.createInstance(decoder), loader::destroyMaterialInstance).apply {
                setParameter("decodeDepth", true)
                setParameter("map", heightTexture, TextureSampler(TextureSampler.MagFilter.NEAREST))
            }
            val quad = ownFront(PlaneNode(engine, size = Size(2f, 2f, 0f), normal = Direction(z = 1f),
                materialInstance = decodeInstance, builderApply = { culling(false); castShadows(false); receiveShadows(false) }),
                PlaneNode::destroy)
            val readScene = own(engine.createScene(), engine::destroyScene)
            val readView = view(readCamera, readScene, readTarget)
            readScene.addEntity(quad.entity)
            try {
                renderer.renderStandaloneView(readView)
            } finally {
                readScene.remove(quad.entity)
            }
            releaseFront()
            val pixels = ByteBuffer.allocateDirect(SIZE * SIZE * 4)
            withTimeoutOrNull(BACKEND_TIMEOUT_MS) {
                awaitCallback(engine) { handler, callback ->
                    renderer.readPixels(readTarget, 0, 0, SIZE, SIZE, Texture.PixelBufferDescriptor(
                        pixels, Texture.Format.RGBA, Texture.Type.UBYTE, handler, callback))
                }
            } ?: return unavailable("the readback timed out")
            return withContext(Dispatchers.Default) {
                ContactShadowHeightMap.decode(
                    pixels, width, depth, eyeY + near - groundY, eyeY + far - groundY, requireContact,
                )
                    ?: unavailable("the capture holds no contact (${summary(pixels)})")
            }
        } finally {
            // GPU commands and the readback may still be in flight on cancellation. The engine's
            // teardown drains this queue even if the visible scene closes before another frame.
            releaseFront()
            EngineDestroyQueue.of(engine).enqueueAction {
                if (engine.isValid) releases.forEach { runCatching(it) }
            }
        }
    }

    /** Range of each byte read back: tells an empty depth pass from a readback that never landed. */
    private fun summary(pixels: ByteBuffer) = (0 until 4).joinToString { channel ->
        val values = (channel until pixels.capacity() step 4).map { pixels.get(it).toInt() and 255 }
        "${"RGBA"[channel]} ${values.min()}..${values.max()}"
    }
}
