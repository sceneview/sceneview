package io.github.sceneview.web

import dev.romainguy.kotlin.math.Float2
import dev.romainguy.kotlin.math.Float3
import io.github.sceneview.geometries.GeometryData
import io.github.sceneview.geometries.generateCube
import io.github.sceneview.geometries.generateCylinder
import io.github.sceneview.geometries.generatePlane
import io.github.sceneview.geometries.generateSphere
import io.github.sceneview.web.nodes.GeometryConfig
import io.github.sceneview.web.nodes.GeometryType
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Float32Array
import org.khronos.webgl.Uint16Array
import org.khronos.webgl.Uint8Array
import org.khronos.webgl.set

/**
 * Builds an in-memory GLB (glTF-Binary) from a [GeometryConfig] using the KMP core
 * geometry generators.
 *
 * The generated GLB is loaded through gltfio's UbershaderProvider pipeline,
 * which means geometry nodes get the same PBR material system as loaded models.
 *
 * This approach avoids the need for custom `.filamat` material files and reuses
 * the existing [SceneView.loadModel] infrastructure.
 */
internal object GeometryGLBBuilder {

    /**
     * Generate a GLB [ArrayBuffer] for the given geometry config.
     *
     * The GLB contains a single mesh node with:
     * - Position and normal vertex attributes
     * - A PBR material with the configured baseColorFactor
     * - A translation matching the configured position
     * - A scale matching the configured scale
     */
    fun buildGLB(config: GeometryConfig): ArrayBuffer {
        val geometryData = generateGeometryData(config)
        val vertices = geometryData.vertices
        val indices = geometryData.indices

        val vertexCount = vertices.size
        val indexCount = indices.size

        // Extract positions and normals into flat Float32Arrays
        val positions = Float32Array(vertexCount * 3)
        val normals = Float32Array(vertexCount * 3)

        // Track bounding box
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE

        for (i in vertices.indices) {
            val v = vertices[i]
            val px = v.position.x
            val py = v.position.y
            val pz = v.position.z

            positions[i * 3] = px
            positions[i * 3 + 1] = py
            positions[i * 3 + 2] = pz

            val n = v.normal ?: Float3(0f, 1f, 0f)
            normals[i * 3] = n.x
            normals[i * 3 + 1] = n.y
            normals[i * 3 + 2] = n.z

            if (px < minX) minX = px
            if (py < minY) minY = py
            if (pz < minZ) minZ = pz
            if (px > maxX) maxX = px
            if (py > maxY) maxY = py
            if (pz > maxZ) maxZ = pz
        }

        // Build index buffer
        val indexArray = Uint16Array(indexCount)
        for (i in indices.indices) {
            indexArray[i] = indices[i].toShort()
        }

        // Build the GLB from positions, normals, indices
        return buildGLBFromArrays(
            config = config,
            positions = positions,
            normals = normals,
            indices = indexArray,
            vertexCount = vertexCount,
            indexCount = indexCount,
            bboxMin = floatArrayOf(minX, minY, minZ),
            bboxMax = floatArrayOf(maxX, maxY, maxZ)
        )
    }

    private fun generateGeometryData(config: GeometryConfig): GeometryData {
        return when (config.geometryType) {
            GeometryType.CUBE -> generateCube(
                size = Float3(
                    config.sizeX.toFloat(),
                    config.sizeY.toFloat(),
                    config.sizeZ.toFloat()
                )
            )

            GeometryType.SPHERE -> generateSphere(
                radius = config.radius.toFloat()
            )

            GeometryType.CYLINDER -> generateCylinder(
                radius = config.radius.toFloat(),
                height = config.height.toFloat()
            )

            GeometryType.PLANE -> generatePlane(
                size = Float2(
                    config.sizeX.toFloat(),
                    config.sizeZ.toFloat()
                )
            ).let { plane ->
                // The shared generator is XY and is also used by native targets.
                // Rotate its positions -90 degrees about X for the web XZ plane;
                // the existing winding then faces +Y, matching the normals.
                plane.copy(vertices = plane.vertices.map { vertex ->
                    vertex.copy(
                        position = Float3(vertex.position.x, 0f, -vertex.position.y),
                        normal = Float3(0f, 1f, 0f),
                    )
                })
            }
        }
    }

    @Suppress("LongMethod") // GLB binary format builder — interleaved header/chunk writes are inherently sequential
    private fun buildGLBFromArrays(
        config: GeometryConfig,
        positions: Float32Array,
        normals: Float32Array,
        indices: Uint16Array,
        vertexCount: Int,
        indexCount: Int,
        bboxMin: FloatArray,
        bboxMax: FloatArray
    ): ArrayBuffer {
        val posBytes = (vertexCount * 3 * 4) // Float32 = 4 bytes
        val normBytes = (vertexCount * 3 * 4)
        val idxBytes = (indexCount * 2) // Uint16 = 2 bytes

        val typeName = config.geometryType.name.lowercase()

        // Build the node transform: translation + scale
        val node = js("{}")
        node.mesh = 0
        node.name = typeName

        // Set translation if non-zero
        if (config.positionX != 0.0 || config.positionY != 0.0 || config.positionZ != 0.0) {
            node.translation = arrayOf(config.positionX, config.positionY, config.positionZ)
        }

        // Set scale if non-uniform
        if (config.scaleX != 1.0 || config.scaleY != 1.0 || config.scaleZ != 1.0) {
            node.scale = arrayOf(config.scaleX, config.scaleY, config.scaleZ)
        }

        // Set rotation (Euler degrees → quaternion for glTF)
        if (config.rotationX != 0.0 || config.rotationY != 0.0 || config.rotationZ != 0.0) {
            val rx = config.rotationX * kotlin.math.PI / 180.0
            val ry = config.rotationY * kotlin.math.PI / 180.0
            val rz = config.rotationZ * kotlin.math.PI / 180.0
            // Euler XYZ to quaternion
            val cx = kotlin.math.cos(rx / 2); val sx = kotlin.math.sin(rx / 2)
            val cy = kotlin.math.cos(ry / 2); val sy = kotlin.math.sin(ry / 2)
            val cz = kotlin.math.cos(rz / 2); val sz = kotlin.math.sin(rz / 2)
            val qx = sx * cy * cz - cx * sy * sz
            val qy = cx * sy * cz + sx * cy * sz
            val qz = cx * cy * sz - sx * sy * cz
            val qw = cx * cy * cz + sx * sy * sz
            node.rotation = arrayOf(qx, qy, qz, qw)
        }

        // Build glTF JSON
        val gltf = js("{}")
        gltf.asset = js("({version: '2.0', generator: 'SceneView-Web'})")
        gltf.scene = 0
        gltf.scenes = js("([{nodes: [0]}])")

        gltf.nodes = arrayOf(node)

        // Mesh with position + normal attributes
        gltf.meshes = js("([{primitives: [{attributes: {POSITION: 0, NORMAL: 1}, indices: 2, material: 0, mode: 4}]}])")

        // Material with the configured color. When `config.unlit` is true we add the
        // `KHR_materials_unlit` extension — Filament.js supports it natively and the
        // shader skips PBR / IBL evaluation entirely, matching `createUnlitColorInstance`
        // on Android and `CustomMaterial.unlit(color:)` on Apple. The pbrMetallicRoughness
        // baseColorFactor is still authoritative for the colour value (the extension just
        // changes how it's lit).
        val material = js("{}")
        material.name = "${typeName}_mat"
        material.pbrMetallicRoughness = js("{}")
        material.pbrMetallicRoughness.baseColorFactor = arrayOf(config.colorR, config.colorG, config.colorB, config.colorA)
        material.pbrMetallicRoughness.metallicFactor = 0.1
        material.pbrMetallicRoughness.roughnessFactor = 0.6
        // Transparent unlit benefits from being doubleSided (overlay use case),
        // matching the Android `transparent_unlit_colored.mat` definition.
        material.doubleSided = config.unlit && config.colorA < 1.0
        if (config.unlit) {
            material.extensions = js("{}")
            material.extensions["KHR_materials_unlit"] = js("{}")
        }

        gltf.materials = arrayOf(material)

        // Declare the unlit extension at the glTF root when used (per spec — unused
        // extensions in extensionsUsed are tolerated but using one without declaring
        // breaks loaders that strictly validate.)
        if (config.unlit) {
            gltf.extensionsUsed = arrayOf("KHR_materials_unlit")
        }

        // Accessors: position (VEC3), normal (VEC3), indices (SCALAR)
        val posAccessor = js("{}")
        posAccessor.bufferView = 0
        posAccessor.componentType = 5126 // FLOAT
        posAccessor.count = vertexCount
        posAccessor.type = "VEC3"
        posAccessor.min = arrayOf(bboxMin[0], bboxMin[1], bboxMin[2])
        posAccessor.max = arrayOf(bboxMax[0], bboxMax[1], bboxMax[2])

        val normAccessor = js("{}")
        normAccessor.bufferView = 1
        normAccessor.componentType = 5126 // FLOAT
        normAccessor.count = vertexCount
        normAccessor.type = "VEC3"

        val idxAccessor = js("{}")
        idxAccessor.bufferView = 2
        idxAccessor.componentType = 5123 // UNSIGNED_SHORT
        idxAccessor.count = indexCount
        idxAccessor.type = "SCALAR"

        gltf.accessors = arrayOf(posAccessor, normAccessor, idxAccessor)

        // Buffer views
        val bv0 = js("{}")
        bv0.buffer = 0; bv0.byteOffset = 0; bv0.byteLength = posBytes; bv0.target = 34962

        val bv1 = js("{}")
        bv1.buffer = 0; bv1.byteOffset = posBytes; bv1.byteLength = normBytes; bv1.target = 34962

        val bv2 = js("{}")
        bv2.buffer = 0; bv2.byteOffset = posBytes + normBytes; bv2.byteLength = idxBytes; bv2.target = 34963

        gltf.bufferViews = arrayOf(bv0, bv1, bv2)

        val bin = ByteSink()
        bin.write(Uint8Array(positions.buffer))
        bin.write(Uint8Array(normals.buffer))
        bin.write(Uint8Array(indices.buffer))
        val buffer = js("{}")
        buffer.byteLength = bin.size // glTF spec: logical buffer size, not padded chunk size
        gltf.buffers = arrayOf(buffer)

        return buildGlb(gltf, bin)
    }
}
