package io.github.sceneview.demo.demos.internal.semantic

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import java.nio.ByteBuffer
import java.nio.FloatBuffer

/**
 * A YOLOX detector ([YoloxCodec]) run by the desktop ONNX Runtime, for the JVM tests. A corpus run
 * here judges the ONNX export, not the file the app ships: the app runs [LiteRtSceneDetector] on
 * the LiteRT conversion of that export, which no JVM test can run — LiteRT runs on a device only.
 * Of that path the JVM tests cover the code round the model: the letterbox, the
 * check of the tensors' shapes and the decoding ([YoloxCodecTest]). That the
 * conversion finds the export's boxes was measured once, off the tests — all 286 of them on 52
 * photos, at an IoU of 0.98 or more and within 0.005 of the score —; on a device, the instrumented
 * `LiteRtSceneDetectorTest` checks it on one photo when given the file, and is skipped otherwise.
 *
 * The model is a direct buffer over the `.onnx` file (mapped in memory, never copied onto the
 * heap): ONNX Runtime reads it in place. The input's size is read from it (416 for Tiny and Nano).
 */
class OnnxSceneDetector(model: ByteBuffer, override val name: String) : SceneDetector {
    private val environment = OrtEnvironment.getEnvironment()
    private val session: OrtSession = OrtSession.SessionOptions().use { options ->
        options.setIntraOpNumThreads(THREADS)
        environment.createSession(model, options)
    }
    private val inputName = session.inputNames.first()

    /** The model's square input side, in pixels. */
    private val size: Int = ((session.inputInfo.getValue(inputName).info as TensorInfo).shape.last()).toInt()
        .takeIf { it > 0 } ?: DEFAULT_SIZE

    private val pixels = FloatArray(3 * size * size)
    private val planes = FloatArray(pixels.size)

    /** What [image] shows of a room: the classes that are no room part are left out. */
    @Synchronized
    override fun detect(image: SceneImage): List<Detection2D> {
        val ratio = YoloxCodec.input(image, size, pixels)
        // The export reads its channels first, one plane after the other.
        for (i in pixels.indices) planes[i % 3 * size * size + i / 3] = pixels[i]
        val shape = longArrayOf(1, 3, size.toLong(), size.toLong())
        return OnnxTensor.createTensor(environment, FloatBuffer.wrap(planes), shape).use { tensor ->
            session.run(mapOf(inputName to tensor)).use { result ->
                val buffer = (result.get(0) as OnnxTensor).floatBuffer
                val values = FloatArray(buffer.remaining()).also { buffer.get(it) }
                YoloxCodec.decode(values, size, ratio, image.width, image.height).filter { it.label != null }
            }
        }
    }

    override fun close() = session.close()

    private companion object {
        const val THREADS = 2
        const val DEFAULT_SIZE = 416
    }
}
