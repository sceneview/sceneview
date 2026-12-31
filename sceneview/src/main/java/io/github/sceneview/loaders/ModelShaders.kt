package io.github.sceneview.loaders

import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.MainThread
import com.google.android.filament.Engine
import com.google.android.filament.Engine.FeatureState
import com.google.android.filament.Material
import com.google.android.filament.VertexBuffer.VertexAttribute
import com.google.android.filament.View
import com.google.android.filament.gltfio.isReleased
import io.github.sceneview.EngineRenderInvalidators
import io.github.sceneview.isValid
import io.github.sceneview.material.materialOrNull
import io.github.sceneview.onScreenFor
import io.github.sceneview.model.Model
import kotlinx.coroutines.CompletableDeferred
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
 * ([Engine.compile] reads them from the view), plus its depth program, skinned for a material
 * of skinned or morphed meshes, rigid for a material of rigid ones, both only for a material of
 * both: a program nobody draws is built on the same single compiler thread, ahead of the ones the
 * model waits for (a skinned model asked for twice its programs in 4.84 and 4.85; asking for one
 * showed a skinned fox 0.2 s sooner on a Galaxy A05s). `Material.compile` is not used: it takes families of variants, a dozen
 * programs for the one that is drawn.
 *
 * Only a picture that was on screen when the model was asked for is protected: the scene somebody
 * is looking at when they pick another model. It is the scene of the `SceneView` or `ARSceneView`
 * given this loader: an engine is shared by every screen, and the frames of another screen, or of
 * a paused one, say nothing of the one the model is for. A model asked for with its screen, before a frame
 * of it shows, is handed out as soon as it is loaded and its programs are built at its first
 * draw: there the wait only showed the first model later, by 0.3 to 0.6 s on the emulator trials
 * of #3717, the scene's own programs having held the picture just before anyway. Filament also
 * only knows a view's lights once it has drawn.
 *
 * Nothing is waited for either when the driver cannot compile beside the frames (Filament then
 * answers at once and compiles at the first draw, as before). The wait is bounded, and a program
 * that is not ready when the model is handed out is built at its first draw, as before.
 */
internal class ModelShaders(private val engine: Engine, private val modelLoader: ModelLoader) {

    /** `false` hands every model out as soon as it is loaded: [ModelLoader.compileShadersAhead]. */
    var enabled = true

    // A backend that never answers would cost every load the whole wait: after one unanswered
    // wait nothing more is asked, until an answer shows it was only slow.
    @Volatile
    private var silent = false

    // The waits of the loads that are preparing now. Main thread.
    private val inFlight = ArrayList<CompletableDeferred<Unit>>()

    /**
     * The views that have submitted two frames, among those of the composables given this loader:
     * another screen of the same engine does not count. Taken when a load starts, for [prepare].
     */
    fun viewsOnScreen(): List<View> =
        if (!enabled || silent) emptyList()
        else EngineRenderInvalidators.views(engine).onScreenFor(modelLoader).mapNotNull { it.view }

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
        // An instanced model asked for with no instance has no renderable, and no instance to read.
        if (model.renderableEntities.isEmpty()) return
        val materials = materialUses(model)
        if (materials.isEmpty()) return
        // The scene of a view can be destroyed one loop before the view leaves: that view is skipped.
        val requests = views.mapNotNull { view ->
            runCatching { view.receivesShadows() }.getOrNull()
                ?.let { view to if (it) FeatureState.ENABLED else FeatureState.DISABLED }
        }
        if (requests.isEmpty()) return
        // Two loads can ask for the same new program: Filament answers the second one at once,
        // the program still building for the first. So a load also waits for those begun before it.
        val earlier = inFlight.toList()
        val mine = CompletableDeferred<Unit>()
        inFlight += mine
        val built = try {
            withTimeoutOrNull(BUDGET_MS) {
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
                        // Filament answers each request for what that request added to the queue,
                        // at once when it added nothing: all of them are waited for.
                        var unanswered = requests.size * materials.size
                        val skinningOf = materials.associateWith { it.skinning }
                        val answer = Runnable {
                            silent = false
                            if (--unanswered == 0 && continuation.isActive) continuation.resume(Unit)
                        }
                        for ((view, shadows) in requests) {
                            for ((use, skinning) in skinningOf) {
                                engine.compile(
                                    Material.CompilerPriorityQueue.HIGH, use.material, view, shadows, skinning,
                                    handler, answer,
                                )
                            }
                        }
                        engine.flush()
                        modelLoader.onShadersSubmittedForTest?.invoke()
                    }
                    earlier.forEach { it.await() }
                    frames.cancel()
                }
            }
        } finally {
            inFlight -= mine
            mine.complete(Unit)
        }
        if (built == null) {
            silent = true
            Log.w(TAG, "Shaders not built after $BUDGET_MS ms: the model is shown without waiting further")
        }
    }

    /**
     * The materials [model] is drawn with, and whether by skinned or morphed meshes, by rigid
     * ones, or by both: Filament draws the first with another program than the second.
     *
     * Filament does not say whether a renderable is skinned. gltfio skins the meshes of the nodes
     * that have a skin, and those carry bone indices: a mesh with bone indices in a model with
     * skins is taken as skinned. Where that is wrong, the program is built at its first draw.
     */
    private fun materialUses(model: Model): Collection<MaterialUse> {
        val renderables = engine.renderableManager
        val hasSkins = model.instance.skinCount > 0
        val uses = LinkedHashMap<Long, MaterialUse>()
        for (entity in model.renderableEntities) {
            val renderable = renderables.getInstance(entity)
            if (renderable == 0) continue
            val morphed = renderables.getMorphTargetCount(renderable) > 0
            for (primitive in 0 until renderables.getPrimitiveCount(renderable)) {
                val material = renderables.getMaterialInstanceAt(renderable, primitive).materialOrNull ?: continue
                val use = uses.getOrPut(material.nativeObject) { MaterialUse(material) }
                val skinned = morphed ||
                    (hasSkins && VertexAttribute.BONE_INDICES in renderables.getEnabledAttributesAt(renderable, primitive))
                if (skinned) use.skinned = true else use.rigid = true
            }
        }
        return uses.values
    }

    private class MaterialUse(val material: Material) {
        var skinned = false
        var rigid = false
        val skinning: FeatureState
            get() = skinningFor(skinned, rigid)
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

    internal companion object {
        /** The skinning to ask [Engine.compile] for, for a material of [skinned] and [rigid] meshes. */
        fun skinningFor(skinned: Boolean, rigid: Boolean): FeatureState = when {
            skinned && rigid -> FeatureState.INDETERMINATE
            skinned -> FeatureState.ENABLED
            else -> FeatureState.DISABLED
        }

        private const val TAG = "ModelShaders"

        /**
         * The longest a model is held back for its programs. Past it the model is shown and the
         * programs still missing are built at their first draw: the work done is not lost.
         */
        private const val BUDGET_MS = 3_000L

        private const val FRAME_MS = 16L
    }
}
