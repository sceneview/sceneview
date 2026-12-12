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
        lateinit var releaseFirst: Runnable
        lateinit var releaseAccepted: Runnable
        val failure = IllegalStateException("Buffer submission failed")
        val uploads = ArMeshUploads<Int>(
            maxStreams = 2,
            targetAlive = { true },
            onDeferredUpload = {},
            upload = { value, batch ->
                issued += value
                when (value) {
                    0 -> batch.stream { releaseFirst = it }
                    1 -> {
                        batch.stream { releaseAccepted = it }
                        batch.stream { throw failure }
                    }
                    else -> Unit
                }
            },
        )
        uploads.submit(0)
        uploads.submit(1)
        releaseFirst.run()

        val log = ShadowLog.getLogsForTag("SceneView").single { it.msg == "Deferred AR mesh upload failed" }
        assertEquals(Log.ERROR, log.type)
        assertSame(failure, log.throwable)

        uploads.submit(2)
        assertEquals(listOf(0, 1), issued)
        releaseAccepted.run()
        assertEquals(listOf(0, 1, 2), issued)
    }

    @Test
    fun deferredErrorPropagatesToTheReleaseCaller() {
        lateinit var releaseFirst: Runnable
        val failure = AssertionError("Fatal upload error")
        val uploads = ArMeshUploads<Int>(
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
