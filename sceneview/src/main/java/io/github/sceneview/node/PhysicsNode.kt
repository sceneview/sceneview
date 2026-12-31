package io.github.sceneview.node

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import io.github.sceneview.math.Position
import io.github.sceneview.utils.intervalSeconds
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Looks up the world-space Y of a "floor" surface directly under a sphere centred at the given
 * world position with the given collision radius. Returns `null` when no surface is available
 * (e.g. the depth mesh has not been built yet, the body is over a depth hole, or the body is
 * outside the device's depth FOV).
 *
 * Implemented by [io.github.sceneview.ar.physics.DepthCollider] (#1713). Kept in `sceneview/` so
 * the AR collider can be injected into [PhysicsBody] without `arsceneview/` depending on
 * `sceneview/`'s internals.
 *
 * The contract: the implementation is **called on the render thread once per frame, per body**.
 * Implementations must be safe to call from there without extra synchronisation and should not
 * allocate.
 */
fun interface FloorProvider {
    /**
     * @param x       Sphere centre X in world space.
     * @param y       Sphere centre Y in world space.
     * @param z       Sphere centre Z in world space.
     * @param radius  Collision radius of the body in metres.
     * @return        World-space Y of the highest surface under ([x],[z]), or `null` to fall
     *                through to the body's static `floorY`.
     */
    fun floorYAt(x: Float, y: Float, z: Float, radius: Float): Float?
}

/**
 * Rigid-body physics state attached to a [Node].
 *
 * Uses a simple Euler integration step executed every frame via the node's [Node.onFrame]
 * callback. There are no external library dependencies — gravity and floor collision are
 * handled with pure Kotlin arithmetic.
 *
 * Physics coordinate system matches SceneView / Filament:
 *   +Y is up, gravity pulls in the -Y direction.
 *
 * @param node          The node whose [Node.position] is driven by the simulation.
 * @param restitution   Coefficient of restitution in [0, 1]. 0 = fully inelastic,
 *                      1 = perfectly elastic. Applied on each floor bounce.
 * @param floorY        World-space Y coordinate of the floor plane used when [floorProvider] is
 *                      `null` or returns `null` for this body. Default 0.0 (scene origin).
 * @param radius        Collision radius of the object in meters. Used to offset the floor
 *                      contact point so the surface of the sphere sits on the floor, not
 *                      its centre.
 * @param initialVelocity   Initial linear velocity in m/s (world space).
 * @param floorProvider Optional dynamic floor source — typically an
 *                      [io.github.sceneview.ar.physics.DepthCollider] (#1713) so the body bounces
 *                      off the **real** floor / table / wall instead of a static plane. When
 *                      `null` or when the provider returns `null` at the body's current XZ, the
 *                      simulation falls back to the static [floorY] plane.
 * @param gravity       Gravitational acceleration vector in m/s², expressed in the same space as
 *                      [Node.position] — i.e. the parent node's frame. Defaults to
 *                      `(0, `[GRAVITY]`, 0)`. Tilting this vector is how a body rolls down a
 *                      sloped tray without the floor plane itself moving in the simulation: rotate
 *                      the tray's pivot node for the visuals, and give the body the same gravity
 *                      rotated by the pivot's **inverse** rotation (#3621).
 */
class PhysicsBody(
    val node: Node,
    val restitution: Float = 0.6f,
    val floorY: Float = 0f,
    val radius: Float = 0f,
    initialVelocity: Position = Position(0f, 0f, 0f),
    var floorProvider: FloorProvider? = null,
    gravity: Position = Position(0f, GRAVITY, 0f),
) {
    /**
     * Mass in kg.
     *
     * The current Euler integration only applies gravity, which is an acceleration and is
     * therefore mass-independent (all bodies fall at the same rate). `mass` only becomes
     * meaningful once a force/impulse API exists (`acceleration = force / mass`). Until
     * then this property is a no-op and is kept solely so callers can read back the value
     * they configured.
     *
     * No `ReplaceWith`: even though integration ignores mass, this getter preserves the
     * configured value. Replacing it with a constant would change reads of legacy bodies.
     */
    @Deprecated(
        "Mass is currently a no-op: the Euler integration applies only gravity, which is " +
            "mass-independent. It will gain an effect once a force/impulse API lands.",
        level = DeprecationLevel.WARNING
    )
    var mass: Float = 1f
        private set

    @Deprecated(
        "The 'mass' parameter is currently a no-op (the Euler integration applies only " +
            "gravity, which is mass-independent). Use the constructor without 'mass'.",
        ReplaceWith("PhysicsBody(node, restitution, floorY, radius, initialVelocity)"),
        DeprecationLevel.WARNING
    )
    constructor(
        node: Node,
        mass: Float,
        restitution: Float = 0.6f,
        floorY: Float = 0f,
        radius: Float = 0f,
        initialVelocity: Position = Position(0f, 0f, 0f)
    ) : this(node, restitution, floorY, radius, initialVelocity) {
        @Suppress("DEPRECATION")
        this.mass = mass
    }

    /**
     * Binary-compatibility shim for the pre-`gravity` constructor descriptor
     * `(Node, F, F, F, Float3, FloorProvider)V` and its default-mask synthetic — code compiled
     * against 4.36.0 and earlier calls one of those two (CONTRIBUTING.md — a removed or retyped
     * public symbol is a breaking change). Hidden from source resolution, so Kotlin callers
     * always bind to the primary constructor.
     */
    @Deprecated(
        "Binary-compatibility overload. Use the primary constructor, which takes `gravity`.",
        level = DeprecationLevel.HIDDEN
    )
    constructor(
        node: Node,
        restitution: Float = 0.6f,
        floorY: Float = 0f,
        radius: Float = 0f,
        initialVelocity: Position = Position(0f, 0f, 0f),
        floorProvider: FloorProvider? = null
    ) : this(
        node = node,
        restitution = restitution,
        floorY = floorY,
        radius = radius,
        initialVelocity = initialVelocity,
        floorProvider = floorProvider,
        gravity = Position(0f, GRAVITY, 0f)
    )

    companion object {
        const val GRAVITY = -9.8f   // m/s² downward (-Y)

        /** Velocities below this threshold are zeroed to stop micro-bouncing. */
        const val SLEEP_THRESHOLD = 0.05f

        /** Horizontal deceleration in m/s² during resting contact, as in the core simulation. */
        private const val FLOOR_DECELERATION = 0.5f
    }

    /**
     * Current linear velocity in m/s (world space).
     *
     * Assigning a velocity other than zero wakes a sleeping body, even the same one twice: a push
     * is a push. Write it from an event, not from a composition that runs again.
     */
    var velocity: Position = initialVelocity
        set(value) {
            field = value
            if (isAsleep && (value.x != 0f || value.y != 0f || value.z != 0f)) wake()
        }

    /**
     * Gravitational acceleration vector in m/s², in the node's parent frame.
     *
     * Assigning a new value wakes the body: a sleeping body sitting on what has just become a
     * slope has to start moving again, and without this it would stay frozen (#3621).
     */
    var gravity: Position = gravity
        set(value) {
            if (field != value) {
                field = value
                wake()
            }
        }

    /** True once the body has come to rest on the floor, until a push or a new [gravity] wakes it. */
    var isAsleep: Boolean = false
        private set

    private fun wake() {
        isAsleep = false
        // A scene at rest asks no node whether it moves: ask for the frame that will.
        node.requestRender()
    }

    /**
     * Advance the simulation by [frameTimeNanos] nanoseconds from [prevFrameTimeNanos].
     *
     * Call this from a [Node.onFrame] lambda or from a [Scene] `onFrame` block.
     *
     * Allocation profile (#1810): the velocity / position math is integrated as plain `Float`
     * triples and bundled into the `velocity` / `node.position` [Position]s **exactly twice**
     * per call — once for the post-gravity-and-bounce velocity, once for the post-integration
     * position. The previous shape allocated 3-4 fresh `Position` objects per body per frame;
     * at 5 balls × 60 fps that was 1200 transient `Position` allocs/sec on the render thread.
     */
    fun step(frameTimeNanos: Long, prevFrameTimeNanos: Long?) {
        if (isAsleep) return

        val dt = frameTimeNanos.intervalSeconds(prevFrameTimeNanos).toFloat()
        // Clamp dt to avoid huge jumps after e.g. a GC pause or first frame.
        val safeDt = dt.coerceIn(0f, 0.05f)

        // Read the current velocity once into plain Floats — avoids 3 property-getter calls per
        // axis below and lets us mutate in place before the single Position commit.
        val curVel = velocity
        val g = gravity
        var vx = curVel.x + g.x * safeDt
        var vy = curVel.y + g.y * safeDt
        var vz = curVel.z + g.z * safeDt

        // Integrate position into a Float triple — defer the single Position alloc until after
        // the floor-collision clamp.
        val pos = node.position
        val nx = pos.x + vx * safeDt
        var ny = pos.y + vy * safeDt
        val nz = pos.z + vz * safeDt

        // Floor collision: the bottom of the sphere is at (centre.y - radius). When a dynamic
        // floor provider is attached (typically a depth-mesh collider, #1713), ask it for the
        // surface Y under the body's current XZ — that's how virtual rigid bodies bounce off the
        // real floor / table / wall in AR. Falls back to the static `floorY` plane when the
        // provider has no answer (mesh not ready, body over a depth hole, etc.).
        val surfaceY = floorProvider?.floorYAt(nx, ny, nz, radius) ?: floorY
        val contactY = surfaceY + radius
        if (ny < contactY) {
            ny = contactY
            vy = -vy * restitution

            // A depth mesh can disappear and tilted gravity keeps pushing along the floor.
            // On a static floor, a rebound that cannot lift the body next step is resting
            // contact. Gravity alone can otherwise keep it bouncing above SLEEP_THRESHOLD.
            val canSleep = floorProvider == null && g.x == 0f && g.z == 0f
            if (canSleep && abs(vy) <= maxOf(SLEEP_THRESHOLD, -g.y * safeDt)) {
                vy = 0f
                val speed = sqrt(vx * vx + vz * vz)
                val remaining = speed - FLOOR_DECELERATION * safeDt
                if (remaining <= SLEEP_THRESHOLD) {
                    vx = 0f
                    vz = 0f
                    isAsleep = true
                } else {
                    val scale = remaining / speed
                    vx *= scale
                    vz *= scale
                }
            }
        }

        // Commit: exactly one Position alloc for velocity + one for node position.
        velocity = Position(vx, vy, vz)
        node.position = Position(nx, ny, nz)
    }
}

// ── Composable DSL helper ─────────────────────────────────────────────────────────────────────────

/**
 * Attaches a [PhysicsBody] to [node] and steps the simulation each frame. The node's own
 * [Node.onFrame] stays the caller's.
 *
 * This is a pure-Kotlin, no-library physics integration intended as a lightweight prototype.
 * It supports:
 * - Gravity — 9.8 m/s² along -Y by default, or any [gravity] vector you supply (tilt it and the
 *   body slides along the floor plane, #3621)
 * - Bouncy floor collision with a configurable coefficient of restitution
 * - Rolling resistance once bouncing ends on a static floor under vertical gravity
 * - Sleep detection to halt integration once the body comes to rest
 * - Optional dynamic floor lookup via [floorProvider] — used by the #1713 depth collider so the
 *   body bounces off the real floor / table / wall instead of a static plane
 *
 * Usage inside a `SceneView { }` block:
 * ```kotlin
 * SceneView(...) {
 *     var sphereNode by remember { mutableStateOf<io.github.sceneview.node.SphereNode?>(null) }
 *     SphereNode(radius = 0.15f, apply = { sphereNode = this })
 *     sphereNode?.let { node ->
 *         PhysicsNode(
 *             node = node,
 *             restitution = 0.7f,
 *             linearVelocity = Position(x = 0.5f, y = 2f, z = 0f)
 *         )
 *     }
 * }
 * ```
 *
 * In AR (`ARSceneView { }`), pair it with a depth collider to bounce off the real world (qualify
 * `io.github.sceneview.node.PhysicsNode` inside `ARSceneScope` so `floorProvider` is in scope):
 * ```kotlin
 * ARSceneView(
 *     sessionConfiguration = { _, config -> config.depthMode = Config.DepthMode.AUTOMATIC }
 * ) {
 *     val depthCollider = rememberDepthCollider(refreshIntervalMs = 200L)
 *     io.github.sceneview.node.PhysicsNode(
 *         node = ballNode,
 *         restitution = 0.7f,
 *         radius = 0.05f,
 *         floorProvider = depthCollider,
 *     )
 * }
 * ```
 *
 * @param node           The [Node] to animate. Must already be added to the scene by the caller.
 * @param restitution    Bounciness in [0, 1].
 * @param linearVelocity Initial velocity in m/s.
 * @param floorY         World Y of the static floor plane (default 0). Used when [floorProvider]
 *                       is `null` or returns `null` at the body's XZ.
 * @param radius         Collision radius in metres — offsets the contact point so the sphere
 *                       surface, not its centre, lands on the floor.
 * @param floorProvider  Optional dynamic floor source. Typically a
 *                       [io.github.sceneview.ar.physics.DepthCollider] (#1713). `null` keeps the
 *                       legacy static-plane behaviour.
 */
@Composable
fun PhysicsNode(
    node: Node,
    restitution: Float = 0.6f,
    linearVelocity: Position = Position(0f, 0f, 0f),
    floorY: Float = 0f,
    radius: Float = 0f,
    floorProvider: FloorProvider? = null,
    gravity: Position = Position(0f, PhysicsBody.GRAVITY, 0f),
) {
    val body = remember(node) {
        PhysicsBody(
            node = node,
            restitution = restitution,
            floorY = floorY,
            radius = radius,
            initialVelocity = linearVelocity,
            floorProvider = floorProvider,
            gravity = gravity,
        )
    }
    // Keep the gravity vector live so a caller can tilt it from Compose state (a tray the user
    // tips, a device-orientation reading) without recreating the body. The setter is a no-op
    // when the value is unchanged, so recomposition never wakes a resting body by accident.
    body.gravity = gravity
    // Keep the floor provider live: callers usually pass `rememberDepthCollider(...)`, which is
    // a stable instance, but allow swapping it out across recompositions (e.g. to A/B between
    // depth-driven and static floor) without recreating the body.
    body.floorProvider = floorProvider

    DisposableEffect(node) {
        val detach = attachPhysicsStep(node, body)
        onDispose { detach() }
    }
}

/**
 * Steps [body] on each frame of [node] and returns what undoes it.
 *
 * The step lives in [Node.internalOnFrame], and the scene is kept awake by "the body is not
 * asleep", as in `SceneScope.PhysicsNode` (#3718). The public [Node.onFrame] slot is the caller's,
 * and the scene reads it as a standing request for frames: with the step in it, a ball that had
 * come to rest kept its scene drawing at full rate for good.
 */
internal fun attachPhysicsStep(node: Node, body: PhysicsBody): () -> Unit {
    var prevFrameTime: Long? = null
    // Added to the slot, not written over it: `rememberModelAnimationState` may hold it too.
    val removeStep = node.addInternalFrameStep { frameTimeNanos ->
        body.step(frameTimeNanos, prevFrameTime)
        prevFrameTime = frameTimeNanos
    }
    val removeActivityProvider = node.addFrameActivityProvider { !body.isAsleep }
    return {
        removeStep()
        removeActivityProvider()
    }
}

/**
 * Deprecated overload kept for source compatibility — the `mass` parameter is a no-op.
 *
 * The Euler integration applies only gravity, which is an acceleration and therefore
 * mass-independent. `mass` will gain an effect once a force/impulse API lands. Until then,
 * use the [PhysicsNode] overload without `mass`.
 *
 * Note: [ReplaceWith] **preserves [floorProvider]** so the IDE quick-fix on the deprecation
 * never silently strips the AR-floor wiring (#1807).
 */
@Deprecated(
    "The 'mass' parameter is currently a no-op (the Euler integration applies only gravity, " +
        "which is mass-independent). Use the PhysicsNode overload without 'mass'.",
    ReplaceWith(
        "PhysicsNode(node, restitution, linearVelocity, floorY, radius, floorProvider, gravity)"
    ),
    DeprecationLevel.WARNING
)
@Composable
fun PhysicsNode(
    node: Node,
    @Suppress("UNUSED_PARAMETER") mass: Float,
    restitution: Float = 0.6f,
    linearVelocity: Position = Position(0f, 0f, 0f),
    floorY: Float = 0f,
    radius: Float = 0f,
    floorProvider: FloorProvider? = null,
    gravity: Position = Position(0f, PhysicsBody.GRAVITY, 0f),
) = PhysicsNode(
    node = node,
    restitution = restitution,
    linearVelocity = linearVelocity,
    floorY = floorY,
    radius = radius,
    floorProvider = floorProvider,
    gravity = gravity,
)

/**
 * Binary-compatibility shim for the pre-`gravity` descriptor of [PhysicsNode]. The Compose
 * compiler puts every parameter in the JVM signature, so adding `gravity` — even with a default —
 * retyped the method and would `NoSuchMethodError` on code compiled against 4.36.0 and earlier
 * (CONTRIBUTING.md — a removed or retyped public symbol is a breaking change).
 *
 * Hidden from source resolution: Kotlin callers always bind to the overload that takes `gravity`.
 */
@Deprecated(
    "Binary-compatibility overload. Use the PhysicsNode overload that takes `gravity`.",
    level = DeprecationLevel.HIDDEN
)
@Composable
fun PhysicsNode(
    node: Node,
    restitution: Float = 0.6f,
    linearVelocity: Position = Position(0f, 0f, 0f),
    floorY: Float = 0f,
    radius: Float = 0f,
    floorProvider: FloorProvider? = null,
) = PhysicsNode(
    node = node,
    restitution = restitution,
    linearVelocity = linearVelocity,
    floorY = floorY,
    radius = radius,
    floorProvider = floorProvider,
    gravity = Position(0f, PhysicsBody.GRAVITY, 0f),
)

/**
 * Binary-compatibility shim for the pre-`gravity` descriptor of the deprecated `mass` overload of
 * [PhysicsNode]. Same rationale as the shim above.
 */
@Deprecated(
    "Binary-compatibility overload. The 'mass' parameter is a no-op; use the PhysicsNode " +
        "overload without 'mass'.",
    level = DeprecationLevel.HIDDEN
)
@Composable
fun PhysicsNode(
    node: Node,
    @Suppress("UNUSED_PARAMETER") mass: Float,
    restitution: Float = 0.6f,
    linearVelocity: Position = Position(0f, 0f, 0f),
    floorY: Float = 0f,
    radius: Float = 0f,
    floorProvider: FloorProvider? = null,
) = PhysicsNode(
    node = node,
    restitution = restitution,
    linearVelocity = linearVelocity,
    floorY = floorY,
    radius = radius,
    floorProvider = floorProvider,
    gravity = Position(0f, PhysicsBody.GRAVITY, 0f),
)
