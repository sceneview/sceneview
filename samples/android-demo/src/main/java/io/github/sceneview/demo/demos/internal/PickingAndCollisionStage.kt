package io.github.sceneview.demo.demos.internal

import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.google.android.filament.View
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.demo.DEMO_FRAMING_FILL
import io.github.sceneview.demo.R
import io.github.sceneview.demo.SceneViewColors
import io.github.sceneview.demo.fitOrbitRadius
import io.github.sceneview.material.materialOrNull
import io.github.sceneview.material.setColor
import io.github.sceneview.material.setEmissiveFactor
import io.github.sceneview.material.setEmissiveIndex
import io.github.sceneview.material.setEmissiveStrength
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.math.colorOf
import io.github.sceneview.math.toLinearSpace
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ModelPart
import io.github.sceneview.node.ModelPartHit
import io.github.sceneview.node.Node
import io.github.sceneview.utils.screenToRay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Sculpted, trademark-free bundled glTF models staged on the circular arena. */
internal enum class PickingSubjectId(
    val assetPath: String,
    @param:StringRes val titleRes: Int,
    val scaleToUnits: Float,
    val collisionRadius: Float,
    val defaultX: Float,
    val defaultZ: Float,
    val restingPitchDegrees: Float,
    val restingYawDegrees: Float,
    val restingLiftMeters: Float,
    val restingHalfHeightFallback: Float,
) {
    Dish("models/khronos_iridescent_dish.glb", R.string.demo_picking_subject_dish, 0.46f, 0.21f, -0.34f, 0.08f, 0f, 20f, 0.002f, 0.14f),
    Butterfly("procedural/cobalt-butterfly.glb", R.string.demo_picking_subject_butterfly, 0.42f, 0.19f, -0.01f, -0.17f, -56f, 10f, 0.12f, 0.15f),
    Clock("models/polyhaven_wall_clock.glb", R.string.demo_picking_subject_clock, 0.44f, 0.20f, 0.34f, 0.08f, -16f, -28f, 0.005f, 0.21f);
}

internal data class SelectedModelPart(
    val subject: PickingSubjectId, val rawPartName: String?, val primitiveIndex: Int,
    val hitPosition: Position, val isExact: Boolean,
)

internal data class CollisionWave(val center: Position, val ageSeconds: Float = 0f, val strength: Float = 1f) {
    val progress: Float get() = (ageSeconds / PickingStageMath.SHOCKWAVE_DURATION_SEC).coerceIn(0f, 1f)
    val isAlive: Boolean get() = ageSeconds < PickingStageMath.SHOCKWAVE_DURATION_SEC
}

internal data class CollisionFeedbackEvent(
    val first: PickingSubjectId, val second: PickingSubjectId, val impactPoint: Position, val intensity: Float,
)

internal class SubjectBodyState(val id: PickingSubjectId) {
    var x: Float = id.defaultX; var z: Float = id.defaultZ
    var vx: Float = 0f; var vz: Float = 0f
    var hopOffset: Float = 0f; var hopVelocity: Float = 0f
    var flash: Float = 0f; var recoilPitch: Float = 0f; var recoilRoll: Float = 0f
    var grabbed: Boolean = false
    var restingCenterY: Float = id.restingHalfHeightFallback + id.restingLiftMeters

    fun resetToHome() {
        x = id.defaultX; z = id.defaultZ; vx = 0f; vz = 0f
        hopOffset = 0f; hopVelocity = 0f; flash = 0f; recoilPitch = 0f; recoilRoll = 0f; grabbed = false
    }

    val isActive: Boolean
        get() = grabbed || abs(vx) > PickingStageMath.SETTLE_EPSILON || abs(vz) > PickingStageMath.SETTLE_EPSILON ||
            hopOffset > PickingStageMath.SETTLE_EPSILON || abs(hopVelocity) > PickingStageMath.SETTLE_EPSILON ||
            flash > PickingStageMath.SETTLE_EPSILON ||
            abs(recoilPitch) > PickingStageMath.SETTLE_ANGLE_EPSILON || abs(recoilRoll) > PickingStageMath.SETTLE_ANGLE_EPSILON
}

/** Arena physics: floor drag, elastic recoil, circular rim bounce, tap hops, and shockwaves. */
internal class PickingArenaSimulation(qaMode: Boolean = false) {
    val bodies: Map<PickingSubjectId, SubjectBodyState> = PickingSubjectId.entries.associateWith(::SubjectBodyState)
    val waves: MutableList<CollisionWave> = mutableListOf()
    var markerPosition: Position? = null
    var markerPulseAge: Float = 0f
    var attractCuePlayed: Boolean = qaMode
    var attractElapsed: Float = 0f
    private var lastPairKey: Pair<PickingSubjectId, PickingSubjectId>? = null
    private var pairCooldownSeconds: Float = 0f

    init { if (qaMode) seedQaShowcase() }

    fun reset(qaMode: Boolean = false) {
        bodies.values.forEach { it.resetToHome() }
        waves.clear(); markerPosition = null; markerPulseAge = 0f
        lastPairKey = null; pairCooldownSeconds = 0f; attractElapsed = 0f; attractCuePlayed = qaMode
        if (qaMode) seedQaShowcase()
    }

    fun seedQaShowcase() {
        val dish = bodies.getValue(PickingSubjectId.Dish).apply { resetToHome(); x = -0.25f; z = 0.06f; flash = 0.88f; recoilRoll = 6f }
        val butterfly = bodies.getValue(PickingSubjectId.Butterfly).apply { resetToHome(); x = -0.02f; z = 0.07f; flash = 0.88f; recoilRoll = -7f }
        val clock = bodies.getValue(PickingSubjectId.Clock).apply { resetToHome(); x = 0.36f; z = 0.05f; hopOffset = 0.02f }
        val mid = Position((dish.x + butterfly.x) * 0.5f, 0.13f, (dish.z + butterfly.z) * 0.5f)
        waves.clear(); waves.add(CollisionWave(mid, ageSeconds = PickingStageMath.SHOCKWAVE_DURATION_SEC * 0.36f, strength = 1f))
        markerPosition = Position(clock.x - 0.03f, clock.restingCenterY + 0.04f, clock.z + 0.05f)
        markerPulseAge = 0.16f; attractCuePlayed = true
    }

    fun updateRestingCenterY(id: PickingSubjectId, rawHalfExtent: Size, longestRawExtent: Float) {
        bodies.getValue(id).restingCenterY = PickingStageMath.restingCenterY(id, rawHalfExtent, longestRawExtent)
    }

    fun triggerTap(id: PickingSubjectId, worldHit: Position) {
        bodies.getValue(id).apply { hopVelocity = PickingStageMath.TAP_HOP_VELOCITY; recoilPitch = -5f }
        markerPosition = worldHit; markerPulseAge = 0f; attractCuePlayed = true
    }

    fun beginDrag(id: PickingSubjectId) {
        attractCuePlayed = true; bodies.values.forEach { it.grabbed = false }
        bodies.getValue(id).apply { grabbed = true; vx = 0f; vz = 0f }
    }

    fun moveDrag(id: PickingSubjectId, rawX: Float, rawZ: Float, dt: Float) {
        val body = bodies.getValue(id); if (!body.grabbed) return
        val clamped = PickingStageMath.clampToArena(rawX, rawZ, id.collisionRadius)
        if (dt > 1e-4f) {
            body.vx = ((clamped.x - body.x) / dt).coerceIn(-PickingStageMath.MAX_SPEED, PickingStageMath.MAX_SPEED)
            body.vz = ((clamped.z - body.z) / dt).coerceIn(-PickingStageMath.MAX_SPEED, PickingStageMath.MAX_SPEED)
        }
        body.x = clamped.x; body.z = clamped.z
    }

    fun releaseGrab(vx: Float = 0f, vz: Float = 0f) {
        bodies.values.forEach { body ->
            if (body.grabbed) {
                body.grabbed = false
                body.vx = vx.coerceIn(-PickingStageMath.MAX_SPEED, PickingStageMath.MAX_SPEED)
                body.vz = vz.coerceIn(-PickingStageMath.MAX_SPEED, PickingStageMath.MAX_SPEED)
            }
        }
    }

    val needsFrames: Boolean
        get() = !attractCuePlayed || waves.isNotEmpty() || markerPulseAge < PickingStageMath.MARKER_SETTLE_SEC || bodies.values.any { it.isActive }

    fun step(dtSeconds: Float, colliderOverlaps: Set<Pair<PickingSubjectId, PickingSubjectId>> = emptySet()): CollisionFeedbackEvent? {
        val dt = dtSeconds.coerceIn(0f, PickingStageMath.MAX_STEP_SEC); if (dt <= 0f) return null
        if (pairCooldownSeconds > 0f) pairCooldownSeconds = max(0f, pairCooldownSeconds - dt)
        markerPulseAge = min(PickingStageMath.MARKER_SETTLE_SEC, markerPulseAge + dt)
        if (!attractCuePlayed) {
            attractElapsed += dt
            if (attractElapsed >= PickingStageMath.ATTRACT_DELAY_SEC) {
                attractCuePlayed = true
                val b = bodies.getValue(PickingSubjectId.Butterfly); val dish = bodies.getValue(PickingSubjectId.Dish)
                val d = hypot(dish.x - b.x, dish.z - b.z).coerceAtLeast(1e-4f)
                b.vx = ((dish.x - b.x) / d) * PickingStageMath.ATTRACT_SPEED; b.vz = ((dish.z - b.z) / d) * PickingStageMath.ATTRACT_SPEED
            }
        }
        val damping = exp(-PickingStageMath.FLOOR_DRAG * dt.toDouble()).toFloat()
        val flashDecay = dt / PickingStageMath.FLASH_DURATION_SEC
        val recoilDamping = exp(-9f * dt.toDouble()).toFloat()
        for (body in bodies.values) {
            if (!body.grabbed) {
                body.x += body.vx * dt; body.z += body.vz * dt; body.vx *= damping; body.vz *= damping
                if (hypot(body.vx, body.vz) < PickingStageMath.SETTLE_EPSILON) { body.vx = 0f; body.vz = 0f }
                bounceInsideArena(body)
            }
            if (body.hopOffset > 0f || abs(body.hopVelocity) > PickingStageMath.SETTLE_EPSILON) {
                body.hopOffset += body.hopVelocity * dt; body.hopVelocity -= PickingStageMath.HOP_GRAVITY * dt
                if (body.hopOffset <= 0f) { body.hopOffset = 0f; body.hopVelocity = if (body.hopVelocity < -0.25f) -body.hopVelocity * 0.25f else 0f }
            }
            body.flash = max(0f, body.flash - flashDecay); body.recoilPitch *= recoilDamping; body.recoilRoll *= recoilDamping
            if (abs(body.recoilPitch) < PickingStageMath.SETTLE_ANGLE_EPSILON) body.recoilPitch = 0f
            if (abs(body.recoilRoll) < PickingStageMath.SETTLE_ANGLE_EPSILON) body.recoilRoll = 0f
        }
        waves.forEachIndexed { i, w -> waves[i] = w.copy(ageSeconds = w.ageSeconds + dt) }
        waves.removeAll { !it.isAlive }
        return resolvePairwiseCollisions(colliderOverlaps)
    }

    private fun bounceInsideArena(body: SubjectBodyState) {
        val maxR = PickingStageMath.ARENA_RADIUS - body.id.collisionRadius; val r = hypot(body.x, body.z)
        if (r > maxR && r > 1e-5f) {
            val nx = body.x / r; val nz = body.z / r
            body.x = nx * maxR; body.z = nz * maxR
            val vn = body.vx * nx + body.vz * nz
            if (vn > 0f) { body.vx -= (1f + PickingStageMath.RIM_RESTITUTION) * vn * nx; body.vz -= (1f + PickingStageMath.RIM_RESTITUTION) * vn * nz }
        }
    }

    private fun resolvePairwiseCollisions(colliderOverlaps: Set<Pair<PickingSubjectId, PickingSubjectId>>): CollisionFeedbackEvent? {
        var emitted: CollisionFeedbackEvent? = null; val list = PickingSubjectId.entries
        for (i in list.indices) for (j in i + 1 until list.size) {
            val aId = list[i]; val bId = list[j]
            val a = bodies.getValue(aId); val b = bodies.getValue(bId)
            val dx = b.x - a.x; val dz = b.z - a.z; val dist = hypot(dx, dz)
            val colliderHit = (aId to bId) in colliderOverlaps || (bId to aId) in colliderOverlaps
            val minDist = aId.collisionRadius + bId.collisionRadius
            if (dist >= minDist && !colliderHit) continue
            val nx = if (dist > 1e-4f) dx / dist else 1f; val nz = if (dist > 1e-4f) dz / dist else 0f
            val overlap = max(0f, minDist - dist)
            if (overlap > 0f) {
                when {
                    a.grabbed && !b.grabbed -> { b.x += nx * overlap; b.z += nz * overlap }
                    b.grabbed && !a.grabbed -> { a.x -= nx * overlap; a.z -= nz * overlap }
                    else -> { a.x -= nx * overlap * 0.5f; a.z -= nz * overlap * 0.5f; b.x += nx * overlap * 0.5f; b.z += nz * overlap * 0.5f }
                }
                bounceInsideArena(a); bounceInsideArena(b)
            }
            val sepSpeed = (b.vx - a.vx) * nx + (b.vz - a.vz) * nz; val closing = -sepSpeed
            if (sepSpeed < 0.12f) {
                val push = if (closing > 0.15f) (1f + PickingStageMath.OBJECT_RESTITUTION) * closing * 0.5f else PickingStageMath.MIN_SEPARATION_IMPULSE
                if (!a.grabbed) {
                    a.vx -= push * nx
                    a.vz -= push * nz
                }
                if (!b.grabbed) {
                    b.vx += push * nx
                    b.vz += push * nz
                }
            }
            val pair = if (aId.ordinal < bId.ordinal) aId to bId else bId to aId
            if ((pair != lastPairKey || pairCooldownSeconds <= 0f) && (closing > 0.06f || overlap > 0.002f || colliderHit)) {
                val energy = (closing / 1.4f).coerceIn(0.65f, 1.25f)
                a.flash = 1f; b.flash = 1f; a.recoilRoll = (nx * 9f).coerceIn(-10f, 10f); b.recoilRoll = (-nx * 9f).coerceIn(-10f, 10f)
                a.recoilPitch = (-nz * 7f).coerceIn(-8f, 8f); b.recoilPitch = (nz * 7f).coerceIn(-8f, 8f)
                a.hopVelocity = max(a.hopVelocity, 0.35f); b.hopVelocity = max(b.hopVelocity, 0.35f)
                val mid = Position((a.x + b.x) * 0.5f, (a.restingCenterY + b.restingCenterY) * 0.45f, (a.z + b.z) * 0.5f)
                waves.add(CollisionWave(mid, ageSeconds = 0f, strength = energy))
                if (waves.size > PickingStageMath.MAX_ACTIVE_WAVES) waves.removeAt(0)
                lastPairKey = pair; pairCooldownSeconds = PickingStageMath.COLLISION_COOLDOWN_SEC
                emitted = CollisionFeedbackEvent(aId, bId, mid, energy)
            }
        }
        return emitted
    }
}

internal class PickingDragState {
    var grabbedId: PickingSubjectId? = null; var pointerId: Int? = null
    var downX: Float = 0f; var downY: Float = 0f; var downTimeMs: Long = 0L; var lastMoveTimeMs: Long = 0L
    var dragOffsetX: Float = 0f; var dragOffsetZ: Float = 0f; var tapAlive: Boolean = false; var isDragging: Boolean = false
    var downHit: ModelPartHit? = null
    fun clear() { grabbedId = null; pointerId = null; tapAlive = false; isDragging = false; downHit = null }
}

internal fun subjectForNode(node: Node?, subjects: Map<PickingSubjectId, ModelNode>): PickingSubjectId? {
    var cursor = node
    while (cursor != null) { subjects.entries.firstOrNull { it.value === cursor }?.key?.let { return it }; cursor = cursor.parent }
    return null
}

@Suppress("LongParameterList")
internal fun handleArenaTouch(
    event: MotionEvent, hitNode: Node?, touchState: PickingDragState, touchSlop: Float, view: View,
    collisionSystem: CollisionSystem, subjects: Map<PickingSubjectId, ModelNode>,
    simulation: PickingArenaSimulation, qaMode: Boolean, onPartTap: (PickingSubjectId, ModelPartHit) -> Unit, onRenderRequest: () -> Unit,
): Boolean {
    if (qaMode) return false
    when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
            touchState.clear(); simulation.releaseGrab()
            val subject = subjectForNode(hitNode, subjects) ?: return false
            val body = simulation.bodies.getValue(subject); val ray = view.screenToRay(event.x, event.y)
            val floorHit = ray?.let { PickingStageMath.rayFloorIntersection(it.origin, it.direction, body.restingCenterY) }
            touchState.apply {
                grabbedId = subject; pointerId = event.getPointerId(0); downX = event.x; downY = event.y
                downTimeMs = event.eventTime; lastMoveTimeMs = event.eventTime; tapAlive = true
                dragOffsetX = if (floorHit != null) body.x - floorHit.x else 0f; dragOffsetZ = if (floorHit != null) body.z - floorHit.z else 0f
                downHit = ray?.let { collisionSystem.nearestPart(it) }
            }
            simulation.attractCuePlayed = true
            return true
        }
        MotionEvent.ACTION_POINTER_DOWN -> {
            if (touchState.grabbedId != null) {
                touchState.clear()
                simulation.releaseGrab()
            }
            return false
        }
        MotionEvent.ACTION_MOVE -> {
            val subject = touchState.grabbedId ?: return false
            val idx = touchState.pointerId?.let { event.findPointerIndex(it) } ?: -1
            if (idx < 0) { touchState.clear(); simulation.releaseGrab(); return false }
            val x = event.getX(idx); val y = event.getY(idx)
            if (!touchState.isDragging && hypot(x - touchState.downX, y - touchState.downY) > touchSlop) {
                touchState.tapAlive = false; touchState.isDragging = true; simulation.beginDrag(subject)
            }
            if (touchState.isDragging) {
                val body = simulation.bodies.getValue(subject)
                val hit = view.screenToRay(x, y)?.let { PickingStageMath.rayFloorIntersection(it.origin, it.direction, body.restingCenterY) }
                if (hit != null) {
                    val dt = ((event.eventTime - touchState.lastMoveTimeMs).coerceAtLeast(1L)) / 1000f
                    simulation.moveDrag(subject, hit.x + touchState.dragOffsetX, hit.z + touchState.dragOffsetZ, dt)
                }
                touchState.lastMoveTimeMs = event.eventTime; onRenderRequest()
            }
            return true
        }
        MotionEvent.ACTION_UP -> {
            val subject = touchState.grabbedId ?: return false
            if (touchState.pointerId != event.getPointerId(event.actionIndex)) return false
            val body = simulation.bodies.getValue(subject)
            val wasTap = touchState.tapAlive && event.eventTime - touchState.downTimeMs <= ViewConfiguration.getLongPressTimeout()
            val savedHit = touchState.downHit; touchState.clear()
            if (wasTap) {
                simulation.releaseGrab()
                (savedHit ?: view.screenToRay(event.x, event.y)?.let { collisionSystem.nearestPart(it) })?.let { onPartTap(subject, it) }
            } else {
                simulation.releaseGrab(vx = body.vx, vz = body.vz)
                onRenderRequest()
            }
            return true
        }
        MotionEvent.ACTION_CANCEL -> {
            if (touchState.grabbedId == null) return false
            touchState.clear()
            simulation.releaseGrab()
            onRenderRequest()
            return false
        }
    }
    return false
}

internal fun detectCollisionSystemOverlaps(
    collisionSystem: CollisionSystem, subjects: Map<PickingSubjectId, ModelNode>,
): Set<Pair<PickingSubjectId, PickingSubjectId>> {
    val result = mutableSetOf<Pair<PickingSubjectId, PickingSubjectId>>()
    for ((id, node) in subjects) {
        val collider = node.collider ?: continue
        collisionSystem.intersectsAll(collider) { other ->
            subjectForNode(other.node, subjects)?.takeIf { it != id }?.let { otherId ->
                result.add(if (id.ordinal < otherId.ordinal) id to otherId else otherId to id)
            }
        }
    }
    return result
}

internal fun applyPartGlow(part: ModelPart, color: Color, intensity: Float) {
    if (part.node.isModelDestroyed) return
    val matInstance = runCatching { part.copyMaterialInstance() }.getOrNull() ?: return
    val material = matInstance.materialOrNull ?: return
    if (material.hasParameter("emissiveFactor")) {
        if (material.hasParameter("emissiveIndex")) matInstance.setEmissiveIndex(-1)
        if (material.hasParameter("emissiveStrength")) matInstance.setEmissiveStrength(1f)
        matInstance.setEmissiveFactor(colorOf(color).toLinearSpace() * intensity)
    } else part.setColor(color, keepTexture = true)
}

internal object PickingStageMath {
    const val ARENA_RADIUS = 0.68f; const val STAGE_VIEW_RADIUS = 0.85f; const val FLOOR_Y = 0f
    const val CAMERA_ELEVATION_DEGREES = 26f; const val CAMERA_AZIMUTH_DEGREES = 8f
    const val SHOCKWAVE_DURATION_SEC = 0.60f; const val FLASH_DURATION_SEC = 0.52f; const val MARKER_SETTLE_SEC = 0.45f
    const val COLLISION_COOLDOWN_SEC = 0.24f; const val ATTRACT_DELAY_SEC = 0.35f; const val ATTRACT_SPEED = 0.92f
    const val FLOOR_DRAG = 3.6f; const val OBJECT_RESTITUTION = 0.78f; const val RIM_RESTITUTION = 0.62f
    const val MIN_SEPARATION_IMPULSE = 0.48f; const val MAX_SPEED = 2.8f; const val MAX_STEP_SEC = 0.04f
    const val TAP_HOP_VELOCITY = 1.15f; const val HOP_GRAVITY = 10.5f; const val SETTLE_EPSILON = 0.004f
    const val SETTLE_ANGLE_EPSILON = 0.1f; const val MAX_ACTIVE_WAVES = 4

    fun pickHighlightColor(isDark: Boolean): Color = if (isDark) Color(0xFF38BDF8) else SceneViewColors.Primary
    fun collisionFlashColor(isDark: Boolean): Color = if (isDark) Color(0xFFFF8A2B) else Color(0xFFE85D04)

    fun clampToArena(x: Float, z: Float, objectRadius: Float): Position {
        val maxR = max(0f, ARENA_RADIUS - objectRadius); val r = hypot(x, z)
        return if (r > maxR && r > 1e-5f) Position(x * (maxR / r), 0f, z * (maxR / r)) else Position(x, 0f, z)
    }

    fun restingCenterY(id: PickingSubjectId, rawHalfExtent: Size, longestRawExtent: Float): Float {
        if (longestRawExtent <= 1e-5f) return id.restingHalfHeightFallback + id.restingLiftMeters
        val scale = id.scaleToUnits / longestRawExtent
        val pitchRad = abs(id.restingPitchDegrees) * (PI / 180.0).toFloat()
        return rawHalfExtent.y * scale * cos(pitchRad) + rawHalfExtent.z * scale * sin(pitchRad) + id.restingLiftMeters
    }

    fun fitArenaOrbitRadius(restingAspect: Float, compactHeight: Boolean): Float = fitOrbitRadius(
        extentX = 1.24f, extentY = 0.44f, extentZ = 0.96f, aspect = restingAspect.coerceAtLeast(0.35f),
        elevationDegrees = CAMERA_ELEVATION_DEGREES, fill = if (compactHeight) 0.78f else DEMO_FRAMING_FILL, azimuthInvariant = true,
    )

    fun homeCameraEye(orbitRadius: Float, target: Position): Position {
        val elRad = CAMERA_ELEVATION_DEGREES * (PI / 180.0).toFloat()
        val azRad = CAMERA_AZIMUTH_DEGREES * (PI / 180.0).toFloat()
        val horiz = orbitRadius * cos(elRad)
        return Position(target.x + horiz * sin(azRad), target.y + orbitRadius * sin(elRad), target.z + horiz * cos(azRad))
    }

    fun rayFloorIntersection(origin: Position, direction: Position, planeY: Float): Position? {
        if (abs(direction.y) < 1e-5f) return null
        val t = (planeY - origin.y) / direction.y
        return if (t > 0f && t.isFinite()) Position(origin.x + direction.x * t, planeY, origin.z + direction.z * t) else null
    }

    @StringRes
    fun knownPartLabelRes(subject: PickingSubjectId, rawPartName: String?): Int? = when (subject) {
        PickingSubjectId.Dish -> when (rawPartName?.trim()) {
            "glassCover" -> R.string.demo_picking_part_glass_lid
            "glassDish" -> R.string.demo_picking_part_dish_bowl
            "olives" -> R.string.demo_picking_part_olives
            "goldLeaf" -> R.string.demo_picking_part_gold_leaf
            else -> null
        }
        PickingSubjectId.Butterfly -> when (rawPartName?.trim()) {
            "Left wing" -> R.string.demo_picking_part_left_wing
            "Right wing" -> R.string.demo_picking_part_right_wing
            "Body" -> R.string.demo_picking_part_body
            else -> null
        }
        PickingSubjectId.Clock -> when (rawPartName?.trim()) {
            "wall_clock" -> R.string.demo_picking_part_clock_case
            "wall_clock_hours_hand" -> R.string.demo_picking_part_hour_hand
            "wall_clock_minute_hand" -> R.string.demo_picking_part_minute_hand
            "wall_clock_second_hand" -> R.string.demo_picking_part_second_hand
            else -> null
        }
    }

    fun formatFallbackPartName(raw: String?): String = raw.orEmpty()
        .replace('_', ' ').replace(Regex("([a-z])([A-Z])"), "$1 $2").trim()
        .replaceFirstChar { it.uppercaseChar() }
}
