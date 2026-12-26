package io.github.sceneview.demo.demos.internal

import android.view.MotionEvent
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import dev.romainguy.kotlin.math.Quaternion
import io.github.sceneview.collision.Box
import io.github.sceneview.collision.CollisionShape
import io.github.sceneview.collision.Sphere
import io.github.sceneview.collision.TransformProvider
import io.github.sceneview.collision.Vector3
import io.github.sceneview.demo.R
import io.github.sceneview.demo.fitOrbitRadius
import io.github.sceneview.material.materialOrNull
import io.github.sceneview.material.setEmissiveFactor
import io.github.sceneview.material.setEmissiveIndex
import io.github.sceneview.material.setEmissiveStrength
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Transform
import io.github.sceneview.math.colorOf
import io.github.sceneview.math.toLinearSpace
import io.github.sceneview.math.toMatrix
import io.github.sceneview.node.ModelPart
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

internal const val TOTEM_ASSET_PATH = "procedural/atelier-totem.glb"
internal const val TOTEM_QA_IDLE = "idle"
internal const val TOTEM_QA_TAPPED = "tapped"
internal const val TOTEM_QA_DRAGGED = "dragged"
internal const val TOTEM_QA_IMPACT = "impact"

/** The six sculpted parts of the Atelier Totem, ordered bottom to top along the stack. */
internal enum class TotemPartId(
    val gltfName: String,
    @param:StringRes val labelRes: Int,
    val restY: Float,
    val popDirectionX: Float,
    val popYawDegrees: Float,
    val baseTint: Color,
) {
    ObsidianBase("obsidian_base", R.string.demo_picking_part_obsidian_base, 0.000f, -0.012f, 6f, Color(0xFF4A5468)),
    TerracottaVessel("terracotta_vessel", R.string.demo_picking_part_terracotta_vessel, 0.104f, -0.028f, 9f, Color(0xFFE06844)),
    BrassCollar("brass_collar", R.string.demo_picking_part_brass_collar, 0.386f, 0.024f, -8f, Color(0xFFEBC066)),
    CobaltArch("cobalt_arch", R.string.demo_picking_part_cobalt_arch, 0.478f, 0.042f, -11f, Color(0xFF2864FA)),
    EmeraldLens("emerald_lens", R.string.demo_picking_part_emerald_lens, 0.710f, -0.032f, 10f, Color(0xFF1AA688)),
    IvoryFinial("ivory_finial", R.string.demo_picking_part_ivory_finial, 0.834f, 0.018f, -7f, Color(0xFFF6F1E7));

    companion object {
        fun fromGltfName(name: String?): TotemPartId? = entries.firstOrNull { it.gltfName == name }
    }
}

/** One SceneView [CollisionShape] attached to a totem piece in that piece's local frame. */
internal data class TotemColliderVolume(
    val part: TotemPartId,
    val id: String,
    val makeShape: () -> CollisionShape,
)

/**
 * Exact compound SceneView [CollisionShape] layout matching `atelier-totem.glb`.
 *
 * Vertical breathing clearances (8–14 mm) keep all six pieces strictly non-overlapping at rest,
 * while the Cobalt Arch's two separate leg boxes frame the Brass Bowl's central spindle (81 mm
 * clear on each side) so sliding the arch hits the brass pin instead of passing through it.
 */
internal object TotemColliderLayout {
    val volumes: List<TotemColliderVolume> = listOf(
        TotemColliderVolume(TotemPartId.ObsidianBase, "base") {
            Box(Vector3(0.44f, 0.098f, 0.44f), Vector3(0f, 0.049f, 0f))
        },
        TotemColliderVolume(TotemPartId.TerracottaVessel, "vessel") {
            Box(Vector3(0.36f, 0.274f, 0.36f), Vector3(0f, 0.143f, 0f))
        },
        TotemColliderVolume(TotemPartId.BrassCollar, "bowl") {
            Box(Vector3(0.46f, 0.086f, 0.46f), Vector3(0f, 0.049f, 0f))
        },
        TotemColliderVolume(TotemPartId.BrassCollar, "spindle") {
            Box(Vector3(0.032f, 0.132f, 0.032f), Vector3(0f, 0.158f, 0f))
        },
        TotemColliderVolume(TotemPartId.CobaltArch, "left_leg") {
            Box(Vector3(0.098f, 0.168f, 0.124f), Vector3(-0.146f, 0.092f, 0f))
        },
        TotemColliderVolume(TotemPartId.CobaltArch, "right_leg") {
            Box(Vector3(0.098f, 0.168f, 0.124f), Vector3(0.146f, 0.092f, 0f))
        },
        TotemColliderVolume(TotemPartId.CobaltArch, "crown") {
            Box(Vector3(0.280f, 0.076f, 0.124f), Vector3(0f, 0.188f, 0f))
        },
        TotemColliderVolume(TotemPartId.EmeraldLens, "lens") {
            Box(Vector3(0.320f, 0.112f, 0.268f), Vector3(0f, 0.064f, 0f))
        },
        TotemColliderVolume(TotemPartId.IvoryFinial, "body") {
            Sphere(0.080f, Vector3(0f, 0.088f, 0f))
        },
        TotemColliderVolume(TotemPartId.IvoryFinial, "tip") {
            Sphere(0.048f, Vector3(0f, 0.196f, 0f))
        },
    )
}

/**
 * Queries which other totem pieces currently intersect [part] using SceneView's [CollisionShape]s.
 *
 * At runtime, [PickingAndCollisionDemo] implements this via real collider [Node]s registered in
 * `CollisionSystem` (`node.overlapTestAll()`). In JVM tests and deterministic QA seeding,
 * [TotemShapeOverlapQuery] evaluates the same `CollisionShape.transform` + `shapeIntersection`.
 */
internal fun interface TotemOverlapQuery {
    fun overlappingParts(part: TotemPartId, simulation: TotemKineticSimulation): Set<TotemPartId>
}

/** Pure-Kotlin evaluator of [TotemColliderLayout] using `sceneview-core`'s [CollisionShape] SAT. */
internal object TotemShapeOverlapQuery : TotemOverlapQuery {
    private val localShapesByPart: Map<TotemPartId, List<CollisionShape>> =
        TotemColliderLayout.volumes.groupBy({ it.part }, { it.makeShape() })

    override fun overlappingParts(part: TotemPartId, simulation: TotemKineticSimulation): Set<TotemPartId> {
        val partShapes = transformedShapes(part, simulation)
        val hits = mutableSetOf<TotemPartId>()
        for (other in TotemPartId.entries) {
            if (other == part) continue
            val otherShapes = transformedShapes(other, simulation)
            if (partShapes.any { a -> otherShapes.any { b -> a.shapeIntersection(b) } }) {
                hits.add(other)
            }
        }
        return hits
    }

    private fun transformedShapes(part: TotemPartId, sim: TotemKineticSimulation): List<CollisionShape> {
        val matrix = sim.worldTransformOf(part).toMatrix()
        val provider = TransformProvider { matrix }
        return localShapesByPart.getValue(part).map { it.transform(provider) }
    }
}

internal data class TotemCollisionEvent(
    val mover: TotemPartId,
    val neighbor: TotemPartId,
)

/** Per-piece spring displacement, orientation, and brief contact sheen state. */
internal class TotemPieceState(val id: TotemPartId) {
    var x: Float = 0f
    var y: Float = 0f
    var z: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var vz: Float = 0f

    var pitch: Float = 0f
    var yaw: Float = 0f
    var roll: Float = 0f
    var vPitch: Float = 0f
    var vYaw: Float = 0f
    var vRoll: Float = 0f

    var contactGlow: Float = 0f
    var grabbed: Boolean = false

    fun reset() {
        x = 0f; y = 0f; z = 0f; vx = 0f; vy = 0f; vz = 0f
        pitch = 0f; yaw = 0f; roll = 0f; vPitch = 0f; vYaw = 0f; vRoll = 0f
        contactGlow = 0f; grabbed = false
    }

    fun isActive(tx: Float, ty: Float, tz: Float, tPitch: Float, tYaw: Float): Boolean =
        grabbed ||
            abs(x - tx) > PickingStageMath.POS_EPS ||
            abs(y - ty) > PickingStageMath.POS_EPS ||
            abs(z - tz) > PickingStageMath.POS_EPS ||
            abs(vx) > PickingStageMath.POS_EPS ||
            abs(vy) > PickingStageMath.POS_EPS ||
            abs(vz) > PickingStageMath.POS_EPS ||
            abs(pitch - tPitch) > PickingStageMath.ANG_EPS ||
            abs(yaw - tYaw) > PickingStageMath.ANG_EPS ||
            abs(roll) > PickingStageMath.ANG_EPS ||
            abs(vPitch) > PickingStageMath.ANG_EPS ||
            abs(vYaw) > PickingStageMath.ANG_EPS ||
            abs(vRoll) > PickingStageMath.ANG_EPS ||
            contactGlow > PickingStageMath.GLOW_EPS
}

/**
 * Spring-and-collision simulation for the six stacked pieces of the Atelier Totem.
 *
 * Every collision comes strictly from [TotemOverlapQuery] (SceneView `CollisionSystem` /
 * `CollisionShape` intersections). Drag displacement lives in a camera-frozen horizontal/vertical
 * plane, stops before interpenetrating obstacles (such as the central brass spindle), and pushes
 * struck pieces along the mover's actual direction of travel.
 */
internal class TotemKineticSimulation(
    qaMode: Boolean = false,
    qaState: String? = null,
) {
    val pieces: Map<TotemPartId, TotemPieceState> = TotemPartId.entries.associateWith(::TotemPieceState)
    var selectedPart: TotemPartId? = null
        private set
    var attractCuePlayed: Boolean = qaMode
        private set
    private var attractElapsed: Float = 0f
    private val pairCooldowns = mutableMapOf<Pair<TotemPartId, TotemPartId>, Float>()

    // Active drag basis frozen at ACTION_DOWN so camera azimuth never distorts drag travel.
    private var dragRightX: Float = 1f
    private var dragRightZ: Float = 0f
    private var dragOriginX: Float = 0f
    private var dragOriginY: Float = 0f
    private var dragOriginZ: Float = 0f
    private var dragSlideRight: Float = 0f
    private var dragSlideUp: Float = 0f

    init {
        if (qaMode) seedQaState(qaState)
    }

    fun worldTransformOf(id: TotemPartId): Transform {
        val p = pieces.getValue(id)
        return Transform(
            position = Position(p.x, id.restY + p.y, p.z),
            quaternion = Quaternion.fromEuler(Rotation(p.pitch, p.yaw, p.roll)),
        )
    }

    fun reset(qaMode: Boolean = false, qaState: String? = null) {
        pieces.values.forEach { it.reset() }
        selectedPart = null
        attractElapsed = 0f
        attractCuePlayed = qaMode
        pairCooldowns.clear()
        if (qaMode) seedQaState(qaState)
    }

    /** Seeds deterministic QA frames using the real collision query for dragged & impact shots. */
    fun seedQaState(qaState: String?, overlapQuery: TotemOverlapQuery = TotemShapeOverlapQuery) {
        pieces.values.forEach { it.reset() }
        pairCooldowns.clear()
        attractCuePlayed = true
        when (qaState) {
            TOTEM_QA_IDLE -> {
                selectedPart = null
            }
            TOTEM_QA_DRAGGED -> {
                // Slide the Cobalt Arch rightward right up to the central brass spindle (no clipping).
                beginDrag(TotemPartId.CobaltArch, cameraYawRadians = 0f)
                repeat(8) { updateDrag(TotemPartId.CobaltArch, deltaRight = 0.0095f, deltaUp = 0f, overlapQuery = overlapQuery) }
                pieces.getValue(TotemPartId.CobaltArch).grabbed = false
            }
            TOTEM_QA_IMPACT -> {
                // Drive two real CollisionShape contacts in sequence:
                // 1) Cobalt Arch slides rightward until its left leg hits the Brass Spindle (pushing Brass Bowl right).
                // 2) Cobalt Arch lifts upward into the Emerald Stone (pushing Emerald & Porcelain Flame upward).
                beginDrag(TotemPartId.CobaltArch, cameraYawRadians = 0f)
                repeat(10) { updateDrag(TotemPartId.CobaltArch, deltaRight = 0.010f, deltaUp = 0f, overlapQuery = overlapQuery) }
                repeat(4) { updateDrag(TotemPartId.CobaltArch, deltaRight = 0f, deltaUp = 0.006f, overlapQuery = overlapQuery) }
                endDrag(TotemPartId.CobaltArch, cancelled = false)
                repeat(4) { step(0.016f, overlapQuery) }
            }
            else -> {
                // Default hero & TOTEM_QA_TAPPED: Cobalt Arch cleanly popped forward off the spindle.
                selectedPart = TotemPartId.CobaltArch
                pieces.getValue(TotemPartId.CobaltArch).apply {
                    x = TotemPartId.CobaltArch.popDirectionX
                    y = 0.024f
                    z = 0.088f
                    pitch = 7f
                    yaw = TotemPartId.CobaltArch.popYawDegrees
                }
            }
        }
    }

    /** Toggles or switches the selected piece on tap. */
    fun triggerTap(id: TotemPartId): Boolean {
        attractCuePlayed = true
        val selecting = selectedPart != id
        selectedPart = if (selecting) id else null
        val piece = pieces.getValue(id)
        if (selecting) {
            piece.vz += 0.52f
            piece.vy += 0.16f
            piece.vYaw += id.popYawDegrees * 3.0f
        } else {
            piece.vz -= 0.40f
        }
        return selecting
    }

    /** Begins a drag on [id], freezing the camera's horizontal right axis for the whole gesture. */
    fun beginDrag(id: TotemPartId, cameraYawRadians: Float) {
        attractCuePlayed = true
        selectedPart = id
        val piece = pieces.getValue(id)
        piece.grabbed = true
        piece.vx = 0f; piece.vy = 0f; piece.vz = 0f
        dragRightX = cos(cameraYawRadians)
        dragRightZ = -sin(cameraYawRadians)
        dragOriginX = piece.x
        dragOriginY = piece.y
        dragOriginZ = piece.z
        dragSlideRight = 0f
        dragSlideUp = 0f
    }

    /**
     * Moves the grabbed piece in the frozen camera plane `(deltaRight, deltaUp)` and checks real
     * SceneView collisions via [overlapQuery]. Stops before interpenetrating any colliding piece
     * and pushes every struck neighbor along the actual motion direction.
     */
    fun updateDrag(
        id: TotemPartId,
        deltaRight: Float,
        deltaUp: Float,
        overlapQuery: TotemOverlapQuery,
    ): TotemCollisionEvent? {
        val piece = pieces.getValue(id)
        if (!piece.grabbed) return null

        val prevX = piece.x; val prevY = piece.y; val prevZ = piece.z
        val prevRoll = piece.roll; val prevPitch = piece.pitch
        val prevRight = dragSlideRight; val prevUp = dragSlideUp

        val nextRight = (prevRight + deltaRight).coerceIn(-PickingStageMath.MAX_DRAG_RIGHT, PickingStageMath.MAX_DRAG_RIGHT)
        val nextUp = (prevUp + deltaUp).coerceIn(-PickingStageMath.MAX_DRAG_DOWN, PickingStageMath.MAX_DRAG_UP)
        val candX = dragOriginX + nextRight * dragRightX
        val candY = (dragOriginY + nextUp).coerceIn(-0.08f, 0.16f)
        val candZ = dragOriginZ + nextRight * dragRightZ

        val moveDx = candX - prevX
        val moveDy = candY - prevY
        val moveDz = candZ - prevZ
        val moveLen = sqrt(moveDx * moveDx + moveDy * moveDy + moveDz * moveDz)
        if (moveLen < 1e-6f) return null

        applyDragPose(piece, candX, candY, candZ)
        val hits = overlapQuery.overlappingParts(id, this)
        if (hits.isEmpty()) {
            dragSlideRight = nextRight
            dragSlideUp = nextUp
            piece.vx = (moveDx * 40f).coerceIn(-2f, 2f)
            piece.vy = (moveDy * 40f).coerceIn(-2f, 2f)
            piece.vz = (moveDz * 40f).coerceIn(-2f, 2f)
            return null
        }

        // Binary-search back along [prev -> cand] so the dragged piece stops cleanly at contact
        // rather than penetrating the brass spindle or neighboring piece.
        var lo = 0f
        var hi = 1f
        repeat(6) {
            val mid = (lo + hi) * 0.5f
            val mx = prevX + moveDx * mid
            val my = prevY + moveDy * mid
            val mz = prevZ + moveDz * mid
            applyDragPose(piece, mx, my, mz)
            if (overlapQuery.overlappingParts(id, this).isEmpty()) lo = mid else hi = mid
        }
        val safeRight = prevRight + (nextRight - prevRight) * lo
        val safeUp = prevUp + (nextUp - prevUp) * lo
        applyDragPose(piece, prevX + moveDx * lo, prevY + moveDy * lo, prevZ + moveDz * lo)
        if (lo == 0f) {
            piece.roll = prevRoll
            piece.pitch = prevPitch
        }
        dragSlideRight = safeRight
        dragSlideUp = safeUp
        piece.vx = 0f; piece.vy = 0f; piece.vz = 0f

        val dirX = moveDx / moveLen
        val dirY = moveDy / moveLen
        val dirZ = moveDz / moveLen
        val strength = (moveLen * 55f).coerceIn(0.55f, 1f)
        var reported: TotemCollisionEvent? = null
        for (hitPart in hits) {
            if (deliverCollisionImpulse(mover = id, hit = hitPart, dirX = dirX, dirY = dirY, dirZ = dirZ, strength = strength)) {
                if (reported == null) reported = TotemCollisionEvent(id, hitPart)
            }
        }
        return reported
    }

    private fun applyDragPose(piece: TotemPieceState, x: Float, y: Float, z: Float) {
        piece.x = x
        piece.y = y
        piece.z = z
    }

    fun endDrag(id: TotemPartId, cancelled: Boolean) {
        val piece = pieces.getValue(id)
        if (!piece.grabbed) return
        piece.grabbed = false
        if (cancelled) {
            piece.vx *= 0.25f; piece.vy *= 0.25f; piece.vz *= 0.25f
        }
    }

    /** Advances spring integration and resolves real collisions between free-moving pieces. */
    fun step(dtSeconds: Float, overlapQuery: TotemOverlapQuery): TotemCollisionEvent? {
        val dt = dtSeconds.coerceIn(0f, 0.05f)
        if (dt <= 0f) return null

        val iter = pairCooldowns.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            val next = entry.value - dt
            if (next <= 0f) iter.remove() else entry.setValue(next)
        }

        if (!attractCuePlayed) {
            attractElapsed += dt
            if (attractElapsed >= 0.55f) {
                attractCuePlayed = true
                pieces.getValue(TotemPartId.CobaltArch).apply {
                    vz += 0.44f
                    vy += 0.10f
                    vYaw -= 28f
                }
            }
        }

        val linStiff = 115f
        val linDamp = 14.5f
        val angStiff = 105f
        val angDamp = 13.0f
        val glowDecay = exp(-dt * 4.8f)
        var reported: TotemCollisionEvent? = null

        for (id in TotemPartId.entries) {
            val p = pieces.getValue(id)
            p.contactGlow = if (p.contactGlow > PickingStageMath.GLOW_EPS) p.contactGlow * glowDecay else 0f
            if (p.grabbed) continue

            val prevX = p.x; val prevY = p.y; val prevZ = p.z
            val (tx, ty, tz, tPitch, tYaw) = restTargetFor(id)
            p.vx += ((tx - p.x) * linStiff - p.vx * linDamp) * dt
            p.vy += ((ty - p.y) * linStiff - p.vy * linDamp) * dt
            p.vz += ((tz - p.z) * linStiff - p.vz * linDamp) * dt
            p.x = (p.x + p.vx * dt).coerceIn(-0.20f, 0.20f)
            p.y = (p.y + p.vy * dt).coerceIn(-0.08f, 0.16f)
            p.z = (p.z + p.vz * dt).coerceIn(-0.14f, 0.16f)

            p.vPitch += ((tPitch - p.pitch) * angStiff - p.vPitch * angDamp) * dt
            p.vYaw += ((tYaw - p.yaw) * angStiff - p.vYaw * angDamp) * dt
            p.vRoll += ((0f - p.roll) * angStiff - p.vRoll * angDamp) * dt
            p.pitch = (p.pitch + p.vPitch * dt).coerceIn(-20f, 20f)
            p.yaw = (p.yaw + p.vYaw * dt).coerceIn(-24f, 24f)
            p.roll = (p.roll + p.vRoll * dt).coerceIn(-22f, 22f)

            val speed = sqrt(p.vx * p.vx + p.vy * p.vy + p.vz * p.vz)
            if (speed > 0.04f) {
                val hits = overlapQuery.overlappingParts(id, this)
                if (hits.isNotEmpty()) {
                    val dirX = p.vx / speed
                    val dirY = p.vy / speed
                    val dirZ = p.vz / speed
                    // Back off to previous non-overlapping pose and bounce gently.
                    p.x = prevX; p.y = prevY; p.z = prevZ
                    val strength = (speed * 0.9f).coerceIn(0.4f, 1f)
                    for (hitPart in hits) {
                        if (deliverCollisionImpulse(id, hitPart, dirX, dirY, dirZ, strength)) {
                            if (reported == null) reported = TotemCollisionEvent(id, hitPart)
                        }
                    }
                    p.vx *= -0.35f; p.vy *= -0.35f; p.vz *= -0.35f
                }
            }

            if (!p.isActive(tx, ty, tz, tPitch, tYaw)) {
                p.x = tx; p.y = ty; p.z = tz; p.vx = 0f; p.vy = 0f; p.vz = 0f
                p.pitch = tPitch; p.yaw = tYaw; p.roll = 0f
                p.vPitch = 0f; p.vYaw = 0f; p.vRoll = 0f
            }
        }
        return reported
    }

    private fun deliverCollisionImpulse(
        mover: TotemPartId,
        hit: TotemPartId,
        dirX: Float,
        dirY: Float,
        dirZ: Float,
        strength: Float,
    ): Boolean {
        val pair = if (mover.ordinal < hit.ordinal) mover to hit else hit to mover
        if (pair in pairCooldowns) return false
        pairCooldowns[pair] = 0.22f

        val moverPiece = pieces.getValue(mover)
        val hitPiece = pieces.getValue(hit)
        val glow = (0.55f + 0.25f * strength).coerceAtMost(0.80f)
        moverPiece.contactGlow = maxOf(moverPiece.contactGlow, glow)
        hitPiece.contactGlow = maxOf(hitPiece.contactGlow, glow)

        if (!hitPiece.grabbed) {
            val impulse = 0.95f * strength
            hitPiece.vx += dirX * impulse
            hitPiece.vy += dirY * impulse
            hitPiece.vz += dirZ * impulse
            // Pushing right (+X) tilts the struck piece right (negative Z roll); forward (+Z) pitches forward.
            hitPiece.vRoll -= dirX * 125f * strength
            hitPiece.vPitch += dirZ * 105f * strength
            if (abs(dirY) > 0.35f) {
                hitPiece.vRoll -= dirX * 45f * strength
            }
        }
        return true
    }

    private data class PieceTarget(val x: Float, val y: Float, val z: Float, val pitch: Float, val yaw: Float)

    private fun restTargetFor(id: TotemPartId): PieceTarget = when (selectedPart) {
        id -> PieceTarget(
            x = id.popDirectionX,
            y = if (id == TotemPartId.ObsidianBase) 0.004f else 0.022f,
            z = if (id == TotemPartId.ObsidianBase) 0.048f else 0.088f,
            pitch = if (id == TotemPartId.ObsidianBase) 3f else 7f,
            yaw = id.popYawDegrees,
        )
        else -> PieceTarget(0f, 0f, 0f, 0f, 0f)
    }

    val needsFrames: Boolean
        get() = !attractCuePlayed || TotemPartId.entries.any { id ->
            val (tx, ty, tz, tp, tyaw) = restTargetFor(id)
            pieces.getValue(id).isActive(tx, ty, tz, tp, tyaw)
        }
}

/**
 * Tracks a single-owner piece gesture claimed on `ACTION_DOWN` (following `RollingBallsDemo`),
 * so `CameraGestureDetector` never receives a half-stream whose `UP` is later swallowed.
 */
internal class TotemTouchState {
    var ownedByPiece: Boolean = false
    var activePointerId: Int = MotionEvent.INVALID_POINTER_ID
    var candidatePart: TotemPartId? = null
    var downX: Float = 0f
    var downY: Float = 0f
    var lastX: Float = 0f
    var lastY: Float = 0f
    var dragging: Boolean = false
    var cancelledMidStream: Boolean = false

    fun clear() {
        ownedByPiece = false
        activePointerId = MotionEvent.INVALID_POINTER_ID
        candidatePart = null
        dragging = false
        cancelledMidStream = false
    }
}

@Suppress("LongParameterList")
internal fun handleTotemTouch(
    event: MotionEvent,
    touchState: TotemTouchState,
    touchSlop: Float,
    viewportWidthPx: Float,
    cameraYawRadians: Float,
    pickPart: (MotionEvent) -> TotemPartId?,
    overlapQuery: TotemOverlapQuery,
    simulation: TotemKineticSimulation,
    qaMode: Boolean,
    onSelectionChanged: (TotemPartId?) -> Unit,
    onPartTapped: (TotemPartId) -> Unit,
    onCollision: (TotemCollisionEvent) -> Unit,
    requestRender: () -> Unit,
): Boolean {
    if (qaMode) return false
    when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
            // Release any stale drag if a previous stream never delivered UP/CANCEL.
            touchState.candidatePart?.takeIf { touchState.dragging }?.let {
                simulation.endDrag(it, cancelled = true)
            }
            touchState.clear()
            val partId = pickPart(event) ?: return false
            // Claim the entire pointer stream from ACTION_DOWN so the camera gesture detector
            // never starts an orbit that would miss ACTION_UP and jump on the next gesture.
            touchState.ownedByPiece = true
            touchState.activePointerId = event.getPointerId(0)
            touchState.candidatePart = partId
            touchState.downX = event.x
            touchState.downY = event.y
            touchState.lastX = event.x
            touchState.lastY = event.y
            return true
        }
        MotionEvent.ACTION_POINTER_DOWN -> {
            if (!touchState.ownedByPiece) return false
            val active = touchState.candidatePart
            if (touchState.dragging && active != null) {
                simulation.endDrag(active, cancelled = true)
                requestRender()
            }
            touchState.dragging = false
            touchState.candidatePart = null
            touchState.cancelledMidStream = true
            // Keep consuming the rest of this piece-owned stream so CameraGestureDetector does
            // not receive an orphan POINTER_DOWN without a matching ACTION_DOWN.
            return true
        }
        MotionEvent.ACTION_MOVE -> {
            if (!touchState.ownedByPiece) return false
            if (touchState.cancelledMidStream) return true
            val partId = touchState.candidatePart ?: return true
            val idx = event.findPointerIndex(touchState.activePointerId)
            if (idx < 0) return true
            val curX = event.getX(idx)
            val curY = event.getY(idx)
            if (!touchState.dragging) {
                if (hypot(curX - touchState.downX, curY - touchState.downY) < touchSlop) return true
                touchState.dragging = true
                touchState.lastX = curX
                touchState.lastY = curY
                simulation.beginDrag(partId, cameraYawRadians)
                onSelectionChanged(partId)
                requestRender()
                return true
            }
            val dxPx = curX - touchState.lastX
            val dyPx = curY - touchState.lastY
            touchState.lastX = curX
            touchState.lastY = curY
            val scale = 0.56f / viewportWidthPx.coerceAtLeast(320f)
            val deltaRight = dxPx * scale
            val deltaUp = -dyPx * scale
            simulation.updateDrag(partId, deltaRight, deltaUp, overlapQuery)?.let(onCollision)
            requestRender()
            return true
        }
        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
            if (!touchState.ownedByPiece) return false
            val partId = touchState.candidatePart
            val wasDragging = touchState.dragging
            val wasCancelled = touchState.cancelledMidStream || event.actionMasked == MotionEvent.ACTION_CANCEL
            touchState.clear()
            if (partId != null) {
                if (wasDragging) {
                    simulation.endDrag(partId, cancelled = wasCancelled)
                    requestRender()
                } else if (!wasCancelled) {
                    onPartTapped(partId)
                }
            }
            return true
        }
    }
    return touchState.ownedByPiece
}

/** Pure studio framing, self-tinted glow, and part-illumination helpers for Atelier Totem. */
internal object PickingStageMath {
    const val FLOOR_Y = 0f
    const val STAGE_VIEW_RADIUS = 1.6f
    const val MAX_DRAG_RIGHT = 0.14f
    const val MAX_DRAG_UP = 0.12f
    const val MAX_DRAG_DOWN = 0.08f
    const val POS_EPS = 0.0005f
    const val ANG_EPS = 0.05f
    const val GLOW_EPS = 0.01f

    val TOTEM_TARGET = Position(0f, 0.55f, 0f)
    const val CAMERA_FOCAL_MM = 30.0
    const val HOME_AZIMUTH_DEG = 20f
    const val HOME_ELEVATION_DEG = 8f

    fun fitTotemOrbitRadius(aspect: Float, compactHeight: Boolean): Float = fitOrbitRadius(
        extentX = 0.54f,
        extentY = 1.12f,
        extentZ = 0.54f,
        aspect = aspect.coerceIn(0.35f, 3.0f),
        elevationDegrees = HOME_ELEVATION_DEG,
        fill = if (compactHeight) 0.84f else 0.80f,
        azimuthInvariant = true,
        focalLengthMm = CAMERA_FOCAL_MM,
    )

    fun homeCameraEye(orbitRadius: Float, target: Position = TOTEM_TARGET): Position {
        val az = HOME_AZIMUTH_DEG * (PI / 180.0)
        val el = HOME_ELEVATION_DEG * (PI / 180.0)
        val horiz = orbitRadius * cos(el).toFloat()
        return Position(
            x = target.x + horiz * sin(az).toFloat(),
            y = target.y + orbitRadius * sin(el).toFloat(),
            z = target.z + horiz * cos(az).toFloat(),
        )
    }

    /**
     * Brightens [part]'s own base hue toward white so selection and contact flash illuminate the
     * piece cleanly without shifting blue to pink, green to peach, or terracotta to violet.
     */
    fun selfGlowColor(part: TotemPartId, lighten: Float = 0.32f): Color =
        lerp(part.baseTint, Color.White, lighten.coerceIn(0f, 1f))
}

/** Illuminates one [ModelPart] with a luminous studio emissive sheen while keeping its surface texture. */
internal fun applyPartGlow(part: ModelPart, color: Color, intensity: Float) {
    if (part.node.isModelDestroyed) return
    val own = part.copyMaterialInstance()
    val material = own.materialOrNull
    val linear = colorOf(color).toLinearSpace()
    if (material == null || material.hasParameter("emissiveFactor")) {
        if (material?.hasParameter("emissiveIndex") == true) own.setEmissiveIndex(-1)
        if (material?.hasParameter("emissiveStrength") == true) own.setEmissiveStrength(1.0f)
        own.setEmissiveFactor(dev.romainguy.kotlin.math.Float4(linear.r * intensity, linear.g * intensity, linear.b * intensity, 1f))
    }
}
