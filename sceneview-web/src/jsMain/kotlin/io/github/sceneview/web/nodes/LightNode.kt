package io.github.sceneview.web.nodes

import io.github.sceneview.web.bindings.Engine
import io.github.sceneview.web.bindings.Entity
import io.github.sceneview.web.bindings.LightManager
import io.github.sceneview.web.bindings.float3
import io.github.sceneview.web.bindings.newEntity

/**
 * A [Node] that moves a Filament light, as Android's `LightNode`. Create it with
 * `SceneView.addLightNode(config)`.
 *
 * [destroy] removes the light from the scene and releases it before freeing the pivot.
 */
class LightNode internal constructor(
    backend: NodeBackend,
    val type: LightType,
) : Node(backend) {

    /** See [Node]'s secondary constructor. */
    constructor(engine: Engine, type: LightType, entity: Entity = newEntity()) :
        this(FilamentNodeBackend(engine, entity), type)

    private var lightManager: LightManager? = null
    private var lightEntity: Entity? = null
    internal var onReleaseLight: (() -> Unit)? = null

    override fun destroy() {
        if (isDestroyed) return
        lightManager = null
        lightEntity = null
        onReleaseLight?.invoke()
        onReleaseLight = null
        super.destroy()
    }

    /** Connects the node to the light that `SceneView.addLightNode` built from [config]. */
    internal fun bind(manager: LightManager, entity: Entity, config: LightConfig) {
        intensity = config.intensity
        lightManager = manager
        lightEntity = entity
    }

    /** Luminous intensity. Directional: lux; point/spot: lumens. */
    var intensity: Double = 10_000.0
        set(value) {
            field = value
            updateLight { setIntensity(it, value) }
        }

    /** Linear RGB colour (each channel typically `0.0..1.0`). */
    fun color(r: Double, g: Double, b: Double) = updateLight { setColor(it, float3(r, g, b)) }

    /** Direction the light points, for `DIRECTIONAL` / `SPOT` lights. */
    fun direction(x: Double, y: Double, z: Double) = updateLight { setDirection(it, float3(x, y, z)) }

    /** Light position, for `POINT` / `SPOT` lights. */
    fun position(x: Double, y: Double, z: Double) = updateLight { setPosition(it, float3(x, y, z)) }

    private inline fun updateLight(change: LightManager.(instance: dynamic) -> Unit) {
        val manager = lightManager
        if (isDestroyed || manager == null) return
        // Never cached: Filament moves its instances when other entities come and go.
        manager.change(manager.getInstance(lightEntity!!))
        onInvalidate?.invoke()
    }
}
