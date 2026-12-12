package io.github.sceneview.demo.ui.home

import io.github.sceneview.demo.demos.HomeModelViewerState
import io.github.sceneview.demo.demos.internal.DemoSubjects
import io.github.sceneview.demo.demos.internal.model.GlbCheck
import java.io.File
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomePrismCoreAssetTest {
    @Test
    fun `Home ships a texture-free five-layer sculpture within its GLB budget`() {
        val subject = DemoSubjects.homeHero
        assertEquals(subject.assetPath, HomeModelViewerState().selectedModel.assetPath)
        val relativePath = "src/main/assets/${subject.assetPath}"
        val asset = listOf(File(relativePath), File("samples/android-demo", relativePath)).first { it.isFile }
        val bytes = asset.readBytes()
        assertTrue("GLB has ${bytes.size} bytes", bytes.size < 120_000)
        assertEquals(emptyList<String>(), GlbCheck.problems(bytes))
        val gltf = GlbCheck.json(bytes)
        assertTrue("Prism must have no embedded or external textures", "textures" !in gltf && "images" !in gltf)
        val meshes = gltf.getValue("meshes").jsonArray.map { it.jsonObject }
        val accessors = gltf.getValue("accessors").jsonArray.map { it.jsonObject }
        val nodes = gltf.getValue("nodes").jsonArray.map { it.jsonObject }
        val layers = nodes.filter { "mesh" in it }.associateBy { it.getValue("name").jsonPrimitive.content }
        assertEquals(setOf("OuterGlassCube", "InnerCore", "InnerCoreVeins", "ArBrackets", "OrbitalRing"), layers.keys)
        val triangles = layers.values.sumOf { node ->
            val mesh = meshes[node.getValue("mesh").jsonPrimitive.int]
            mesh.getValue("primitives").jsonArray.sumOf { item ->
                val primitive = item.jsonObject
                assertEquals(4, primitive["mode"]?.jsonPrimitive?.int ?: 4)
                val indices = accessors[primitive.getValue("indices").jsonPrimitive.int]
                val count = indices.getValue("count").jsonPrimitive.int
                assertEquals(0, count % 3)
                count / 3
            }
        }
        assertTrue("GLB has $triangles triangles", triangles in 1 until 4_000)

        val shell = layers.getValue("OuterGlassCube")
        val shellMesh = meshes[shell.getValue("mesh").jsonPrimitive.int]
        val shellPositions = shellMesh.getValue("primitives").jsonArray.map { primitive ->
            val attributes = primitive.jsonObject.getValue("attributes").jsonObject
            accessors[attributes.getValue("POSITION").jsonPrimitive.int]
        }
        for (axis in 0..2) {
            val minimum = shellPositions.minOf { it.getValue("min").jsonArray[axis].jsonPrimitive.float }
            val maximum = shellPositions.maxOf { it.getValue("max").jsonArray[axis].jsonPrimitive.float }
            assertEquals("cube side in metres", subject.realSizeMetres, maximum - minimum, 1e-6f)
        }
        val bottom = shellPositions.minOf { it.getValue("min").jsonArray[1].jsonPrimitive.float }
        val offsetY = shell.getValue("translation").jsonArray[1].jsonPrimitive.float
        assertEquals("base at the AR anchor", 0f, bottom + offsetY, 1e-6f)
    }
}
