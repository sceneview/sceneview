package io.github.sceneview.demo.demos.internal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.IndexBuffer
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.VertexBuffer
import io.github.sceneview.SceneScope
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.node.MeshNode as MeshNodeImpl
import io.github.sceneview.safeDestroyIndexBuffer
import io.github.sceneview.safeDestroyVertexBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Cosmos geometry/materials reused without changing its renderer or compiling new materials. */
internal class MeshyGlow(val meshes: List<MeshyGpuMesh>, val materials: List<MaterialInstance>) {
    val stars get() = meshes[0]
    val galaxy get() = meshes[1]
    val warp get() = meshes[2]
    val chest get() = meshes[3]
    val core get() = meshes[4]
    val headlights get() = meshes[5]
    val ring get() = meshes[6]
    val skyMaterial get() = materials[0]
    val glowMaterial get() = materials[1]
    val warpMaterial get() = materials[2]
    val ringMaterial get() = materials[3]

    fun update(time: Float, streaks: Float, ringFade: Float) {
        skyMaterial.setParameter("time", time)
        warpMaterial.setParameter("time", time)
        warpMaterial.setParameter("intensity", streaks)
        ringMaterial.setParameter("intensity", ringFade)
    }
}

@Composable
internal fun rememberMeshyGlow(engine: Engine, loader: MaterialLoader, onFailure: () -> Unit): MeshyGlow? {
    val glow by produceState<MeshyGlow?>(null, engine, loader) {
        val ownedMeshes = mutableListOf<MeshyGpuMesh>()
        try {
            val sprite = loader.loadMaterial("materials/cosmos_sprite.filamat")
                ?: error("Cosmos sprite material unavailable")
            val ribbon = loader.loadMaterial("materials/cosmos_ribbon.filamat")
                ?: error("Cosmos ribbon material unavailable")
            val staged = withContext(Dispatchers.Default) {
                listOf(
                    CosmosMeshes.starField(count = 900), CosmosMeshes.galaxyLayer(0),
                    CosmosVoyage.warpStreaks(),
                    SpriteBuilder(3).apply {
                        for (x in floatArrayOf(-0.025f, 0f, 0.025f))
                            add(x, 0.13f, 0.052f, 2f, 5f, 6f, 0.008f, 0f)
                    }.build(),
                    SpriteBuilder(1).apply { add(0f, 0.16f, 0f, 3f, 5f, 7f, 0.022f, 0f) }.build(),
                    SpriteBuilder(2).apply {
                        for (x in floatArrayOf(-0.22f, 0.22f))
                            add(x, 0.18f, 0.50f, 5f, 4f, 2f, 0.025f, 0f)
                    }.build(),
                    landingRing(),
                ).map { MeshyStagedMesh(it) }
            }
            // All Filament calls resume on main, as in CosmosDemo.
            staged.forEach { ownedMeshes += it.upload(engine) }
            fun spriteInstance(intensity: Float) = loader.createInstance(sprite).apply {
                // Same additive package as Cosmos; neither invisible skirts nor glows occlude PBR.
                setDepthWrite(false)
                setParameter("time", 0f); setParameter("intensity", intensity)
                setParameter("sizeScale", 1f); setParameter("twinkle", 0f); setParameter("minPixels", 1f)
            }
            val warp = loader.createInstance(ribbon).apply {
                setDepthWrite(false)
                setParameter("time", 0f); setParameter("intensity", 0f)
                setParameter("widthScale", 1f); setParameter("minPixels", 1.1f)
                setParameter("head", 10f); setParameter("headGlow", 0f)
                setParameter("base", 0.25f); setParameter("dashAmp", 2.6f)
                setParameter("dashFreq", (2.0 * PI * 0.18).toFloat()); setParameter("dashSpeed", 22f)
                setParameter("fade", 1f); setParameter("tailTaper", 0f)
            }
            value = MeshyGlow(ownedMeshes, listOf(spriteInstance(0.10f), spriteInstance(1f), warp, spriteInstance(0f)))
        } catch (cancelled: CancellationException) {
            ownedMeshes.forEach { it.destroy(engine) }
            throw cancelled
        } catch (_: Exception) {
            ownedMeshes.forEach { it.destroy(engine) }
            onFailure()
        }
    }
    DisposableEffect(engine, glow) {
        val owned = glow
        onDispose { owned?.meshes?.forEach { it.destroy(engine) } }
        // MaterialLoader owns its materials and instances, and outlives these meshes.
    }
    return glow
}

/** Dots lie on the floor; their additive Gaussian skirts make a soft cyan/gold ring. */
private fun landingRing(): GlowMesh = SpriteBuilder(100).apply {
    repeat(100) { i ->
        val angle = i * 2f * PI.toFloat() / 100f
        val warm = i % 4 == 0
        add(0.12f * cos(angle), 0.003f, 0.12f * sin(angle),
            if (warm) 5f else 1f, 4f, if (warm) 1.5f else 6f, 0.008f, 0f)
    }
}.build()

@Composable
internal fun SceneScope.MeshyGlowNode(mesh: MeshyGpuMesh, material: MaterialInstance,
                                    apply: MeshNodeImpl.() -> Unit = {}) {
    MeshNode(
        primitiveType = RenderableManager.PrimitiveType.TRIANGLES,
        vertexBuffer = mesh.vertices, indexBuffer = mesh.indices,
        boundingBox = mesh.bounds, materialInstance = material,
        apply = { isShadowCaster = false; isShadowReceiver = false; apply() },
    )
}

internal class MeshyGpuMesh(val vertices: VertexBuffer, val indices: IndexBuffer, val bounds: Box) {
    fun destroy(engine: Engine) {
        engine.safeDestroyVertexBuffer(vertices)
        engine.safeDestroyIndexBuffer(indices)
    }
}

/** Direct staging buffers are prepared off main; upload is the same layout as CosmosDemo. */
private class MeshyStagedMesh(val mesh: GlowMesh) {
    private val vertices = ByteBuffer.allocateDirect(mesh.vertices.size * 4).order(ByteOrder.nativeOrder())
        .apply { asFloatBuffer().put(mesh.vertices) }
    private val indices = ByteBuffer.allocateDirect(mesh.indices.size * 4).order(ByteOrder.nativeOrder())
        .apply { asIntBuffer().put(mesh.indices) }

    fun upload(engine: Engine): MeshyGpuMesh {
        val stride = mesh.stride * 4
        val builder = VertexBuffer.Builder().bufferCount(1).vertexCount(mesh.vertexCount)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, stride)
            .attribute(VertexBuffer.VertexAttribute.COLOR, 0, VertexBuffer.AttributeType.FLOAT4, 12, stride)
            .attribute(VertexBuffer.VertexAttribute.CUSTOM0, 0, VertexBuffer.AttributeType.FLOAT4, 28, stride)
        if (mesh.stride == RIBBON_STRIDE)
            builder.attribute(VertexBuffer.VertexAttribute.CUSTOM1, 0, VertexBuffer.AttributeType.FLOAT4, 44, stride)
        val vb = builder.build(engine).apply { setBufferAt(engine, 0, vertices) }
        val ib = IndexBuffer.Builder().indexCount(mesh.indices.size).bufferType(IndexBuffer.Builder.IndexType.UINT)
            .build(engine).apply { setBuffer(engine, indices) }
        val a = mesh.boundsMin
        val b = mesh.boundsMax
        return MeshyGpuMesh(vb, ib, Box((a[0] + b[0]) / 2f, (a[1] + b[1]) / 2f, (a[2] + b[2]) / 2f,
            (b[0] - a[0]) / 2f, (b[1] - a[1]) / 2f, (b[2] - a[2]) / 2f))
    }
}
