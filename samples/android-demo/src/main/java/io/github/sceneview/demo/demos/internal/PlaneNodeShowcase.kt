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

/** Where the showcase subject is pinned in a plane's local XZ coordinates. */
internal data class PinnedPlaneAttachment(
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

    fun onPinSurface(planeKey: Any, localX: Float, localZ: Float): PlaneNodeShowcaseState =
        copy(pinned = PinnedPlaneAttachment(planeKey, localX, localZ))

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

/** Pure, unit-tested geometry, classification, and placement rules for Room Surfaces. */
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

    data class PlaneMeshData(
        val vertices: List<Geometry.Vertex>,
        val indices: List<Int>,
    )

    /**
     * Filters out fleeting ARCore slivers (chair legs, pot rims, fabric folds). Vertical planes
     * require a stricter footprint so stray wall guesses never clutter a living room.
     */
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
        halfWidth: Float = 0.011f,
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
            if (old.outlineXz.size != next.outlineXz.size) return true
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

    /** Picks a foreground resting point inside [outlineXz] inset away from the boundary. */
    fun defaultAttachmentPoint(
        outlineXz: FloatArray,
        preferredLocalX: Float,
        preferredLocalZ: Float,
        edgeInsetFactor: Float = 0.45f,
    ): Pair<Float, Float> {
        val count = outlineXz.size / 2
        if (count < 3) return 0f to 0f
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
        if (hypot(dx, dz) < 1e-4f) return cx to cz
        var low = 0f
        var high = 1f
        repeat(10) {
            val mid = (low + high) * 0.5f
            if (isPointInPolygonXz(outlineXz, cx + dx * mid, cz + dz * mid)) low = mid else high = mid
        }
        val t = (low * edgeInsetFactor).coerceIn(0f, 1f)
        return (cx + dx * t) to (cz + dz * t)
    }

    /** Returns `true` when an untouched auto-placed preview point falls outside the forward cone. */
    fun isAutoPreviewOffscreen(
        camPosX: Float,
        camPosZ: Float,
        forwardX: Float,
        forwardZ: Float,
        targetX: Float,
        targetZ: Float,
        minCos: Float = 0.88f,
    ): Boolean {
        val fwdLen = hypot(forwardX, forwardZ)
        val dx = targetX - camPosX
        val dz = targetZ - camPosZ
        val toLen = hypot(dx, dz)
        if (fwdLen < 1e-4f || toLen < 0.35f) return false
        val dot = ((forwardX / fwdLen) * (dx / toLen)) + ((forwardZ / fwdLen) * (dz / toLen))
        return dot < minCos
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
