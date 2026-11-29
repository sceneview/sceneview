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
 * - While nothing is aimed at yet, each detected plane is a faint white veil, so the floor and
 *   the table read as surfaces you can measure on, without a pattern over the room.
 * - Where the centre of the screen meets a surface, a ring lies **on** that surface, tilted with
 *   it: on the floor it is an ellipse, on a wall it stands up. A soft light fades out around it,
 *   so the surface shows where you aim and nowhere else (the polygon outlines read as rendering
 *   bugs on the device). The ring tightens and turns Cobalt when the aim locks onto a point, a
 *   corner or an edge.
 *
 * Both are plain meshes built here and hung in the scene ([nodes]); [syncPlanes] and [syncRing]
 * run once a frame from `onSessionUpdated`, on the main thread. The plane veil re-uploads only
 * when a polygon changed and at most [PLANE_UPLOADS_PER_SECOND] times a second.
 */
internal class MeasureSurfaceLayer(engine: Engine, private val materialLoader: MaterialLoader) {
    private val veilMaterial = layerMaterial(Color.White.copy(alpha = VEIL_ALPHA))
    private val ringMaterial = layerMaterial(Color.White.copy(alpha = RING_ALPHA))
    private val ringLockedMaterial = layerMaterial(MeasureInk.accent)
    private val discMaterial = layerMaterial(Color.White.copy(alpha = DISC_ALPHA))
    private val discLockedMaterial = layerMaterial(MeasureInk.accent.copy(alpha = DISC_LOCKED_ALPHA))
    private val glowMaterials = GLOW_ALPHAS.map { layerMaterial(Color.White.copy(alpha = it)) }

    private val veil = DebugLayerNode(engine, veilMaterial, priority = VEIL_PRIORITY)
    private val ring = DebugLayerNode(engine, ringMaterial, priority = RING_PRIORITY)
    private val ringLocked = DebugLayerNode(engine, ringLockedMaterial, priority = RING_PRIORITY)
    private val disc = DebugLayerNode(engine, discMaterial, priority = RING_PRIORITY - 1)
    private val discLocked = DebugLayerNode(engine, discLockedMaterial, priority = RING_PRIORITY - 1)
    private val glow = glowMaterials.map { DebugLayerNode(engine, it, priority = GLOW_PRIORITY) }
    private val ringNodes = listOf(ring, ringLocked, disc, discLocked)

    val nodes = listOf(veil) + glow + ringNodes

    private val veilMesh = DebugMesh()
    private var lastSignature = 0L
    private var lastUploadNanos = 0L

    init {
        // The ring is built once, unit-sized in its own XZ plane; each frame only moves it.
        ring.upload(annulus(RING_INNER, 1f))
        ringLocked.upload(annulus(RING_INNER, 1f))
        disc.upload(annulus(0f, RING_INNER))
        discLocked.upload(annulus(0f, RING_INNER))
        glow.forEachIndexed { i, node -> node.upload(annulus(GLOW_STEPS[i], GLOW_STEPS[i + 1])) }
        (ringNodes + glow).forEach { it.isVisible = false }
    }

    /**
     * Draws every plane found as a faint veil while nothing is aimed at, so the first one is easy
     * to spot; once the aim is on a surface ([focus], world), the ring's own glow shows it and the
     * veils go. Nothing while not [shown]. [timestampNanos] is the frame's: uploads are throttled
     * on it.
     */
    fun syncPlanes(planes: List<LivePlane>, focus: Position?, timestampNanos: Long, shown: Boolean) {
        val visible = shown && focus == null
        if (veil.isVisible != visible) veil.isVisible = visible
        if (!visible) return
        val drawn = planes.filter { it.kind != LivePlane.Kind.Ceiling }
        val signature = planesSignature(drawn)
        if (signature == lastSignature) return
        if (timestampNanos - lastUploadNanos < NANOS_PER_SECOND / PLANE_UPLOADS_PER_SECOND) return
        lastSignature = signature
        lastUploadNanos = timestampNanos
        veilMesh.clear()
        for (plane in drawn) addPlane(plane.polygon, plane.vertexCount)
        veil.upload(veilMesh)
    }

    /**
     * Lays the ring on the surface at [position], facing [normal] (world, need not be unit), sized
     * for [cameraDistance] so it keeps about one size on screen; [locked] when the aim snapped.
     * `null` [position] hides it.
     */
    fun syncRing(position: Position?, normal: Float3?, cameraDistance: Float, locked: Boolean) {
        if (position == null) {
            (ringNodes + glow).forEach { if (it.isVisible) it.isVisible = false }
            return
        }
        val n = normal?.takeIf { length(it) > 1e-4f }?.let { normalize(it) } ?: Float3(0f, 1f, 0f)
        val base = (cameraDistance * RING_SCREEN_RATIO).coerceIn(RING_MIN_M, RING_MAX_M)
        val radius = base * (if (locked) RING_LOCKED_SCALE else 1f)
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
        // The glow keeps its size when the ring tightens: the surface did not change.
        for (node in glow) {
            if (!node.isVisible) node.isVisible = true
            node.worldPosition = lifted
            node.worldQuaternion = quaternion
            node.worldScale = Float3(base, base, base)
        }
    }

    /** On the main thread, after [nodes] left the scene. */
    fun destroy() {
        nodes.forEach { it.destroy() }
        (listOf(veilMaterial, ringMaterial, ringLockedMaterial, discMaterial, discLockedMaterial) + glowMaterials)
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
    }

    private fun layerMaterial(color: Color): MaterialInstance =
        materialLoader.createUnlitColorInstance(color).apply { setCullingMode(Material.CullingMode.NONE) }

    companion object {
        /** Under everything Measure draws: the surfaces are the ground, not the subject. */
        const val VEIL_PRIORITY = 1
        const val GLOW_PRIORITY = 2
        const val RING_PRIORITY = 5

        const val VEIL_ALPHA = 0.08f
        const val RING_ALPHA = 0.92f
        const val DISC_ALPHA = 0.14f
        const val DISC_LOCKED_ALPHA = 0.32f

        /**
         * The light around the ring, in ring radii: bands from the ring out, each fainter, so it
         * fades into the surface instead of ending on an edge.
         */
        val GLOW_STEPS = floatArrayOf(1f, 1.7f, 2.4f, 3.1f, 3.8f)
        val GLOW_ALPHAS = floatArrayOf(0.12f, 0.08f, 0.045f, 0.02f)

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
