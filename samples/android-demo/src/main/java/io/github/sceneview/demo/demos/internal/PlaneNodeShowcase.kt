package io.github.sceneview.demo.demos.internal

import com.google.ar.core.Plane
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.math.Position
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/** Semantic role of a detected ARCore plane, driving contour colour and HUD grouping. */
internal enum class PlaneSurfaceRole {
    Floor,
    Table,
    Wall,
    Ceiling;

    val isHorizontal: Boolean
        get() = this != Wall
}

/** Pure snapshot of one tracked ARCore [Plane], copied on the frame thread without retaining JNI handles. */
internal data class PlaneSnapshot(
    val key: Any,
    val type: Plane.Type,
    val centerY: Float,
    val extentX: Float,
    val extentZ: Float,
    val area: Float,
    val outlineXz: FloatArray,
    val normalSign: Float = 1f,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PlaneSnapshot) return false
        return key == other.key &&
            type == other.type &&
            centerY == other.centerY &&
            extentX == other.extentX &&
            extentZ == other.extentZ &&
            area == other.area &&
            normalSign == other.normalSign &&
            outlineXz.contentEquals(other.outlineXz)
    }

    override fun hashCode(): Int {
        var result = key.hashCode()
        result = 31 * result + type.hashCode()
        result = 31 * result + centerY.hashCode()
        result = 31 * result + extentX.hashCode()
        result = 31 * result + extentZ.hashCode()
        result = 31 * result + area.hashCode()
        result = 31 * result + normalSign.hashCode()
        result = 31 * result + outlineXz.contentHashCode()
        return result
    }
}

/** World-anchored pin on a tracked plane so expanding [Plane.getCenterPose] never drifts the lantern. */
internal data class PinnedPlaneAttachment(
    val planeKey: Any,
    val worldX: Float,
    val worldY: Float,
    val worldZ: Float,
)

/** Resolved placement in the host plane's current local XZ frame for composition. */
internal data class ResolvedPlaneAttachment(
    val planeKey: Any,
    val localX: Float,
    val localZ: Float,
)

/** Interactive UI state for Room Surfaces (`ar-plane-node`). */
internal data class PlaneNodeShowcaseState(
    val surfacesVisible: Boolean = true,
    val pinned: PinnedPlaneAttachment? = null,
) {
    fun onToggleSurfaces(): PlaneNodeShowcaseState = copy(surfacesVisible = !surfacesVisible)

    fun onPinSurface(planeKey: Any, worldX: Float, worldY: Float, worldZ: Float): PlaneNodeShowcaseState =
        copy(pinned = PinnedPlaneAttachment(planeKey, worldX, worldY, worldZ))

    fun onReset(): PlaneNodeShowcaseState = PlaneNodeShowcaseState()
}

/** Aggregated room summary for the top HUD pill and default horizontal host selection. */
internal data class PlaneDiscoverySummary(
    val floorCount: Int = 0,
    val tableCount: Int = 0,
    val wallCount: Int = 0,
    val ceilingCount: Int = 0,
    val totalAreaSqMeters: Float = 0f,
    val rolesByKey: Map<Any, PlaneSurfaceRole> = emptyMap(),
    val defaultHostKey: Any? = null,
) {
    val totalCount: Int
        get() = floorCount + tableCount + wallCount + ceilingCount
}

/** Pure, unit-tested geometry, classification, viewport projection, and placement rules. */
internal object PlaneNodeShowcase {

    private const val MIN_HORIZ_LONG_EDGE_METERS = 0.35f
    private const val MIN_HORIZ_SHORT_EDGE_METERS = 0.25f
    private const val MIN_WALL_WIDTH_METERS = 0.55f
    private const val MIN_WALL_HEIGHT_METERS = 0.45f
    private const val MIN_WALL_AREA_SQ_METERS = 0.30f
    private const val TABLE_ELEVATION_ABOVE_FLOOR_METERS = 0.28f
    private const val FLOOR_DEPTH_BELOW_CAMERA_METERS = 1.05f
    private const val EXTENT_DELTA_METERS = 0.05f
    private const val AREA_DELTA_RATIO = 0.08f
    private const val SAFE_NDC_MAX_X = 0.78f
    private const val SAFE_NDC_MIN_Y = -0.58f
    private const val SAFE_NDC_MAX_TOP_Y = 0.56f
    private const val BASE_VISIBLE_NDC_MAX_X = 0.90f
    private const val BASE_VISIBLE_NDC_MIN_Y = -0.85f
    private const val BASE_VISIBLE_NDC_MAX_Y = 0.78f
    private const val MIN_REANCHOR_MOVE_METERS = 0.25f

    data class PlaneMeshData(
        val vertices: List<Geometry.Vertex>,
        val indices: List<Int>,
    )

    /** Filters out fleeting ARCore slivers; walls require a stricter footprint. */
    fun isPlaneSubstantial(type: Plane.Type, extentX: Float, extentZ: Float, area: Float): Boolean =
        when (type) {
            Plane.Type.VERTICAL ->
                extentX >= MIN_WALL_WIDTH_METERS &&
                    extentZ >= MIN_WALL_HEIGHT_METERS &&
                    area >= MIN_WALL_AREA_SQ_METERS
            else ->
                maxOf(extentX, extentZ) >= MIN_HORIZ_LONG_EDGE_METERS &&
                    minOf(extentX, extentZ) >= MIN_HORIZ_SHORT_EDGE_METERS
        }

    fun classifyRole(plane: PlaneSnapshot, floorY: Float?, cameraY: Float?): PlaneSurfaceRole = when (plane.type) {
        Plane.Type.VERTICAL -> PlaneSurfaceRole.Wall
        Plane.Type.HORIZONTAL_DOWNWARD_FACING -> PlaneSurfaceRole.Ceiling
        Plane.Type.HORIZONTAL_UPWARD_FACING -> when {
            floorY != null && plane.centerY - floorY >= TABLE_ELEVATION_ABOVE_FLOOR_METERS -> PlaneSurfaceRole.Table
            floorY == null && cameraY != null && cameraY - plane.centerY < FLOOR_DEPTH_BELOW_CAMERA_METERS ->
                PlaneSurfaceRole.Table
            else -> PlaneSurfaceRole.Floor
        }
    }

    fun summarize(snapshots: List<PlaneSnapshot>, cameraY: Float?): PlaneDiscoverySummary {
        val substantial = snapshots.filter { isPlaneSubstantial(it.type, it.extentX, it.extentZ, it.area) }
        if (substantial.isEmpty()) return PlaneDiscoverySummary()

        val horizontals = substantial.filter { it.type == Plane.Type.HORIZONTAL_UPWARD_FACING }
        val floorY = horizontals.minOfOrNull { it.centerY }?.takeIf { lowest ->
            cameraY == null || cameraY - lowest >= FLOOR_DEPTH_BELOW_CAMERA_METERS || horizontals.size >= 2
        }

        val roles = LinkedHashMap<Any, PlaneSurfaceRole>(substantial.size)
        var floors = 0
        var tables = 0
        var walls = 0
        var ceilings = 0
        var totalArea = 0f
        var bestFloor: PlaneSnapshot? = null
        var bestTable: PlaneSnapshot? = null

        for (plane in substantial) {
            val role = classifyRole(plane, floorY, cameraY)
            roles[plane.key] = role
            totalArea += plane.area
            when (role) {
                PlaneSurfaceRole.Floor -> {
                    floors++
                    if (bestFloor == null || plane.area > bestFloor.area) bestFloor = plane
                }
                PlaneSurfaceRole.Table -> {
                    tables++
                    if (bestTable == null || plane.area > bestTable.area) bestTable = plane
                }
                PlaneSurfaceRole.Wall -> walls++
                PlaneSurfaceRole.Ceiling -> ceilings++
            }
        }

        // Auto-placement always chooses a real horizontal surface (floor first, table fallback),
        // never a vertical plane so a noisy wall guess cannot float an object in mid-air.
        return PlaneDiscoverySummary(
            floorCount = floors,
            tableCount = tables,
            wallCount = walls,
            ceilingCount = ceilings,
            totalAreaSqMeters = totalArea,
            rolesByKey = roles,
            defaultHostKey = (bestFloor ?: bestTable)?.key,
        )
    }

    fun polygonArea(outlineXz: FloatArray): Float {
        val count = outlineXz.size / 2
        if (count < 3) return 0f
        var sum = 0f
        for (i in 0 until count) {
            val j = (i + 1) % count
            sum += outlineXz[i * 2] * outlineXz[j * 2 + 1] - outlineXz[j * 2] * outlineXz[i * 2 + 1]
        }
        return abs(sum) * 0.5f
    }

    /** Builds a clean mitered perimeter ribbon lying in local XZ at `y = yOffset`. */
    fun buildContourRibbon(
        outlineXz: FloatArray,
        halfWidth: Float = 0.006f,
        yOffset: Float = 0.004f,
    ): PlaneMeshData? {
        val count = outlineXz.size / 2
        if (count < 3) return null
        var signedArea = 0f
        for (i in 0 until count) {
            val j = (i + 1) % count
            signedArea += outlineXz[i * 2] * outlineXz[j * 2 + 1] - outlineXz[j * 2] * outlineXz[i * 2 + 1]
        }
        if (abs(signedArea) < 1e-6f) return null
        val outwardSign = if (signedArea > 0f) 1f else -1f

        val vertices = ArrayList<Geometry.Vertex>(count * 2)
        for (i in 0 until count) {
            val prev = (i - 1 + count) % count
            val next = (i + 1) % count
            val px = outlineXz[i * 2]
            val pz = outlineXz[i * 2 + 1]
            val e1x = px - outlineXz[prev * 2]
            val e1z = pz - outlineXz[prev * 2 + 1]
            val e2x = outlineXz[next * 2] - px
            val e2z = outlineXz[next * 2 + 1] - pz
            val len1 = hypot(e1x, e1z).coerceAtLeast(1e-5f)
            val len2 = hypot(e2x, e2z).coerceAtLeast(1e-5f)
            val n1x = (e1z / len1) * outwardSign
            val n1z = (-e1x / len1) * outwardSign
            val n2x = (e2z / len2) * outwardSign
            val n2z = (-e2x / len2) * outwardSign
            var mx = n1x + n2x
            var mz = n1z + n2z
            val mLen = sqrt(mx * mx + mz * mz)
            val scale = if (mLen > 1e-4f) {
                mx /= mLen
                mz /= mLen
                val dot = (mx * n1x + mz * n1z).coerceAtLeast(0.45f)
                (halfWidth / dot).coerceAtMost(halfWidth * 2.2f)
            } else {
                mx = n1x
                mz = n1z
                halfWidth
            }
            vertices += Geometry.Vertex(position = Position(px + mx * scale, yOffset, pz + mz * scale))
            vertices += Geometry.Vertex(position = Position(px - mx * scale, yOffset, pz - mz * scale))
        }

        val indices = ArrayList<Int>(count * 6)
        for (i in 0 until count) {
            val next = (i + 1) % count
            val o0 = i * 2
            val i0 = o0 + 1
            val o1 = next * 2
            val i1 = o1 + 1
            indices += o0; indices += o1; indices += i1
            indices += o0; indices += i1; indices += i0
        }
        return PlaneMeshData(vertices, indices)
    }

    /** Flags only meaningful plane additions, removals, or geometry growth (>= 5 cm or >= 8% area). */
    fun hasMeaningfulUpdate(previous: List<PlaneSnapshot>, current: List<PlaneSnapshot>): Boolean {
        if (previous.size != current.size) return true
        val prevByKey = previous.associateBy { it.key }
        for (next in current) {
            val old = prevByKey[next.key] ?: return true
            if (old.type != next.type || old.normalSign != next.normalSign) return true
            if (abs(old.extentX - next.extentX) >= EXTENT_DELTA_METERS ||
                abs(old.extentZ - next.extentZ) >= EXTENT_DELTA_METERS
            ) return true
            if (old.area > 0f && abs(old.area - next.area) / old.area >= AREA_DELTA_RATIO) return true
        }
        return false
    }

    fun isPointInPolygonXz(outlineXz: FloatArray, x: Float, z: Float): Boolean {
        val count = outlineXz.size / 2
        if (count < 3) return false
        var inside = false
        var j = count - 1
        for (i in 0 until count) {
            val xi = outlineXz[i * 2]
            val zi = outlineXz[i * 2 + 1]
            val xj = outlineXz[j * 2]
            val zj = outlineXz[j * 2 + 1]
            val crosses = (zi > z) != (zj > z) && x < (xj - xi) * (z - zi) / ((zj - zi).takeIf { it != 0f } ?: 1e-6f) + xi
            if (crosses) inside = !inside
            j = i
        }
        return inside
    }

    /**
     * Intersects a slightly lower-than-center camera ray with the horizontal plane `y = planeY`
     * so a standing lantern and its overhead badge frame cleanly inside the unobstructed middle
     * band (below the top HUD pill and above the bottom dock) at any downward tilt; falls back
     * to [fallbackDistance] ahead when the phone is held nearly level.
     */
    fun screenCenterPointOnHorizontalPlane(
        camPosX: Float,
        camPosY: Float,
        camPosZ: Float,
        lookX: Float,
        lookY: Float,
        lookZ: Float,
        planeY: Float,
        upX: Float = 0f,
        upY: Float = 1f,
        upZ: Float = 0f,
        downBias: Float = 0.14f,
        fallbackDistance: Float = 1.15f,
        minDistance: Float = 0.65f,
        maxDistance: Float = 2.20f,
    ): Pair<Float, Float> {
        val rayX = lookX - upX * downBias
        val rayY = lookY - upY * downBias
        val rayZ = lookZ - upZ * downBias
        if (lookY < -0.05f && rayY < -0.10f && camPosY > planeY) {
            val t = ((planeY - camPosY) / rayY).coerceIn(minDistance, maxDistance)
            return (camPosX + rayX * t) to (camPosZ + rayZ * t)
        }
        val horizLen = hypot(lookX, lookZ).coerceAtLeast(1e-3f)
        return (camPosX + (lookX / horizLen) * fallbackDistance) to
            (camPosZ + (lookZ / horizLen) * fallbackDistance)
    }

    /**
     * Keeps `(preferredLocalX, preferredLocalZ)` exact when it sits comfortably inside [outlineXz]
     * (at least [edgeMargin] from the boundary), and otherwise pulls it back inside along the ray
     * from the polygon centroid so the lantern stays grounded on the real surface.
     */
    fun clampPointToPolygon(
        outlineXz: FloatArray,
        preferredLocalX: Float,
        preferredLocalZ: Float,
        edgeMargin: Float = 0.12f,
    ): Pair<Float, Float> {
        val count = outlineXz.size / 2
        if (count < 3) return 0f to 0f
        if (isPointInPolygonXz(outlineXz, preferredLocalX, preferredLocalZ) &&
            isPointInPolygonXz(outlineXz, preferredLocalX + edgeMargin, preferredLocalZ) &&
            isPointInPolygonXz(outlineXz, preferredLocalX - edgeMargin, preferredLocalZ) &&
            isPointInPolygonXz(outlineXz, preferredLocalX, preferredLocalZ + edgeMargin) &&
            isPointInPolygonXz(outlineXz, preferredLocalX, preferredLocalZ - edgeMargin)
        ) {
            return preferredLocalX to preferredLocalZ
        }
        var cx = 0f
        var cz = 0f
        for (i in 0 until count) {
            cx += outlineXz[i * 2]
            cz += outlineXz[i * 2 + 1]
        }
        cx /= count
        cz /= count
        val dx = preferredLocalX - cx
        val dz = preferredLocalZ - cz
        val dist = hypot(dx, dz)
        if (dist < 1e-4f) return cx to cz
        var low = 0f
        var high = 1f
        repeat(10) {
            val mid = (low + high) * 0.5f
            if (isPointInPolygonXz(outlineXz, cx + dx * mid, cz + dz * mid)) low = mid else high = mid
        }
        val safeT = (low - (edgeMargin / dist)).coerceIn(0f, low * 0.85f)
        return (cx + dx * safeT) to (cz + dz * safeT)
    }

    /**
     * Projects both the lantern base and top+badge through column-major 4×4 [viewProj] and
     * returns `true` only when the whole subject sits inside the unobstructed safe viewport
     * (below the top chrome/HUD pill and above the bottom dock).
     */
    fun isLanternInSafeViewport(
        viewProj: FloatArray,
        worldX: Float,
        worldY: Float,
        worldZ: Float,
        topHeightMeters: Float,
    ): Boolean {
        if (viewProj.size < 16) return true
        val base = projectNdc(viewProj, worldX, worldY, worldZ) ?: return false
        val top = projectNdc(viewProj, worldX, worldY + topHeightMeters, worldZ) ?: return false
        return abs(base.first) <= SAFE_NDC_MAX_X &&
            abs(top.first) <= SAFE_NDC_MAX_X &&
            base.second >= SAFE_NDC_MIN_Y &&
            top.second <= SAFE_NDC_MAX_TOP_Y
    }

    /** `true` while the lantern's base itself remains inside the visible camera frame. */
    fun isBaseVisibleOnScreen(
        viewProj: FloatArray,
        worldX: Float,
        worldY: Float,
        worldZ: Float,
    ): Boolean {
        if (viewProj.size < 16) return true
        val base = projectNdc(viewProj, worldX, worldY, worldZ) ?: return false
        return abs(base.first) <= BASE_VISIBLE_NDC_MAX_X &&
            base.second in BASE_VISIBLE_NDC_MIN_Y..BASE_VISIBLE_NDC_MAX_Y
    }

    /**
     * Decides whether an unpinned lantern should move from `current` to `candidate`.
     *
     * Prevents 1-second hopping in postures where the full lantern + badge cannot fit inside the
     * central safe band (seated 40–60 cm above a table, landscape, or holding the phone nearly
     * level): while the base is still visible on screen, only re-anchor if `candidate` itself
     * fits inside the safe viewport and moves by at least [minMoveMeters].
     */
    fun shouldReanchorAutoLantern(
        viewProj: FloatArray,
        currentX: Float,
        currentY: Float,
        currentZ: Float,
        candidateX: Float,
        candidateY: Float,
        candidateZ: Float,
        topHeightMeters: Float,
        minMoveMeters: Float = MIN_REANCHOR_MOVE_METERS,
    ): Boolean {
        if (isLanternInSafeViewport(viewProj, currentX, currentY, currentZ, topHeightMeters)) {
            return false
        }
        if (hypot(candidateX - currentX, candidateZ - currentZ) < minMoveMeters) return false
        if (!isBaseVisibleOnScreen(viewProj, currentX, currentY, currentZ)) {
            return isBaseVisibleOnScreen(viewProj, candidateX, candidateY, candidateZ)
        }
        return isLanternInSafeViewport(viewProj, candidateX, candidateY, candidateZ, topHeightMeters)
    }

    private fun projectNdc(m: FloatArray, x: Float, y: Float, z: Float): Pair<Float, Float>? {
        val cx = m[0] * x + m[4] * y + m[8] * z + m[12]
        val cy = m[1] * x + m[5] * y + m[9] * z + m[13]
        val cw = m[3] * x + m[7] * y + m[11] * z + m[15]
        if (cw <= 0.05f) return null
        return (cx / cw) to (cy / cw)
    }

    /**
     * Bitmap-pixel font size for the fixed `512 × 128` `TextNode` texture, independent of system
     * `sp` font scale so accessibility text enlargement never clips the world badge.
     */
    fun badgeFontSizePx(text: String, basePx: Float = 40f, maxCharsAtBase: Int = 20): Float {
        if (text.length <= maxCharsAtBase) return basePx
        return (basePx * maxCharsAtBase / text.length.toFloat()).coerceAtLeast(24f)
    }

    fun resolveSurvivingPlane(plane: Plane?): Plane? {
        var current = plane ?: return null
        var hops = 0
        while (current.subsumedBy != null && hops < 16) {
            current = current.subsumedBy!!
            hops++
        }
        return current
    }

    fun formatAreaSqMeters(areaSqMeters: Float, locale: Locale = Locale.getDefault()): String =
        String.format(locale, "%.1f", areaSqMeters.coerceAtLeast(0f))

    fun formatSurfaceBadge(
        roleLabel: String,
        extentX: Float,
        extentZ: Float,
        locale: Locale = Locale.getDefault(),
    ): String {
        val major = maxOf(extentX, extentZ).coerceAtLeast(0.1f)
        val minor = minOf(extentX, extentZ).coerceAtLeast(0.1f)
        return String.format(locale, "%s · %.1f × %.1f m", roleLabel, major, minor)
    }
}
