package io.github.sceneview.ar

import io.github.sceneview.ar.node.FaceMeshUploadState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.nio.ShortBuffer

class ArMeshUploadsTest {
    private data class Mesh(val revision: Int, val vertexCount: Int, val streamCount: Int)

    @Test
    fun stalledConsumerKeepsOneBatchAndThenUploadsTheLatestWholeMesh() {
        val streamCounts = mapOf(
            "depth growth" to (2 to 2),
            "point cloud growth" to (2 to 2),
            "plane polygon" to (2 to 2),
            "lit face" to (4 to 2),
            "unlit face" to (4 to 1),
            "Streetscape rebuild" to (4 to 4),
        )
        for ((path, counts) in streamCounts) {
            val (initialStreams, updateStreams) = counts
            val issued = mutableListOf<Mesh>()
            val releases = ArrayDeque<Runnable>()
            var renderRequests = 0
            val uploads = ArMeshUploads<Mesh>(
                label = path,
                maxStreams = initialStreams,
                targetAlive = { true },
                onDeferredUpload = { renderRequests++ },
                upload = { mesh, batch ->
                    issued += mesh
                    repeat(mesh.streamCount) { batch.stream { releases.addLast(it) } }
                },
            )
            val first = Mesh(0, 3, initialStreams)
            val latest = Mesh(20_000, 10, updateStreams)
            uploads.submit(first)
            for (revision in 1 until latest.revision) {
                uploads.submit(Mesh(revision, 4 + revision % 5, updateStreams))
            }
            uploads.submit(latest)

            assertEquals(path, listOf(first), issued)
            assertEquals(path, initialStreams, releases.size)
            repeat(initialStreams - 1) { releases.removeFirst().run() }
            assertEquals(path, listOf(first), issued)
            assertEquals(path, 0, renderRequests)

            releases.removeFirst().run()
            assertEquals(path, listOf(first, latest), issued)
            assertEquals(path, updateStreams, releases.size)
            assertEquals(path, 1, renderRequests)
            repeat(updateStreams) { releases.removeFirst().run() }
            assertEquals(path, listOf(first, latest), issued)
            assertTrue(path, releases.isEmpty())
        }
    }

    @Test
    fun replacingTrackingFaceInSameFrameDropsPendingMeshAndResetsTimestamp() {
        val issued = mutableListOf<String>()
        lateinit var release: Runnable
        val uploads = ArMeshUploads<String>(
            label = "face",
            maxStreams = 1,
            targetAlive = { true },
            onDeferredUpload = {},
            upload = { mesh, batch ->
                issued += mesh
                batch.stream { release = it }
            },
        )
        val state = FaceMeshUploadState<Any>(uploads)
        val firstFace = Any()
        state.face = firstFace
        uploads.submit("first in flight")
        uploads.submit("first pending")
        state.lastTimestamp = 42L

        state.face = firstFace
        assertTrue(state.isDuplicate(42L))
        assertTrue(uploads.hasPending)

        state.face = Any()
        assertFalse(state.isDuplicate(42L))
        assertFalse(uploads.hasPending)
        uploads.submit("replacement")
        release.run()
        assertEquals(listOf("first in flight", "replacement"), issued)
    }

    @Test
    fun rejectedStreamLeavesAcceptedStreamsInFlight() {
        val issued = mutableListOf<Int>()
        lateinit var release: Runnable
        val failure = IllegalStateException("Buffer submission failed")
        val uploads = ArMeshUploads<Int>(
            label = "ArMeshUploadsTest",
            maxStreams = 2,
            targetAlive = { true },
            onDeferredUpload = {},
            upload = { revision, batch ->
                issued += revision
                if (revision == 0) {
                    batch.stream { release = it }
                    batch.stream { throw failure }
                }
            },
        )
        assertSame(failure, assertThrows(IllegalStateException::class.java) { uploads.submit(0) })
        uploads.submit(1)
        uploads.submit(2)
        assertEquals(listOf(0), issued)

        release.run()
        assertEquals(listOf(0, 2), issued)
        // A state with no streams, such as an empty mesh, leaves the gate open.
        uploads.submit(3)
        assertEquals(listOf(0, 2, 3), issued)
    }

    @Test
    fun discardedOrDestroyedTargetsDoNotIssuePendingWork() {
        val issued = mutableListOf<Int>()
        lateinit var release: Runnable
        var alive = true
        var renderRequests = 0
        val uploads = ArMeshUploads<Int>(
            label = "ArMeshUploadsTest",
            maxStreams = 1,
            targetAlive = { alive },
            onDeferredUpload = { renderRequests++ },
            upload = { value, batch ->
                issued += value
                batch.stream { release = it }
            },
        )
        uploads.submit(0)
        uploads.submit(1)
        uploads.discardPending()
        release.run()
        assertEquals(listOf(0), issued)

        uploads.submit(2)
        uploads.submit(3)
        alive = false
        release.run()
        uploads.submit(4)
        assertEquals(listOf(0, 2), issued)
        assertEquals(0, renderRequests)
    }

    @Test
    fun meshSnapshotsOwnTheDataAndPreserveSourcePositions() {
        val floats = FloatBuffer.wrap(floatArrayOf(1f, 2f, 3f)).apply { position(1); limit(2) }
        val ints = IntBuffer.wrap(intArrayOf(1, 2, 3)).apply { position(1); limit(2) }
        val shorts = ShortBuffer.wrap(shortArrayOf(1, 2, 3)).apply { position(1); limit(2) }
        val floatCopy = floats.copyForMeshUpload()
        val intCopy = ints.copyForMeshUpload()
        val shortCopy = shorts.copyForMeshUpload()
        floats.put(0, 99f)
        ints.put(0, 99)
        shorts.put(0, 99)

        assertEquals(listOf(1, 1, 1), listOf(floats.position(), ints.position(), shorts.position()))
        assertEquals(
            listOf(2, 2, 2),
            listOf(floatCopy.remaining(), intCopy.remaining(), shortCopy.remaining()),
        )
        assertTrue(floatCopy.isDirect && intCopy.isDirect && shortCopy.isDirect)
        assertEquals(ByteOrder.nativeOrder(), floatCopy.order())
        assertEquals(ByteOrder.nativeOrder(), intCopy.order())
        assertEquals(ByteOrder.nativeOrder(), shortCopy.order())
        assertEquals(1f, floatCopy.get(), 0f)
        assertEquals(1, intCopy.get())
        assertEquals(1, shortCopy.get().toInt())
    }

    @Test
    fun arMeshProducersDoNotUploadDirectlyToFilament() {
        val sourcePath = "src/main/java/io/github/sceneview/ar"
        val sourceRoot = File(sourcePath).takeIf { it.isDirectory }
            ?: File("arsceneview/$sourcePath")
        val directUpload = Regex("""\b(?:setBufferAt|setBuffer|setIndices)\s*\(""")
        val comments = Regex("""/\*[\s\S]*?\*/|//[^\n]*""")
        for (path in listOf(
            "node/GrowableMeshBuffers.kt",
            "node/DepthMeshNode.kt",
            "node/PointCloudNode.kt",
            "PlaneVisualizer.kt",
            "node/AugmentedFaceNode.kt",
            "node/StreetscapeMeshRenderable.kt",
        )) {
            val source = File(sourceRoot, path).readText().replace(comments, " ")
            val allowedCall = if (path == "PlaneVisualizer.kt") {
                // This constant tangent stream is uploaded only in the constructor and never
                // rewritten. Only the recurring position and index uploads need back-pressure.
                val initStart = source.indexOf("\n    init {")
                val initEnd = source.indexOf("\n    }", initStart)
                Regex("""vertexBuffer\.setBufferAt\(\s*engine,\s*BUFFER_INDEX_TANGENT,\s*tangentData,""")
                    .find(source, initStart + 1)
                    ?.range
                    ?.takeIf { it.last < initEnd }
            } else {
                null
            }
            val bypasses = directUpload.findAll(source)
                .filterNot { allowedCall?.contains(it.range.first) == true }
                .map { it.value.trim() }
                .toList()
            assertTrue(
                "$path must route mesh uploads through the gate. Direct calls: $bypasses",
                bypasses.isEmpty(),
            )
        }
    }
}
