package io.github.sceneview.model

import com.google.android.filament.Box
import io.github.sceneview.Aabb
import io.github.sceneview.FitMode
import io.github.sceneview.framingProbes
import io.github.sceneview.loaders.GltfAnimationData
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import io.github.sceneview.math.times
import io.github.sceneview.toAabb
import io.github.sceneview.union
import java.util.WeakHashMap

/**
 * Separate sampled pose boxes, in model space when returned by [Model.animationEnvelope].
 * [bounds] is their union for measuring size; framing fits each pose separately, never that union.
 *
 * Boxes are copied on input and output: changing a Filament [Box] cannot corrupt a cached result.
 * The first pose of a computed envelope is the rest box, followed by the requested samples.
 */
class AnimationEnvelope(poses: List<Box>) {
    internal val poseBounds: List<Aabb> = poses.map { it.toAabb() }.also {
        require(it.isNotEmpty()) { "An envelope needs at least one pose" }
    }
    private val unionBounds = poseBounds.union()

    /** Each pose as its own box, including the rest box. Returns fresh, caller-owned boxes. */
    val poses: List<Box> get() = poseBounds.map { it.toBox() }

    /** Union of all poses. Do not use its probes to fit an animated silhouette. */
    val bounds: Box get() = unionBounds.toBox()

    /**
     * Re-expresses every pose through [transform], re-boxing its eight transformed corners.
     * Pass a model node's `worldTransform` (read on the main thread) before world-space framing.
     * This operation itself is pure Kotlin and preserves the separation between poses.
     */
    fun transformed(transform: Transform): AnimationEnvelope = AnimationEnvelope(poseBounds.map { box ->
        val corners = box.framingProbes(FitMode.Corners).map { transform * it }
        if (corners.isEmpty()) box.toBox() else Aabb.fromMinMax(
            Position(corners.minOf { it.x }, corners.minOf { it.y }, corners.minOf { it.z }),
            Position(corners.maxOf { it.x }, corners.maxOf { it.y }, corners.maxOf { it.z })
        ).toBox()
    })
}

private fun Aabb.toBox() = Box(center.x, center.y, center.z, halfExtent.x, halfExtent.y, halfExtent.z)

/**
 * Estimates a skinned clip's occupied volume without an Animator or another native instance.
 *
 * `ModelLoader` retains only node transforms and animation accessor arrays before releasing the
 * source buffers. Sampling is lazy, pure Kotlin, safe on a worker thread after loading, and cached
 * per model, clip and sample count (the most recent eight requests). [samples] is clamped to 2–120;
 * samples are evenly spaced from zero through the clip's last key, endpoints included.
 * Preparation is bounded to 4 MiB of keyframe floats, 4096 source nodes and 256 clips; models
 * exceeding those limits fall back. The bundled Fox retains 43,628 bytes of primitive arrays,
 * excluding object headers and strings (JVM fixture, 2026-11-28; not an Android heap measurement).
 *
 * Each pose encloses its joints and renderable origins plus the rest mesh's overhang beyond their
 * rest extent on each of the six faces. This **flesh-margin heuristic** is not vertex skinning: it
 * does not prove containment of moving flesh, morph targets or unsampled extrema. Rigid animated
 * renderables and their animated ancestors are sampled with the skeleton. LINEAR rotations use
 * shortest-path slerp; STEP and CUBICSPLINE follow glTF interpolation.
 *
 * No skin, no clip, an unknown [clip], unsupported animation data (sparse, meshopt or embedded
 * data-URI accessors), or a parse/sample failure returns only [restPoseBoundingBox]. Models made
 * outside `ModelLoader` also fall back; that case reads Filament's box and requires the main thread.
 * `SceneView(autoFitContent = true)` automatically selects this envelope and silhouette fitting
 * when every rendered model is fully skinned and animated and no other content renders. Clips whose
 * channels retain a composed pose are sampled together; a later clip that replaces every earlier
 * channel discards that earlier pose. Pass `FitMode.Corners` to opt out of automatic selection.
 */
fun Model.animationEnvelope(clip: Int = 0, samples: Int = 24): AnimationEnvelope =
    AnimationEnvelopes[this]?.envelope(clip, samples) ?: AnimationEnvelope(listOf(restPoseBoundingBox))

/** [animationEnvelope] selected by the exact glTF clip name; an unknown name returns the rest box. */
fun Model.animationEnvelope(clip: String, samples: Int = 24): AnimationEnvelope =
    AnimationEnvelopes[this]?.let { it.envelope(it.data?.clipIndex(clip) ?: -1, samples) }
        ?: AnimationEnvelope(listOf(restPoseBoundingBox))

/**
 * Estimates the occupied volume of every listed animation clip while keeping every sampled pose
 * as a separate box. The rest-pose box appears once, first. Empty collections and collections
 * containing only unknown clips return the rest-pose box.
 *
 * This has the same sampling, fallback, caching and threading contract as
 * [animationEnvelope] for one clip.
 */
fun Model.animationEnvelope(clips: Collection<Int>, samples: Int = 24): AnimationEnvelope =
    AnimationEnvelopes[this]?.envelope(clips, samples)
        ?: AnimationEnvelope(listOf(restPoseBoundingBox))

/** Internal composed-pose sampler used by automatic framing. */
internal fun Model.composedAnimationEnvelope(
    clips: Collection<Int>,
    samples: Int = 24,
): AnimationEnvelope = AnimationEnvelopes[this]?.composedEnvelope(clips, samples)
    ?: AnimationEnvelope(listOf(restPoseBoundingBox))

/** Whether every renderable-affecting channel in [clips] is represented by the sampler. */
internal fun Model.animationEnvelopeCovers(clips: Collection<Int>): Boolean =
    AnimationEnvelopes[this]?.data?.coversRenderables(clips) == true

/** Rigid parts keep the whole asset on the conservative corner-fitting path. */
internal val Model.isFullySkinnedForAnimationEnvelope: Boolean
    get() = AnimationEnvelopes[this]?.data?.isFullySkinned == true

/** Whether [covering] replaces every renderable-affecting channel written by [covered]. */
internal fun Model.animationClipReplaces(covering: Int, covered: Int): Boolean =
    AnimationEnvelopes[this]?.data?.replaces(covering, covered) == true

/** Does not retain the model, JSON, source buffers, resource resolver or native handles. */
internal object AnimationEnvelopes {
    private val models = WeakHashMap<Model, Entry>()

    @Synchronized
    fun record(model: Model, data: GltfAnimationData?) {
        record(model, data, model.restPoseBoundingBox)
    }

    @Synchronized
    internal fun record(model: Model, data: GltfAnimationData?, restPoseBoundingBox: Box) {
        models[model] = Entry(data, AnimationEnvelope(listOf(restPoseBoundingBox)))
    }

    @Synchronized
    operator fun get(model: Model): Entry? = models[model]

    @Synchronized
    fun forget(model: Model) { models.remove(model) }

    internal class Entry(val data: GltfAnimationData?, private val rest: AnimationEnvelope) {
        private val cache by lazy { LinkedHashMap<Pair<Int, Int>, AnimationEnvelope>(8, 0.75f, true) }
        private val composedCache by lazy {
            LinkedHashMap<Pair<List<Int>, Int>, AnimationEnvelope>(8, 0.75f, true)
        }

        @Synchronized
        fun envelope(clip: Int, samples: Int): AnimationEnvelope {
            if (data == null) return rest
            val key = clip to samples.coerceIn(2, 120)
            return cache.getOrPut(key) {
                val result = try {
                    data.sample(clip, key.second, rest.bounds) ?: rest
                } catch (_: RuntimeException) {
                    rest
                }
                if (cache.size >= 8) cache.remove(cache.keys.first())
                result
            }
        }

        @Synchronized
        fun envelope(clips: Collection<Int>, samples: Int): AnimationEnvelope {
            val poses = mutableListOf(rest.poseBounds.first())
            clips.forEach { clip ->
                val sampled = envelope(clip, samples)
                if (sampled !== rest) poses += sampled.poseBounds.drop(1)
            }
            return AnimationEnvelope(poses.map { it.toBox() })
        }

        @Synchronized
        fun composedEnvelope(clips: Collection<Int>, samples: Int): AnimationEnvelope {
            if (data == null) return rest
            val key = clips.distinct() to samples.coerceIn(2, 120)
            return composedCache.getOrPut(key) {
                val result = try {
                    data.sampleComposed(key.first, key.second, rest.bounds) ?: rest
                } catch (_: RuntimeException) {
                    rest
                }
                if (composedCache.size >= 8) composedCache.remove(composedCache.keys.first())
                result
            }
        }
    }
}
