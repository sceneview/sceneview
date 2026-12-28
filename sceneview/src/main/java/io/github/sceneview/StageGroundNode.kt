package io.github.sceneview

import android.graphics.Bitmap
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Size
import io.github.sceneview.node.PlaneNode
import io.github.sceneview.texture.ImageTexture

/**
 * One quad per object. The ellipse is shared by the stage. A silhouette is uploaded once,
 * even when the object moves through a fade. Only the two weights change on those frames.
 */
internal class StageGroundNode(
    private val loader: MaterialLoader,
    material: Material,
    private val pool: Texture,
    private val instance: MaterialInstance = loader.createInstance(material),
) : PlaneNode(
    engine = loader.engine,
    size = Size(1f, 0f, 1f),
    materialInstance = instance,
    builderApply = {
        castShadows(false)
        receiveShadows(false)
    },
) {
    // At the start of a fade the old ellipse covers only part of the new, padded quad.
    // Clamp outside it to its transparent border.
    private val sampler = TextureSampler(
        TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR, TextureSampler.MagFilter.LINEAR,
        TextureSampler.WrapMode.CLAMP_TO_EDGE,
    )
    private var picture = pool
    private var previous = pool
    private var weight = 0f
    private var previousWeight = 0f

    init {
        instance.setParameter("picture", pool, sampler)
        instance.setParameter("previous", pool, sampler)
        instance.setParameter("previousScale", 1f, 1f)
        instance.setParameter("weights", 0f, 0f)
    }

    fun blend(current: Float, old: Float = 0f) {
        if (weight == current && previousWeight == old) return
        weight = current
        previousWeight = old
        instance.setParameter("weights", current, old)
    }

    fun startFade(bitmap: Bitmap, scaleX: Float, scaleZ: Float) {
        val next = ImageTexture.Builder().bitmap(bitmap).build(engine)
        previous = picture
        picture = next
        instance.setParameter("previous", previous, sampler)
        instance.setParameter("previousScale", scaleX, scaleZ)
        instance.setParameter("picture", picture, sampler)
    }

    fun finishFade() {
        if (previous === pool) return
        instance.setParameter("previous", pool, sampler)
        EngineDestroyQueue.of(engine).enqueueTexture(previous)
        previous = pool
    }

    fun useEllipse() {
        finishFade()
        if (picture === pool) return
        instance.setParameter("picture", pool, sampler)
        EngineDestroyQueue.of(engine).enqueueTexture(picture)
        picture = pool
    }

    override fun destroy() {
        if (isDestroyed) return
        super.destroy()
        loader.destroyMaterialInstance(instance)
        if (previous !== pool) EngineDestroyQueue.of(engine).enqueueTexture(previous)
        if (picture !== pool) EngineDestroyQueue.of(engine).enqueueTexture(picture)
    }
}
