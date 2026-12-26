package io.github.sceneview.ar.node

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The order of the Filament calls in [GrowableMeshBuffers.upload]. A renderable bound to a freed
 * buffer crashes on the driver thread, which a JVM test cannot show, so this reads the source.
 */
class GrowableMeshBuffersContractTest {

    private val upload = File("src/main/java/io/github/sceneview/ar/node/GrowableMeshBuffers.kt")
        .readText()
        .replace(Regex("""/\*[\s\S]*?\*/|//[^\n]*"""), "")
        .replace(Regex("""\s+"""), "")
        .substringAfter("funupload(", missingDelimiterValue = "")
        .substringBefore("fundestroy(")

    @Test
    fun `the new buffers are filled and bound before the old ones are destroyed`() = assertInOrder(
        "createPositionBuffer(",
        "createIndexBuffer(",
        "upload.vertices(",
        "upload.indices(",
        ".setGeometryAt(",
        "engine.safeDestroyVertexBuffer(old)",
        "engine.safeDestroyIndexBuffer(old)",
        ".setAxisAlignedBoundingBox(",
    )

    @Test
    fun `a failed upload destroys only the new buffers, then rethrows`() = assertInOrder(
        ".setGeometryAt(",
        "catch(failure:Throwable){",
        "newVertexBuffer?.let{engine.safeDestroyVertexBuffer(it)}",
        "newIndexBuffer?.let{engine.safeDestroyIndexBuffer(it)}",
        "throwfailure",
        "vertexBuffer=it",
    )

    private fun assertInOrder(vararg calls: String) {
        val positions = calls.map { upload.indexOf(it) }
        assertTrue("$positions", positions.first() >= 0 && positions == positions.sorted())
    }
}
