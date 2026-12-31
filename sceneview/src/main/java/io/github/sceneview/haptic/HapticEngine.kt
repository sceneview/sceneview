package io.github.sceneview.haptic

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import java.lang.ref.WeakReference

/**
 * "Let the OS pick the amplitude". Stands for `VibrationEffect.DEFAULT_AMPLITUDE`: that class is API 26, so
 * only the `SDK_INT` branches of [SystemHapticEngine] may use it.
 */
internal const val HAPTIC_DEFAULT_AMPLITUDE: Int = Int.MIN_VALUE

/**
 * The `Vibrator` calls behind [AndroidSceneViewHaptic]: [SystemHapticEngine] on a device, a recording fake in
 * the JVM tests. It knows nothing of the presets, which [HapticRecipes] holds.
 */
internal interface HapticEngine {
    /** Plays a predefined effect (API 29+), or a short one-shot below. */
    fun playPredefined(effectId: Int)

    /** Plays a waveform once: alternating off and on times, in milliseconds. */
    fun playWaveform(timings: LongArray)

    /** [playWaveform] with one amplitude in 0..255 per step. Below API 26 only silence is distinct. */
    fun playAmplitudeWaveform(timings: LongArray, amplitudes: IntArray)

    /**
     * One-shot vibration of [durationMs] at [amplitude] (`1..255`, or
     * [HAPTIC_DEFAULT_AMPLITUDE] for the OS default).
     */
    fun playOneShot(durationMs: Long, amplitude: Int)

    /** Play a `VibrationEffect.Composition` (API 30+). No-op below. */
    fun playComposition(primitives: List<HapticPrimitive>)

    /** `Vibrator.areAllPrimitivesSupported` (API 30+); `false` below. */
    fun arePrimitivesSupported(ids: IntArray): Boolean

    /** Cancel any in-progress vibration. Maps to `Vibrator.cancel()`. */
    fun cancel()

    /** Sdk int — kept on the engine so test fakes can simulate older APIs. */
    val sdkInt: Int

    /**
     * Whether the user's *Touch feedback* setting allows a touch vibration.
     *
     * API 33+ always answers `true`: every call carries
     * `VibrationAttributes.USAGE_TOUCH`, which the system silences itself when
     * the setting is off. Below 33 the setting is only honoured by
     * `View.performHapticFeedback`, so the engine reads it and the caller skips
     * the vibrator when it is off.
     */
    val touchFeedbackEnabled: Boolean
}

/**
 * The production [HapticEngine]. Every vibration carries touch attributes —
 * `VibrationAttributes.USAGE_TOUCH` on API 33+, `AudioAttributes`
 * `USAGE_ASSISTANCE_SONIFICATION` below — so the platform routes it like the
 * system's own touch feedback (intensity setting, battery saver, DND).
 */
internal class SystemHapticEngine(
    private val vibrator: Vibrator,
    private val contentResolver: ContentResolver? = null,
) : HapticEngine {

    override val sdkInt: Int get() = Build.VERSION.SDK_INT

    override val touchFeedbackEnabled: Boolean
        get() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return true
            val resolver = contentResolver ?: return true
            return try {
                @Suppress("DEPRECATION")
                Settings.System.getInt(resolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0
            } catch (_: Throwable) {
                true
            }
        }

    private val audioAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }

    /** Only called on API 26+, where [VibrationEffect] exists. */
    private fun vibrate(effect: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(
                effect,
                VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH),
            )
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, audioAttributes)
        }
    }

    override fun playPredefined(effectId: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            vibrate(VibrationEffect.createPredefined(effectId))
        } else {
            playOneShot(durationMs = 20, amplitude = HAPTIC_DEFAULT_AMPLITUDE)
        }
    }

    override fun playComposition(primitives: List<HapticPrimitive>) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || primitives.isEmpty()) return
        val composition = VibrationEffect.startComposition()
        for (primitive in primitives) {
            composition.addPrimitive(primitive.id, primitive.scale.coerceIn(0f, 1f), primitive.delayMs)
        }
        vibrate(composition.compose())
    }

    // `ids` are Composition.PRIMITIVE_* values; the interface types them as plain Int.
    @SuppressLint("WrongConstant")
    override fun arePrimitivesSupported(ids: IntArray): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && ids.isNotEmpty() &&
            vibrator.areAllPrimitivesSupported(*ids)

    @Suppress("DEPRECATION")
    override fun playWaveform(timings: LongArray) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrate(VibrationEffect.createWaveform(timings, NO_REPEAT))
        } else {
            vibrator.vibrate(timings, NO_REPEAT, audioAttributes)
        }
    }

    override fun playAmplitudeWaveform(timings: LongArray, amplitudes: IntArray) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrate(VibrationEffect.createWaveform(timings, amplitudes, NO_REPEAT))
        } else {
            // The legacy API vibrates on every odd slot. Move silent steps into the delay.
            val legacy = timings.copyOf()
            for (i in 1 until legacy.size step 2) {
                if (amplitudes[i] == 0) {
                    legacy[i - 1] += legacy[i]
                    legacy[i] = 0L
                }
            }
            playWaveform(legacy)
        }
    }

    @Suppress("DEPRECATION")
    override fun playOneShot(durationMs: Long, amplitude: Int) {
        if (durationMs <= 0L) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val resolved = if (amplitude == HAPTIC_DEFAULT_AMPLITUDE) {
                VibrationEffect.DEFAULT_AMPLITUDE
            } else {
                amplitude
            }
            vibrate(VibrationEffect.createOneShot(durationMs, resolved))
        } else {
            vibrator.vibrate(durationMs, audioAttributes)
        }
    }

    override fun cancel() {
        vibrator.cancel()
    }

    private companion object {
        const val NO_REPEAT = -1
    }
}

/**
 * Plays a `HapticFeedbackConstants` value on the host view. Kept behind an interface so
 * the tier selection is testable on a pure JVM.
 */
internal fun interface HapticViewPerformer {
    /** @return what `View.performHapticFeedback` returned, `false` when the view is gone. */
    fun perform(constant: Int): Boolean

    /** `false` once the host view is gone; the view tiers are then skipped. */
    val isAvailable: Boolean get() = true
}

/**
 * The production [HapticViewPerformer]. Holds the view weakly: a haptic instance kept in a
 * ViewModel or a listener must not leak the Activity.
 */
internal class WeakViewHapticPerformer(view: android.view.View) : HapticViewPerformer {
    private val ref = WeakReference(view)
    override val isAvailable: Boolean get() = ref.get() != null
    override fun perform(constant: Int): Boolean = ref.get()?.performHapticFeedback(constant) ?: false
}
