package io.github.sceneview.node

import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.Material
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Size

/** Ground surface that displays only received shadows. */
internal class ShadowReceiverPlaneNode private constructor(
    engine: Engine,
    private val materialLoader: MaterialLoader,
    size: Size,
    private val material: Material
) : PlaneNode(
    engine = engine,
    size = Size(size.x, 0f, size.z),
    materialInstance = material.defaultInstance,
    builderApply = {
        castShadows(false)
        receiveShadows(true)
        culling(false)
    }
) {
    constructor(engine: Engine, materialLoader: MaterialLoader, size: Size) :
        this(engine, materialLoader, size, materialLoader.createMaterial("materials/shadow_receiver.filamat"))

    var shadowIntensity = Float.NaN
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            if (field == clamped) return
            field = clamped
            material.defaultInstance.setParameter("shadowIntensity", field)
            requestRender()
        }

    init {
        isTouchable = false
        axisAlignedBoundingBox = Box(0f, 0.5f, 0f, size.x / 2f, 1f, size.z / 2f)
        shadowIntensity = 0.6f
    }

    override fun destroy() {
        if (isDestroyed) return
        super.destroy()
        materialLoader.destroyMaterial(material)
    }
}
