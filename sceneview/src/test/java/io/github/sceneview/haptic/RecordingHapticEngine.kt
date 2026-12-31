package io.github.sceneview.haptic

/**
 * Test fake for [HapticEngine] that records every call instead of touching a
 * real [android.os.Vibrator]. Used by [SceneViewHapticTest] so the
 * preset → platform mapping can be pinned on a pure JVM unit test (no
 * Robolectric).
 */
internal class RecordingHapticEngine(
    override val sdkInt: Int,
    private val primitivesSupported: Boolean = false,
    override val touchFeedbackEnabled: Boolean = true,
) : HapticEngine {
    private val _calls = mutableListOf<HapticCall>()
    val calls: List<HapticCall> get() = _calls

    override fun playPredefined(effectId: Int) {
        _calls += HapticCall.Predefined(effectId)
    }

    override fun playWaveform(timings: LongArray) {
        _calls += HapticCall.Waveform(timings)
    }

    override fun playAmplitudeWaveform(timings: LongArray, amplitudes: IntArray) {
        _calls += HapticCall.AmplitudeWaveform(timings, amplitudes)
    }

    override fun playOneShot(durationMs: Long, amplitude: Int) {
        _calls += HapticCall.OneShot(durationMs, amplitude)
    }

    override fun playComposition(primitives: List<HapticPrimitive>) {
        _calls += HapticCall.Composed(primitives)
    }

    override fun arePrimitivesSupported(ids: IntArray): Boolean = primitivesSupported

    override fun cancel() {
        _calls += HapticCall.Cancel
    }
}

/** Records every `View.performHapticFeedback` constant; answers [answer]. */
internal class RecordingViewPerformer(private val answer: Boolean = true) : HapticViewPerformer {
    val constants = mutableListOf<Int>()
    override fun perform(constant: Int): Boolean {
        constants += constant
        return answer
    }
}

internal sealed class HapticCall {
    data class Predefined(val effectId: Int) : HapticCall()
    class Waveform(val timings: LongArray) : HapticCall()
    class AmplitudeWaveform(val timings: LongArray, val amplitudes: IntArray) : HapticCall()
    data class OneShot(val durationMs: Long, val amplitude: Int) : HapticCall()
    data class Composed(val primitives: List<HapticPrimitive>) : HapticCall()
    object Cancel : HapticCall()
}
