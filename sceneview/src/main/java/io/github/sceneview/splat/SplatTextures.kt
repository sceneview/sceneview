package io.github.sceneview.splat

import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Texture
import io.github.sceneview.EngineDestroyQueue
import io.github.sceneview.loaders.setSplatTextures
import java.nio.Buffer
import java.nio.IntBuffer

/**
 * The textures of one [SplatLevel]: its splats, and the order they are drawn in.
 *
 * None is written while a frame that reads it may still be on the GPU. A driver has to keep such a
 * frame as it was, and some do it by waiting for the GPU, with the next frames waiting behind. So a
 * new level comes with textures of its own, and a new order goes to the texture out of the last
 * frames ([OrderSlots]). The cost is 8 bytes per splat, for the two orders that are not on screen.
 *
 * Main thread only.
 *
 * @param width Of the textures, in texels: the `texWidth` of `splat.mat`.
 * @param rows Their height: the rows that the splats of the level take, and no more.
 */
internal class SplatTextures(private val engine: Engine, private val width: Int, val rows: Int) {
    val positionScale = texture(Texture.InternalFormat.RGBA16F)
    val colorOpacity = texture(Texture.InternalFormat.RGBA16F)
    val rotationScale = texture(Texture.InternalFormat.RGBA32UI)
    private val orders = List(OrderSlots.COUNT) { texture(Texture.InternalFormat.R32UI) }
    private val slots = OrderSlots()

    /** The order that the next frame draws. */
    val order: Texture get() = orders[slots.current]

    fun bindTo(materials: List<MaterialInstance>) = materials.forEach {
        it.setSplatTextures(
            "splatPositionScale" to positionScale,
            "splatColorOpacity" to colorOpacity,
            "splatRotationScale" to rotationScale,
            "splatOrder" to order,
        )
    }

    /** Once, before a frame draws them. */
    fun write(texels: SplatTexels) {
        // FLOAT32 pixel data into an RGBA16F texture: the backend converts on upload (GL ES 3
        // accepts GL_FLOAT for RGBA16F), which keeps the packing pure-JVM testable and skips a
        // manual half-float conversion.
        positionScale.write(rows, texels.positionScale, Texture.Format.RGBA, Texture.Type.FLOAT)
        colorOpacity.write(rows, texels.colorOpacity, Texture.Format.RGBA, Texture.Type.FLOAT)
        rotationScale.write(rows, texels.rotationScale, Texture.Format.RGBA_INTEGER, Texture.Type.UINT)
    }

    /**
     * Makes [texels] the order that [materials] draw from the next frame on.
     *
     * @param submitted How many frames the GPU was given so far.
     * @param handler Where [onReleased] runs, once the backend has read the buffer.
     */
    fun writeOrder(
        texels: IntBuffer, submitted: Long, materials: List<MaterialInstance>, handler: Any, onReleased: () -> Unit,
    ) {
        val before = order
        if (SplatQa.envoi in RING) slots.advance(submitted)
        SplatQa.upload(engine, "ordre", texels.capacity() / width) {
            order.write(
                texels.capacity() / width, texels, Texture.Format.R_INTEGER, Texture.Type.UINT, handler, onReleased
            )
        }
        if (order !== before) materials.forEach { it.setSplatTextures("splatOrder" to order) }
    }

    /** Lets them go a few frames after the last one that draws them. */
    fun destroy() {
        val queue = EngineDestroyQueue.of(engine)
        (orders + positionScale + colorOpacity + rotationScale).forEach(queue::enqueueTexture)
    }

    private companion object {
        val RING = setOf(SplatQa.Envoi.ANNEAU, SplatQa.Envoi.SANS_ENVOI, SplatQa.Envoi.SANS_TRI)
        val PARTIAL = setOf(SplatQa.Envoi.PARTIEL, SplatQa.Envoi.PARTIEL_LIBRE)
    }

    private fun texture(format: Texture.InternalFormat): Texture = Texture.Builder()
        .width(width)
        .height(if (SplatQa.envoi in PARTIAL) width else rows)
        .levels(1)
        .sampler(Texture.Sampler.SAMPLER_2D)
        .format(format)
        .build(engine)

    private fun Texture.write(
        rows: Int,
        texels: Buffer,
        format: Texture.Format,
        type: Texture.Type,
        handler: Any? = null,
        onReleased: (() -> Unit)? = null,
    ) {
        val descriptor = Texture.PixelBufferDescriptor(texels, format, type)
        if (onReleased != null) descriptor.setCallback(handler, Runnable { onReleased() })
        setImage(engine, 0, 0, 0, width, rows, descriptor)
    }
}

/**
 * Which of [COUNT] textures takes the next order of draw: the one on screen as long as no frame drew
 * it, else the one drawn longest ago. Filament begins a frame once the GPU is done with the one two
 * before it, so no more than two textures are read at a time, and the third is free.
 */
internal class OrderSlots {
    var current = 0
        private set
    private var writtenAt = 0L

    /** Moves [current] to the slot to write now that the GPU was given [submitted] frames. */
    fun advance(submitted: Long) {
        if (submitted != writtenAt) current = (current + 1) % COUNT
        writtenAt = submitted
    }

    companion object {
        const val COUNT = 3
    }
}
