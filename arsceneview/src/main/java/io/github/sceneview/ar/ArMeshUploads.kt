package io.github.sceneview.ar

import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.android.filament.Engine
import com.google.android.filament.IndexBuffer
import com.google.android.filament.VertexBuffer
import io.github.sceneview.geometries.LatestWinsUploadGate
import io.github.sceneview.geometries.ReleaseCountdown
import java.nio.Buffer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.nio.ShortBuffer

/**
 * Submits complete AR mesh states through the same gate as Geometry. The gate owns the
 * scheduling decision, including rebuilds that replace all the underlying Filament buffers.
 * Submissions and release callbacks both run on the main thread.
 */
internal class ArMeshUploads<T : Any>(
    maxStreams: Int,
    private val targetAlive: () -> Boolean,
    onDeferredUpload: () -> Unit,
    upload: (T, ArMeshUpload) -> Unit,
) {
    private class Submission<T>(val value: T) {
        var submitting = true
        var failure: Throwable? = null
    }

    private val gate = LatestWinsUploadGate<Submission<T>>(
        merge = { _, next -> next },
        canUpload = { targetAlive() },
        upload = { submission, onReleased ->
            val batch = ArMeshUpload(maxStreams, onReleased)
            try {
                upload(submission.value, batch)
            } catch (failure: Throwable) {
                // A failed rebuild may already have handed off some streams. Keep those
                // in flight until released, even when reporting the error to the caller.
                if (submission.submitting) {
                    submission.failure = failure
                } else {
                    Log.e("Sceneview", "Deferred AR mesh upload failed", failure)
                }
            } finally {
                batch.finish()
            }
        },
        onDeferredUpload = { onDeferredUpload() },
    )

    val hasPending: Boolean get() = gate.hasPending

    fun submit(value: T) {
        if (!targetAlive()) return
        val submission = Submission(value)
        gate.submit(submission)
        submission.submitting = false
        submission.failure?.let { throw it }
    }

    fun discardPending() = gate.discardPending()
}

/** Counts the streams Filament accepted, plus the upload method's own completion. */
internal class ArMeshUpload(private var unusedSlots: Int, onReleased: () -> Unit) {
    private val countdown = ReleaseCountdown(unusedSlots + 1, onReleased)
    private val released = Runnable { countdown.release() }

    fun stream(setBuffer: (Runnable) -> Unit) {
        check(unusedSlots > 0) { "Too many streams in one AR mesh upload" }
        setBuffer(released)
        unusedSlots--
    }

    fun vertices(engine: Engine, target: VertexBuffer, slot: Int, data: Buffer, bytes: Int = 0) {
        stream { target.setBufferAt(engine, slot, data, 0, bytes, releaseHandler, it) }
    }

    fun indices(engine: Engine, target: IndexBuffer, data: Buffer, bytes: Int = 0) {
        stream { target.setBuffer(engine, data, 0, bytes, releaseHandler, it) }
    }

    // Empty meshes and partial failures may have submitted fewer streams than reserved.
    fun finish() = repeat(unusedSlots + 1) { countdown.release() }
}

private val releaseHandler by lazy { Handler(Looper.getMainLooper()) }

// ARCore can reuse the native memory backing these buffers at its next Session.update().
// Duplicate only the view used for reading, then make an owned, native-order copy.
internal fun FloatBuffer.copyForMeshUpload(): FloatBuffer =
    ByteBuffer.allocateDirect(limit() * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())
        .asFloatBuffer().apply {
            put(this@copyForMeshUpload.duplicate().apply { rewind() })
            rewind()
        }

internal fun IntBuffer.copyForMeshUpload(): IntBuffer =
    ByteBuffer.allocateDirect(limit() * Int.SIZE_BYTES).order(ByteOrder.nativeOrder())
        .asIntBuffer().apply {
            put(this@copyForMeshUpload.duplicate().apply { rewind() })
            rewind()
        }

internal fun ShortBuffer.copyForMeshUpload(): ShortBuffer =
    ByteBuffer.allocateDirect(limit() * Short.SIZE_BYTES).order(ByteOrder.nativeOrder())
        .asShortBuffer().apply {
            put(this@copyForMeshUpload.duplicate().apply { rewind() })
            rewind()
        }
