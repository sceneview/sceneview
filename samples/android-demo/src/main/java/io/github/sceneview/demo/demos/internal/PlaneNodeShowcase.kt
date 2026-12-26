package io.github.sceneview.demo.demos.internal

import com.google.ar.core.Plane
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.math.Position
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

/** Semantic role of a detected ARCore plane, driving colour, marks, label, and attached prop. */
internal enum class PlaneSurfaceRole {
    Floor,
    Table,
    Wall,
    Ceiling;

    val isHorizontal: Boolean
        get() = this == Floor || this == Table || this == Ceiling
}

/**
 * Pure snapshot of one tracked ARCore [Plane], copied on the frame thread so Compose UI,
 * contour builders, and JVM tests work on plain Kotlin data without touching native JNI objects.
 */
internal data class PlaneSnapshot(
    val key: Any,
    val type: Plane.Type,
    val centerX: Float,
    val centerY: Float,
    val centerZ: Float,
    val extentX: Float,
    val extentZ: Float,
    val area: Float,
    val outlineXz: FloatArray,
    /** +1f when the plane's local +Y normal faces the camera, -1f when flipped. */
    val normalSign: Float = 1f,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PlaneSnapshot) return false
        return key == other.key &&
            type == other.type &&
            centerX == other.centerX &&
            centerY == other.centerY &&
            centerZ == other.centerZ &&
            extentX == other.extentX &&
            extentZ == other.extentZ &&
            area == other.area &&
            normalSign == other.normalSign &&
            outlineXz.contentEquals(other.outlineXz)
    }

    override fun hashCode(): Int {
        var result = key.hashCode()
        result = 31 * result + type.hashCode()
        result = 31 * result + centerX.hashCode()
        result = 31 * result + centerY.hashCode()
        result = 31 * result + centerZ.hashCode()
        result = 31 * result + extentX.hashCode()
        result = 31 * result + extentZ.hashCode()
        result = 31 * result + area.hashCode()
        result = 31 * result + normalSign.hashCode()
        result = 31 * result + outlineXz.contentHashCode()
        return result
    }
}

/** User-pinned attachment on a detected plane (plane key + local XZ offset inside its polygon). */
internal data class PinnedPlaneAttachment(
    val planeKey: Any,
    val localX: Float = 0f,
    val localZ: Float = 0f,
)

/** Interactive UI & visibility toggles for the Room Surfaces (`ar-plane-node`) showcase. */
internal data class PlaneNodeShowcaseState(
    val marksVisible: Boolean = true,
    val outlinesVisible: Boolean = true,
    val labelsVisible: Boolean = true,
    val objectsVisible: Boolean = true,
    val pinnedFloor: PinnedPlaneAttachment? = null,
    val pinnedTable: PinnedPlaneAttachment? = null,
    val pinnedWall: PinnedPlaneAttachment? = null,
    val lastPinnedRole: PlaneSurfaceRole? = null,
) {
    val hasCustomAttachment: Boolean
        get() = pinnedFloor != null || pinnedTable != null || pinnedWall != null

    fun onToggleMarks(): PlaneNodeShowcaseState = copy(marksVisible = !marksVisible)

    fun onToggleOutlines(): PlaneNodeShowcaseState = copy(outlinesVisible = !outlinesVisible)

    fun onToggleLabels(): PlaneNodeShowcaseState = copy(labelsVisible = !labelsVisible)

    fun onToggleObjects(): PlaneNodeShowcaseState = copy(objectsVisible = !objectsVisible)

    fun onPinSurface(
        role: PlaneSurfaceRole,
        planeKey: Any,
        localX: Float = 0f,
        localZ: Float = 0f,
    ): PlaneNodeShowcaseState = when (role) {
        PlaneSurfaceRole.Floor -> copy(
            pinnedFloor = PinnedPlaneAttachment(planeKey, localX, localZ),
            objectsVisible = true,
            lastPinnedRole = role,
        )
        PlaneSurfaceRole.Table -> copy(
            pinnedTable = PinnedPlaneAttachment(planeKey, localX, localZ),
            objectsVisible = true,
            lastPinnedRole = role,
        )
        PlaneSurfaceRole.Wall -> copy(
            pinnedWall = PinnedPlaneAttachment(planeKey, localX, localZ),
            objectsVisible = true,
            lastPinnedRole = role,
        )
        PlaneSurfaceRole.Ceiling -> this
    }

    fun onReset(): PlaneNodeShowcaseState = PlaneNodeShowcaseState()
}

/** Pure summary of what ARCore understands in the room right now. */
internal data class PlaneDiscoverySummary(
    val rolesByKey: Map<Any, PlaneSurfaceRole>,
    val labelKeys: Set<Any>,
    val floorCount: Int,
    val tableCount: Int,
    val wallCount: Int,
    val ceilingCount: Int,
    val totalAreaSqMeters: Float,
    val defaultFloorKey: Any?,
    val defaultTableKey: Any?,
    val defaultWallKey: Any?,
) {
    val totalCount: Int get() = floorCount + tableCount + wallCount + ceilingCount
}

internal object PlaneNodeShowcase {

    private const val MIN_FLOOR_DROP_M = 0.70f
    private const val TABLE_ABOVE_FLOOR_M = 0.22f
    private const val STANDALONE_TABLE_MIN_DROP_M = 0.18f
    private const val STANDALONE_TABLE_MAX_DROP_M = 0.68f
    private const val STANDALONE_TABLE_MAX_AREA_M2 = 1.50f
    private const val COPLANAR_HEIGHT_TOLERANCE_M = 0.12f
    private const val LABEL_DECLUTTER_RADIUS_M = 0.85f
    private const val MAX_MITER_SCALE = 2.5f
    private const val MIN_NORMAL_DOT = 0.4f

    /** Area of a 2D convex polygon (`[x0, z0, x1, z1, ...]`) in square metres. */
    fun polygonArea(outlineXz: FloatArray): Float {
        val count = outlineXz.size / 2
        if (count < 3) return 0f
        var twiceArea = 0f
        for (i in 0 until count) {
            val j = (i + 1) % count
            twiceArea += outlineXz[i * 2] * outlineXz[j * 2 + 1] -
                outlineXz[j * 2] * outlineXz[i * 2 + 1]
        }
        return abs(twiceArea) * 0.5f
    }

    /** Matches `PlaneRenderer`'s size filter so sliver noise doesn't clutter labels or contours. */
    @Suppress("REDUNDANT_ELSE_IN_WHEN")
    fun isPlaneSubstantial(type: Plane.Type, extentX: Float, extentZ: Float): Boolean {
        val longest = maxOf(extentX, extentZ)
        val shortest = minOf(extentX, extentZ)
        return when (type) {
            Plane.Type.VERTICAL -> longest >= 0.40f && shortest >= 0.20f
            else -> longest >= 0.20f && shortest >= 0.10f
        }
    }

    /**
     * Classifies every tracked [snapshots] into [PlaneSurfaceRole], declutters coplanar labels,
     * and chooses the default target plane for Floor, Table, and Wall objects.
     */
    fun summarize(snapshots: List<PlaneSnapshot>, cameraY: Float? = null): PlaneDiscoverySummary {
        val substantial = snapshots.filter {
            it.outlineXz.size >= 6 && isPlaneSubstantial(it.type, it.extentX, it.extentZ)
        }
        val upward = substantial.filter { it.type == Plane.Type.HORIZONTAL_UPWARD_FACING }
        val floorCandidateY = upward
            .filter { cameraY == null || it.centerY <= cameraY - MIN_FLOOR_DROP_M }
            .minOfOrNull { it.centerY }
            ?: upward
                .filter { cameraY == null || it.area >= STANDALONE_TABLE_MAX_AREA_M2 || upward.size > 1 }
                .minOfOrNull { it.centerY }

        val roles = HashMap<Any, PlaneSurfaceRole>(snapshots.size)
        for (plane in snapshots) {
            roles[plane.key] = classifyRole(plane, floorCandidateY, cameraY)
        }

        val sortedByArea = substantial.sortedByDescending { it.area }
        val keptLabels = ArrayList<PlaneSnapshot>()
        for (candidate in sortedByArea) {
            val role = roles[candidate.key] ?: continue
            val overlapsExisting = keptLabels.any { existing ->
                roles[existing.key] == role && areAdjacentSameRole(existing, candidate, role)
            }
            if (!overlapsExisting) keptLabels += candidate
        }
        val labelKeys = keptLabels.mapTo(HashSet()) { it.key }

        val floorPlanes = keptLabels.filter { roles[it.key] == PlaneSurfaceRole.Floor }
        val tablePlanes = keptLabels.filter { roles[it.key] == PlaneSurfaceRole.Table }
        val wallPlanes = keptLabels.filter { roles[it.key] == PlaneSurfaceRole.Wall }
        val ceilingPlanes = keptLabels.filter { roles[it.key] == PlaneSurfaceRole.Ceiling }

        return PlaneDiscoverySummary(
            rolesByKey = roles,
            labelKeys = labelKeys,
            floorCount = floorPlanes.size,
            tableCount = tablePlanes.size,
            wallCount = wallPlanes.size,
            ceilingCount = ceilingPlanes.size,
            totalAreaSqMeters = keptLabels.sumOf { it.area.toDouble() }.toFloat(),
            defaultFloorKey = floorPlanes.firstOrNull()?.key,
            defaultTableKey = tablePlanes.firstOrNull()?.key,
            defaultWallKey = wallPlanes.firstOrNull()?.key,
        )
    }

    @Suppress("REDUNDANT_ELSE_IN_WHEN")
    internal fun classifyRole(
        plane: PlaneSnapshot,
        floorY: Float?,
        cameraY: Float?,
    ): PlaneSurfaceRole = when (plane.type) {
        Plane.Type.VERTICAL -> PlaneSurfaceRole.Wall
        Plane.Type.HORIZONTAL_DOWNWARD_FACING -> PlaneSurfaceRole.Ceiling
        Plane.Type.HORIZONTAL_UPWARD_FACING -> {
            when {
                floorY != null && plane.centerY - floorY >= TABLE_ABOVE_FLOOR_M ->
                    PlaneSurfaceRole.Table
                floorY == null && cameraY != null &&
                    (cameraY - plane.centerY) in STANDALONE_TABLE_MIN_DROP_M..STANDALONE_TABLE_MAX_DROP_M &&
                    plane.area < STANDALONE_TABLE_MAX_AREA_M2 ->
                    PlaneSurfaceRole.Table
                else -> PlaneSurfaceRole.Floor
            }
        }
        else -> PlaneSurfaceRole.Floor
    }

    private fun areAdjacentSameRole(
        a: PlaneSnapshot,
        b: PlaneSnapshot,
        role: PlaneSurfaceRole,
    ): Boolean = if (role == PlaneSurfaceRole.Wall) {
        hypot(a.centerX - b.centerX, a.centerZ - b.centerZ) < LABEL_DECLUTTER_RADIUS_M &&
            abs(a.centerY - b.centerY) < LABEL_DECLUTTER_RADIUS_M
    } else {
        abs(a.centerY - b.centerY) < COPLANAR_HEIGHT_TOLERANCE_M &&
            hypot(a.centerX - b.centerX, a.centerZ - b.centerZ) < LABEL_DECLUTTER_RADIUS_M
    }

    /**
     * Resolves [Plane.getSubsumedBy] chains safely (with a visited guard) so a pinned object
     * stays attached when ARCore merges a smaller plane into a larger survivor.
     */
    tailrec fun resolveSurvivingPlane(
        plane: Plane?,
        visited: MutableSet<Plane> = HashSet(),
    ): Plane? {
        if (plane == null) return null
        val parent = plane.subsumedBy ?: return plane
        if (!visited.add(plane)) return plane
        return resolveSurvivingPlane(parent, visited)
    }

    /** Formats plane dimensions concisely, e.g. `"2.4"` or `"0.9"` in the current [locale]. */
    fun formatDimensionMeters(meters: Float, locale: Locale = Locale.getDefault()): String =
        String.format(locale, "%.1f", meters.coerceAtLeast(0.1f))

    /** Formats total mapped area concisely, e.g. `"3.8"` in the current [locale]. */
    fun formatAreaSqMeters(area: Float, locale: Locale = Locale.getDefault()): String =
        String.format(locale, "%.1f", area.coerceAtLeast(0.1f))

    /** Formats an in-scene plane badge, e.g. `"Floor · 2.4 × 1.8 m"`. */
    fun formatSurfaceBadge(
        roleLabel: String,
        extentX: Float,
        extentZ: Float,
        locale: Locale = Locale.getDefault(),
    ): String {
        val major = formatDimensionMeters(maxOf(extentX, extentZ), locale)
        val minor = formatDimensionMeters(minOf(extentX, extentZ), locale)
        return "$roleLabel \u00B7 $major \u00D7 $minor m"
    }

    /**
     * Returns `true` when [next] differs from [previous] by membership, role classification,
     * normal sign, or a meaningful extent / polygon change (>= 5 mm), preventing GPU buffer churn
     * once ARCore tracking settles.
     */
    fun hasMeaningfulUpdate(
        previous: List<PlaneSnapshot>,
        next: List<PlaneSnapshot>,
        toleranceMeters: Float = 0.005f,
    ): Boolean {
        if (previous.size != next.size) return true
        val prevByKey = previous.associateBy { it.key }
        for (item in next) {
            val prev = prevByKey[item.key] ?: return true
            if (prev.type != item.type || prev.normalSign != item.normalSign) return true
            if (abs(prev.extentX - item.extentX) >= toleranceMeters ||
                abs(prev.extentZ - item.extentZ) >= toleranceMeters ||
                abs(prev.centerY - item.centerY) >= toleranceMeters ||
                prev.outlineXz.size != item.outlineXz.size
            ) {
                return true
            }
            for (i in item.outlineXz.indices) {
                if (abs(prev.outlineXz[i] - item.outlineXz[i]) >= toleranceMeters) return true
            }
        }
        return false
    }

    /** Plain-Kotlin triangle buffer for contour ribbons and convex polygon fills. */
    data class PlaneMeshData(
        val vertices: List<Geometry.Vertex>,
        val indices: List<Int>,
    )

    /**
     * Builds a mitered, closed ribbon loop around [outlineXz] lying at local height [yOffset]
     * with normal `+Y`. Zero corner overdraw so translucent or unlit borders look razor-sharp.
     */
    fun buildContourRibbon(
        outlineXz: FloatArray,
        halfWidth: Float = 0.008f,
        yOffset: Float = 0.002f,
    ): PlaneMeshData? {
        val rawCount = outlineXz.size / 2
        if (rawCount < 3) return null
        val pts = ArrayList<Pair<Float, Float>>(rawCount)
        for (i in 0 until rawCount) {
            val x = outlineXz[i * 2]
            val z = outlineXz[i * 2 + 1]
            if (pts.isEmpty() || hypot(x - pts.last().first, z - pts.last().second) > 1e-4f) {
                pts += x to z
            }
        }
        if (pts.size >= 2 && hypot(pts.first().first - pts.last().first, pts.first().second - pts.last().second) <= 1e-4f) {
            pts.removeAt(pts.lastIndex)
        }
        val n = pts.size
        if (n < 3) return null

        var twiceArea = 0f
        for (i in 0 until n) {
            val j = (i + 1) % n
            twiceArea += pts[i].first * pts[j].second - pts[j].first * pts[i].second
        }
        if (abs(twiceArea) < 1e-6f) return null
        // Winding sign ensures outward normal points away from the polygon interior.
        val sign = if (twiceArea > 0f) 1f else -1f

        val vertices = ArrayList<Geometry.Vertex>(n * 2)
        for (i in 0 until n) {
            val prev = pts[(i - 1 + n) % n]
            val curr = pts[i]
            val next = pts[(i + 1) % n]

            val e0x = curr.first - prev.first
            val e0z = curr.second - prev.second
            val l0 = sqrt(e0x * e0x + e0z * e0z).coerceAtLeast(1e-6f)
            val n0x = (e0z / l0) * sign
            val n0z = (-e0x / l0) * sign

            val e1x = next.first - curr.first
            val e1z = next.second - curr.second
            val l1 = sqrt(e1x * e1x + e1z * e1z).coerceAtLeast(1e-6f)
            val n1x = (e1z / l1) * sign
            val n1z = (-e1x / l1) * sign

            var mx = n0x + n1x
            var mz = n0z + n1z
            val mLen = sqrt(mx * mx + mz * mz)
            if (mLen < 1e-4f) {
                mx = n1x
                mz = n1z
            } else {
                mx /= mLen
                mz /= mLen
            }
            val dot = (mx * n1x + mz * n1z).coerceAtLeast(MIN_NORMAL_DOT)
            val miter = (halfWidth / dot).coerceAtMost(halfWidth * MAX_MITER_SCALE)

            vertices += Geometry.Vertex(position = Position(curr.first + mx * miter, yOffset, curr.second + mz * miter))
            vertices += Geometry.Vertex(position = Position(curr.first - mx * miter, yOffset, curr.second - mz * miter))
        }

        val indices = ArrayList<Int>(n * 6)
        for (i in 0 until n) {
            val j = (i + 1) % n
            val o0 = i * 2
            val i0 = o0 + 1
            val o1 = j * 2
            val i1 = o1 + 1
            indices += o0; indices += o1; indices += i1
            indices += o0; indices += i1; indices += i0
        }
        return PlaneMeshData(vertices, indices)
    }

    /**
     * Builds a convex triangle-fan fill mesh for [outlineXz] at local height [yOffset].
     */
    fun buildConvexFill(
        outlineXz: FloatArray,
        yOffset: Float = 0.001f,
    ): PlaneMeshData? {
        val n = outlineXz.size / 2
        if (n < 3) return null
        var cx = 0f
        var cz = 0f
        for (i in 0 until n) {
            cx += outlineXz[i * 2]
            cz += outlineXz[i * 2 + 1]
        }
        cx /= n
        cz /= n
        val vertices = ArrayList<Geometry.Vertex>(n + 1)
        vertices += Geometry.Vertex(position = Position(cx, yOffset, cz))
        for (i in 0 until n) {
            vertices += Geometry.Vertex(
                position = Position(outlineXz[i * 2], yOffset, outlineXz[i * 2 + 1]),
            )
        }
        val indices = ArrayList<Int>(n * 3)
        for (i in 0 until n) {
            val next = (i + 1) % n
            indices += 0
            indices += 1 + i
            indices += 1 + next
        }
        return PlaneMeshData(vertices, indices)
    }

    /** World yaw (degrees) around +Y so an upright floor/table subject faces the camera. */
    fun facingYawDegrees(dx: Float, dz: Float): Float =
        if (hypot(dx, dz) < 1e-4f) 0f else Math.toDegrees(atan2(dx.toDouble(), dz.toDouble())).toFloat()

    /** Ray-casting point-in-polygon test in plane-local XZ coordinates. */
    fun isPointInPolygonXz(outlineXz: FloatArray, x: Float, z: Float): Boolean {
        val n = outlineXz.size / 2
        if (n < 3) return false
        var inside = false
        var j = n - 1
        for (i in 0 until n) {
            val xi = outlineXz[i * 2]
            val zi = outlineXz[i * 2 + 1]
            val xj = outlineXz[j * 2]
            val zj = outlineXz[j * 2 + 1]
            val crossesY = (zi > z) != (zj > z)
            if (crossesY) {
                val intersectX = (xj - xi) * (z - zi) / ((zj - zi).takeIf { abs(it) > 1e-6f } ?: 1e-6f) + xi
                if (x < intersectX) inside = !inside
            }
            j = i
        }
        return inside
    }

    /**
     * Picks an automatic resting point inside [outlineXz] biased toward `(preferredLocalX, preferredLocalZ)`
     * and pulled back from the polygon boundary by [edgeInsetFactor] so large floor planes host props
     * comfortably in the viewer's foreground instead of hugging a far wall.
     */
    fun defaultAttachmentPoint(
        outlineXz: FloatArray,
        preferredLocalX: Float,
        preferredLocalZ: Float,
        edgeInsetFactor: Float = 0.65f,
    ): Pair<Float, Float> {
        val n = outlineXz.size / 2
        if (n < 3) return 0f to 0f
        var cx = 0f
        var cz = 0f
        for (i in 0 until n) {
            cx += outlineXz[i * 2]
            cz += outlineXz[i * 2 + 1]
        }
        cx /= n
        cz /= n

        val dx = preferredLocalX - cx
        val dz = preferredLocalZ - cz
        if (hypot(dx, dz) < 1e-4f) return cx to cz

        var low = 0f
        var high = 1f
        repeat(10) {
            val mid = (low + high) * 0.5f
            if (isPointInPolygonXz(outlineXz, cx + dx * mid, cz + dz * mid)) {
                low = mid
            } else {
                high = mid
            }
        }
        val t = (low * edgeInsetFactor).coerceIn(0f, 1f)
        return (cx + dx * t) to (cz + dz * t)
    }

    /**
     * Builds a thin closed annulus on the plane (`y = yOffset`) around `(centerX, centerZ)` so every
     * anchored prop visibly carries its surface-role ring even when huge floor edges extend out of view.
     */
    fun buildSurfaceRing(
        centerX: Float,
        centerZ: Float,
        innerRadius: Float,
        outerRadius: Float,
        segments: Int = 40,
        yOffset: Float = 0.004f,
    ): PlaneMeshData {
        val vertices = ArrayList<Geometry.Vertex>(segments * 2)
        val step = (Math.PI * 2.0) / segments
        for (i in 0 until segments) {
            val angle = i * step
            val cosA = kotlin.math.cos(angle).toFloat()
            val sinA = kotlin.math.sin(angle).toFloat()
            vertices += Geometry.Vertex(
                position = Position(centerX + cosA * outerRadius, yOffset, centerZ + sinA * outerRadius),
            )
            vertices += Geometry.Vertex(
                position = Position(centerX + cosA * innerRadius, yOffset, centerZ + sinA * innerRadius),
            )
        }
        val indices = ArrayList<Int>(segments * 6)
        for (i in 0 until segments) {
            val next = (i + 1) % segments
            val o0 = i * 2
            val i0 = o0 + 1
            val o1 = next * 2
            val i1 = o1 + 1
            indices += o0; indices += o1; indices += i1
            indices += o0; indices += i1; indices += i0
        }
        return PlaneMeshData(vertices, indices)
    }

    /**
     * Returns `true` when an auto-placed preview point (`targetX`, `targetZ`) sits outside the
     * camera's forward horizontal cone (`cos < minCos`) and at least `0.35 m` away, so the demo
     * can re-seed an untouched initial preview if the user walks or turns toward a new area.
     */
    fun isAutoPreviewOffscreen(
        camPosX: Float,
        camPosZ: Float,
        forwardX: Float,
        forwardZ: Float,
        targetX: Float,
        targetZ: Float,
        minCos: Float = 0.65f,
    ): Boolean {
        val fwdLen = hypot(forwardX, forwardZ)
        val dx = targetX - camPosX
        val dz = targetZ - camPosZ
        val toLen = hypot(dx, dz)
        if (fwdLen < 1e-4f || toLen < 0.35f) return false
        val dot = ((forwardX / fwdLen) * (dx / toLen)) + ((forwardZ / fwdLen) * (dz / toLen))
        return dot < minCos
    }
}
