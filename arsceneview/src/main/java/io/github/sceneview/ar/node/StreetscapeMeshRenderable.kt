package io.github.sceneview.ar.node

import android.util.Log
import com.google.android.filament.Engine
import com.google.android.filament.IndexBuffer
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.RenderableManager.PrimitiveType
import com.google.android.filament.VertexBuffer
import com.google.android.filament.VertexBuffer.AttributeType
import com.google.android.filament.VertexBuffer.VertexAttribute
import io.github.sceneview.ar.ArMeshUpload
import io.github.sceneview.ar.ArMeshUploads
import io.github.sceneview.ar.copyForMeshUpload
import io.github.sceneview.isValid
import io.github.sceneview.node.MeshNode
import io.github.sceneview.node.Node
import io.github.sceneview.safeDestroyIndexBuffer
import io.github.sceneview.safeDestroyVertexBuffer
import java.nio.FloatBuffer
import java.nio.IntBuffer

/**
 * Owns the renderable [MeshNode] of a [StreetscapeGeometryNode] and keeps it in step with the
 * ARCore mesh.
 *
 * Split out of the node so the build / rebuild / drop logic runs on real Filament in an
 * instrumented test without an ARCore session: `StreetscapeGeometry` cannot be constructed
 * outside a live Geospatial session.
 *
 * @param parent the node the [meshNode] is attached to.
 */
internal class StreetscapeMeshRenderable(
    private val engine: Engine,
    private val parent: Node,
    private val materialInstance: MaterialInstance?,
    private val builder: RenderableManager.Builder.() -> Unit,
) {
    /** The current renderable, or `null` while the mesh is empty. */
    var meshNode: MeshNode? = null
        private set

    // Retry a failed build only when ARCore reports different counts.
    private var attemptedVertexCount = -1
    private var attemptedIndexCount = -1
    private var buildFailed = false

    private data class Mesh(
        val vertexCount: Int,
        val indexCount: Int,
        val positions: FloatBuffer?,
        val indices: IntBuffer?,
    )

    private val meshUploads = ArMeshUploads<Mesh>(
        label = "StreetscapeGeometryNode",
        maxStreams = 4,
        targetAlive = { !parent.isDestroyed && engine.isValid },
        onDeferredUpload = { parent.requestRender() },
        upload = ::rebuild,
    )

    fun discardPending() = meshUploads.discardPending()

    /**
     * Builds the renderable on the first call, then rebuilds it when the vertex or index count
     * changed, or drops it when the mesh became empty. The previous [meshNode] is destroyed.
     *
     * The buffers are read if the counts changed or a rebuild is already waiting.
     *
     * @return `true` when the counts changed immediately. A rebuild may wait for Filament.
     */
    fun sync(
        vertexCount: Int,
        indexCount: Int,
        vertexList: () -> FloatBuffer,
        indexList: () -> IntBuffer,
    ): Boolean {
        if (parent.isDestroyed) return false
        val sameCounts = vertexCount == attemptedVertexCount && indexCount == attemptedIndexCount
        // The latest mesh can return to the displayed counts with different vertices.
        // Preserve that state when replacing a pending rebuild.
        if (sameCounts && !meshUploads.hasPending) return false
        val renderable = isStreetscapeMeshRenderable(vertexCount, indexCount)
        meshUploads.submit(
            Mesh(
                vertexCount, indexCount,
                positions = if (renderable) vertexList().copyForMeshUpload() else null,
                indices = if (renderable) indexList().copyForMeshUpload() else null,
            )
        )
        return !sameCounts && !buildFailed &&
            attemptedVertexCount == vertexCount && attemptedIndexCount == indexCount
    }

    private fun rebuild(mesh: Mesh, upload: ArMeshUpload) {
        attemptedVertexCount = mesh.vertexCount
        attemptedIndexCount = mesh.indexCount
        val replacement = try {
            build(mesh, upload)
        } catch (failure: Exception) {
            if (!buildFailed) Log.e("SceneView", "StreetscapeGeometryNode mesh build failed", failure)
            buildFailed = true
            return
        }
        buildFailed = false
        meshNode?.destroy()
        meshNode = replacement
    }

    /**
     * Builds the renderable, or returns `null` when the mesh is empty.
     *
     * The bounding box is mandatory: without one Filament aborts in
     * `RenderableManager.Builder.build` ("AABB can't be empty") because the renderable receives
     * shadows by default.
     */
    private fun build(mesh: Mesh, upload: ArMeshUpload): MeshNode? {
        val (vertexCount, indexCount) = mesh
        val positions = mesh.positions ?: return null
        val indices = checkNotNull(mesh.indices)
        val boundingBox = computeStreetscapeAabb(positions, vertexCount) ?: return null
        val tangents = computeStreetscapeTangents(positions, indices, vertexCount)
        val uvs = zeroStreetscapeUvs(vertexCount)
        // ARCore ships positions only. The lit color materials also need tangents and UVs
        // (#3215), so derive tangent frames from the mesh and use zero UVs.
        val vertexBuffer = VertexBuffer.Builder()
            .bufferCount(BUFFER_COUNT)
            .attribute(VertexAttribute.POSITION, BUFFER_INDEX_POSITION, AttributeType.FLOAT3)
            // Tangent frame quaternion (x, y, z, w) is Filament's per-vertex normal input.
            .attribute(
                VertexAttribute.TANGENTS,
                BUFFER_INDEX_TANGENT,
                AttributeType.FLOAT4,
                0,
                STREETSCAPE_TANGENT_STRIDE
            )
            .attribute(
                VertexAttribute.UV0,
                BUFFER_INDEX_UV,
                AttributeType.FLOAT2,
                0,
                STREETSCAPE_UV_STRIDE
            )
            .vertexCount(vertexCount)
            .build(engine)
        var indexBuffer: IndexBuffer? = null
        try {
            val builtIndices = IndexBuffer.Builder()
                .bufferType(IndexBuffer.Builder.IndexType.UINT)
                .indexCount(indexCount)
                .build(engine)
            indexBuffer = builtIndices
            upload.vertices(engine, vertexBuffer, BUFFER_INDEX_POSITION, positions)
            upload.vertices(engine, vertexBuffer, BUFFER_INDEX_TANGENT, tangents)
            upload.vertices(engine, vertexBuffer, BUFFER_INDEX_UV, uvs)
            upload.indices(engine, builtIndices, indices)
            return MeshNode(
                engine = engine,
                primitiveType = PrimitiveType.TRIANGLES,
                vertexBuffer = vertexBuffer,
                indexBuffer = builtIndices,
                boundingBox = boundingBox,
                materialInstance = materialInstance,
                destroyBuffersOnDispose = true,
                builder = builder
            ).apply { parent = this@StreetscapeMeshRenderable.parent }
        } catch (failure: Throwable) {
            engine.safeDestroyVertexBuffer(vertexBuffer)
            indexBuffer?.let { engine.safeDestroyIndexBuffer(it) }
            throw failure
        }
    }
}

// Vertex buffer slots of a Streetscape mesh. File-private: a `const val` in a
// `private companion object` still compiles to a public static field on the class and
// trips apiCheck.
private const val BUFFER_INDEX_POSITION = 0
private const val BUFFER_INDEX_TANGENT = 1
private const val BUFFER_INDEX_UV = 2
private const val BUFFER_COUNT = 3
