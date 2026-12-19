package io.github.sceneview.ar

import android.util.Log
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class ArMeshUploadFailureTest {
    @Test
    fun deferredExceptionIsLoggedAndAcceptedStreamsStayInFlight() {
        val issued = mutableListOf<Int>()
        lateinit var releaseAccepted: Runnable
        val failure = IllegalStateException("Buffer submission failed")
        val uploads = ArMeshUploads<Int>(
            label = "DepthMeshNode",
            maxStreams = 2,
            targetAlive = { true },
            onDeferredUpload = {},
            upload = { value, batch ->
                issued += value
                batch.stream { releaseAccepted = it }
                if (value != 0 && value != 3) batch.stream { throw failure }
            },
        )
        uploads.submit(0)
        uploads.submit(1)
        releaseAccepted.run()

        fun failures() = ShadowLog.getLogsForTag("SceneView")
            .filter { it.msg == "Deferred AR mesh upload failed for DepthMeshNode" }
        val log = failures().single()
        assertEquals(Log.ERROR, log.type)
        assertSame(failure, log.throwable)

        uploads.submit(2)
        assertEquals(listOf(0, 1), issued)
        releaseAccepted.run()
        assertEquals(listOf(0, 1, 2), issued)
        assertEquals(1, failures().size)

        // A successful batch re-enables logging for the next run of failures.
        uploads.submit(3)
        releaseAccepted.run()
        uploads.submit(4)
        releaseAccepted.run()
        assertEquals(2, failures().size)
    }

    @Test
    fun deferredErrorPropagatesToTheReleaseCaller() {
        lateinit var releaseFirst: Runnable
        val failure = AssertionError("Fatal upload error")
        val uploads = ArMeshUploads<Int>(
            label = "ArMeshUploadFailureTest",
            maxStreams = 1,
            targetAlive = { true },
            onDeferredUpload = {},
            upload = { value, batch ->
                if (value == 0) {
                    batch.stream { releaseFirst = it }
                } else {
                    throw failure
                }
            },
        )
        uploads.submit(0)
        uploads.submit(1)

        assertSame(failure, assertThrows(AssertionError::class.java) { releaseFirst.run() })
    }
}
