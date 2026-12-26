package io.github.sceneview.demo.demos


import android.view.MotionEvent
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.romainguy.kotlin.math.Float3
import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.rememberCameraRecenter
import io.github.sceneview.SceneView
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.R
import io.github.sceneview.demo.SceneViewColors
import io.github.sceneview.demo.common.SceneAction
import io.github.sceneview.demo.common.SceneActionBar
import io.github.sceneview.demo.common.rememberModelDemoEnvironment
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.rememberPausableHeroYaw
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.node.ModelPart
import io.github.sceneview.node.Node
import io.github.sceneview.node.ViewNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCollisionSystem
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberView
import io.github.sceneview.rememberViewNodeManager
import io.github.sceneview.sample.rememberMaterialInstance

/**
 * "Picking & Collision" — **one** scene showing SceneView's picking story (#3329):
 *
 * - **Ray hit-test** — tapping a primitive ray-casts through the library's `CollisionSystem`
 *   and swaps its material.
 * - **Parts of a model** — tapping the toaster colors the part under the finger, its body or
 *   its lever, and tapping it again gives its material back (`ModelNode(onPartTap = …)`, #4386).
 * - **Live Compose in 3D** — a `ViewNode` card floating over the same shapes receives the
 *   forwarded touch stream, so its `Button` really clicks.
 *
 * ## Why it is a single scene now
 *
 * It used to be two segmented-button sub-modes, each with its own `SceneView`, camera and
 * gesture pipeline — two tabs in the settings sheet for what is one subject: "what did the
 * user's finger land on?". Putting both in one scene makes the comparison the point, and the
 * card reports the hit-test state (`n / 5 shapes lit`) so the two halves visibly share a
 * single picking pass. Old deep links keep working through
 * [io.github.sceneview.demo.DeepLinkRouter.DEMO_ID_ALIASES]; `view-node` no longer
 * pre-selects a tab because there is none.
 *
 * ## Why both faces of the card forward touches
 *
 * The card slowly turns, so the face under the finger is the back one for half of every
 * revolution. A non-forwarding back meant the tap reached no Compose target at all and only
 * bumped the scene-level counter — the "the tap is not on the Compose component" of #3329.
 * Both faces keep [io.github.sceneview.node.ViewNode.isTouchForwardingEnabled] on (the
 * default), and the library maps a back-face pick onto the pixel the user is actually
 * looking at (see `ViewNode.onTouchEvent`).
 *
 * ## Why only the button counts as a tap (#3422)
 *
 * The card itself is a plain, non-clickable `Card` — only its `Button` has an `onClick`. A
 * tap that lands elsewhere on the card (its title, its counters, the padding around them) is
 * therefore not consumed by anything in the embedded Compose tree, falls through
 * `ViewNode.onTouchEvent` untouched, and reaches [rememberOnGestureListener]'s
 * `onSingleTapUp` as a plain node hit. That fallback used to bump [tapCount] itself, which
 * made the *whole card* count as "the button" — this demo instead lets it no-op (a `ViewNode`
 * carries no `name`, so the shape-highlight branch below does not match it either), so
 * `tapCount` only ever increases from the real `Button.onClick`.
 */
@Composable
fun PickingAndCollisionDemo(onBack: () -> Unit) {
    var highlightedIndices by remember { mutableStateOf(setOf<Int>()) }
    var coloredParts by remember { mutableStateOf(setOf<ModelPart>()) }
    var tapCount by remember { mutableIntStateOf(0) }
    var isCardVisible by remember { mutableStateOf(true) }

    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val view = rememberView(engine)
    val collisionSystem = rememberCollisionSystem(view)
    val windowManager = rememberViewNodeManager()

    // Lit PBR instances, not the flat unlit fills this demo used to draw: unlit primitives on a
    // black background read as paper cut-outs with no volume at all, which is the "rendu assez
    // moyen" of #3329. Metallic-ish + smooth so the studio IBL gives every shape a highlight and
    // a shaded side, matching the Geometry demo.
    val defaultMaterials = listOf(
        rememberMaterialInstance(materialLoader, SceneViewColors.Ramp4[0], 0.15f, 0.35f),
        rememberMaterialInstance(materialLoader, SceneViewColors.Ramp4[1], 0.15f, 0.35f),
        rememberMaterialInstance(materialLoader, SceneViewColors.Ramp4[2], 0.15f, 0.35f),
        rememberMaterialInstance(materialLoader, SceneViewColors.Ramp4[3], 0.15f, 0.35f),
    )
    // The "lit" state has to be unmistakable at a glance (#4031). It used to be TintSoft — which is
    // also Ramp4[3], the default colour of shape 3, and a near neighbour of Ramp4[2] — so a tap
    // that DID pick lit the shape in the colour it already wore: "you tap and it does almost
    // nothing". A warm highlight (the `warning` token) outside the blue/purple ramp, plus a scale pop,
    // cannot be missed.
    val highlightedMaterial = rememberMaterialInstance(
        materialLoader,
        SceneViewColors.Highlight,
        metallic = 0.2f,
        roughness = 0.3f,
    )

    val shapes = remember { PickingLayout.SHAPES }

    val (heroYaw, onHeroGesture) = rememberPausableHeroYaw(
        trigger = true,
        durationMillis = 18_000,
        staticYaw = 18f,
        idleResumeMillis = 3_000L,
    )

    val gestureListener = rememberOnGestureListener(
        // Only a tap that actually PICKS something counts — an empty-space tap arrives with
        // `node == null` and changes nothing, which is the whole point of a picking demo.
        //
        // The embedded Compose tree is the FIRST to see a tap on the card (#2845): the card's
        // `Button` is the only clickable target on it, so a tap on the button consumes the
        // gesture and increments `tapCount` itself (via its own `onClick`, not from here). A
        // tap anywhere else on the card is NOT consumed by Compose (#3422 — "tap me" must only
        // fire from the button) and falls through to this listener as a plain `ViewNode` hit;
        // it is deliberately ignored below (a `ViewNode` has no `name`, so it does not match
        // the shape-highlight branch either) rather than bumping the counter.
        onSingleTapUp = { _: MotionEvent, node: Node? ->
            if (node != null) {
                val index = node.name?.removePrefix(PickingLayout.NAME_PREFIX)?.toIntOrNull()
                if (index != null) {
                    highlightedIndices = if (index in highlightedIndices) {
                        highlightedIndices - index
                    } else {
                        highlightedIndices + index
                    }
                }
            }
            onHeroGesture()
        },
        onDoubleTap = { _, _ -> onHeroGesture() },
        onScroll = { _, _, _, _ -> onHeroGesture() },
    )

    val toaster = rememberModelInstance(modelLoader, "models/smeg_toaster.glb")

    val firstFrame = rememberFirstFrameState(engine)
    firstFrame.holdUntilModels(modelLoader, toaster != null)
    // The card's first frames are the empty texture the ComposeView has not drawn into yet;
    // holding the "first frame" signal back keeps the loading veil up until the scene is real.
    //
    // The warmup needs 18 SceneView frames to actually be *submitted* (#3795). Interactively
    // that is free: `rememberPausableHeroYaw` keeps the card turning, so the render-on-demand
    // gate (`FrameRateGate`) sees continuous activity and stays open on its own. In
    // `DemoSettings.qaMode` the same helper freezes the card at a static yaw for deterministic
    // screenshots, so nothing here keeps invalidating the scene — the gate settles and parks
    // after its usual handful of frames, long before 18, and `firstFrame.onFrame` (and the
    // "Scene ready" semantics it drives) was never reached. `renderInvalidator` is the SDK's
    // documented escape hatch for exactly this: a change the library cannot observe on its own
    // (here, "the warmup is not done yet") — request one more frame every tick until
    // `firstFrame` has latched, the same pattern `ModelViewerDemo` uses.
    // [ViewNodeWarmupGate] holds that decision as plain, JVM-testable state.
    val renderInvalidator = rememberRenderInvalidator()
    val warmupGate = remember(firstFrame, renderInvalidator) {
        ViewNodeWarmupGate(
            warmupFrames = VIEW_NODE_WARMUP_FRAMES,
            isRendered = { firstFrame.rendered.value },
            forward = firstFrame.onFrame,
            requestRender = renderInvalidator::requestRender,
        )
    }
    val onWarmedUpFrame: (Long) -> Unit = warmupGate::onFrame
    val recenter = rememberCameraRecenter()

    DemoScaffold(
        title = stringResource(R.string.demo_picking_collision_title),
        onBack = onBack,
        firstFrameRendered = firstFrame.rendered,
        // "Scene ready" waits for the studio IBL the shapes reflect (#4448).
        sceneReady = firstFrame.sceneReady,
        contentIssue = firstFrame.contentIssue,
        dock = listOf(recenterDockItem(recenter)),
        // One settings panel — the two sub-mode tabs are gone (#3329).
        controls = {
            Text(
                stringResource(R.string.ui_tap_a_shape_to_light_it_up_the_tap_is_a_ray_cast_through_the_libr),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = isCardVisible,
                        onValueChange = { isCardVisible = it },
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(stringResource(R.string.ui_compose_card), style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.width(12.dp))
                Switch(checked = isCardVisible, onCheckedChange = null)
            }
        },
        // The demo's primary action goes in the scaffold's bottom slot, which lays it
        // out against the Settings FAB instead of blindly beside it (#2779).
        bottomOverlay = {
            SceneActionBar(
                SceneAction(
                    stringResource(R.string.ui_reset_colors),
                    onClick = {
                        highlightedIndices = emptySet()
                        coloredParts.forEach { it.reset() }
                        coloredParts = emptySet()
                    },
                ),
            )
        }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            SceneView(
                modifier = Modifier.fillMaxSize(),
                onFrame = onWarmedUpFrame,
                renderInvalidator = renderInvalidator,
                engine = engine,
                modelLoader = modelLoader,
                materialLoader = materialLoader,
                environmentLoader = environmentLoader,
                // Studio IBL (no skybox) — the demo keeps its dark stage while the shapes get
                // something to reflect. Unlit-on-black had neither.
                environment = rememberModelDemoEnvironment(environmentLoader, firstFrame),
                view = view,
                collisionSystem = collisionSystem,
                viewNodeWindowManager = windowManager,
                // The scene is authored around the origin, so it must not be re-centred under us:
                // the framing below is arithmetic (see PickingLayout), not a number tuned by eye.
                autoCenterContent = false,
                // Recenter rebuilds it at its home; `SceneView` glides back there.
                cameraManipulator = rememberCameraManipulator(
                    orbitHomePosition = PickingLayout.CAMERA_EYE,
                    targetPosition = PickingLayout.CAMERA_TARGET,
                    key = recenter.generation,
                ),
                onGestureListener = gestureListener
            ) {
                // Lit by the scene's own main light and the studio IBL. A second, weaker
                // DIRECTIONAL light would do nothing: Filament keeps only the strongest one.
                for (shape in shapes) {
                    val material = if (shape.index in highlightedIndices) {
                        highlightedMaterial
                    } else {
                        defaultMaterials[shape.index % defaultMaterials.size]
                    }
                    val scale = Scale(
                        if (shape.index in highlightedIndices) PickingLayout.LIT_SCALE else 1f
                    )
                    if (shape.isSphere) {
                        SphereNode(
                            radius = PickingLayout.SPHERE_RADIUS,
                            materialInstance = material,
                            position = shape.position,
                            scale = scale,
                            apply = {
                                name = "${PickingLayout.NAME_PREFIX}${shape.index}"
                                isHittable = true
                            }
                        )
                    } else {
                        CubeNode(
                            size = Size(
                                PickingLayout.CUBE_EDGE,
                                PickingLayout.CUBE_EDGE,
                                PickingLayout.CUBE_EDGE,
                            ),
                            materialInstance = material,
                            // A slight yaw so a cube reads as a cube and not as a flat square —
                            // two faces visible instead of one.
                            rotation = Rotation(x = 12f, y = 24f),
                            position = shape.position,
                            scale = scale,
                            apply = {
                                name = "${PickingLayout.NAME_PREFIX}${shape.index}"
                                isHittable = true
                            }
                        )
                    }
                }

                // One model, sixteen parts: the lid, the base and the lever share a glTF material, and
                // only the one under the finger changes.
                toaster?.let {
                    ModelNode(
                        modelInstance = it,
                        scaleToUnits = PickingLayout.TOASTER_SIZE,
                        centerOrigin = Position(0f),
                        position = PickingLayout.TOASTER_POSITION,
                        rotation = Rotation(x = 14f, y = -30f),
                        onPartTap = { hit ->
                            val part = hit.part
                            coloredParts = if (part in coloredParts) {
                                part.reset()
                                coloredParts - part
                            } else {
                                part.setColor(SceneViewColors.Highlight)
                                coloredParts + part
                            }
                        },
                    )
                }

                // The Compose card, turning slowly above the shapes. Both faces are live: see the
                // class KDoc for why that is the fix and not a flourish.
                Node(
                    position = PickingLayout.CARD_POSITION,
                    rotation = Rotation(y = heroYaw),
                ) {
                    ViewNode(
                        windowManager = windowManager,
                        unlit = true,
                        position = Position(x = 0f, y = 0f, z = 0.005f),
                        scale = Float3(PickingLayout.CARD_SCALE),
                        isVisible = isCardVisible
                    ) {
                        PickedCard(
                            title = stringResource(R.string.ui_live_compose_in_3d),
                            highlighted = highlightedIndices.size,
                            total = shapes.size,
                            tapCount = tapCount,
                            containerRole = CardRole.Front,
                            onTap = { tapCount++ },
                        )
                    }
                    ViewNode(
                        windowManager = windowManager,
                        unlit = true,
                        position = Position(x = 0f, y = 0f, z = -0.005f),
                        rotation = Rotation(y = 180f),
                        scale = Float3(PickingLayout.CARD_SCALE),
                        isVisible = isCardVisible
                    ) {
                        PickedCard(
                            title = stringResource(R.string.ui_and_its_back),
                            highlighted = highlightedIndices.size,
                            total = shapes.size,
                            tapCount = tapCount,
                            containerRole = CardRole.Back,
                            onTap = { tapCount++ },
                        )
                    }
                }
            }
        }
    }
}

/** One pickable primitive: which slot it occupies, what it is, and where it sits. */
private data class ShapeSpec(
    val index: Int,
    val isSphere: Boolean,
    val position: Position,
)

/**
 * Scene framing, kept as arithmetic rather than eyeballed constants (#3329).
 *
 * The old layout spread five shapes over `x = ±0.6` and put the eye 3 m away. In a phone-portrait
 * frame the horizontal half-angle is the *vertical* FOV narrowed by the aspect ratio, so 3 m only
 * covered about ±0.6 m of world — the outer cube and sphere were sliced in half by the viewport
 * edges in every capture. Pulling the row in to `x = ±0.5` and the eye out to 4.2 m leaves a
 * comfortable margin on both sides at the same apparent size.
 */
private object PickingLayout {
    /** Node-name prefix the tap handler parses back into a slot index. */
    const val NAME_PREFIX = "shape_"

    const val CUBE_EDGE = 0.22f
    const val SPHERE_RADIUS = 0.13f

    /**
     * How much a lit shape grows (#4031): enough to read as "this one answered the tap", small
     * enough that the widest cube still clears its neighbours (0.22 × 1.18 < the 0.25 column step).
     */
    const val LIT_SCALE = 1.18f

    /** World scale of the Compose card — its content is ~1.65 units wide at 250 px/unit. */
    const val CARD_SCALE = 0.35f

    /** Below the shapes, clear of the action bar. */
    val TOASTER_POSITION = Position(x = 0f, y = -0.69f, z = 0f)
    const val TOASTER_SIZE = 0.55f

    private const val COLUMN_X = 0.25f
    private const val CUBE_Y = -0.30f
    private const val SPHERE_Y = -0.05f

    val CARD_POSITION = Position(x = 0f, y = 0.52f, z = 0.1f)

    /** Far enough out that the ±0.5 row plus its radii clears the portrait viewport edges. */
    val CAMERA_EYE = Position(x = 0f, y = 0.15f, z = 4.2f)
    val CAMERA_TARGET = Position(x = 0f, y = 0.1f, z = 0f)

    /** Cubes and spheres alternate along a two-row zig-zag, so neither hides the other. */
    val SHAPES: List<ShapeSpec> = (0 until 5).map { index ->
        val isSphere = index % 2 == 1
        ShapeSpec(
            index = index,
            isSphere = isSphere,
            position = Position(
                x = (index - 2) * COLUMN_X,
                y = if (isSphere) SPHERE_Y else CUBE_Y,
                z = 0f,
            ),
        )
    }
}

/**
 * The card rendered inside the 3D quad. Only its `Button` is clickable (#3422) — the card
 * container itself has no `onClick`, so a tap has to actually land on "Tap me" to count, the
 * same as it would on screen. Since #2845 that button click is a real Compose click forwarded
 * through the quad; a tap elsewhere on the card is inert (see the demo-level KDoc above).
 *
 * @param containerRole picks the container colour *inside* the re-applied theme, so it follows
 * light/dark like every other surface. It cannot be a resolved [Color] handed in by the caller:
 * the caller composes in the activity's tree and this composable in the ViewNode's, and the two
 * resolve `MaterialTheme` differently — see below.
 */
@Composable
private fun PickedCard(
    title: String,
    highlighted: Int,
    total: Int,
    tapCount: Int,
    containerRole: CardRole,
    onTap: () -> Unit,
) {
    // A ViewNode composes in its own off-screen ComposeView, which inherits none of this demo's
    // CompositionLocals — without re-applying the theme here `MaterialTheme` resolves to the M3
    // *light* defaults, so the card stayed pale lavender in dark mode while every other surface
    // switched. Same reasoning as PointAndAskDemo's anchored answer card.
    SceneViewDemoTheme {
        PickedCardContent(title, highlighted, total, tapCount, containerRole, onTap)
    }
}

/** Which themed container colour a [PickedCard] wears — resolved inside the card's own theme. */
internal enum class CardRole { Front, Back }

@Composable
@VisibleForTesting
internal fun PickedCardContent(
    title: String,
    highlighted: Int,
    total: Int,
    tapCount: Int,
    containerRole: CardRole,
    onTap: () -> Unit,
) {
    val containerColor = when (containerRole) {
        CardRole.Front -> MaterialTheme.colorScheme.primaryContainer
        CardRole.Back -> MaterialTheme.colorScheme.secondaryContainer
    }
    // Plain, non-clickable Card (#3422): the whole card used to be a `Card(onClick = onTap)`,
    // so any tap on it — not just the "Tap me" button — counted. Only the Button below has an
    // onClick now; the rest of the card (title, counters, padding) is inert.
    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        modifier = Modifier.padding(8.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            // The card reports the ray hit-test state, so the two halves of the demo visibly
            // share one picking pass instead of living in two tabs.
            Text(
                text = stringResource(R.string.ui_1_s_2_s_shapes_lit , highlighted, total),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(text = stringResource(R.string.ui_tapped_1_s_times , tapCount), style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(8.dp))
            Button(onClick = onTap) {
                Text(stringResource(R.string.ui_tap_me))
            }
        }
    }
}

private const val VIEW_NODE_WARMUP_FRAMES = 18

/**
 * The decision behind [PickingAndCollisionDemo]'s `onWarmedUpFrame` (#3795), held as plain state
 * so it is testable off-device.
 *
 * The first [warmupFrames] SceneView frames are swallowed rather than [forward]ed — they are the
 * card's ComposeView drawing into its texture for the first time, and forwarding them early would
 * lift the loading cover over an empty card. Every frame after that goes straight to [forward]
 * ([io.github.sceneview.demo.FirstFrameState.onFrame]).
 *
 * [requestRender] is called once per tick for as long as [isRendered] answers `false` — i.e. for
 * the whole warmup *and* the couple of frames [io.github.sceneview.demo.FirstFrameState] itself
 * still needs afterwards. Interactively that call is a no-op in spirit: the card's own auto-rotate
 * already keeps `SceneView`'s render-on-demand gate open, so frames arrive on their own. But
 * `DemoSettings.qaMode` freezes that rotation for deterministic screenshots, which was the whole
 * bug — with nothing left to invalidate the scene, the gate settled and parked after its usual
 * handful of frames, nowhere near [warmupFrames], and [forward] was never called at all. Explicitly
 * requesting a frame every tick is what keeps the warmup progressing regardless of what else is (or
 * is not) animating, the same escape hatch `ModelViewerDemo` uses for a
 * Filament-side change the SDK cannot observe on its own.
 */
@VisibleForTesting
internal class ViewNodeWarmupGate(
    private val warmupFrames: Int,
    private val isRendered: () -> Boolean,
    private val forward: (Long) -> Unit,
    private val requestRender: () -> Unit,
) {
    /** How many SceneView frames have been swallowed so far, capped at [warmupFrames]. */
    var framesSeen: Int = 0
        private set

    fun onFrame(frameTimeNanos: Long) {
        if (framesSeen < warmupFrames) framesSeen++ else forward(frameTimeNanos)
        if (!isRendered()) requestRender()
    }
}
