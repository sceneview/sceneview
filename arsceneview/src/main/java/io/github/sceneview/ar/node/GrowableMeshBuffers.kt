package io.github.sceneview.ar.node

import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.IndexBuffer
import com.google.android.filament.RenderableManager.PrimitiveType
import com.google.android.filament.VertexBuffer
import com.google.android.filament.VertexBuffer.AttributeType
import com.google.android.filament.VertexBuffer.VertexAttribute
import io.github.sceneview.ar.ArMeshUpload
import io.github.sceneview.node.MeshNode
import io.github.sceneview.safeDestroyIndexBuffer
import io.github.sceneview.safeDestroyVertexBuffer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.IntBuffer

/**
 * The position and index buffers of a [node] whose mesh changes size at run time.
 *
 * Filament buffers have a fixed size, so a bigger mesh needs new ones. They are bound before the
 * old ones are destroyed: the renderable must never point at a freed buffer. Main thread only.
 */
internal class GrowableMeshBuffers(
    private val node: MeshNode,
    private val primitiveType: PrimitiveType,
) {
    var vertexBuffer: VertexBuffer = node.vertexBuffer
        private set
    var indexBuffer: IndexBuffer = node.indexBuffer
        private set

    /** Draws [positions], `xyz` per vertex, with the [indexCount] indices [putIndices] writes. */
    fun upload(
        positions: FloatArray,
        indexCount: Int,
        upload: ArMeshUpload,
        putIndices: (IntBuffer) -> Unit,
    ) {
        val engine = node.engine
        val vertexCount = positions.size / 3
        val newVertexBuffer = if (vertexCount > vertexBuffer.vertexCount) {
            createPositionBuffer(engine, nextPowerOfTwo(vertexCount))
        } else {
            null
        }
        var newIndexBuffer: IndexBuffer? = null
        try {
            if (indexCount > indexBuffer.indexCount) {
                newIndexBuffer = createIndexBuffer(engine, nextPowerOfTwo(indexCount))
            }
            val vertices = newVertexBuffer ?: vertexBuffer
            val indices = newIndexBuffer ?: indexBuffer
            // Never reuse these: Filament copies them later, on its own thread.
            if (vertexCount > 0) {
                val data = ByteBuffer.allocateDirect(positions.size * Float.SIZE_BYTES)
                    .order(ByteOrder.nativeOrder())
                data.asFloatBuffer().put(positions)
                upload.vertices(engine, vertices, 0, data)
            }
            if (indexCount > 0) {
                val data = ByteBuffer.allocateDirect(indexCount * Int.SIZE_BYTES)
                    .order(ByteOrder.nativeOrder())
                putIndices(data.asIntBuffer())
                upload.indices(engine, indices, data)
            }
            node.renderableManager.setGeometryAt(
                node.renderableInstance, 0, primitiveType, vertices, indices, 0, indexCount
            )
        } catch (failure: Throwable) {
            // The renderable still holds the old buffers. Nothing else owns the new ones.
            newVertexBuffer?.let { engine.safeDestroyVertexBuffer(it) }
            newIndexBuffer?.let { engine.safeDestroyIndexBuffer(it) }
            throw failure
        }
        newVertexBuffer?.let {
            val old = vertexBuffer
            vertexBuffer = it
            engine.safeDestroyVertexBuffer(old)
        }
        newIndexBuffer?.let {
            val old = indexBuffer
            indexBuffer = it
            engine.safeDestroyIndexBuffer(old)
        }
        node.renderableManager.setAxisAlignedBoundingBox(
            node.renderableInstance, computeAabb(positions)
        )
    }

    /** Call after the node's renderable is destroyed. */
    fun destroy() {
        node.engine.safeDestroyVertexBuffer(vertexBuffer)
        node.engine.safeDestroyIndexBuffer(indexBuffer)
    }
}

internal fun createPositionBuffer(engine: Engine, vertexCount: Int): VertexBuffer =
    VertexBuffer.Builder()
        .bufferCount(1)
        .vertexCount(vertexCount)
        .attribute(VertexAttribute.POSITION, 0, AttributeType.FLOAT3)
        .build(engine)

internal fun createIndexBuffer(engine: Engine, indexCount: Int): IndexBuffer =
    IndexBuffer.Builder()
        .bufferType(IndexBuffer.Builder.IndexType.UINT)
        .indexCount(indexCount)
        .build(engine)

/** A capacity that leaves room to grow, so that a slightly bigger mesh needs no new buffer. */
internal fun nextPowerOfTwo(value: Int): Int =
    if (value <= 1) 1 else Integer.highestOneBit(value - 1) shl 1

/**
 * Bounds of a flat `xyz` array: a tiny box at the origin when it holds no vertex, never empty.
 *
 * Unlike [computeStreetscapeAabb], a vertex with one non-finite coordinate still counts for its others.
 */
internal fun computeAabb(positions: FloatArray): Box {
    val minHalf = STREETSCAPE_MIN_AABB_HALF_EXTENT_M
    if (positions.isEmpty()) return Box(0f, 0f, 0f, minHalf, minHalf, minHalf)
    var minX = Float.POSITIVE_INFINITY
    var minY = Float.POSITIVE_INFINITY
    var minZ = Float.POSITIVE_INFINITY
    var maxX = Float.NEGATIVE_INFINITY
    var maxY = Float.NEGATIVE_INFINITY
    var maxZ = Float.NEGATIVE_INFINITY
    var i = 0
    while (i < positions.size) {
        val x = positions[i]
        val y = positions[i + 1]
        val z = positions[i + 2]
        if (x < minX) minX = x
        if (y < minY) minY = y
        if (z < minZ) minZ = z
        if (x > maxX) maxX = x
        if (y > maxY) maxY = y
        if (z > maxZ) maxZ = z
        i += 3
    }
    return Box(
        (minX + maxX) * 0.5f,
        (minY + maxY) * 0.5f,
        (minZ + maxZ) * 0.5f,
        ((maxX - minX) * 0.5f).coerceAtLeast(minHalf),
        ((maxY - minY) * 0.5f).coerceAtLeast(minHalf),
        ((maxZ - minZ) * 0.5f).coerceAtLeast(minHalf),
    )
}
