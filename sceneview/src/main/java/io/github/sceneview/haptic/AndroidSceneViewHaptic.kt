package io.github.sceneview.haptic

import android.os.Build
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Default [SceneViewHaptic] implementation backed by the host `View` and an Android
 * [android.os.Vibrator]. The JVM tests pass recording fakes as [engine] and [view].
 *
 * ### Tiers
 *
 * Every preset and every [ARHapticEvent] is a [HapticRecipe]; [resolve] picks the first tier
 * the device can play — a modern `View.performHapticFeedback` constant, a
 * `VibrationEffect.Composition`, a predefined effect, a legacy view constant, and for the
 * presets only, below API 29, the historical one-shot or waveform.
 *
 * ### Touch feedback setting
 *
 * The view tiers honour the system *Touch feedback* setting natively. The vibrator tiers carry
 * `USAGE_TOUCH` on API 33+, and below 33 are skipped when the setting is off
 * ([HapticEngine.touchFeedbackEnabled]). A user who turned touch feedback off feels nothing.
 *
 * No-op behaviour:
 * - no view, and no vibrator or no `VIBRATE` permission → every method returns silently. One
 *   `Log.d` is emitted on the first call.
 */
internal class AndroidSceneViewHaptic internal constructor(
    private val engine: HapticEngine?,
    private val hasVibratePermission: Boolean,
    private val view: HapticViewPerformer? = null,
    private val sdkInt: Int = engine?.sdkInt ?: Build.VERSION.SDK_INT,
) : SceneViewHaptic {

    private val loggedDegradation = AtomicBoolean(false)

    /** Vibrator usable for a *touch* haptic right now. */
    private val canVibrate: Boolean
        get() = engine != null && hasVibratePermission && engine.touchFeedbackEnabled

    private inline fun whenEnabled(block: HapticEngine.() -> Unit) {
        if (engine == null) {
            logDegradation("no vibrator on device; all calls are no-op")
            return
        }
        if (!hasVibratePermission) {
            logDegradation(
                "VIBRATE permission missing; add " +
                    "<uses-permission android:name=\"android.permission.VIBRATE\" /> " +
                    "to the consumer app manifest. All calls are no-op."
            )
            return
        }
        if (!engine.touchFeedbackEnabled) return
        engine.block()
    }

    private fun logDegradation(message: String) {
        if (loggedDegradation.compareAndSet(false, true)) {
            try {
                Log.d(SCENEVIEW_HAPTIC_TAG, message)
            } catch (_: Throwable) {
                // Log.d throws "not mocked" in the JVM tests that run without Robolectric.
            }
        }
    }

    /** The tier chain. Returns the plan it played, for tests. */
    internal fun play(recipe: HapticRecipe): HapticPlan {
        val host = view?.takeIf { it.isAvailable }
        val vibrate = canVibrate
        val plan = recipe.resolve(sdkInt, host != null, vibrate) { ids ->
            engine?.arePrimitivesSupported(ids) == true
        }
        when (plan) {
            // The view's answer is not retried: `false` means the user disabled touch feedback.
            is HapticPlan.View -> host?.perform(plan.constant)
            is HapticPlan.Composed -> engine?.playComposition(plan.primitives)
            is HapticPlan.Predefined -> engine?.playPredefined(plan.effectId)
            is HapticPlan.Legacy -> when (val legacy = plan.vibration) {
                is LegacyVibration.OneShot ->
                    engine?.playOneShot(legacy.durationMs, HAPTIC_DEFAULT_AMPLITUDE)
                is LegacyVibration.Waveform -> engine?.playWaveform(legacy.timings)
            }
            HapticPlan.None -> when {
                host != null || (engine?.touchFeedbackEnabled == false) -> Unit
                engine == null -> logDegradation("no vibrator on device and no view; calls are no-op")
                !hasVibratePermission -> logDegradation(
                    "VIBRATE permission missing and no view; add " +
                        "<uses-permission android:name=\"android.permission.VIBRATE\" /> " +
                        "or create the haptic with SceneViewHaptic(view). Calls are no-op."
                )
            }
        }
        return plan
    }

    override fun light() {
        play(HapticRecipes.light)
    }

    override fun medium() {
        play(HapticRecipes.medium)
    }

    override fun heavy() {
        play(HapticRecipes.heavy)
    }

    override fun success() {
        play(HapticRecipes.success)
    }

    override fun warning() {
        play(HapticRecipes.warning)
    }

    override fun error() {
        play(HapticRecipes.error)
    }

    override fun selection() {
        play(HapticRecipes.selection)
    }

    override fun continuous(intensity: Float, durationMs: Long): Unit = whenEnabled {
        if (durationMs <= 0L) return@whenEnabled
        playOneShot(durationMs, scaleIntensityToAmplitude(intensity))
    }

    override fun pattern(events: List<HapticEvent>): Unit = whenEnabled {
        if (events.isEmpty()) return@whenEnabled
        // Alternating off / on timings, from the delay of the first event.
        val timings = LongArray(events.size * 2)
        val amplitudes = IntArray(events.size * 2)
        for ((i, event) in events.withIndex()) {
            timings[i * 2] = event.delayMs.coerceAtLeast(0).toLong()
            timings[i * 2 + 1] = event.durationMs.coerceAtLeast(0).toLong()
            if (event.intensity > 0f) amplitudes[i * 2 + 1] = scaleIntensityToAmplitude(event.intensity)
        }
        // VibrationEffect.createWaveform throws when every timing is zero.
        if (timings.sum() == 0L) return@whenEnabled
        playAmplitudeWaveform(timings, amplitudes)
    }

    override fun cancel() {
        // Not `whenEnabled`: rememberHapticFeedback always cancels on dispose, which must not log a
        // missing vibrator or permission.
        if (hasVibratePermission) {
            engine?.cancel()
        }
    }

    /** 1..255: a one-shot of amplitude 0 is invalid. */
    private fun scaleIntensityToAmplitude(intensity: Float): Int =
        (intensity.coerceIn(0f, 1f) * 255f).toInt().coerceIn(1, 255)
}
