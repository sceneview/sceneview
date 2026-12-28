package io.github.sceneview.demo.demos

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.google.ar.core.Config
import com.google.ar.core.Pose
import io.github.sceneview.ar.ARCoreAvailability
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.physics.DepthCollider
import io.github.sceneview.ar.rememberHostLifecycle
import io.github.sceneview.demo.ARCameraInitScrim
import io.github.sceneview.demo.BuildConfig
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.SceneAction
import io.github.sceneview.demo.common.SceneActionBar
import io.github.sceneview.demo.demos.internal.TrayStage
import io.github.sceneview.math.Position
import io.github.sceneview.node.PhysicsNode
import io.github.sceneview.node.SphereNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.sample.rememberMaterialInstance

/**
 * The **On your table** mode of the `rolling-balls` card: the rubber balls of the tray, dropped
 * into the room around the user. The retired `ar-depth-collider` link opens this mode through
 * [io.github.sceneview.demo.DeepLinkRouter].
 *
 * A [PhysicsNode] drives each ball, with a [DepthCollider] as its `floorProvider`, so it bounces off
 * the **real** floor or table. It starts in front of the live camera and is thrown along the view
 * (see [depthColliderSpawn]); gravity does the rest. Where the collider has no surface under a ball
 * (no depth on the device, a gap in the mesh), it lands on a static floor one metre below the start of
 * the session.
 *
 * A port of the "Collider" scene of Google's
 * [arcore-depth-lab](https://github.com/googlesamples/arcore-depth-lab).
 */
@Composable
fun RollingBallsTableDemo(onBack: () -> Unit) {
    var ballCount by remember { mutableIntStateOf(0) }
    var generation by remember { mutableIntStateOf(0) }
    // Debug builds can show the surface the balls bounce on. Hidden, the balls are the subject.
    var showDepthMesh by remember { mutableStateOf(false) }
    // The camera pose of the latest frame: a drop starts from it, not from where the session began,
    // so the balls are in view wherever the phone is aimed.
    val latestCameraPoseRef = remember { mutableStateOf<Pose?>(null) }
    // That pose, as it was when Drop or Drop 5 was last tapped.
    val spawnAnchorRef = remember { mutableStateOf<Pose?>(null) }

    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)

    // The init scrim covers the black surface until the first camera frame. A device ARCore has
    // ruled out never gets one: the scrim then has to make way for the SDK's explanation card.
    var cameraReady by remember { mutableStateOf(false) }
    var arCoreAvailability by remember { mutableStateOf<ARCoreAvailability?>(null) }

    DemoScaffold(
        monitorArMotionSensors = true,
        title = stringResource(R.string.demo_rolling_balls_title),
        onBack = onBack,
        peekHeader = if (ballCount > 0) {
            stringResource(R.string.demo_rolling_balls_table_dropped, ballCount)
        } else {
            null
        },
        controls = {
            Text(
                text = stringResource(R.string.demo_rolling_balls_table_explainer),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (BuildConfig.DEBUG) {
                SwitchRow(
                    label = stringResource(R.string.demo_rolling_balls_table_show_depth),
                    checked = showDepthMesh,
                    onCheckedChange = { showDepthMesh = it },
                )
            }
        },
        bottomOverlay = {
            SceneActionBar(
                SceneAction(stringResource(R.string.demo_rolling_balls_drop), onClick = {
                    spawnAnchorRef.value = latestCameraPoseRef.value
                    ballCount++
                }),
                SceneAction(stringResource(R.string.demo_rolling_balls_drop_five), onClick = {
                    spawnAnchorRef.value = latestCameraPoseRef.value
                    ballCount += 5
                }),
                SceneAction(
                    label = stringResource(R.string.demo_rolling_balls_reset),
                    onClick = {
                        ballCount = 0
                        spawnAnchorRef.value = null
                        generation++
                    },
                    enabled = ballCount > 0,
                ),
            )
        },
    ) {
      Box(modifier = Modifier.fillMaxSize()) {
        // key(generation) forces full recomposition on reset so previous bodies are torn down.
        key(generation) {
            // One slot per ball, for the collider's region cull (#1842). The array is new at each Drop, and
            // only a ball created since then fills its slot, in its `apply` below.
            val nodeRefs = remember(ballCount, generation) { arrayOfNulls<SphereNode>(ballCount) }

            // The collider is created in the scene content; `onSessionUpdated` reaches it here.
            val depthColliderRef = remember { mutableStateOf<DepthCollider?>(null) }

            ARSceneView(
                lifecycle = rememberHostLifecycle(),
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                materialLoader = materialLoader,
                sessionConfiguration = { _, config ->
                    // The SDK turns depth off again on a device without it: the collider then stays
                    // empty and the balls use the static floor.
                    if (config.depthMode != Config.DepthMode.AUTOMATIC) {
                        config.depthMode = Config.DepthMode.AUTOMATIC
                    }
                },
                onARCoreAvailability = { arCoreAvailability = it },
                onSessionUpdated = { _, frame ->
                    cameraReady = true
                    latestCameraPoseRef.value = frame.camera.pose
                    // Once per frame for all the balls, not once per ball (#1842).
                    val collider = depthColliderRef.value ?: return@ARSceneView
                    publishCollisionRegion(nodeRefs, collider)
                },
            ) {
                // Built by hand: `rememberDepthCollider(...)` reads its `renderMesh` once, and the switch
                // shows and hides the mesh live. Rebuilt at 5 Hz: a lower interval follows the room more
                // closely and costs more.
                val depthMeshNode = rememberDepthMesh(refreshIntervalMs = 200L)
                // Hidden, the mesh is still rebuilt, for the collider.
                // TODO(#1875): draw it with MaterialLoader.createOcclusionInstance() instead, so that
                // real objects hide the balls behind them.
                // Read here: nothing runs a `SideEffect` again when a state only it reads changes.
                val meshShown = showDepthMesh
                SideEffect { depthMeshNode.isVisible = meshShown }
                DepthMeshNode(node = depthMeshNode)

                val depthCollider: DepthCollider = remember(depthMeshNode) {
                    DepthCollider(depthMeshNode)
                }
                DisposableEffect(depthCollider) {
                    depthColliderRef.value = depthCollider
                    onDispose {
                        depthColliderRef.value = null
                        depthCollider.destroy()
                    }
                }

                val ballMaterials = TrayStage.ROLLING_RUBBER_COLORS.map { colour ->
                    rememberMaterialInstance(
                        materialLoader,
                        color = colour,
                        metallic = 0f,
                        roughness = TrayStage.RUBBER_ROUGHNESS,
                    )
                }

                val spawnAnchor = spawnAnchorRef.value

                for (i in 0 until ballCount) {
                    val spawn = remember(i, spawnAnchor) {
                        if (spawnAnchor != null) {
                            // ARCore camera pose: -Z is the view direction, +Y is the top of
                            // the phone. Both come out as world-space unit vectors.
                            val zAxis = spawnAnchor.zAxis
                            depthColliderSpawn(
                                index = i,
                                cameraPosition = spawnAnchor.translation,
                                cameraForward = floatArrayOf(-zAxis[0], -zAxis[1], -zAxis[2]),
                                cameraUp = spawnAnchor.yAxis,
                            )
                        } else {
                            // First-frame / pre-tracking fallback: no camera pose yet, so use
                            // the session origin looking down -Z (ARCore's initial camera
                            // orientation) — something visible is better than nothing.
                            depthColliderSpawn(
                                index = i,
                                cameraPosition = floatArrayOf(0f, 0f, 0f),
                                cameraForward = floatArrayOf(0f, 0f, -1f),
                                cameraUp = floatArrayOf(0f, 1f, 0f),
                            )
                        }
                    }

                    var nodeRef by remember(i) { mutableStateOf<SphereNode?>(null) }
                    SphereNode(
                        radius = 0.05f,
                        materialInstance = ballMaterials[i % ballMaterials.size],
                        position = spawn.position,
                        apply = {
                            nodeRef = this
                            // Runs once, when the node is created.
                            if (i < nodeRefs.size) nodeRefs[i] = this
                        },
                    )
                    nodeRef?.let { node ->
                        PhysicsNode(
                            node = node,
                            restitution = 0.7f,
                            radius = 0.05f,
                            linearVelocity = spawn.velocity,
                            // Without depth the ball still lands on something.
                            floorY = -1f,
                            floorProvider = depthCollider,
                        )
                    }
                }
            }
        }

        // Cover the still-black AR viewport until the first camera frame (#2484).
        ARCameraInitScrim(
            initializing = !cameraReady,
            arCoreAvailability = arCoreAvailability,
        )
      }
    }
}

/** Where a ball starts and the velocity it is thrown with, both in world space (metres, m/s). */
internal data class DepthColliderSpawn(val position: Position, val velocity: Position)

/** Distance in front of the camera, along the view ray, at which a ball is released. */
internal const val SPAWN_AHEAD_M = 0.75f

/**
 * Minimum HORIZONTAL distance between the user and the spawn point. When the camera is pitched
 * steeply at the floor the view ray barely moves away from the user, so the ball is pushed out
 * along the camera's horizontal heading until it is at least this far in front (#3217).
 */
internal const val SPAWN_MIN_HORIZONTAL_M = 0.5f

/** Lift above the in-front point so the ball visibly drops into the scene rather than starting on it. */
internal const val SPAWN_LIFT_M = 0.15f

/** Throw speed along the camera's view direction. */
internal const val THROW_SPEED_M_S = 1.5f

/**
 * Where ball [index] starts and how it is thrown, for the camera pose captured when Drop was tapped
 * (#3217). In world space, +Y up:
 *  1. The ball starts [SPAWN_AHEAD_M] along the view ray ([cameraForward]), each row of five a
 *     little further out than the one before.
 *  2. Aimed steeply at the floor, that point is above the user's own feet: it is pushed out along
 *     the camera's horizontal heading to at least [SPAWN_MIN_HORIZONTAL_M].
 *  3. A row is spread ±10 cm to the sides, and lifted by [SPAWN_LIFT_M] so the drop is seen.
 *  4. It is thrown at [THROW_SPEED_M_S] along [cameraForward], away from the user.
 *
 * Pure function (no ARCore types) so `DepthColliderSpawnTest` can pin the geometry on the JVM.
 *
 * @param cameraPosition Camera translation, `(x, y, z)`.
 * @param cameraForward  Camera view direction, `(x, y, z)` — ARCore's `-Z` axis. Normalised here.
 * @param cameraUp       Camera up vector (top of the phone), `(x, y, z)` — ARCore's `+Y` axis.
 *                       Only used to recover a horizontal heading when the camera points straight
 *                       down or up.
 */
internal fun depthColliderSpawn(
    index: Int,
    cameraPosition: FloatArray,
    cameraForward: FloatArray,
    cameraUp: FloatArray,
): DepthColliderSpawn {
    val fwd = normalised(cameraForward[0], cameraForward[1], cameraForward[2])
        ?: floatArrayOf(0f, 0f, -1f)

    // Horizontal heading: the view direction projected on the ground plane. When the camera
    // looks straight down (or up) that projection vanishes, so fall back to where the top of the
    // phone points — which is "ahead" for a user holding the phone over the floor.
    val heading = normalised(fwd[0], 0f, fwd[2])
        ?: normalised(cameraUp[0], 0f, cameraUp[2])
        ?: floatArrayOf(0f, 0f, -1f)
    // Right-hand vector of the heading on the ground plane (heading × up).
    val rightX = -heading[2]
    val rightZ = heading[0]

    val row = index / 5
    val lateral = (index % 5 - 2) * 0.05f
    val ahead = SPAWN_AHEAD_M + row * 0.05f

    var x = cameraPosition[0] + fwd[0] * ahead
    var y = cameraPosition[1] + fwd[1] * ahead
    var z = cameraPosition[2] + fwd[2] * ahead

    // Enforce the minimum horizontal clearance from the user.
    val horizontal = kotlin.math.sqrt(fwd[0] * fwd[0] + fwd[2] * fwd[2]) * ahead
    val minHorizontal = SPAWN_MIN_HORIZONTAL_M + row * 0.05f
    if (horizontal < minHorizontal) {
        val push = minHorizontal - horizontal
        x += heading[0] * push
        z += heading[2] * push
    }

    x += rightX * lateral
    z += rightZ * lateral
    y += SPAWN_LIFT_M

    return DepthColliderSpawn(
        position = Position(x, y, z),
        velocity = Position(fwd[0] * THROW_SPEED_M_S, fwd[1] * THROW_SPEED_M_S, fwd[2] * THROW_SPEED_M_S),
    )
}

private fun normalised(x: Float, y: Float, z: Float): FloatArray? {
    val len = kotlin.math.sqrt(x * x + y * y + z * z)
    if (len < 1e-4f) return null
    return floatArrayOf(x / len, y / len, z / len)
}

/**
 * Tells the [DepthCollider] where the balls are, so that it only keeps the triangles around them
 * (#1810). Empty slots of [nodeRefs] are skipped.
 */
internal fun publishCollisionRegion(
    nodeRefs: Array<SphereNode?>,
    collider: DepthCollider,
) {
    val centres = packCentres(
        slotCount = nodeRefs.size,
        slotAt = { i ->
            nodeRefs[i]?.let { n ->
                val p = n.worldPosition
                floatArrayOf(p.x, p.y, p.z)
            }
        },
    )
    // Three ball radii: the ball itself, and some of what it travels before the next mesh rebuild, which
    // is when the region is read.
    collider.setBodiesRegion(centres, padding = 0.15f)
}

/**
 * The non-null `(x, y, z)` triples of the [slotCount] slots, packed flat. `null` when every slot is
 * empty: that is how [DepthCollider.setBodiesRegion] is told there is no body.
 */
internal fun packCentres(slotCount: Int, slotAt: (Int) -> FloatArray?): FloatArray? {
    val centres = (0 until slotCount).mapNotNull(slotAt)
    if (centres.isEmpty()) return null
    return FloatArray(centres.size * 3) { centres[it / 3][it % 3] }
}
