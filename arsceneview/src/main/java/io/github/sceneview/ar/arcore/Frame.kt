package io.github.sceneview.ar.arcore

import android.media.Image
import android.util.Log
import com.google.ar.core.AugmentedFace
import com.google.ar.core.AugmentedImage
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.SemanticLabel
import com.google.ar.core.Session
import com.google.ar.core.StreetscapeGeometry
import com.google.ar.core.Trackable
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.DeadlineExceededException
import com.google.ar.core.exceptions.FatalException
import com.google.ar.core.exceptions.NotTrackingException
import com.google.ar.core.exceptions.NotYetAvailableException
import com.google.ar.core.exceptions.ResourceExhaustedException
import dev.romainguy.kotlin.math.Ray
import io.github.sceneview.utils.fps
import io.github.sceneview.utils.intervalSeconds

/**
 * Similar to [Frame.hitTest], but takes an arbitrary ray in world space coordinates instead of a
 * screen-space point.
 *
 * Note: When using [Session.Feature.FRONT_CAMERA], the returned hit result list will always be
 * empty, as the camera is not [TrackingState.TRACKING]. Hit testing against tracked faces is not
 * currently supported.
 *
 * @param ray a ray containing an origin and direction in world space coordinates. Does not have to
 * be normalized.
 *
 * @return an ordered list of intersections with scene geometry, nearest hit first
 */
fun Frame.hitTest(ray: Ray): List<HitResult> {
    val origin = ray.origin.toFloatArray()
    val direction = ray.direction.toFloatArray()
    return hitTest(origin, 0, direction, 0)
}

/**
 * Returns whether [trackable] is among the [T] trackables updated by this frame.
 *
 * Use it to skip work for a trackable ARCore did not touch this frame:
 * ```kotlin
 * if (frame.hasUpdatedTrackable(plane)) node.update(plane)
 * ```
 *
 * **One trackable per frame, not a loop.** Every call re-acquires the whole updated set from
 * ARCore and builds a fresh Java wrapper per trackable, each of which overrides `finalize()` to
 * release its native reference. Calling this once per plane inside `onSessionUpdated` turns 8
 * planes at 60 fps into ~3 800 finalizable objects a second. Hoist the collection instead:
 *
 * ```kotlin
 * val updated = frame.getUpdatedPlanes()
 * planes.forEach { if (it in updated) node.update(it) }
 * ```
 *
 * For the collection itself, use [getUpdatedTrackables] or one of its typed shortcuts
 * ([getUpdatedPlanes], [getUpdatedAugmentedImages], …).
 */
inline fun <reified T : Trackable> Frame.hasUpdatedTrackable(trackable: T): Boolean =
    getUpdatedTrackables(T::class.java).contains(trackable)

/**
 * Returns all updated [Trackable]s of any type for this frame.
 */
fun Frame.getUpdatedTrackables() = getUpdatedTrackables(Trackable::class.java)

/**
 * Retrieve the frame tracked Planes.
 */
fun Frame.getUpdatedPlanes() = getUpdatedTrackables(Plane::class.java)

/**
 * Retrieve if the frame is currently tracking a plane.
 *
 * @return true if the frame is tracking at least one plane.
 */
fun Frame.isTrackingPlane() = getUpdatedPlanes().any {
    it.trackingState == TrackingState.TRACKING
}

/**
 * Retrieve the frame tracked Augmented Images.
 */
fun Frame.getUpdatedAugmentedImages() = getUpdatedTrackables(AugmentedImage::class.java)

/**
 * Retrieve the frame tracked Augmented Faces.
 */
fun Frame.getUpdatedAugmentedFaces() = getUpdatedTrackables(AugmentedFace::class.java)

/**
 * Retrieve the frame tracked Streetscape Geometries.
 */
fun Frame.getUpdatedStreetscapeGeometries() = getUpdatedTrackables(StreetscapeGeometry::class.java)

/**
 * Returns the time interval in seconds between this frame and [other].
 * If [other] is `null`, returns the interval from timestamp 0.
 */
fun Frame.intervalSeconds(other: Frame?): Double = timestamp.intervalSeconds(other?.timestamp)

/**
 * Returns the estimated frames per second between this frame and [other].
 * If [other] is `null`, returns the FPS from timestamp 0.
 */
fun Frame.fps(other: Frame?): Double = timestamp.fps(other?.timestamp)

/**
 * Acquires the **CPU camera image** for this frame in YUV_420_888 layout (#1733, #1737).
 *
 * Wraps [Frame.acquireCameraImage] — the standard ARCore entry-point for any custom computer
 * vision pipeline: ML Kit barcode / face / text / object detection, OpenCV processing, custom
 * temporal filters, screenshot helpers, etc. The resolution matches the active
 * [com.google.ar.core.CameraConfig], so apps that need 1080p / 60 FPS / depth-sensor-paired
 * configs should pair this accessor with the `cameraConfigFilter { … }` DSL on `ARSceneView`
 * (or pass a custom `sessionCameraConfig`).
 *
 * Returns `null`, never throws, when ARCore has no image to give for this frame:
 * - `NotYetAvailableException` — the first frames after session resume, or a paused session.
 * - `DeadlineExceededException` — this [Frame] is no longer ARCore's current frame. A frame
 *   stored in a field and read later (a button tap, a coroutine) is always stale by then, so
 *   **acquire inside `onSessionUpdated`, on the frame you were just handed**. The acquired
 *   [Image] stays valid after the frame moves on: hand it to a background thread and convert
 *   it there.
 * - `ResourceExhaustedException` — every slot of ARCore's CPU image pool is still held by
 *   images that were not closed yet. Close the previous image and try on a later frame.
 *
 * **The returned [Image] is caller-owned** — close it via `use { }` or an explicit
 * `image.close()` in a `finally` block. Failing to close leaks a native handle and every later
 * call returns `null` once the CPU image pool is exhausted (it is typically only 2–3 slots
 * deep).
 *
 * ```kotlin
 * onSessionUpdated = { _, frame ->
 *     frame.cameraImage()?.use { image ->
 *         // YUV_420_888 — image.planes[0] is the Y plane, [1] is U, [2] is V.
 *         // e.g. ML Kit: detector.process(InputImage.fromMediaImage(image, rotationDegrees))
 *         myCvPipeline.process(image)
 *     }
 * }
 * ```
 *
 * @see Frame.acquireCameraImage
 */
fun Frame.cameraImage(): Image? = acquireCpuImageOrNull { acquireCameraImage() }

/**
 * Runs [acquire] and maps ARCore's three "no image for this frame" exceptions to `null`:
 * `NotYetAvailableException` (warm-up), `DeadlineExceededException` (stale frame) and
 * `ResourceExhaustedException` (image pool full). Any other exception propagates.
 *
 * Shared by the CPU image accessors so a caller on the render thread never crashes on a
 * transient condition it cannot act on (Play vitals, 4.47.0: `DeadlineExceededException` from
 * `acquireCameraImage` on a stored frame).
 */
internal inline fun <T : Any> acquireCpuImageOrNull(acquire: () -> T): T? = try {
    acquire()
} catch (_: NotYetAvailableException) {
    null
} catch (_: DeadlineExceededException) {
    null
} catch (e: ResourceExhaustedException) {
    // Unlike the two cases above, a full pool usually means the caller leaks images (every
    // acquired Image must be closed). Returning null keeps the render thread alive; the warning
    // keeps the leak visible.
    Log.w(CPU_IMAGE_LOG_TAG, "CPU image pool exhausted: close every acquired Image", e)
    null
}

internal const val CPU_IMAGE_LOG_TAG = "SceneView.CpuImage"

/**
 * Acquires the smoothed full-resolution **depth** image (16-bit per pixel, ARGB_8888-packed
 * `DEPTH16` layout per ARCore docs) for this frame.
 *
 * Wraps [Frame.acquireDepthImage16Bits] — exposed publicly (#1771) so apps can drive
 * custom occlusion, physics raycasts, AR overlays gated on depth confidence, etc.
 *
 * Returns `null` when ARCore has no smoothed depth: the camera does not track yet, depth is not
 * computed yet, or the session runs another mode than
 * [com.google.ar.core.Config.DepthMode.AUTOMATIC]. A running session that switches from
 * `RAW_DEPTH_ONLY` keeps raw depth alone for a while: see [ARSession.configure].
 *
 * **The returned [Image] is caller-owned** — close it via `use { }` or an explicit
 * `image.close()` in a `finally` block. Failing to close will leak the native handle and
 * eventually throw `ResourceExhaustedException` when ARCore runs out of image slots.
 *
 * @see Frame.acquireDepthImage16Bits
 */
fun Frame.depthImage(): Image? = try {
    depthImageOrNull { acquireDepthImage16Bits() }
} catch (_: IllegalStateException) {
    null
}

/** ARCore has no depth until the camera tracks, nor before it has seen enough of the scene. */
private inline fun depthImageOrNull(acquire: () -> Image): Image? = try {
    acquire()
} catch (_: NotTrackingException) {
    null
} catch (_: NotYetAvailableException) {
    null
}

/**
 * Acquires the **raw, unsmoothed** depth image (16-bit per pixel) for this frame.
 *
 * Wraps [Frame.acquireRawDepthImage16Bits]. Higher temporal noise than [depthImage], but
 * preserves sharp edges and is the right input for confidence-filtered overlays or
 * custom temporal filtering.
 *
 * Returns `null` while the camera does not track, or depth is not yet available.
 * **Caller-owned** — close in `use { }`.
 *
 * @see Frame.acquireRawDepthImage16Bits
 */
fun Frame.rawDepthImage(): Image? = depthImageOrNull { acquireRawDepthImage16Bits() }

/**
 * Acquires the **per-pixel confidence** image (`Y8` format, 0..255) matching
 * [rawDepthImage] — higher values mean more confident depth estimate.
 *
 * Wraps [Frame.acquireRawDepthConfidenceImage]. Lets apps filter unreliable raw depth
 * samples (typical practice: discard pixels with confidence < 128).
 *
 * Returns `null` while the camera does not track, or depth is not yet available.
 * **Caller-owned** — close in `use { }`.
 *
 * @see Frame.acquireRawDepthConfidenceImage
 */
fun Frame.rawDepthConfidenceImage(): Image? = depthImageOrNull { acquireRawDepthConfidenceImage() }

/**
 * Acquires the **Scene Semantics label image** (`R8` 8-bit per pixel) for this frame — every
 * pixel of the live camera feed is classified into one of 12 outdoor classes via ARCore's
 * on-device ML model: [SemanticLabel.UNLABELED], [SemanticLabel.SKY], [SemanticLabel.BUILDING],
 * [SemanticLabel.TREE], [SemanticLabel.ROAD], [SemanticLabel.SIDEWALK], [SemanticLabel.TERRAIN],
 * [SemanticLabel.STRUCTURE], [SemanticLabel.OBJECT], [SemanticLabel.VEHICLE],
 * [SemanticLabel.PERSON], [SemanticLabel.WATER] (#1730).
 *
 * Wraps [Frame.acquireSemanticImage]. Each pixel byte is the ordinal of the matching
 * [SemanticLabel], in the order ARCore declares them — `0 UNLABELED`, `1 SKY`, `2 BUILDING`,
 * `3 TREE`, `4 ROAD`, `5 SIDEWALK`, `6 TERRAIN`, `7 STRUCTURE`, `8 OBJECT`, `9 VEHICLE`,
 * `10 PERSON`, `11 WATER` — so `SemanticLabel.values()[byte.toInt() and 0xFF]` decodes it.
 * Typical resolution is 256×144 regardless of the active [com.google.ar.core.CameraConfig].
 *
 * Requires [Config.SemanticMode.ENABLED] on the session. Outdoor scenes only — the model has
 * no indoor training data. On devices without the model the session silently downgrades to
 * `DISABLED` and this accessor returns `null` forever.
 *
 * Returns `null` if semantics are not yet available (`NotYetAvailableException` from ARCore) —
 * typically only for the first frame after session resume, or when semantics is disabled.
 *
 * **The returned [Image] is caller-owned** — close it via `use { }` or an explicit
 * `image.close()` in a `finally` block. Failing to close leaks a native handle and ARCore
 * will eventually throw `ResourceExhaustedException` after a couple of frames (the semantic
 * image pool is typically only 2–3 slots deep).
 *
 * ```kotlin
 * onSessionUpdated = { _, frame ->
 *     frame.semanticImage()?.use { image ->
 *         val buffer = image.planes[0].buffer  // R8 — one byte per pixel
 *         // Decode: SemanticLabel.values()[buffer.get(idx).toInt() and 0xFF]
 *     }
 * }
 * ```
 *
 * @see Frame.acquireSemanticImage
 * @see semanticConfidenceImage
 * @see semanticLabelFraction
 */
fun Frame.semanticImage(): Image? = try {
    acquireSemanticImage()
} catch (_: NotYetAvailableException) {
    null
}

/**
 * Acquires the **per-pixel semantic-confidence image** (`R8` 8-bit per pixel, 0..255) matching
 * [semanticImage] — higher values mean the ML model is more confident about the label assigned
 * to that pixel (#1730).
 *
 * Wraps [Frame.acquireSemanticConfidenceImage]. Lets apps filter unreliable semantic samples
 * (e.g. only react when `confidence > 128`).
 *
 * Same lifecycle and gating as [semanticImage] — requires [Config.SemanticMode.ENABLED]; returns
 * `null` when semantics is not yet available; the returned [Image] is **caller-owned** and must
 * be closed in `use { }`.
 *
 * @see Frame.acquireSemanticConfidenceImage
 */
fun Frame.semanticConfidenceImage(): Image? = try {
    acquireSemanticConfidenceImage()
} catch (_: NotYetAvailableException) {
    null
}

/**
 * Returns the fraction of pixels in the current frame classified as [label] — a value in
 * `[0f, 1f]` where `1f` means every pixel carries that label and `0f` means none do (#1730).
 *
 * Wraps [Frame.getSemanticLabelFraction]. ARCore computes this cheaply on the GPU, so it's the
 * recommended way to answer "is there a lot of sky / road / vehicle in view right now?"
 * without acquiring and walking the full [semanticImage] CPU-side.
 *
 * Returns `0f` when:
 *  - [Config.SemanticMode.ENABLED] is not set on the session — including when the device does
 *    not support Scene Semantics at all and [ARSession.configure] fell the mode back to
 *    [Config.SemanticMode.DISABLED],
 *  - the frame has not yet received a semantic update (typical for the first frame after
 *    resume), or
 *  - no pixel in the frame carries the [label] (which is the actual semantic meaning).
 *
 * `0f` is the safe default for the not-yet-available case because semantic-aware placement
 * rules ("place models only on TERRAIN") naturally treat absence as "don't place yet".
 *
 * ```kotlin
 * onSessionUpdated = { _, frame ->
 *     val skyFraction = frame.semanticLabelFraction(SemanticLabel.SKY)
 *     val groundFraction = frame.semanticLabelFraction(SemanticLabel.TERRAIN)
 *     // Adapt placement / lighting / UX based on what the scene contains.
 * }
 * ```
 *
 * @see Frame.getSemanticLabelFraction
 * @see semanticImage
 */
fun Frame.semanticLabelFraction(label: SemanticLabel): Float = try {
    getSemanticLabelFraction(label)
} catch (_: NotYetAvailableException) {
    0f
} catch (_: FatalException) {
    // ARCore reports "this session has no semantics" as AR_ERROR_FATAL, not as
    // NotYetAvailable — so the `SemanticMode` case documented above only held on devices that
    // support Scene Semantics in the first place. Everywhere else this threw once per frame.
    // Measured on a Pixel 4a (2026-08-14): `ar-people-occlusion` logged 44 FatalException
    // stack traces in 9 seconds, `ar-scene-semantics` 7 more. The session itself is healthy —
    // `ARSession.configure` had already fallen `semanticMode` back to DISABLED because the
    // device lacks the model, and every other frame API kept working for the whole run.
    // Swallowing it here cannot hide a genuinely dead session: the next `session.update()`
    // raises the same fatal through the normal error path.
    0f
}
