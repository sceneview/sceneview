package io.github.sceneview.demo.demos.internal

import android.view.MotionEvent
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import dev.romainguy.kotlin.math.Float4
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.demo.R
import io.github.sceneview.demo.fitOrbitRadius
import io.github.sceneview.material.materialOrNull
import io.github.sceneview.material.setEmissiveFactor
import io.github.sceneview.material.setEmissiveIndex
import io.github.sceneview.material.setEmissiveStrength
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.colorOf
import io.github.sceneview.math.toLinearSpace
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ModelPart
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sign
import kotlin.math.sin

internal const val TOTEM_ASSET_PATH = "procedural/atelier-totem.glb"
internal const val TOTEM_QA_IDLE = "idle"
internal const val TOTEM_QA_TAPPED = "tapped"
internal const val TOTEM_QA_DRAGGED = "dragged"
internal const val TOTEM_QA_IMPACT = "impact"

/** The six sculpted parts of the Atelier Totem, ordered bottom to top along the stack. */
internal enum class TotemPartId(
    val gltfName: String,
    @param:StringRes val labelRes: Int,
    val stackIndex: Int,
    val popDirectionX: Float,
    val popYawDegrees: Float,
) {
    ObsidianBase("obsidian_base", R.string.demo_picking_part_obsidian_base, 0, -0.012f, 6f),
    TerracottaVessel("terracotta_vessel", R.string.demo_picking_part_terracotta_vessel, 1, -0.028f, 9f),
    BrassCollar("brass_collar", R.string.demo_picking_part_brass_collar, 2, 0.024f, -8f),
    CobaltArch("cobalt_arch", R.string.demo_picking_part_cobalt_arch, 3, 0.042f, -11f),
    EmeraldLens("emerald_lens", R.string.demo_picking_part_emerald_lens, 4, -0.032f, 10f),
    IvoryFinial("ivory_finial", R.string.demo_picking_part_ivory_finial, 5, 0.018f, -7f);

    companion object {
        fun fromGltfName(name: String?): TotemPartId? = entries.firstOrNull { it.gltfName == name }
        fun byStackIndex(index: Int): TotemPartId? = entries.firstOrNull { it.stackIndex == index }
    }
}

internal data class SelectedTotemPart(
    val id: TotemPartId?,
    val rawPartName: String?,
    val primitiveIndex: Int,
    val isExact: Boolean,
)

internal data class TotemCollisionEvent(
    val mover: TotemPartId,
    val neighbor: TotemPartId,
    val intensity: Float,
)

/** Per-piece spring displacement, expressive tilt, and luminous contact state. */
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

    fun isActive(targetX: Float, targetY: Float, targetZ: Float, targetPitch: Float, targetYaw: Float): Boolean =
        grabbed ||
            abs(x - targetX) > PickingStageMath.POS_EPS ||
            abs(y - targetY) > PickingStageMath.POS_EPS ||
            abs(z - targetZ) > PickingStageMath.POS_EPS ||
            abs(vx) > PickingStageMath.POS_EPS ||
            abs(vy) > PickingStageMath.POS_EPS ||
            abs(vz) > PickingStageMath.POS_EPS ||
            abs(pitch - targetPitch) > PickingStageMath.ANG_EPS ||
            abs(yaw - targetYaw) > PickingStageMath.ANG_EPS ||
            abs(roll) > PickingStageMath.ANG_EPS ||
            abs(vPitch) > PickingStageMath.ANG_EPS ||
            abs(vYaw) > PickingStageMath.ANG_EPS ||
            abs(vRoll) > PickingStageMath.ANG_EPS ||
            contactGlow > PickingStageMath.GLOW_EPS
}

/**
 * Tactile spring-and-knock simulation for the six stacked pieces of the Atelier Totem.
 *
 * Tapping a piece slides it gracefully forward out of the stack while its neighbors breathe;
 * sliding a piece sideways and snapping it back transfers momentum physically to adjacent pieces
 * with a warm specular contact sheen — zero debug rings, zero stuck drag states.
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
    private var knockCooldown: Float = 0f

    init {
        if (qaMode) seedQaState(qaState)
    }

    fun reset(qaMode: Boolean = false, qaState: String? = null) {
        pieces.values.forEach { it.reset() }
        selectedPart = null
        attractElapsed = 0f
        attractCuePlayed = qaMode
        knockCooldown = 0f
        if (qaMode) seedQaState(qaState)
    }

    fun seedQaState(qaState: String?) {
        pieces.values.forEach { it.reset() }
        attractCuePlayed = true
        when (qaState) {
            TOTEM_QA_IDLE -> {
                selectedPart = null
            }
            TOTEM_QA_DRAGGED -> {
                selectedPart = TotemPartId.CobaltArch
                pieces.getValue(TotemPartId.CobaltArch).apply {
                    x = 0.122f; y = 0.018f; z = 0.056f
                    pitch = 3f; yaw = -9f; roll = -12f
                }
                pieces.getValue(TotemPartId.EmeraldLens).apply {
                    x = 0.022f; y = 0.008f; roll = -5f
                }
            }
            TOTEM_QA_IMPACT -> {
                selectedPart = TotemPartId.CobaltArch
                pieces.getValue(TotemPartId.CobaltArch).apply {
                    x = 0.018f; y = 0.012f; z = 0.044f
                    pitch = 4f; yaw = -6f; roll = 4f; contactGlow = 0.92f
                }
                pieces.getValue(TotemPartId.EmeraldLens).apply {
                    x = 0.064f; y = 0.018f; z = 0.014f
                    pitch = -5f; yaw = 11f; roll = -15f; contactGlow = 0.96f
                }
                pieces.getValue(TotemPartId.IvoryFinial).apply {
                    x = 0.095f; y = 0.024f; z = 0.018f
                    pitch = -6f; yaw = 14f; roll = -20f; contactGlow = 0.45f
                }
                pieces.getValue(TotemPartId.BrassCollar).apply {
                    x = -0.014f; roll = 3f; contactGlow = 0.35f
                }
            }
            else -> {
                // Default QA hero shot & TOTEM_QA_TAPPED: Cobalt Arch poised cleanly out of stack.
                selectedPart = TotemPartId.CobaltArch
                pieces.getValue(TotemPartId.CobaltArch).apply {
                    x = 0.044f; y = 0.026f; z = 0.088f
                    pitch = 7f; yaw = -11f; roll = 0f
                }
                pieces.getValue(TotemPartId.EmeraldLens).apply {
                    x = -0.016f; y = 0.008f; z = -0.010f
                    pitch = -4f; yaw = 6f; roll = -4f
                }
            }
        }
    }

    /** Toggles or switches the selected piece and gives the adjacent stack a subtle sympathetic breath. */
    fun triggerTap(id: TotemPartId): Boolean {
        attractCuePlayed = true
        val selecting = selectedPart != id
        selectedPart = if (selecting) id else null
        val piece = pieces.getValue(id)
        if (selecting) {
            piece.vz += 0.55f
            piece.vy += 0.24f
            piece.vYaw += id.popYawDegrees * 3.2f
            // Subtle sympathetic tilt on immediate neighbors so the whole stack feels balanced and alive.
            TotemPartId.byStackIndex(id.stackIndex + 1)?.let { above ->
                pieces.getValue(above).apply {
                    vy += 0.14f
                    vRoll -= sign(id.popDirectionX.takeIf { it != 0f } ?: 1f) * 32f
                }
            }
            TotemPartId.byStackIndex(id.stackIndex - 1)?.let { below ->
                pieces.getValue(below).apply {
                    vPitch += 14f
                }
            }
        } else {
            piece.vz -= 0.42f
            piece.vy += 0.12f
        }
        return selecting
    }

    fun beginDrag(id: TotemPartId) {
        attractCuePlayed = true
        selectedPart = id
        val piece = pieces.getValue(id)
        piece.grabbed = true
        piece.vx = 0f; piece.vy = 0f; piece.vz = 0f
    }

    /**
     * Slides the grabbed piece along screen-horizontal X and triggers a tactile neighbor knock
     * whenever the piece shears strongly past its resting seat or crosses back through the spine.
     */
    fun updateDrag(id: TotemPartId, deltaWorldX: Float, deltaWorldZ: Float): TotemCollisionEvent? {
        val piece = pieces.getValue(id)
        if (!piece.grabbed) return null
        val prevX = piece.x
        val nextX = (piece.x + deltaWorldX).coerceIn(-PickingStageMath.MAX_SLIDE_X, PickingStageMath.MAX_SLIDE_X)
        val nextZ = (piece.z + deltaWorldZ).coerceIn(-0.03f, PickingStageMath.MAX_POP_Z)
        val stepDx = nextX - prevX
        piece.vx = (stepDx * 48f).coerceIn(-2.2f, 2.2f)
        piece.x = nextX
        piece.z = nextZ
        piece.y = (abs(nextX) * 0.14f + 0.012f).coerceAtMost(0.032f)
        piece.roll = (-nextX * 88f).coerceIn(-14f, 14f)
        piece.yaw = (-nextX * 64f).coerceIn(-12f, 12f)

        // Crossing back through center or shearing sharply into the stack rim knocks adjacent pieces.
        val crossedCenter = prevX * nextX < 0f && abs(stepDx) > 0.012f
        val shearedHard = abs(nextX) > 0.085f && abs(prevX) <= 0.085f && abs(stepDx) > 0.008f
        if ((crossedCenter || shearedHard) && knockCooldown <= 0f) {
            return applyNeighborKnock(id, impulseDir = if (stepDx >= 0f) 1f else -1f, intensity = (abs(stepDx) * 32f).coerceIn(0.45f, 1f))
        }
        return null
    }

    /** Releases a dragged piece cleanly; if pulled sideways, snapping home knocks its neighbors. */
    fun endDrag(id: TotemPartId, cancelled: Boolean): TotemCollisionEvent? {
        val piece = pieces.getValue(id)
        if (!piece.grabbed) return null
        val releaseX = piece.x
        piece.grabbed = false
        if (cancelled) {
            piece.vx *= 0.25f
            return null
        }
        // Releasing after a deliberate sideways pull launches an expressive snap-back knock.
        if (abs(releaseX) > 0.055f && knockCooldown <= 0f) {
            val snapDir = -sign(releaseX)
            piece.vx += snapDir * 0.85f
            return applyNeighborKnock(id, impulseDir = snapDir, intensity = (abs(releaseX) / PickingStageMath.MAX_SLIDE_X).coerceIn(0.55f, 1f))
        }
        return null
    }

    private fun applyNeighborKnock(mover: TotemPartId, impulseDir: Float, intensity: Float): TotemCollisionEvent {
        knockCooldown = 0.24f
        val moverPiece = pieces.getValue(mover)
        moverPiece.contactGlow = maxOf(moverPiece.contactGlow, intensity)

        val primaryNeighbor = TotemPartId.byStackIndex(mover.stackIndex + 1)
            ?: TotemPartId.byStackIndex(mover.stackIndex - 1)
            ?: mover
        val secondaryNeighbor = TotemPartId.byStackIndex(mover.stackIndex - 1)?.takeIf { it != primaryNeighbor }
        val cascadeAbove = TotemPartId.byStackIndex(mover.stackIndex + 2)

        pieces.getValue(primaryNeighbor).apply {
            vx += impulseDir * 0.92f * intensity
            vy += 0.18f * intensity
            vRoll -= impulseDir * 145f * intensity
            vYaw += impulseDir * 72f * intensity
            contactGlow = maxOf(contactGlow, intensity)
        }
        secondaryNeighbor?.let { below ->
            pieces.getValue(below).apply {
                vx -= impulseDir * 0.32f * intensity
                vRoll += impulseDir * 52f * intensity
                contactGlow = maxOf(contactGlow, intensity * 0.45f)
            }
        }
        cascadeAbove?.let { top ->
            pieces.getValue(top).apply {
                vx += impulseDir * 1.12f * intensity
                vy += 0.22f * intensity
                vRoll -= impulseDir * 175f * intensity
                contactGlow = maxOf(contactGlow, intensity * 0.50f)
            }
        }
        return TotemCollisionEvent(mover, primaryNeighbor, intensity)
    }

    fun step(dtSeconds: Float) {
        val dt = dtSeconds.coerceIn(0f, 0.05f)
        if (dt <= 0f) return
        if (knockCooldown > 0f) knockCooldown = (knockCooldown - dt).coerceAtLeast(0f)

        // Subtle one-shot living invitation on load so the sculpture silently invites touch.
        if (!attractCuePlayed) {
            attractElapsed += dt
            if (attractElapsed >= 0.55f) {
                attractCuePlayed = true
                pieces.getValue(TotemPartId.CobaltArch).apply {
                    vz += 0.48f
                    vy += 0.14f
                    vYaw -= 34f
                }
            }
        }

        val linStiff = 120f
        val linDamp = 15.5f
        val angStiff = 110f
        val angDamp = 13.5f
        val glowDecay = exp(-dt * 3.4f)

        for (id in TotemPartId.entries) {
            val p = pieces.getValue(id)
            p.contactGlow = if (p.contactGlow > PickingStageMath.GLOW_EPS) p.contactGlow * glowDecay else 0f
            if (p.grabbed) continue

            val (tx, ty, tz, tPitch, tYaw) = restTargetFor(id)
            p.vx += ((tx - p.x) * linStiff - p.vx * linDamp) * dt
            p.vy += ((ty - p.y) * linStiff - p.vy * linDamp) * dt
            p.vz += ((tz - p.z) * linStiff - p.vz * linDamp) * dt
            p.x = (p.x + p.vx * dt).coerceIn(-0.22f, 0.22f)
            p.y = (p.y + p.vy * dt).coerceIn(-0.02f, 0.08f)
            p.z = (p.z + p.vz * dt).coerceIn(-0.06f, 0.14f)

            p.vPitch += ((tPitch - p.pitch) * angStiff - p.vPitch * angDamp) * dt
            p.vYaw += ((tYaw - p.yaw) * angStiff - p.vYaw * angDamp) * dt
            p.vRoll += ((0f - p.roll) * angStiff - p.vRoll * angDamp) * dt
            p.pitch = (p.pitch + p.vPitch * dt).coerceIn(-24f, 24f)
            p.yaw = (p.yaw + p.vYaw * dt).coerceIn(-28f, 28f)
            p.roll = (p.roll + p.vRoll * dt).coerceIn(-26f, 26f)

            if (!p.isActive(tx, ty, tz, tPitch, tYaw)) {
                p.x = tx; p.y = ty; p.z = tz; p.vx = 0f; p.vy = 0f; p.vz = 0f
                p.pitch = tPitch; p.yaw = tYaw; p.roll = 0f
                p.vPitch = 0f; p.vYaw = 0f; p.vRoll = 0f
            }
        }
    }

    private data class PieceTarget(val x: Float, val y: Float, val z: Float, val pitch: Float, val yaw: Float)

    private fun restTargetFor(id: TotemPartId): PieceTarget = when (selectedPart) {
        id -> PieceTarget(
            x = id.popDirectionX,
            y = if (id == TotemPartId.ObsidianBase) 0.006f else 0.024f,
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

/** Tracks an active single-finger piece slide; yields immediately to pinch or system cancel. */
internal class TotemTouchState {
    var activePointerId: Int = MotionEvent.INVALID_POINTER_ID
    var candidatePart: TotemPartId? = null
    var downX: Float = 0f
    var downY: Float = 0f
    var lastX: Float = 0f
    var lastY: Float = 0f
    var dragging: Boolean = false

    fun clear() {
        activePointerId = MotionEvent.INVALID_POINTER_ID
        candidatePart = null
        dragging = false
    }
}

@Suppress("LongParameterList")
internal fun handleTotemTouch(
    event: MotionEvent,
    touchState: TotemTouchState,
    touchSlop: Float,
    viewportWidthPx: Float,
    cameraYawRadians: Float,
    collisionSystem: CollisionSystem,
    heroNode: ModelNode?,
    simulation: TotemKineticSimulation,
    qaMode: Boolean,
    onCollision: (TotemCollisionEvent) -> Unit,
    requestRender: () -> Unit,
): Boolean {
    if (qaMode || heroNode == null || heroNode.isModelDestroyed) return false
    when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
            touchState.clear()
            val partHit = collisionSystem.nearestPart(event)
            val partId = TotemPartId.fromGltfName(partHit?.part?.name)
            if (partId != null) {
                touchState.activePointerId = event.getPointerId(0)
                touchState.candidatePart = partId
                touchState.downX = event.x
                touchState.downY = event.y
                touchState.lastX = event.x
                touchState.lastY = event.y
            }
            // Do not consume ACTION_DOWN so ModelNode.onPartTap still receives clean taps and
            // CameraManipulator still starts orbiting when the user drags empty showroom space.
            return false
        }
        MotionEvent.ACTION_POINTER_DOWN -> {
            val active = touchState.candidatePart
            if (touchState.dragging && active != null) {
                simulation.endDrag(active, cancelled = true)
                requestRender()
            }
            touchState.clear()
            return false
        }
        MotionEvent.ACTION_MOVE -> {
            val partId = touchState.candidatePart ?: return false
            val idx = event.findPointerIndex(touchState.activePointerId)
            if (idx < 0) return false
            val curX = event.getX(idx)
            val curY = event.getY(idx)
            if (!touchState.dragging) {
                val moved = hypot(curX - touchState.downX, curY - touchState.downY)
                if (moved < touchSlop) return false
                // Prefer horizontal piece slides; let steep vertical drags orbit camera elevation.
                if (abs(curY - touchState.downY) > abs(curX - touchState.downX) * 1.45f) {
                    touchState.clear()
                    return false
                }
                touchState.dragging = true
                touchState.lastX = curX
                touchState.lastY = curY
                simulation.beginDrag(partId)
            }
            val dxPx = curX - touchState.lastX
            touchState.lastX = curX
            touchState.lastY = curY
            val scale = 0.56f / viewportWidthPx.coerceAtLeast(320f)
            val deltaX = dxPx * scale * cos(cameraYawRadians)
            val deltaZ = -dxPx * scale * sin(cameraYawRadians)
            simulation.updateDrag(partId, deltaX, deltaZ)?.let(onCollision)
            requestRender()
            return true
        }
        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
            val partId = touchState.candidatePart
            val wasDragging = touchState.dragging
            touchState.clear()
            if (wasDragging && partId != null) {
                simulation.endDrag(partId, cancelled = event.actionMasked == MotionEvent.ACTION_CANCEL)?.let(onCollision)
                requestRender()
                return true
            }
            return false
        }
    }
    return false
}

/** Pure studio framing, palette, and part-illumination helpers for Atelier Totem. */
internal object PickingStageMath {
    const val FLOOR_Y = 0f
    const val STAGE_VIEW_RADIUS = 1.6f
    const val MAX_SLIDE_X = 0.145f
    const val MAX_POP_Z = 0.105f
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

    fun pickHighlightColor(isDark: Boolean): Color =
        if (isDark) Color(0xFF7D9BFF) else Color(0xFF1346D1)

    fun contactGlowColor(isDark: Boolean): Color =
        if (isDark) Color(0xFFFFB24C) else Color(0xFFFF7A2F)

    fun formatFallbackPartName(raw: String?): String = raw.orEmpty()
        .replace(Regex("[._-]+"), " ")
        .replace(Regex("(?<=[a-z])(?=[A-Z])"), " ")
        .trim()
        .split(Regex("\\s+"))
        .filter { it.isNotEmpty() }
        .joinToString(" ") { w -> w.lowercase().replaceFirstChar { it.titlecase() } }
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
        own.setEmissiveFactor(Float4(linear.r * intensity, linear.g * intensity, linear.b * intensity, 1f))
    }
}
