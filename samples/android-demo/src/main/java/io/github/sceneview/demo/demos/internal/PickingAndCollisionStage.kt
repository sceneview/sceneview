package io.github.sceneview.demo.demos.internal

import android.view.MotionEvent
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import io.github.sceneview.collision.Box
import io.github.sceneview.collision.CollisionShape
import io.github.sceneview.collision.Sphere
import io.github.sceneview.collision.Vector3
import io.github.sceneview.demo.R
import io.github.sceneview.demo.fitOrbitRadius
import io.github.sceneview.material.materialOrNull
import io.github.sceneview.material.setEmissiveFactor
import io.github.sceneview.material.setEmissiveIndex
import io.github.sceneview.material.setEmissiveStrength
import io.github.sceneview.math.Position
import io.github.sceneview.math.colorOf
import io.github.sceneview.math.toLinearSpace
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
    val popDirectionX: Float,
    val popYawDegrees: Float,
    val baseTint: Color,
) {
    ObsidianBase("obsidian_base", R.string.demo_picking_part_obsidian_base, -0.012f, 6f, Color(0xFF4A5468)),
    TerracottaVessel("terracotta_vessel", R.string.demo_picking_part_terracotta_vessel, -0.024f, 8f, Color(0xFFE06844)),
    BrassCollar("brass_collar", R.string.demo_picking_part_brass_collar, 0.022f, -8f, Color(0xFFEBC066)),
    CobaltArch("cobalt_arch", R.string.demo_picking_part_cobalt_arch, 0.036f, -11f, Color(0xFF2864FA)),
    EmeraldLens("emerald_lens", R.string.demo_picking_part_emerald_lens, -0.028f, 9f, Color(0xFF1AA688)),
    IvoryFinial("ivory_finial", R.string.demo_picking_part_ivory_finial, 0.016f, -7f, Color(0xFFF6F1E7));

    companion object {
        fun fromGltfName(name: String?): TotemPartId? = entries.firstOrNull { it.gltfName == name }
    }
}

/** One SceneView [CollisionShape] attached as a child of a piece's drawn glTF node. */
internal data class TotemColliderVolume(
    val part: TotemPartId,
    val id: String,
    val makeShape: () -> CollisionShape,
)

/**
 * Compound SceneView [CollisionShape] layout fitted to `atelier-totem.glb`.
 *
 * Vertical bounds are inset slightly (leaving 8–14 mm of vertical clearance between stacked shapes)
 * so all six pieces stay strictly non-overlapping at rest, while the Cobalt Arch's separate leg
 * boxes frame the Brass Bowl's 32 mm central spindle with 81 mm clearance on each side.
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
 * Queries which other totem pieces currently intersect [part] in SceneView's `CollisionSystem`.
 * At runtime, implemented directly with child collider nodes (`node.overlapTestAll()`).
 */
internal fun interface TotemOverlapQuery {
    fun overlappingParts(part: TotemPartId, simulation: TotemKineticSimulation): Set<TotemPartId>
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

    fun isMotionActive(tx: Float, ty: Float, tz: Float, tYaw: Float): Boolean =
        grabbed ||
            abs(x - tx) > PickingStageMath.POS_EPS ||
            abs(y - ty) > PickingStageMath.POS_EPS ||
            abs(z - tz) > PickingStageMath.POS_EPS ||
            abs(vx) > PickingStageMath.POS_EPS ||
            abs(vy) > PickingStageMath.POS_EPS ||
            abs(vz) > PickingStageMath.POS_EPS ||
            abs(pitch) > PickingStageMath.ANG_EPS ||
            abs(yaw - tYaw) > PickingStageMath.ANG_EPS ||
            abs(roll) > PickingStageMath.ANG_EPS ||
            abs(vPitch) > PickingStageMath.ANG_EPS ||
            abs(vYaw) > PickingStageMath.ANG_EPS ||
            abs(vRoll) > PickingStageMath.ANG_EPS

    fun isActive(tx: Float, ty: Float, tz: Float, tYaw: Float): Boolean =
        isMotionActive(tx, ty, tz, tYaw) || contactGlow > PickingStageMath.GLOW_EPS
}

/**
 * Spring-and-collision simulation for the six stacked pieces of the Atelier Totem.
 *
 * Every collision comes strictly from [TotemOverlapQuery] (SceneView `Node.overlapTestAll()` at
 * runtime). Selected pieces slide cleanly forward at a level attitude (+2 mm lift, 0° pitch) so
 * every piece settles calmly in < 1 s without rattling against the piece above and remains freely
 * draggable.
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
    private var freeSettleElapsed: Float = 0f
    private var postReleaseContacts: Int = 0
    private var heldContacts: Int = 0
    private var heldAnchorX: Float = 0f
    private var heldAnchorY: Float = 0f
    private var heldAnchorZ: Float = 0f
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

    fun reset(qaMode: Boolean = false, qaState: String? = null) {
        pieces.values.forEach { it.reset() }
        selectedPart = null
        attractElapsed = 0f
        freeSettleElapsed = 0f
        postReleaseContacts = 0
        heldContacts = 0
        attractCuePlayed = qaMode
        pairCooldowns.clear()
        if (qaMode) seedQaState(qaState)
    }

    /** Seeds deterministic QA preview poses as constants (simulation stays paused in QA mode). */
    fun seedQaState(qaState: String?) {
        pieces.values.forEach { it.reset() }
        pairCooldowns.clear()
        attractCuePlayed = true
        when (qaState) {
            TOTEM_QA_IDLE -> selectedPart = null
            TOTEM_QA_DRAGGED -> {
                selectedPart = TotemPartId.CobaltArch
                pieces.getValue(TotemPartId.CobaltArch).apply { x = 0.079f }
            }
            TOTEM_QA_IMPACT -> {
                selectedPart = TotemPartId.CobaltArch
                pieces.getValue(TotemPartId.CobaltArch).apply { x = 0.079f; y = 0.012f; contactGlow = 0.56f }
                pieces.getValue(TotemPartId.BrassCollar).apply { x = 0.018f; roll = -4.2f; contactGlow = 0.56f }
                pieces.getValue(TotemPartId.EmeraldLens).apply { y = 0.016f; contactGlow = 0.52f }
                pieces.getValue(TotemPartId.IvoryFinial).apply { y = 0.022f; contactGlow = 0.42f }
            }
            else -> {
                selectedPart = TotemPartId.CobaltArch
                pieces.getValue(TotemPartId.CobaltArch).apply {
                    x = TotemPartId.CobaltArch.popDirectionX
                    y = PickingStageMath.SELECT_LIFT_METERS
                    z = PickingStageMath.SELECT_POP_Z
                    yaw = TotemPartId.CobaltArch.popYawDegrees
                }
            }
        }
    }

    /** Toggles or switches the selected piece on tap without pitching into the piece above. */
    fun triggerTap(id: TotemPartId): Boolean {
        attractCuePlayed = true
        freeSettleElapsed = 0f
        postReleaseContacts = 0
        val selecting = selectedPart != id
        selectedPart = if (selecting) id else null
        val piece = pieces.getValue(id)
        if (selecting) {
            piece.vz += 0.48f
            piece.vYaw += id.popYawDegrees * 2.5f
        } else {
            piece.vz -= 0.36f
        }
        return selecting
    }

    /** Begins a drag on [id], freezing the camera's horizontal right axis for the whole gesture. */
    fun beginDrag(id: TotemPartId, cameraYawRadians: Float) {
        attractCuePlayed = true
        freeSettleElapsed = 0f
        postReleaseContacts = 0
        heldContacts = 0
        selectedPart = id
        val piece = pieces.getValue(id)
        piece.grabbed = true
        piece.vx = 0f; piece.vy = 0f; piece.vz = 0f
        heldAnchorX = piece.x
        heldAnchorY = piece.y
        heldAnchorZ = piece.z
        dragRightX = cos(cameraYawRadians)
        dragRightZ = -sin(cameraYawRadians)
        dragOriginX = piece.x
        dragOriginY = piece.y
        dragOriginZ = piece.z
        dragSlideRight = 0f
        dragSlideUp = 0f
    }

    private fun minYFor(id: TotemPartId): Float = if (id == TotemPartId.ObsidianBase) 0f else -0.08f

    /**
     * Moves the grabbed piece in the frozen camera plane `(deltaRight, deltaUp)` and checks real
     * SceneView collisions via [overlapQuery]. Only rejects moves that create a new overlap,
     * stops cleanly at contact, and pushes every struck neighbor along the motion direction.
     */
    fun updateDrag(
        id: TotemPartId,
        deltaRight: Float,
        deltaUp: Float,
        overlapQuery: TotemOverlapQuery,
    ): TotemCollisionEvent? {
        val piece = pieces.getValue(id)
        if (!piece.grabbed) return null

        // Refill the held contact budget only when the held piece genuinely travelled >= 2 cm,
        // so finger tremor or pressing steadily against a neighbor can never buzz in a loop.
        val adx = piece.x - heldAnchorX
        val ady = piece.y - heldAnchorY
        val adz = piece.z - heldAnchorZ
        val refillSq = PickingStageMath.HELD_REFILL_TRAVEL_METERS * PickingStageMath.HELD_REFILL_TRAVEL_METERS
        if (adx * adx + ady * ady + adz * adz >= refillSq) {
            heldContacts = 0
            heldAnchorX = piece.x
            heldAnchorY = piece.y
            heldAnchorZ = piece.z
        }

        val prevX = piece.x; val prevY = piece.y; val prevZ = piece.z
        val prevRight = dragSlideRight; val prevUp = dragSlideUp

        val nextRight = (prevRight + deltaRight).coerceIn(-PickingStageMath.MAX_DRAG_RIGHT, PickingStageMath.MAX_DRAG_RIGHT)
        val nextUp = (prevUp + deltaUp).coerceIn(-PickingStageMath.MAX_DRAG_DOWN, PickingStageMath.MAX_DRAG_UP)
        val candX = (dragOriginX + nextRight * dragRightX).coerceIn(PickingStageMath.BOX_MIN_X, PickingStageMath.BOX_MAX_X)
        val candY = (dragOriginY + nextUp).coerceIn(minYFor(id), PickingStageMath.BOX_MAX_Y)
        val candZ = (dragOriginZ + nextRight * dragRightZ).coerceIn(PickingStageMath.BOX_MIN_Z, PickingStageMath.BOX_MAX_Z)

        val moveDx = candX - prevX
        val moveDy = candY - prevY
        val moveDz = candZ - prevZ
        val moveLen = sqrt(moveDx * moveDx + moveDy * moveDy + moveDz * moveDz)
        if (moveLen < 1e-6f) return null

        val prevHits = overlapQuery.overlappingParts(id, this)
        piece.x = candX; piece.y = candY; piece.z = candZ
        val newHits = overlapQuery.overlappingParts(id, this) - prevHits
        if (newHits.isEmpty()) {
            dragSlideRight = nextRight
            dragSlideUp = nextUp
            piece.vx = (moveDx * 40f).coerceIn(-2f, 2f)
            piece.vy = (moveDy * 40f).coerceIn(-2f, 2f)
            piece.vz = (moveDz * 40f).coerceIn(-2f, 2f)
            return null
        }

        // Binary-search back along [prev -> cand] so the dragged piece stops cleanly at contact.
        var lo = 0f
        var hi = 1f
        repeat(6) {
            val mid = (lo + hi) * 0.5f
            piece.x = prevX + moveDx * mid
            piece.y = prevY + moveDy * mid
            piece.z = prevZ + moveDz * mid
            if ((overlapQuery.overlappingParts(id, this) - prevHits).isEmpty()) lo = mid else hi = mid
        }
        piece.x = prevX + moveDx * lo
        piece.y = prevY + moveDy * lo
        piece.z = prevZ + moveDz * lo
        dragSlideRight = prevRight + (nextRight - prevRight) * lo
        dragSlideUp = prevUp + (nextUp - prevUp) * lo
        piece.vx = 0f; piece.vy = 0f; piece.vz = 0f

        val dirX = moveDx / moveLen
        val dirY = moveDy / moveLen
        val dirZ = moveDz / moveLen
        val strength = (moveLen * 55f).coerceIn(0.55f, 1f)
        var reported: TotemCollisionEvent? = null
        for (hitPart in newHits) {
            if (
                deliverCollisionImpulse(id, hitPart, dirX, dirY, dirZ, strength, countTowardReleaseCap = false) &&
                reported == null
            ) {
                reported = TotemCollisionEvent(id, hitPart)
            }
        }
        return reported
    }

    fun endDrag(id: TotemPartId, cancelled: Boolean) {
        val piece = pieces.getValue(id)
        if (!piece.grabbed) return
        piece.grabbed = false
        postReleaseContacts = 0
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
                    vz += 0.40f
                    vYaw -= 20f
                }
            }
        }

        val anyGrabbed = TotemPartId.entries.any { pieces.getValue(it).grabbed }
        val anyMoving = TotemPartId.entries.any { id ->
            val (tx, ty, tz, tYaw) = restTargetFor(id)
            pieces.getValue(id).isMotionActive(tx, ty, tz, tYaw)
        }
        freeSettleElapsed = if (anyGrabbed || !anyMoving) 0f else freeSettleElapsed + dt
        val softSettle = !anyGrabbed && freeSettleElapsed >= PickingStageMath.SOFT_SETTLE_DELAY_SEC
        val hardSettle = !anyGrabbed && freeSettleElapsed >= PickingStageMath.HARD_SETTLE_DEADLINE_SEC

        val glowDecay = exp(-dt * 4.8f)
        var reported: TotemCollisionEvent? = null

        for (id in TotemPartId.entries) {
            val p = pieces.getValue(id)
            p.contactGlow = if (p.contactGlow > PickingStageMath.GLOW_EPS) p.contactGlow * glowDecay else 0f
            if (p.grabbed) continue

            val target = restTargetFor(id)
            if (!p.isMotionActive(target.x, target.y, target.z, target.yaw)) continue

            when {
                hardSettle -> snapPieceToTarget(p, target)
                softSettle -> glidePieceHome(p, target, dt)
                else -> {
                    val event = stepPieceSpring(p, target, dt, countTowardReleaseCap = !anyGrabbed, overlapQuery)
                    if (reported == null && event != null) reported = event
                }
            }
        }
        return reported
    }

    private fun glidePieceHome(p: TotemPieceState, target: PieceTarget, dt: Float) {
        val blend = 1f - exp(-dt * 12f)
        p.x += (target.x - p.x) * blend
        p.y += (target.y - p.y) * blend
        p.z += (target.z - p.z) * blend
        p.pitch += (0f - p.pitch) * blend
        p.yaw += (target.yaw - p.yaw) * blend
        p.roll += (0f - p.roll) * blend
        p.vx = 0f; p.vy = 0f; p.vz = 0f; p.vPitch = 0f; p.vYaw = 0f; p.vRoll = 0f
        if (!p.isMotionActive(target.x, target.y, target.z, target.yaw)) snapPieceToTarget(p, target)
    }

    private fun stepPieceSpring(
        p: TotemPieceState,
        target: PieceTarget,
        dt: Float,
        countTowardReleaseCap: Boolean,
        overlapQuery: TotemOverlapQuery,
    ): TotemCollisionEvent? {
        val id = p.id
        val prev = Pose6(p.x, p.y, p.z, p.pitch, p.yaw, p.roll)
        val preVx = p.vx; val preVy = p.vy; val preVz = p.vz
        val preSpeed = sqrt(preVx * preVx + preVy * preVy + preVz * preVz)
        val prevHits = overlapQuery.overlappingParts(id, this)

        p.vx += ((target.x - p.x) * 115f - p.vx * 15.5f) * dt
        p.vy += ((target.y - p.y) * 115f - p.vy * 15.5f) * dt
        p.vz += ((target.z - p.z) * 115f - p.vz * 15.5f) * dt
        val minY = minYFor(id)
        val rawY = p.y + p.vy * dt
        if (rawY < minY && p.vy < 0f) p.vy = 0f

        p.vPitch += ((0f - p.pitch) * 105f - p.vPitch * 14f) * dt
        p.vYaw += ((target.yaw - p.yaw) * 105f - p.vYaw * 14f) * dt
        p.vRoll += ((0f - p.roll) * 105f - p.vRoll * 14f) * dt

        val cand = Pose6(
            x = (p.x + p.vx * dt).coerceIn(PickingStageMath.BOX_MIN_X, PickingStageMath.BOX_MAX_X),
            y = rawY.coerceIn(minY, PickingStageMath.BOX_MAX_Y),
            z = (p.z + p.vz * dt).coerceIn(PickingStageMath.BOX_MIN_Z, PickingStageMath.BOX_MAX_Z),
            pitch = (p.pitch + p.vPitch * dt).coerceIn(-20f, 20f),
            yaw = (p.yaw + p.vYaw * dt).coerceIn(-24f, 24f),
            roll = (p.roll + p.vRoll * dt).coerceIn(-22f, 22f),
        )
        applyPose(p, cand)

        var reported: TotemCollisionEvent? = null
        val newHits = overlapQuery.overlappingParts(id, this) - prevHits
        if (newHits.isNotEmpty()) {
            val hardImpact = preSpeed >= PickingStageMath.IMPACT_SPEED_THRESHOLD
            if (hardImpact) {
                val strength = (preSpeed * 0.9f).coerceIn(0.4f, 1f)
                for (hitPart in newHits) {
                    if (
                        deliverCollisionImpulse(
                            mover = id,
                            hit = hitPart,
                            dirX = preVx / preSpeed,
                            dirY = preVy / preSpeed,
                            dirZ = preVz / preSpeed,
                            strength = strength,
                            countTowardReleaseCap = countTowardReleaseCap,
                        ) &&
                        reported == null
                    ) {
                        reported = TotemCollisionEvent(id, hitPart)
                    }
                }
            }
            slideBlockedPiece(p, prev, cand, prevHits, hardImpact, overlapQuery)
        }

        if (!p.isMotionActive(target.x, target.y, target.z, target.yaw)) {
            val beforeSnap = Pose6(p.x, p.y, p.z, p.pitch, p.yaw, p.roll)
            snapPieceToTarget(p, target)
            if ((overlapQuery.overlappingParts(id, this) - prevHits).isNotEmpty()) applyPose(p, beforeSnap)
        }
        return reported
    }

    /** Retries a blocked step axis by axis so a piece slides smoothly around the brass spindle. */
    private fun slideBlockedPiece(
        p: TotemPieceState,
        prev: Pose6,
        cand: Pose6,
        prevHits: Set<TotemPartId>,
        hardImpact: Boolean,
        overlapQuery: TotemOverlapQuery,
    ) {
        val id = p.id
        applyPose(p, prev)
        p.x = cand.x
        if ((overlapQuery.overlappingParts(id, this) - prevHits).isNotEmpty()) {
            p.x = prev.x
            p.vx = if (hardImpact) p.vx * -0.35f else 0f
        }
        p.y = cand.y
        if ((overlapQuery.overlappingParts(id, this) - prevHits).isNotEmpty()) {
            p.y = prev.y
            p.vy = if (hardImpact) p.vy * -0.35f else 0f
        }
        p.z = cand.z
        if ((overlapQuery.overlappingParts(id, this) - prevHits).isNotEmpty()) {
            p.z = prev.z
            p.vz = if (hardImpact) p.vz * -0.35f else 0f
        }
        p.pitch = cand.pitch; p.yaw = cand.yaw; p.roll = cand.roll
        if ((overlapQuery.overlappingParts(id, this) - prevHits).isNotEmpty()) {
            p.pitch = prev.pitch; p.yaw = prev.yaw; p.roll = prev.roll
            p.vPitch = 0f; p.vYaw = 0f; p.vRoll = 0f
        }
    }

    private data class Pose6(
        val x: Float,
        val y: Float,
        val z: Float,
        val pitch: Float,
        val yaw: Float,
        val roll: Float,
    )

    private fun applyPose(p: TotemPieceState, pose: Pose6) {
        p.x = pose.x; p.y = pose.y; p.z = pose.z
        p.pitch = pose.pitch; p.yaw = pose.yaw; p.roll = pose.roll
    }

    private fun snapPieceToTarget(p: TotemPieceState, target: PieceTarget) {
        p.x = target.x; p.y = target.y; p.z = target.z
        p.pitch = 0f; p.yaw = target.yaw; p.roll = 0f
        p.vx = 0f; p.vy = 0f; p.vz = 0f
        p.vPitch = 0f; p.vYaw = 0f; p.vRoll = 0f
    }

    private fun deliverCollisionImpulse(
        mover: TotemPartId,
        hit: TotemPartId,
        dirX: Float,
        dirY: Float,
        dirZ: Float,
        strength: Float,
        countTowardReleaseCap: Boolean,
    ): Boolean {
        if (countTowardReleaseCap) {
            if (postReleaseContacts >= PickingStageMath.MAX_POST_RELEASE_CONTACTS) return false
        } else {
            if (heldContacts >= PickingStageMath.MAX_HELD_CONTACTS) return false
        }
        val pair = if (mover.ordinal < hit.ordinal) mover to hit else hit to mover
        if (pair in pairCooldowns) return false
        pairCooldowns[pair] = 0.22f
        if (countTowardReleaseCap) postReleaseContacts++ else heldContacts++

        val glow = (0.52f + 0.24f * strength).coerceAtMost(0.76f)
        pieces.getValue(mover).contactGlow = maxOf(pieces.getValue(mover).contactGlow, glow)
        val hitPiece = pieces.getValue(hit)
        hitPiece.contactGlow = maxOf(hitPiece.contactGlow, glow)

        if (!hitPiece.grabbed) {
            val impulse = 0.95f * strength
            hitPiece.vx += dirX * impulse
            if (!(hit == TotemPartId.ObsidianBase && dirY < 0f)) {
                hitPiece.vy += dirY * impulse
            }
            hitPiece.vz += dirZ * impulse
            if (hit != TotemPartId.ObsidianBase) {
                hitPiece.vRoll -= dirX * 125f * strength
                hitPiece.vPitch += dirZ * 105f * strength
            }
        }
        return true
    }

    private data class PieceTarget(val x: Float, val y: Float, val z: Float, val yaw: Float)

    private fun restTargetFor(id: TotemPartId): PieceTarget = when (selectedPart) {
        id -> PieceTarget(
            x = id.popDirectionX,
            y = PickingStageMath.SELECT_LIFT_METERS,
            z = if (id == TotemPartId.ObsidianBase) 0.048f else PickingStageMath.SELECT_POP_Z,
            yaw = id.popYawDegrees,
        )
        else -> PieceTarget(0f, 0f, 0f, 0f)
    }

    val needsFrames: Boolean
        get() = !attractCuePlayed || TotemPartId.entries.any { id ->
            val (tx, ty, tz, tYaw) = restTargetFor(id)
            pieces.getValue(id).isActive(tx, ty, tz, tYaw)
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
            touchState.candidatePart?.takeIf { touchState.dragging }?.let {
                simulation.endDrag(it, cancelled = true)
            }
            touchState.clear()
            val partId = pickPart(event) ?: return false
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
            simulation.updateDrag(partId, dxPx * scale, -dyPx * scale, overlapQuery)?.let(onCollision)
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
    const val SELECT_LIFT_METERS = 0.002f
    const val SELECT_POP_Z = 0.086f
    const val MAX_DRAG_RIGHT = 0.14f
    const val MAX_DRAG_UP = 0.12f
    const val MAX_DRAG_DOWN = 0.08f
    const val BOX_MIN_X = -0.20f
    const val BOX_MAX_X = 0.20f
    const val BOX_MAX_Y = 0.16f
    const val BOX_MIN_Z = -0.14f
    const val BOX_MAX_Z = 0.16f
    const val IMPACT_SPEED_THRESHOLD = 0.12f
    const val MAX_POST_RELEASE_CONTACTS = 3
    const val MAX_HELD_CONTACTS = 3
    const val HELD_REFILL_TRAVEL_METERS = 0.02f
    const val SOFT_SETTLE_DELAY_SEC = 1.1f
    const val HARD_SETTLE_DEADLINE_SEC = 1.75f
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

    /** Brightens [part]'s own base hue toward white without distorting its color. */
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
