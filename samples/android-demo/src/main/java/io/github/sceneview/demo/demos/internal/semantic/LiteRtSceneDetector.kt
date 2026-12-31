package io.github.sceneview.demo.demos.internal.semantic

import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A YOLOX detector ([YoloxCodec]) run by LiteRT, the runtime the depth estimator already ships, so
 * the app carries no second one. The model is the `.tflite` conversion of the repository's ONNX
 * export, as a direct buffer over the file (a file mapped in memory, never copied onto the heap);
 * the input's size is read from it (416 for Tiny and Nano).
 *
 * It reads what [YoloxCodec.input] writes, `[1, size, size, 3]`, and gives `[1, boxes, 85]`. A model
 * whose tensors read otherwise is refused as it opens ([YoloxCodec.channelsLastSize]). One [detect]
 * or [close] at a time: an interpreter is not safe to share between threads.
 */
class LiteRtSceneDetector(model: ByteBuffer) : SceneDetector {
    override val name = SceneModel.NAME

    private val interpreter = Interpreter(model, Interpreter.Options().setNumThreads(THREADS))

    /** The model's square input side, in pixels. */
    private val size = YoloxCodec.channelsLastSize(
        interpreter.getInputTensor(0).shape(),
        interpreter.getOutputTensor(0).shape(),
    )

    private val pixels = FloatArray(interpreter.getInputTensor(0).numElements())
    private val input = direct(pixels.size)
    private val values = FloatArray(interpreter.getOutputTensor(0).numElements())
    private val output = direct(values.size)

    @Synchronized
    override fun detect(image: SceneImage): List<Detection2D> {
        val ratio = YoloxCodec.input(image, size, pixels)
        input.clear()
        input.asFloatBuffer().put(pixels)
        output.clear()
        interpreter.run(input, output)
        output.rewind()
        output.asFloatBuffer().get(values)
        return YoloxCodec.decode(values, size, ratio, image.width, image.height)
    }

    @Synchronized
    override fun close() = interpreter.close()

    private companion object {
        const val THREADS = 2

        fun direct(floats: Int): ByteBuffer =
            ByteBuffer.allocateDirect(floats * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())
    }
}
