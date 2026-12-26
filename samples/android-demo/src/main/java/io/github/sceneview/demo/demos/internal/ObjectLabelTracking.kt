package io.github.sceneview.demo.demos.internal

import kotlin.math.hypot

/**
 * Detector output reduced to the fields needed for stable label association and placement.
 * Coordinates are detector-output pixels; [bottomY] is the lower edge of the bounding box, where
 * the object meets its support.
 */
internal data class ObjectLabelObservation(
    val trackingId: Int?,
    val label: String,
    val confidence: Float,
    val centerX: Float,
    val centerY: Float,
    val bottomY: Float = centerY,
)

/** One associated detector track and its current render payload. */
internal data class ObjectLabelTrack<T>(
    val key: String,
    val observation: ObjectLabelObservation,
    val payload: T?,
    val missedPasses: Int,
)

private const val EXPIRY_PASSES = 3
private const val FALLBACK_DISTANCE_PX = 160f
private const val MAX_TRACKS = 6

/**
 * Associates ML Kit tracking IDs (or nearest same-label fallbacks) and owns payload disposal.
 *
 * `createPayload` receives the track's previous payload. Returning that same instance keeps it
 * (nothing is disposed), returning a different one replaces and disposes the previous payload,
 * and returning `null` means the object could not be placed on this pass.
 *
 * A payload is retained briefly to absorb flicker, then disposed after [EXPIRY_PASSES]
 * consecutive passes that did not confirm it — the object was not detected, or it was detected
 * but `createPayload` returned `null`. The second case matters: an object moved to where no
 * surface is known must not leave its label behind at the old place for as long as it stays
 * in view. Such a track survives without a payload and gets one on the next pass that can
 * place it.
 */
internal class ObjectLabelTracker<T>(private val dispose: (T) -> Unit) {
    private val tracks = linkedMapOf<String, ObjectLabelTrack<T>>()
    private var nextFallbackId = 0L

    fun reconcile(
        observations: List<ObjectLabelObservation>,
        createPayload: (observation: ObjectLabelObservation, previous: T?) -> T?,
    ): List<ObjectLabelTrack<T>> {
        val usedKeys = mutableSetOf<String>()
        observations.forEach { observation ->
            val key = observation.trackingId?.let { "tracking:$it" }
                ?: nearestFallbackKey(observation, usedKeys)
                ?: "fallback:${nextFallbackId++}"
            if (!usedKeys.add(key)) return@forEach

            val previous = tracks[key]
            val old = previous?.payload
            val placed = createPayload(observation, old)
            // A pass that could not place the object does not confirm where its payload is:
            // it counts toward expiry like a pass that did not see the object at all.
            val missed = if (previous != null && old != null && placed == null) previous.missedPasses + 1 else 0
            val payload = placed ?: old.takeIf { missed < EXPIRY_PASSES }
            if (old != null && payload !== old) dispose(old)
            tracks[key] = ObjectLabelTrack(key, observation, payload, missedPasses = if (payload == null) 0 else missed)
        }

        for (key in tracks.keys - usedKeys) {
            val track = tracks.getValue(key)
            val missed = track.missedPasses + 1
            if (missed < EXPIRY_PASSES) tracks[key] = track.copy(missedPasses = missed) else drop(key)
        }
        while (tracks.size > MAX_TRACKS) drop(tracks.keys.first())
        return tracks.values.toList()
    }

    private fun drop(key: String) {
        tracks.remove(key)?.payload?.let(dispose)
    }

    /**
     * Drops every track without disposing its payload: for when the payloads' owner is already
     * going away and releases them itself. An ARCore session closed by Back (#4775) releases its
     * anchors on its teardown thread; detaching them from the main thread at the same time
     * would be two native calls into one closing session.
     */
    fun forgetAll() {
        tracks.clear()
    }

    private fun nearestFallbackKey(
        observation: ObjectLabelObservation,
        usedKeys: Set<String>,
    ): String? = tracks.values
        .asSequence()
        .filter { it.key.startsWith("fallback:") }
        .filter { it.key !in usedKeys && it.observation.label == observation.label }
        .map { track ->
            track.key to hypot(
                track.observation.centerX - observation.centerX,
                track.observation.centerY - observation.centerY,
            )
        }
        .filter { (_, distance) -> distance <= FALLBACK_DISTANCE_PX }
        .minByOrNull { (_, distance) -> distance }
        ?.first
}
