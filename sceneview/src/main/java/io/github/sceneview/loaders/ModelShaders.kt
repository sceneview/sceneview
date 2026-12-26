package io.github.sceneview.loaders

import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.MainThread
import com.google.android.filament.Engine
import com.google.android.filament.Engine.FeatureState
import com.google.android.filament.Material
import com.google.android.filament.View
import com.google.android.filament.gltfio.isReleased
import io.github.sceneview.EngineRenderInvalidators
import io.github.sceneview.isValid
import io.github.sceneview.material.materialOrNull
import io.github.sceneview.model.Model
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Has the driver build the shader programs a model is about to be drawn with, beside the frames,
 * before a suspending load hands the model out.
 *
 * Filament builds a program the first time a frame draws with it, and that frame waits for it: on
 * a cold driver cache a new kind of material holds the picture for hundreds of milliseconds, with
 * whatever was moving on screen (the previous model, the camera image in AR). Asked ahead,
 * Filament builds the same program on its compiler thread while the frames go on.
 *
 * Only what the frames will use is asked for: for each view drawing with the engine, the one
 * program per material that this view's lights, shadows and fog select
 * ([Engine.compile] reads them from the view), plus its depth program. A model with skins or morph
 * targets asks for both the skinned and the rigid one, since nothing tells which of its meshes are
 * skinned. `Material.compile` is not used: it takes families of variants, a dozen programs for the
 * one that is drawn.
 *
 * Only a picture that was on screen when the model was asked for is protected: the scene somebody
 * is looking at when they pick another model. A model asked for with its screen, before a frame
 * of it shows, is handed out as soon as it is loaded and its programs are built at its first
 * draw: there the wait only showed the first model later, by 0.3 to 0.6 s on the emulator trials
 * of #3717, the scene's own programs having held the picture just before anyway. Filament also
 * only knows a view's lights once it has drawn.
 *
 * Nothing is waited for either when the driver cannot compile beside the frames (Filament then
 * answers at once and compiles at the first draw, as before). The wait is bounded, and a program
 * that is not ready when the model is handed out is built at its first draw, as before.
 */
internal class ModelShaders(private val engine: Engine) {

    /** `false` hands every model out as soon as it is loaded. For measuring the difference. */
    var enabled = true

    // A backend that never answers would cost every load the whole wait: after one unanswered
    // wait nothing more is asked, until an answer shows it was only slow.
    @Volatile
    private var silent = false

    /** The views of the engine that have a frame on screen. Taken when a load starts, for [prepare]. */
    fun viewsOnScreen(): List<View> =
        if (!enabled || silent) emptyList()
        else EngineRenderInvalidators.views(engine).filter { it.hasPresented }.mapNotNull { it.view }

    /**
     * Suspends until the programs [model] is drawn with by the views of [onScreenAtRequest] that
     * are still there are built, [BUDGET_MS] at most.
     */
    @MainThread
    suspend fun prepare(model: Model, onScreenAtRequest: List<View>) {
        if (onScreenAtRequest.isEmpty() || !enabled || silent || !engine.isValid) return
        // A view destroyed while the model loaded is no longer among the engine's.
        val views = viewsOnScreen().filter { view -> onScreenAtRequest.any { it === view } }
        if (views.isEmpty() || !engine.isValid || model.isReleased) return
        val renderables = engine.renderableManager
        var animated = model.instance.skinCount > 0
        val materials = LinkedHashMap<Long, Material>()
        for (entity in model.renderableEntities) {
            val renderable = renderables.getInstance(entity)
            if (renderable == 0) continue
            if (renderables.getMorphTargetCount(renderable) > 0) animated = true
            for (primitive in 0 until renderables.getPrimitiveCount(renderable)) {
                renderables.getMaterialInstanceAt(renderable, primitive).materialOrNull
                    ?.let { materials[it.nativeObject] = it }
            }
        }
        if (materials.isEmpty()) return
        val skinning = if (animated) FeatureState.INDETERMINATE else FeatureState.DISABLED
        val built = withTimeoutOrNull(BUDGET_MS) {
            coroutineScope {
                // A driver that compiles by itself is only asked how far it is when a frame ends.
                val frames = launch {
                    while (true) {
                        EngineRenderInvalidators.requestRender(engine)
                        delay(FRAME_MS)
                    }
                }
                suspendCancellableCoroutine<Unit> { continuation ->
                    val handler = Handler(Looper.getMainLooper())
                    val answer = Runnable {
                        silent = false
                        if (continuation.isActive) continuation.resume(Unit)
                    }
                    val last = materials.size * views.size - 1
                    var asked = 0
                    for (view in views) {
                        val shadows = if (view.receivesShadows()) FeatureState.ENABLED else FeatureState.DISABLED
                        for (material in materials.values) {
                            // Same queue, the answer on the last one: it comes once all are built.
                            val isLast = asked++ == last
                            engine.compile(
                                Material.CompilerPriorityQueue.HIGH, material, view, shadows, skinning,
                                handler.takeIf { isLast }, answer.takeIf { isLast },
                            )
                        }
                    }
                    engine.flush()
                }
                frames.cancel()
            }
        }
        if (built == null) {
            silent = true
            Log.w(TAG, "Shaders not built after $BUDGET_MS ms: the model is shown without waiting further")
        }
    }

    /** Whether what [this] draws receives shadows: shadows on, and a light of its scene casts some. */
    private fun View.receivesShadows(): Boolean {
        if (!isShadowingEnabled) return false
        val lights = engine.lightManager
        var casts = false
        scene?.forEach { entity ->
            val light = lights.getInstance(entity)
            if (light != 0 && lights.isShadowCaster(light)) casts = true
        }
        return casts
    }

    private companion object {
        const val TAG = "ModelShaders"

        /**
         * The longest a model is held back for its programs. Past it the model is shown and the
         * programs still missing are built at their first draw: the work done is not lost.
         */
        const val BUDGET_MS = 3_000L

        const val FRAME_MS = 16L
    }
}
