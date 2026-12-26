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
 * Nothing is waited for when no view draws with the engine, or when the driver cannot compile
 * beside the frames (Filament then answers at once and compiles at the first draw, as before).
 * A view that has not drawn yet is waited for, briefly: its lights are only known to Filament once
 * it has drawn a frame. Every wait is bounded, and a program that is not ready when the model is
 * handed out is built at its first draw, as before.
 */
internal class ModelShaders(private val engine: Engine) {

    /** `false` hands every model out as soon as it is loaded. For measuring the difference. */
    var enabled = true

    // A backend that never answers would cost every load the whole wait: after one unanswered
    // wait nothing more is asked, until an answer shows it was only slow.
    private var silent = false

    /** Suspends until the programs [model] is drawn with are built, [BUDGET_MS] at most. */
    @MainThread
    suspend fun prepare(model: Model) {
        if (!enabled || silent || !engine.isValid) return
        val views = withTimeoutOrNull(FIRST_FRAME_MS) { drawnViews() }.orEmpty()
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

    /**
     * The views of this engine that have drawn a frame, waiting for one while some view is there
     * that has not drawn yet. Empty when no view draws with this engine.
     */
    private suspend fun drawnViews(): List<View> {
        while (true) {
            val invalidators = EngineRenderInvalidators.views(engine)
            val drawn = invalidators.filter { it.hasPresented }.mapNotNull { it.view }
            if (drawn.isNotEmpty() || invalidators.none { it.view != null }) return drawn
            delay(FRAME_MS)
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

        /** How long a view that has not drawn yet is waited for. */
        const val FIRST_FRAME_MS = 1_000L

        const val FRAME_MS = 16L
    }
}
