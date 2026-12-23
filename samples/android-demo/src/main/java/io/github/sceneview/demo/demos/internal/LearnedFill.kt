package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.demos.internal.model.ModelPhotos
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * What a network sees in one of the scan's photos: relative inverse depth, larger is nearer, on
 * [LearnedFill.GRID_W] × [LearnedFill.GRID_H] cells over the whole upright photo, rows top first.
 * `null` when it could not be read.
 */
internal fun interface PhotoDepth {
    fun inverseDepth(photo: BakePhoto): FloatArray?
}

/**
 * Completes a scan's surfels from its photos (#5059): ARCore's depth has nothing on a plain door, a
 * white wall or a plant's leaves, which the photos show. A network's depth ([PhotoDepth]) has no
 * scale of its own, so each photo's is fitted on the surfels seen from where it was taken; a photo
 * they do not agree with is left out. The fitted photos are fused together, and only what lies
 * away from every measured surfel is added, unless other photos of that place see past it: the
 * measured scan is never moved nor covered.
 *
 * What is added is an estimate. It goes in the model, never in a measurement: plans, dimensions and
 * "Will it fit" go on reading the scan's own surfels.
 *
 * Pure Kotlin, off the main thread. Two photos at most are held decoded at a time.
 */
internal object LearnedFill {
    const val GRID_W = 144
    const val GRID_H = 256

    /** Photos read at most, spread over the scan: on the real scans, more add next to nothing. */
    const val MAX_PHOTOS = 100

    /** Fewer surfels than this added are not worth a new model. */
    private const val MIN_ADDED = 500

    /** A learned point nearer than this to a measured one is left out. */
    private const val GAP_M = 0.06f

    /** How far a photo's depth is read: past it, a small error of the fit is a big one in metres. */
    private const val FAR_M = 4f

    /** How much further than the furthest surfel it was fitted on a photo's depth is trusted. */
    private const val BEYOND_FIT = 1.25f

    /** Two cells whose depths differ by more than this share are two surfaces, with none between. */
    private const val EDGE = 0.06f

    /** A photo's depth within this share of a point's is that point's. */
    private const val SAME = 0.08f

    /** A point is left out when the photos that see past it are more than this times those that see it. */
    private const val RATIO = 0.5f
    private const val MAX_BYTES = 24L * 1024 * 1024
    private const val MIN_WEIGHT = 0.5f
    private const val NEAR_M = 0.15f
    private const val MM_PER_M = 1000f
    private const val OPAQUE = 0xFF shl 24

    /**
     * [cloud] with what [depth] adds to it from [photos]; `null` when no photo agrees with the scan
     * or there is nothing to add. [progress] hears the photos read, of how many, before each, and
     * may throw to stop. The scan is read in up to [MAX_PHOTOS] runs of photos, the sharpest of
     * each, runs far apart first: when [goOn] says to stop early the whole scan has been seen,
     * more coarsely.
     */
    fun complete(
        cloud: DenseCloud,
        photos: ModelPhotos,
        depth: PhotoDepth,
        goOn: () -> Boolean = { true },
        progress: (read: Int, of: Int) -> Unit = { _, _ -> },
    ): DenseCloud? = fused(cloud, photos, depth, goOn, progress)?.let { added(cloud, it) }

    /**
     * What [complete] reads: [photos]' depths, fitted on [cloud], fused. [depth] is not used after
     * it, so a network can be let go before [added] works.
     */
    fun fused(
        cloud: DenseCloud,
        photos: ModelPhotos,
        depth: PhotoDepth,
        goOn: () -> Boolean = { true },
        progress: (read: Int, of: Int) -> Unit = { _, _ -> },
    ): Learned? {
        if (cloud.normals == null || cloud.count == 0) return null
        val runs = runs(photos.photos.size)
        val tsdf = RerunTsdf(maxBytes = MAX_BYTES)
        val views = ArrayList<View>()
        for ((read, run) in runs.withIndex()) {
            progress(read, runs.size)
            if (!goOn()) break
            val photo = sharpest(run.asSequence().mapNotNull { photos.photos[it].load() }) ?: continue
            val inverse = depth.inverseDepth(photo) ?: continue
            val frame = frame(cloud, photos.lens, photo, inverse) ?: continue
            tsdf.integrate(frame, minConfidence = 1, farM = FAR_M)
            views += View(frame.pose, frame.depthMm)
        }
        progress(runs.size, runs.size)
        return if (tsdf.blockCount > 0) Learned(tsdf, views, photos.lens) else null
    }

    /** The photos' depths, fused, and each as it was fitted. */
    class Learned internal constructor(internal val tsdf: RerunTsdf, internal val views: List<View>, internal val lens: ReplayLens)

    /** One photo's depth, millimetres, `0` where it has none and [BEYOND] past what it is trusted for: 72 KB. */
    internal class View(pose: DebugPose, val depthMm: ShortArray) {
        val eye = pose
        private val toCamera = DebugPose(0f, 0f, 0f, -pose.qx, -pose.qy, -pose.qz, pose.qw)

        // The camera's axes in the scan: read once per point and photo, millions of times.
        val right = axis { it.x }
        val up = axis { it.y }
        val back = axis { it.z }

        private fun axis(of: (Vec3) -> Float) = floatArrayOf(
            of(toCamera.rotate(1f, 0f, 0f)),
            of(toCamera.rotate(0f, 1f, 0f)),
            of(toCamera.rotate(0f, 0f, 1f)),
        )
    }

    /** [cloud] with what [learned] holds away from it; `null` when that is nothing. [step] is called along the way, and may throw to stop. */
    fun added(cloud: DenseCloud, learned: Learned, step: () -> Unit = {}): DenseCloud? =
        joined(cloud, RerunMarchingCubes.extractWhole(learned.tsdf, MIN_WEIGHT).mesh, learned, step)

    /**
     * Whether too many photos see past ([x], [y], [z]) for something to be there ([RATIO]). The fusion only looks
     * near each photo's surface, so a scrap one photo puts in the air — at the edge of a table, on
     * a depth a little off — stays in it, however many others look through that place.
     */
    private fun seenThrough(learned: Learned, x: Float, y: Float, z: Float): Boolean {
        var past = 0
        var there = 0
        for (view in learned.views) {
            val dx = x - view.eye.x
            val dy = y - view.eye.y
            val dz = z - view.eye.z
            val away = -(view.back[0] * dx + view.back[1] * dy + view.back[2] * dz)
            if (away < NEAR_M || away > FAR_M) continue
            val side = view.right[0] * dx + view.right[1] * dy + view.right[2] * dz
            val height = view.up[0] * dx + view.up[1] * dy + view.up[2] * dz
            val u = ((side / away / learned.lens.halfWidthPerDepth + 1f) * GRID_W / 2).toInt()
            val v = ((1f - height / away / learned.lens.halfHeightPerDepth) * GRID_H / 2).toInt()
            if (u !in 0 until GRID_W || v !in 0 until GRID_H) continue
            val seen = view.depthMm[v * GRID_W + u] / MM_PER_M
            if (seen == 0f) continue
            if (seen > away * (1 + SAME)) past++ else if (seen > away * (1 - SAME)) there++
        }
        return past > there * RATIO
    }

    /** [count] photos in at most [MAX_PHOTOS] even runs, in an order where any first few are spread over all. */
    fun runs(count: Int): List<IntRange> {
        val n = min(count, MAX_PHOTOS)
        if (n == 0) return emptyList()
        val bits = Int.SIZE_BITS - Integer.numberOfLeadingZeros(n - 1)
        return (0 until (1 shl bits))
            .map { if (bits == 0) 0 else Integer.reverse(it) ushr (Int.SIZE_BITS - bits) }
            .filter { it < n }
            .map { it * count / n until (it + 1) * count / n }
    }

    /** The photo of [photos] with the most fine detail: a phone moving fast blurs the others. */
    private fun sharpest(photos: Sequence<BakePhoto>): BakePhoto? = photos.maxByOrNull(::sharpness)

    /** How much a photo's brightness varies from one sample to the next (the variance of its Laplacian). */
    private fun sharpness(photo: BakePhoto): Float {
        val luma = FloatArray(SHARP_W * SHARP_H) { i ->
            val c = photo.argb[(i / SHARP_W * photo.height / SHARP_H) * photo.width + i % SHARP_W * photo.width / SHARP_W]
            RED_SHARE * (c shr 16 and 0xFF) + GREEN_SHARE * (c shr 8 and 0xFF) + BLUE_SHARE * (c and 0xFF)
        }
        var sum = 0.0
        var squares = 0.0
        for (y in 1 until SHARP_H - 1) {
            for (x in 1 until SHARP_W - 1) {
                val i = y * SHARP_W + x
                val v = 4 * luma[i] - luma[i - 1] - luma[i + 1] - luma[i - SHARP_W] - luma[i + SHARP_W]
                sum += v
                squares += v * v
            }
        }
        val n = (SHARP_W - 2) * (SHARP_H - 2)
        return (squares / n - (sum / n) * (sum / n)).toFloat()
    }

    /** [photo]'s depth in metres, fitted on the surfels it sees; `null` when they do not agree. */
    private fun frame(cloud: DenseCloud, lens: ReplayLens, photo: BakePhoto, inverse: FloatArray): DepthFrame? {
        val fit = InverseDepthFit.of(inverse, anchors(cloud, photo.pose, lens)) ?: return null
        val metres = FloatArray(GRID_W * GRID_H) { fit.metres(inverse[it]) }
        val far = min(FAR_M, fit.furthest * BEYOND_FIT)
        val trust = (1f - fit.error / FIT_ERROR_SCALE).coerceIn(MIN_TRUST, 1f)
        val depthMm = ShortArray(metres.size)
        val confidence = ByteArray(metres.size)
        val colors = IntArray(metres.size)
        for (y in 1 until GRID_H - 1) {
            for (x in 1 until GRID_W - 1) {
                val i = y * GRID_W + x
                val z = metres[i]
                if (z == 0f || z > far) {
                    // Not fused, but what is close there is seen past. `confidence` stays 0.
                    depthMm[i] = BEYOND
                    continue
                }
                if (z < NEAR_M) continue
                val step = max(
                    abs(1 / metres[i - 1] - 1 / metres[i + 1]),
                    abs(1 / metres[i - GRID_W] - 1 / metres[i + GRID_W]),
                ) * z
                // Not `>=`: a neighbour with no depth makes it NaN or infinite.
                if (!(step < EDGE)) continue
                depthMm[i] = (z * MM_PER_M).toInt().toShort()
                confidence[i] = (trust / max(1f, z) * MAX_CONFIDENCE).toInt().coerceIn(1, MAX_CONFIDENCE).toByte()
                colors[i] = photo.argb[(y * photo.height / GRID_H) * photo.width + x * photo.width / GRID_W] or OPAQUE
            }
        }
        return DepthFrame(
            width = GRID_W,
            height = GRID_H,
            depthMm = depthMm,
            confidence = confidence,
            colors = colors,
            fx = GRID_W / (2 * lens.halfWidthPerDepth),
            fy = GRID_H / (2 * lens.halfHeightPerDepth),
            cx = GRID_W / 2f - HALF,
            cy = GRID_H / 2f - HALF,
            pose = photo.pose,
        )
    }

    /** The depth of the nearest surfel at each cell of the photo taken at [pose], `0` where none is seen. */
    private fun anchors(cloud: DenseCloud, pose: DebugPose, lens: ReplayLens): FloatArray {
        val normals = checkNotNull(cloud.normals)
        val toCamera = DebugPose(0f, 0f, 0f, -pose.qx, -pose.qy, -pose.qz, pose.qw)
        val focal = GRID_W / (2 * lens.halfWidthPerDepth)
        val out = FloatArray(GRID_W * GRID_H)
        for (i in 0 until cloud.count) {
            val dx = cloud.positions[i * 3] - pose.x
            val dy = cloud.positions[i * 3 + 1] - pose.y
            val dz = cloud.positions[i * 3 + 2] - pose.z
            val p = toCamera.rotate(dx, dy, dz)
            val z = -p.z
            if (z < ANCHOR_NEAR_M || z > ANCHOR_FAR_M) continue
            val u = (p.x / z / lens.halfWidthPerDepth + 1f) * GRID_W / 2
            val v = (1f - p.y / z / lens.halfHeightPerDepth) * GRID_H / 2
            val r = max(HALF, DenseFusion.VOXEL_M * focal / z)
            // A surfel seen from behind hides what is past it, and gives no depth of its own.
            val faces = -(dx * normals[i * 3] + dy * normals[i * 3 + 1] + dz * normals[i * 3 + 2]) / z >= MIN_FACING
            for (y in max(0, floor(v - r).toInt())..min(GRID_H - 1, floor(v + r).toInt())) {
                for (x in max(0, floor(u - r).toInt())..min(GRID_W - 1, floor(u + r).toInt())) {
                    val before = out[y * GRID_W + x]
                    if (before == 0f || z < abs(before)) out[y * GRID_W + x] = if (faces) z else -z
                }
            }
        }
        for (i in out.indices) if (out[i] < 0f) out[i] = 0f
        return out
    }

    /** [cloud] and the vertices of [learned] farther than [GAP_M] or so from all its surfels. */
    private fun joined(cloud: DenseCloud, learned: RerunMesh, by: Learned, step: () -> Unit): DenseCloud? {
        val near = LongIntMap()
        for (i in 0 until cloud.count) {
            near.put(key(cell(cloud.positions[i * 3]), cell(cloud.positions[i * 3 + 1]), cell(cloud.positions[i * 3 + 2])), 1)
        }
        val keep = IntArray(learned.vertexCount)
        var added = 0
        for (v in 0 until learned.vertexCount) {
            if (v % STEP_VERTICES == 0) step()
            val p = learned.positions
            if (touches(near, cell(p[v * 3]), cell(p[v * 3 + 1]), cell(p[v * 3 + 2]))) continue
            if (!seenThrough(by, p[v * 3], p[v * 3 + 1], p[v * 3 + 2])) keep[added++] = v
        }
        if (added < MIN_ADDED) return null
        val n = cloud.count
        val positions = cloud.positions.copyOf((n + added) * 3)
        val normals = checkNotNull(cloud.normals).copyOf((n + added) * 3)
        val colors = cloud.colors.copyOf(n + added)
        for (k in 0 until added) {
            for (a in 0 until 3) {
                positions[(n + k) * 3 + a] = learned.positions[keep[k] * 3 + a]
                normals[(n + k) * 3 + a] = learned.normals[keep[k] * 3 + a]
            }
            colors[n + k] = learned.colors[keep[k]]
        }
        return DenseCloud(positions, colors, normals, levels = cloud.levels?.copyOf(n + added))
    }

    private fun touches(cells: LongIntMap, x: Int, y: Int, z: Int): Boolean {
        for (dx in -1..1) for (dy in -1..1) for (dz in -1..1) {
            if (cells.get(key(x + dx, y + dy, z + dz)) >= 0) return true
        }
        return false
    }

    private fun cell(v: Float): Int = floor(v / GAP_M).toInt()

    /** Three 21-bit cell indices. */
    private fun key(x: Int, y: Int, z: Int): Long =
        ((x + BIAS).toLong() shl 42) or ((y + BIAS).toLong() shl 21) or (z + BIAS).toLong()

    private const val BEYOND = Short.MAX_VALUE
    private const val STEP_VERTICES = 4096
    private const val BIAS = 1 shl 20
    private const val HALF = 0.5f
    private const val SHARP_W = 90
    private const val SHARP_H = 160
    private const val RED_SHARE = 0.3f
    private const val GREEN_SHARE = 0.59f
    private const val BLUE_SHARE = 0.11f
    private const val MAX_CONFIDENCE = 255
    private const val FIT_ERROR_SCALE = 0.1f
    private const val MIN_TRUST = 0.2f
    private const val ANCHOR_NEAR_M = 0.2f
    private const val ANCHOR_FAR_M = 6f
    private const val MIN_FACING = 0.15f
}

/**
 * The two numbers that turn a photo's relative inverse depth `d` into metres, `1 / (scale · d + shift)`,
 * fitted on the surfels it sees. [error] is the median share it is off by there, [furthest] the
 * furthest surfel it agrees with.
 */
internal class InverseDepthFit private constructor(
    private val scale: Float,
    private val shift: Float,
    val error: Float,
    val furthest: Float,
) {
    /** `0` past infinity. */
    fun metres(inverse: Float): Float {
        val i = scale * inverse + shift
        return if (i > MIN_INVERSE) 1f / i else 0f
    }

    companion object {
        /** Off by more than this, the photo and the scan do not show the same thing. */
        const val MAX_ERROR = 0.06f

        private const val MIN_ANCHORS = 40
        private const val MIN_AGREEING = 30
        private const val MAX_ANCHORS = 8_000
        private const val DRAWS = 200
        private const val ROUNDS = 5
        private const val AGREES = 0.08f
        private const val KEPT = 0.12f
        private const val CLOSE = 0.03f
        private const val MIN_INVERSE = 1e-3f
        private const val MIN_SPREAD = 1e-3f
        private const val MIN_DETERMINANT = 1e-12

        /**
         * [inverse] fitted on [anchors], metres where a surfel is seen and `0` elsewhere: the pair of
         * anchors the most others agree with, then least squares over those. `null` when too few
         * agree, or it is off by more than [MAX_ERROR]. The same input gives the same fit.
         */
        @Suppress("ReturnCount") // one early return per way there is no fit
        fun of(inverse: FloatArray, anchors: FloatArray): InverseDepthFit? {
            val all = anchors.indices.filter { anchors[it] > 0f }
            if (all.size < MIN_ANCHORS) return null
            val step = ceil(all.size / MAX_ANCHORS.toFloat()).toInt()
            val seen = IntArray((all.size + step - 1) / step) { all[it * step] }
            var fit = best(inverse, anchors, seen) ?: return null
            repeat(ROUNDS) { fit = refined(inverse, anchors, seen, fit) ?: return null }
            val off = FloatArray(seen.size) { off(fit, inverse[seen[it]], anchors[seen[it]]) }
            var furthest = 0f
            for (k in seen.indices) if (off[k] < KEPT) furthest = max(furthest, anchors[seen[k]])
            off.sort()
            val error = off[off.size / 2]
            return if (error > MAX_ERROR) null else InverseDepthFit(fit.first.toFloat(), fit.second.toFloat(), error, furthest)
        }

        private fun best(inverse: FloatArray, anchors: FloatArray, seen: IntArray): Pair<Double, Double>? {
            val random = Random(seen.size)
            var best: Pair<Double, Double>? = null
            var most = MIN_AGREEING - 1
            repeat(DRAWS) {
                val a = seen[random.nextInt(seen.size)]
                val b = seen[random.nextInt(seen.size)]
                val spread = (inverse[a] - inverse[b]).toDouble()
                if (abs(spread) < MIN_SPREAD) return@repeat
                val scale = (1.0 / anchors[a] - 1.0 / anchors[b]) / spread
                if (scale <= 0) return@repeat
                val drawn = scale to 1.0 / anchors[a] - scale * inverse[a]
                val agreeing = seen.count { off(drawn, inverse[it], anchors[it]) < AGREES }
                if (agreeing > most) {
                    most = agreeing
                    best = drawn
                }
            }
            return best
        }

        /** Least squares over the anchors [fit] agrees with, the closest weighing the most. */
        private fun refined(inverse: FloatArray, anchors: FloatArray, seen: IntArray, fit: Pair<Double, Double>): Pair<Double, Double>? {
            var sw = 0.0
            var sd = 0.0
            var sdd = 0.0
            var sy = 0.0
            var sdy = 0.0
            for (k in seen) {
                val off = off(fit, inverse[k], anchors[k])
                if (off > KEPT) continue
                val z = anchors[k].toDouble()
                val d = inverse[k].toDouble()
                val w = z * z * if (off < CLOSE) 1.0 else (CLOSE / off).toDouble()
                sw += w
                sd += w * d
                sdd += w * d * d
                sy += w / z
                sdy += w * d / z
            }
            val determinant = sw * sdd - sd * sd
            if (abs(determinant) < MIN_DETERMINANT) return null
            val scale = (sw * sdy - sd * sy) / determinant
            return if (scale <= 0) null else scale to (sy - scale * sd) / sw
        }

        /** The share [fit] is off by at an anchor [metres] away. */
        private fun off(fit: Pair<Double, Double>, inverse: Float, metres: Float): Float {
            val i = fit.first * inverse + fit.second
            return if (i > MIN_INVERSE) (abs(1 / i - metres) / metres).toFloat() else Float.MAX_VALUE
        }
    }
}
