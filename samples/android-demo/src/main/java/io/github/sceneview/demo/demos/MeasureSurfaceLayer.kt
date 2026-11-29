package io.github.sceneview.demo.demos

import androidx.compose.ui.graphics.Color
import com.google.android.filament.Engine
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Quaternion
import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.length
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.demo.demos.internal.DebugMesh
import io.github.sceneview.demo.demos.internal.LivePlane
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Position
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What Measure draws on the surfaces ARCore found, instead of the library's dot grid (QA video
 * 2026-11-29, "PlaneRenderer à refaire"): the way Google Measure and Apple Mesure show them.
 *
 * - Each detected plane is a faint white veil with a soft hairline along its border, so the
 *   floor and the table read as surfaces you can measure on, without a pattern over the room.
 * - Where the centre of the screen meets a surface, a ring lies **on** that surface, tilted with
 *   it: on the floor it is an ellipse, on a wall it stands up. It tightens and turns Cobalt when
 *   the aim locks onto a point, a corner or an edge.
 *
 * Both are plain meshes built here and hung in the scene ([nodes]); [syncPlanes] and [syncRing]
 * run once a frame from `onSessionUpdated`, on the main thread. The plane veil re-uploads only
 * when a polygon changed and at most [PLANE_UPLOADS_PER_SECOND] times a second.
 */
internal class MeasureSurfaceLayer(engine: Engine, private val materialLoader: MaterialLoader) {
    private val veilMaterial = layerMaterial(Color.White.copy(alpha = VEIL_ALPHA))
    private val edgeMaterial = layerMaterial(Color.White.copy(alpha = EDGE_ALPHA))
    private val ringMaterial = layerMaterial(Color.White.copy(alpha = RING_ALPHA))
    private val ringLockedMaterial = layerMaterial(MeasureInk.accent)
    private val discMaterial = layerMaterial(Color.White.copy(alpha = DISC_ALPHA))
    private val discLockedMaterial = layerMaterial(MeasureInk.accent.copy(alpha = DISC_LOCKED_ALPHA))

    private val veil = DebugLayerNode(engine, veilMaterial, priority = VEIL_PRIORITY)
    private val edges = DebugLayerNode(engine, edgeMaterial, priority = EDGE_PRIORITY)
    private val ring = DebugLayerNode(engine, ringMaterial, priority = RING_PRIORITY)
    private val ringLocked = DebugLayerNode(engine, ringLockedMaterial, priority = RING_PRIORITY)
    private val disc = DebugLayerNode(engine, discMaterial, priority = RING_PRIORITY - 1)
    private val discLocked = DebugLayerNode(engine, discLockedMaterial, priority = RING_PRIORITY - 1)
    private val ringNodes = listOf(ring, ringLocked, disc, discLocked)

    val nodes = listOf(veil, edges) + ringNodes

    private val veilMesh = DebugMesh()
    private val edgeMesh = DebugMesh()
    private var lastSignature = 0L
    private var lastUploadNanos = 0L

    init {
        // The ring is built once, unit-sized in its own XZ plane; each frame only moves it.
        ring.upload(annulus(RING_INNER, 1f))
        ringLocked.upload(annulus(RING_INNER, 1f))
        disc.upload(annulus(0f, RING_INNER))
        discLocked.upload(annulus(0f, RING_INNER))
        ringNodes.forEach { it.isVisible = false }
    }

    /**
     * Draws the plane under the aim — the one nearest [focus] (world) — as a veil and a hairline,
     * the way the system apps light only the surface you are about to measure on. Without a
     * [focus] every plane found is drawn, so the first one is easy to spot. Nothing while not
     * [shown]. [timestampNanos] is the frame's: uploads are throttled on it.
     */
    fun syncPlanes(planes: List<LivePlane>, focus: Position?, timestampNanos: Long, shown: Boolean) {
        listOf(veil, edges).forEach { if (it.isVisible != shown) it.isVisible = shown }
        if (!shown) return
        val drawn = planes.filter { it.kind != LivePlane.Kind.Ceiling }
            .let { all -> if (focus == null) all else listOfNotNull(focusedPlane(all, focus)) }
        val signature = planesSignature(drawn)
        if (signature == lastSignature) return
        if (timestampNanos - lastUploadNanos < NANOS_PER_SECOND / PLANE_UPLOADS_PER_SECOND) return
        lastSignature = signature
        lastUploadNanos = timestampNanos
        veilMesh.clear()
        edgeMesh.clear()
        for (plane in drawn) addPlane(plane.polygon, plane.vertexCount)
        veil.upload(veilMesh)
        edges.upload(edgeMesh)
    }

    /**
     * Lays the ring on the surface at [position], facing [normal] (world, need not be unit), sized
     * for [cameraDistance] so it keeps about one size on screen; [locked] when the aim snapped.
     * `null` [position] hides it.
     */
    fun syncRing(position: Position?, normal: Float3?, cameraDistance: Float, locked: Boolean) {
        if (position == null) {
            ringNodes.forEach { if (it.isVisible) it.isVisible = false }
            return
        }
        val n = normal?.takeIf { length(it) > 1e-4f }?.let { normalize(it) } ?: Float3(0f, 1f, 0f)
        val radius = (cameraDistance * RING_SCREEN_RATIO).coerceIn(RING_MIN_M, RING_MAX_M) *
            (if (locked) RING_LOCKED_SCALE else 1f)
        val quaternion = rotationFromUp(n)
        val lifted = Position(position.x + n.x * RING_LIFT_M, position.y + n.y * RING_LIFT_M, position.z + n.z * RING_LIFT_M)
        ring.isVisible = !locked
        disc.isVisible = !locked
        ringLocked.isVisible = locked
        discLocked.isVisible = locked
        for (node in ringNodes) {
            if (!node.isVisible) continue
            node.worldPosition = lifted
            node.worldQuaternion = quaternion
            node.worldScale = Float3(radius, radius, radius)
        }
    }

    /** On the main thread, after [nodes] left the scene. */
    fun destroy() {
        nodes.forEach { it.destroy() }
        listOf(veilMaterial, edgeMaterial, ringMaterial, ringLockedMaterial, discMaterial, discLockedMaterial)
            .forEach { materialLoader.destroyMaterialInstance(it) }
    }

    private fun addPlane(polygon: FloatArray, count: Int) {
        if (count < 3) return
        var cx = 0f
        var cy = 0f
        var cz = 0f
        for (i in 0 until count) {
            cx += polygon[i * 3]
            cy += polygon[i * 3 + 1]
            cz += polygon[i * 3 + 2]
        }
        cx /= count
        cy /= count
        cz /= count
        // Newell's normal: robust for the convex, slightly noisy outlines ARCore hands over.
        var nx = 0f
        var ny = 0f
        var nz = 0f
        for (i in 0 until count) {
            val j = (i + 1) % count
            val ax = polygon[i * 3]; val ay = polygon[i * 3 + 1]; val az = polygon[i * 3 + 2]
            val bx = polygon[j * 3]; val by = polygon[j * 3 + 1]; val bz = polygon[j * 3 + 2]
            nx += (ay - by) * (az + bz)
            ny += (az - bz) * (ax + bx)
            nz += (ax - bx) * (ay + by)
        }
        val nl = sqrt(nx * nx + ny * ny + nz * nz)
        if (nl < 1e-6f) return
        nx /= nl; ny /= nl; nz /= nl
        val lift = PLANE_LIFT_M
        val centre = veilMesh.vertex(cx + nx * lift, cy + ny * lift, cz + nz * lift)
        val first = veilMesh.vertexCount
        for (i in 0 until count) {
            veilMesh.vertex(polygon[i * 3] + nx * lift, polygon[i * 3 + 1] + ny * lift, polygon[i * 3 + 2] + nz * lift)
        }
        for (i in 0 until count) {
            veilMesh.triangle(centre, first + i, first + (i + 1) % count)
        }
        // The border: a ribbon inside each edge, in the plane, EDGE_M wide.
        for (i in 0 until count) {
            val j = (i + 1) % count
            val ax = polygon[i * 3]; val ay = polygon[i * 3 + 1]; val az = polygon[i * 3 + 2]
            val bx = polygon[j * 3]; val by = polygon[j * 3 + 1]; val bz = polygon[j * 3 + 2]
            val ex = bx - ax; val ey = by - ay; val ez = bz - az
            // Across the edge, in the plane: normal x edge, pointed at the centre.
            var wx = ny * ez - nz * ey
            var wy = nz * ex - nx * ez
            var wz = nx * ey - ny * ex
            val wl = sqrt(wx * wx + wy * wy + wz * wz)
            if (wl < 1e-6f) continue
            wx /= wl; wy /= wl; wz /= wl
            if ((cx - ax) * wx + (cy - ay) * wy + (cz - az) * wz < 0f) {
                wx = -wx; wy = -wy; wz = -wz
            }
            val l = lift * 2f
            val w = EDGE_M
            val p0 = edgeMesh.vertex(ax + nx * l, ay + ny * l, az + nz * l)
            val p1 = edgeMesh.vertex(bx + nx * l, by + ny * l, bz + nz * l)
            val p2 = edgeMesh.vertex(bx + wx * w + nx * l, by + wy * w + ny * l, bz + wz * w + nz * l)
            val p3 = edgeMesh.vertex(ax + wx * w + nx * l, ay + wy * w + ny * l, az + wz * w + nz * l)
            edgeMesh.quad(p0, p1, p2, p3)
        }
    }

    private fun layerMaterial(color: Color): MaterialInstance =
        materialLoader.createUnlitColorInstance(color).apply { setCullingMode(Material.CullingMode.NONE) }

    companion object {
        /** Under everything Measure draws: the surfaces are the ground, not the subject. */
        const val VEIL_PRIORITY = 1
        const val EDGE_PRIORITY = 2
        const val RING_PRIORITY = 5

        const val VEIL_ALPHA = 0.10f
        const val EDGE_ALPHA = 0.30f
        const val RING_ALPHA = 0.92f
        const val DISC_ALPHA = 0.14f
        const val DISC_LOCKED_ALPHA = 0.32f

        /** The border hairline across, metres: thin from across a room, never a bar up close. */
        const val EDGE_M = 0.006f

        /** Lift off the surface, metres, so the veil never fights the camera image's depth. */
        const val PLANE_LIFT_M = 0.001f
        const val RING_LIFT_M = 0.003f

        /** Ring radius per metre of distance: about 7 % of the view's width on a Pixel. */
        const val RING_SCREEN_RATIO = 0.045f
        const val RING_MIN_M = 0.018f
        const val RING_MAX_M = 0.16f
        const val RING_INNER = 0.82f
        const val RING_LOCKED_SCALE = 0.62f

        const val PLANE_UPLOADS_PER_SECOND = 8L
        const val NANOS_PER_SECOND = 1_000_000_000L
        private const val RING_SEGMENTS = 48

        /** A flat ring (or a disc when [inner] is 0) of outer radius [outer], in the XZ plane. */
        fun annulus(inner: Float, outer: Float): DebugMesh {
            val mesh = DebugMesh(RING_SEGMENTS * 2 + 1)
            if (inner <= 0f) {
                val centre = mesh.vertex(0f, 0f, 0f)
                for (i in 0 until RING_SEGMENTS) {
                    val a = (2.0 * PI * i / RING_SEGMENTS).toFloat()
                    mesh.vertex(cos(a) * outer, 0f, sin(a) * outer)
                }
                for (i in 0 until RING_SEGMENTS) mesh.triangle(centre, 1 + i, 1 + (i + 1) % RING_SEGMENTS)
                return mesh
            }
            for (i in 0 until RING_SEGMENTS) {
                val a = (2.0 * PI * i / RING_SEGMENTS).toFloat()
                mesh.vertex(cos(a) * inner, 0f, sin(a) * inner)
                mesh.vertex(cos(a) * outer, 0f, sin(a) * outer)
            }
            for (i in 0 until RING_SEGMENTS) {
                val j = (i + 1) % RING_SEGMENTS
                mesh.quad(i * 2, i * 2 + 1, j * 2 + 1, j * 2)
            }
            return mesh
        }

        /** The rotation taking +Y onto the unit vector [n]. */
        fun rotationFromUp(n: Float3): Quaternion {
            val up = Float3(0f, 1f, 0f)
            val d = dot(up, n).coerceIn(-1f, 1f)
            if (d > 0.9999f) return Quaternion()
            if (d < -0.9999f) return Quaternion.fromAxisAngle(Float3(1f, 0f, 0f), 180f)
            val axis = normalize(cross(up, n))
            return Quaternion.fromAxisAngle(axis, Math.toDegrees(acos(d).toDouble()).toFloat())
        }

        /**
         * The plane [focus] lies on: within [FOCUS_PLANE_M] of its plane and inside its outline's
         * reach from the centre; the nearest such plane, or `null`.
         */
        fun focusedPlane(planes: List<LivePlane>, focus: Position): LivePlane? {
            var best: LivePlane? = null
            var bestDistance = Float.MAX_VALUE
            for (plane in planes) {
                val p = plane.polygon
                val n = plane.vertexCount
                if (n < 3) continue
                var cx = 0f; var cy = 0f; var cz = 0f
                for (i in 0 until n) { cx += p[i * 3]; cy += p[i * 3 + 1]; cz += p[i * 3 + 2] }
                cx /= n; cy /= n; cz /= n
                var nx = 0f; var ny = 0f; var nz = 0f
                var reach = 0f
                for (i in 0 until n) {
                    val j = (i + 1) % n
                    nx += (p[i * 3 + 1] - p[j * 3 + 1]) * (p[i * 3 + 2] + p[j * 3 + 2])
                    ny += (p[i * 3 + 2] - p[j * 3 + 2]) * (p[i * 3] + p[j * 3])
                    nz += (p[i * 3] - p[j * 3]) * (p[i * 3 + 1] + p[j * 3 + 1])
                    val dx = p[i * 3] - cx; val dy = p[i * 3 + 1] - cy; val dz = p[i * 3 + 2] - cz
                    reach = maxOf(reach, sqrt(dx * dx + dy * dy + dz * dz))
                }
                val nl = sqrt(nx * nx + ny * ny + nz * nz)
                if (nl < 1e-6f) continue
                val fx = focus.x - cx; val fy = focus.y - cy; val fz = focus.z - cz
                val off = kotlin.math.abs((fx * nx + fy * ny + fz * nz) / nl)
                val along = sqrt(fx * fx + fy * fy + fz * fz)
                if (off < FOCUS_PLANE_M && along <= reach + FOCUS_PLANE_M && off < bestDistance) {
                    best = plane
                    bestDistance = off
                }
            }
            return best
        }

        /** How far off a plane the aim may be and still be on it, metres. */
        const val FOCUS_PLANE_M = 0.05f

        /** Cheap fingerprint of the planes' outlines, to the centimetre. */
        fun planesSignature(planes: List<LivePlane>): Long {
            var h = 1125899906842597L
            for (plane in planes) {
                h = 31 * h + plane.id
                h = 31 * h + plane.vertexCount
                val p = plane.polygon
                var i = 0
                while (i + 2 < p.size) {
                    h = 31 * h + (p[i] * 100f).toInt()
                    h = 31 * h + (p[i + 2] * 100f).toInt()
                    i += 3
                }
            }
            return h
        }
    }
}
