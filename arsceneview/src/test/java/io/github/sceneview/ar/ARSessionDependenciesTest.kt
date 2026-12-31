package io.github.sceneview.ar

import android.content.ComponentName
import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.IntSize
import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.ar.core.Anchor
import com.google.ar.core.AugmentedFace
import com.google.ar.core.Camera
import com.google.ar.core.Config.InstantPlacementMode
import com.google.ar.core.DepthPoint
import com.google.ar.core.Earth
import com.google.ar.core.Frame
import com.google.ar.core.GeospatialPose
import com.google.ar.core.HitResult
import com.google.ar.core.InstantPlacementPoint
import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.RecordingStatus
import com.google.ar.core.Session
import com.google.ar.core.Trackable
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.FatalException
import io.github.sceneview.NodeScope
import io.github.sceneview.ar.arcore.ARSession
import io.github.sceneview.ar.arcore.rememberCameraGeospatialPose
import io.github.sceneview.ar.arcore.rememberDetectedPlanes
import io.github.sceneview.ar.arcore.rememberEarthState
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.ar.node.AugmentedFaceNode
import io.github.sceneview.ar.node.ReticleNode
import io.github.sceneview.ar.node.TrackableNode
import io.github.sceneview.ar.physics.DepthColliderWiringTest
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.gesture.GestureDetector
import io.github.sceneview.gesture.MoveGestureDetector
import io.github.sceneview.gesture.arTouchDispatcher
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Position
import io.github.sceneview.ar.scene.OwnedVisualizers
import io.github.sceneview.ar.scene.PlaneRenderer
import io.github.sceneview.node.Node
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowLog
import org.robolectric.util.ReflectionHelpers
import java.util.IdentityHashMap
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Runs the real ARCore failure/retry path, AnchorNode lifecycle and PlaneRenderer frame-cache
 * logic. Only ARCore native calls and Filament allocation/rendering are replaced. Every native
 * object records its owning session: reading it once close begins fails the test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    instrumentedPackages = ["com.google.ar.core", "com.google.android.filament"],
    shadows = [
        ARSessionDependenciesTest.NativeSession::class,
        ARSessionDependenciesTest.NativeFrame::class,
        ARSessionDependenciesTest.NativeCamera::class,
        ARSessionDependenciesTest.NativeAnchor::class,
        ARSessionDependenciesTest.NativeInstantPoint::class,
        ARSessionDependenciesTest.NativePlane::class,
        ARSessionDependenciesTest.NativeAugmentedFace::class,
        ARSessionDependenciesTest.NativeEarth::class,
        ARSessionDependenciesTest.NativeTrackable::class,
        SessionDependencyShadows.EngineHandles::class,
        SessionDependencyShadows.EntityHandles::class,
    ],
)
class ARSessionDependenciesTest {
    private lateinit var arCore: ARCore
    private lateinit var context: Context
    private lateinit var engine: Engine
    private val nodes = mutableListOf<Node>()
    private val failures = mutableListOf<Exception>()
    private lateinit var planes: PlaneRenderer
    private lateinit var visualizers: OwnedVisualizers<Plane, PlaneVisualizer, MaterialInstance>
    private var releasedVisualizers = 0

    @Before
    fun setUp() {
        owners.clear()
        cameras.clear()
        timestamps.clear()
        detached.clear()
        anchorStates.clear()
        anchorPoses.clear()
        planeCenters.clear()
        centerHit = null
        cameraPose = Pose.IDENTITY
        pausedPlane = null
        instantHit = null
        instantProbes = 0
        probeHits = emptyList()
        worldAnchors.clear()
        trackableAnchors.clear()
        updatedAnchors = emptyList()
        instantState = TrackingState.TRACKING
        instantMethod = InstantPlacementPoint.TrackingMethod.SCREENSPACE_WITH_APPROXIMATE_DISTANCE
        anchorDetachFailure = null
        nextNativeHandle = 1L
        reportedPlanes.clear()
        nativeTrackableReads = 0
        nativeFaceReads = 0
        reportedEarths.clear()
        cameraPoses.clear()
        nativeEarthReads = 0
        updateFailure = null
        nextFrame = null
        val app = RuntimeEnvironment.getApplication()
        val display = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        context = app.createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        engine = Engine::class.java.getDeclaredConstructor(java.lang.Long.TYPE, Engine.Config::class.java)
            .apply { isAccessible = true }.newInstance(1L, null)
        // Skip material loading and GPU allocation, retaining the renderer's real update/reset
        // methods and its real registry. Empty updated-plane lists never allocate GPU geometry.
        planes = allocateWithoutJni(PlaneRenderer::class.java)
        val planeDepthOcclusion = allocateWithoutJni(
            io.github.sceneview.ar.scene.PlaneDepthOcclusion::class.java
        )
        ReflectionHelpers.setField(
            planeDepthOcclusion,
            "filter",
            io.github.sceneview.ar.depth.DepthOcclusionFilter(),
        )
        ReflectionHelpers.setField(
            planeDepthOcclusion,
            "mode",
            com.google.ar.core.Config.DepthMode.DISABLED,
        )
        visualizers = OwnedVisualizers(
            destroyVisualizer = { open(it) { releasedVisualizers++ } },
            destroyInstance = {},
        )
        ReflectionHelpers.setField(planes, "visualizers", visualizers)
        ReflectionHelpers.setField(planes, "depthOcclusion", planeDepthOcclusion)
        ReflectionHelpers.setField(
            planes, "surfaceMerger", io.github.sceneview.ar.scene.PlaneSurfaceMerger<Plane>(),
        )
        planes.isEnabled = true
        planes.maxUpdatesPerSecond = 10
        arCore = ARCore({}, {}, {}, { failures += it }, { _, _ -> }).apply {
            checkCameraPermission = false
            features = emptySet()
            onSessionClosing = {
                releaseSessionNodes(nodes)
                planes.resetSession()
            }
        }
    }

    @After
    fun tearDown() {
        arCore.detachHost()
        arCore.destroy()
        nodes.forEach { it.destroy() }
    }

    @Test
    fun `a held update returns no frame and keeps the session open`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        nextFrame = frame(session, 1_000_000_000L)

        assertNull(arCore.updateSessionOrNull { false })
        assertFalse(session.isClosed)
        assertSame(nextFrame, arCore.updateSessionOrNull { true })
    }

    @Test
    fun `an injected fatal update takes the real destroy publish and callback path`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val published = mutableListOf<ARCoreAvailability?>()
        arCore.onARCoreAvailability = { published += it }
        val failure = FatalException("QA forced an ARCore session update failure")

        assertNull(arCore.updateSessionOrNull { throw failure })

        assertTrue(session.isClosed)
        assertEquals(ARCoreAvailability.SessionFailed, arCore.arCoreAvailability)
        assertEquals(listOf(ARCoreAvailability.SessionFailed), published)
        assertEquals(listOf(failure), failures)
    }

    @Test
    fun `a valid frame then fatal update then retry and exit never read a closed session`() {
        arCore.resume(context, null)
        val firstSession = arCore.session!!
        val firstFrame = frame(firstSession, 1_000_000_000L)
        val firstNode = anchorNode(firstSession, automatic = true)
        val firstAnchor = firstNode.anchor
        firstNode.isEditable = true
        firstNode.update(firstSession, firstFrame)
        nextFrame = firstFrame
        assertSame(firstFrame, arCore.updateSessionOrNull())
        planes.update(firstSession, firstFrame)
        assertSame(firstFrame, ReflectionHelpers.getField<Frame>(planes, "frame"))
        val oldPlane = nativeObject(Plane::class.java, firstSession)
        val oldVisualizer = allocateWithoutJni(PlaneVisualizer::class.java)
        owners[oldVisualizer] = firstSession
        visualizers.put(oldPlane, oldVisualizer, emptyList())
        updateFailure = FatalException("EGL context creation failed")

        assertNull(arCore.updateSessionOrNull())

        assertTrue(firstSession.isClosed)
        assertEquals(listOf(firstNode.anchor), detached)
        assertNull(firstNode.session)
        assertNull(firstNode.frame)
        assertEquals(TrackingState.STOPPED, firstNode.trackingState)
        assertFalse(firstNode.isPositionEditable)
        assertEquals(0, visualizers.size)
        assertNull(ReflectionHelpers.getField<Frame>(planes, "frame"))
        assertEquals(1, releasedVisualizers)
        assertEquals(1, failures.size)
        updateFailure = null
        arCore.retrySession()
        val secondSession = arCore.session!!
        assertNotSame(firstSession, secondSession)
        val secondFrame = frame(secondSession, 2_000_000_000L)
        nextFrame = secondFrame
        assertSame(secondFrame, arCore.updateSessionOrNull())
        // Without resetSession this reads firstFrame.timestamp through a closed session.
        planes.update(secondSession, secondFrame)
        assertSame(secondFrame, ReflectionHelpers.getField<Frame>(planes, "frame"))
        firstNode.update(secondSession, secondFrame)
        assertNull(firstNode.frame)
        val replacementAnchor = nativeObject(Anchor::class.java, secondSession)
        firstNode.anchor = replacementAnchor
        firstNode.update(secondSession, secondFrame)
        assertSame(secondFrame, firstNode.frame)
        assertEquals(TrackingState.TRACKING, firstNode.trackingState)
        assertTrue(firstNode.isPositionEditable)
        val secondNode = anchorNode(secondSession)
        secondNode.update(secondSession, secondFrame)

        arCore.destroy()
        firstNode.destroy()
        secondNode.destroy()

        assertTrue(secondSession.isClosed)
        assertEquals(listOf(firstAnchor, replacementAnchor, secondNode.anchor), detached)
        assertSame(firstAnchor, detached[0])
        assertSame(replacementAnchor, detached[1])
        assertSame(secondNode.anchor, detached[2])
        assertNull(secondNode.frame)
        assertTrue(firstNode.isDestroyed)
        assertTrue(secondNode.isDestroyed)
        assertFalse(ShadowLog.getLogs().any { it.msg == "PlaneRenderer update error" })
    }

    @Test
    fun `a retained face node skips its closed face after fatal failure and retry`() {
        arCore.resume(context, null)
        val firstSession = arCore.session!!
        val firstFace = nativeObject(AugmentedFace::class.java, firstSession)
        val updates = mutableListOf<AugmentedFace>()
        val trackingChanges = mutableListOf<TrackingState>()
        val node = AugmentedFaceNode(
            engine,
            firstFace,
            onTrackingStateChanged = { trackingChanges += it },
            onUpdated = { updates += it },
        ).also { nodes += it }
        val firstFrame = frame(firstSession, 1_000_000_000L)
        nextFrame = firstFrame
        assertSame(firstFrame, arCore.updateSessionOrNull())
        node.update(firstSession, firstFrame)
        assertEquals(listOf(firstFace), updates)
        assertTrue(nativeFaceReads > 0)
        val readsBeforeFailure = nativeFaceReads

        updateFailure = FatalException("EGL context creation failed")
        assertNull(arCore.updateSessionOrNull())
        assertTrue(firstSession.isClosed)
        assertEquals(1, failures.size)
        assertNull(node.trackable)
        assertNull(node.session)
        assertNull(node.frame)
        assertEquals(TrackingState.STOPPED, node.trackingState)
        assertFalse(node.isVisible)
        assertEquals(listOf(TrackingState.TRACKING, TrackingState.STOPPED), trackingChanges)

        updateFailure = null
        arCore.retrySession()
        val replacement = arCore.session!!
        assertNotSame(firstSession, replacement)
        val replacementFrame = frame(replacement, 2_000_000_000L)
        nextFrame = replacementFrame
        assertSame(replacementFrame, arCore.updateSessionOrNull())
        node.update(replacement, replacementFrame)
        assertNull(node.session)
        assertNull(node.frame)
        assertEquals(readsBeforeFailure, nativeFaceReads)
        assertEquals(listOf(firstFace), updates)

        // Retaining the old node must not stop faces from the replacement session updating.
        val replacementFace = nativeObject(AugmentedFace::class.java, replacement)
        val replacementNode = AugmentedFaceNode(engine, replacementFace, onUpdated = { updates += it })
            .also { nodes += it }
        replacementNode.update(replacement, replacementFrame)
        assertEquals(listOf(firstFace, replacementFace), updates)
        assertSame(replacementFrame, replacementNode.frame)

        arCore.destroy()
        val readsAfterClose = nativeFaceReads
        node.destroy()
        replacementNode.destroy()
        assertEquals(readsAfterClose, nativeFaceReads)
        assertTrue(node.isDestroyed)
        assertTrue(replacementNode.isDestroyed)
    }

    @Test
    fun `generic trackable recomposition cannot restore a released native handle`() {
        arCore.resume(context, null)
        val firstSession = arCore.session!!
        val firstPlane = nativeObject(Plane::class.java, firstSession)
        var trackedPlane by mutableStateOf(firstPlane)
        var callbackVersion by mutableStateOf(0)
        val trackingChanges = mutableListOf<TrackingState>()
        val scopeNodes = mutableStateListOf<Node>()
        val scope = ARSceneScope(
            engine = engine,
            modelLoader = allocateWithoutJni(io.github.sceneview.loaders.ModelLoader::class.java),
            materialLoader = allocateWithoutJni(io.github.sceneview.loaders.MaterialLoader::class.java),
            environmentLoader = allocateWithoutJni(io.github.sceneview.loaders.EnvironmentLoader::class.java),
            _nodes = scopeNodes,
        )
        arCore.onSessionClosing = { releaseSessionNodes(scopeNodes.toList()) }
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(
            ComponentName(app.packageName, ComponentActivity::class.java.name)
        )
        val rule = createComposeRule()
        val body = object : Statement() {
            override fun evaluate() {
                rule.setContent {
                    val version = callbackVersion
                    scope.TrackableNode(
                        trackable = trackedPlane,
                        onTrackingStateChanged = { trackingChanges += it },
                        onUpdated = { check(version == callbackVersion) },
                    )
                }
                lateinit var firstNode: TrackableNode<*>
                rule.runOnIdle {
                    firstNode = scopeNodes.single() as TrackableNode<*>
                    assertSame(firstPlane, firstNode.trackable)
                    assertEquals(listOf(TrackingState.TRACKING), trackingChanges)
                    updateFailure = FatalException("EGL context creation failed")
                    assertNull(arCore.updateSessionOrNull())
                    assertTrue(firstSession.isClosed)
                    assertNull(firstNode.trackable)
                    callbackVersion++
                }
                rule.runOnIdle {
                    assertSame(firstNode, scopeNodes.single())
                    assertNull(firstNode.trackable)
                    assertEquals(TrackingState.STOPPED, firstNode.trackingState)
                    assertFalse(firstNode.isVisible)
                    assertEquals(listOf(TrackingState.TRACKING, TrackingState.STOPPED), trackingChanges)
                    assertThrows(IllegalStateException::class.java) { firstPlane.trackingState }
                    updateFailure = null
                    arCore.retrySession()
                    trackedPlane = nativeObject(Plane::class.java, arCore.session!!)
                }
                rule.runOnIdle {
                    val replacement = scopeNodes.single() as TrackableNode<*>
                    assertNotSame(firstNode, replacement)
                    assertTrue(firstNode.isDestroyed)
                    assertSame(trackedPlane, replacement.trackable)
                    assertEquals(TrackingState.TRACKING, replacement.trackingState)
                    val session = arCore.session!!
                    replacement.update(session, frame(session, 2_000_000_000L))
                    assertSame(session, replacement.session)
                }
            }
        }
        rule.apply(body, Description.createTestDescription(javaClass, "closed generic trackable")).evaluate()
        assertTrue(scopeNodes.isEmpty())
    }

    @Test
    fun `releasing an anchor reports stopped once before close and rearms with a fresh anchor`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val node = anchorNode(session)
        val changes = mutableListOf<TrackingState>()
        node.onTrackingStateChanged = {
            assertFalse(session.isClosed)
            assertEquals(it, node.trackingState)
            changes += it
        }

        releaseSessionNodes(nodes)
        releaseSessionNodes(nodes)
        assertEquals(listOf(TrackingState.STOPPED), changes)
        assertFalse(node.isVisible)
        assertEquals(listOf(node.anchor), detached)

        node.anchor = nativeObject(Anchor::class.java, session)
        assertEquals(listOf(TrackingState.STOPPED, TrackingState.TRACKING), changes)
        assertTrue(node.isVisible)

        arCore.destroy()
        assertEquals(listOf(TrackingState.STOPPED, TrackingState.TRACKING, TrackingState.STOPPED), changes)
        node.destroy()
        assertEquals(3, changes.size)
        assertEquals(2, detached.size)
    }

    @Test
    fun `releasing an anchor reports stopped even if native detach throws`() {
        arCore.resume(context, null)
        val node = anchorNode(arCore.session!!)
        val changes = mutableListOf<TrackingState>()
        node.onTrackingStateChanged = { changes += it }
        val failure = IllegalStateException("Native detach failed")
        anchorDetachFailure = failure

        assertSame(failure, assertThrows(IllegalStateException::class.java) { node.releaseSessionAnchor() })

        assertEquals(listOf(TrackingState.STOPPED), changes)
        assertEquals(TrackingState.STOPPED, node.trackingState)
        assertFalse(node.isVisible)
        node.releaseSessionAnchor()
        assertEquals(listOf(TrackingState.STOPPED), changes)
        assertEquals(listOf(node.anchor), detached)
    }

    private fun reticleScope(roots: SnapshotStateList<Node> = mutableStateListOf()) =
        ARSceneScope(
            engine = engine,
            modelLoader = allocateWithoutJni(io.github.sceneview.loaders.ModelLoader::class.java),
            materialLoader = allocateWithoutJni(io.github.sceneview.loaders.MaterialLoader::class.java),
            environmentLoader = allocateWithoutJni(io.github.sceneview.loaders.EnvironmentLoader::class.java),
            _nodes = roots,
        )

    @Test
    fun `reticle avoids a tap before its node attaches then follows the moved node only`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val controller = PlacementController()
        val roots = mutableStateListOf<Node>()
        val scope = reticleScope(roots)
        val tap = nativeObject(Anchor::class.java, session)
        val near = Pose.makeTranslation(0.1f, 0f, 0f)
        val away = Pose.makeTranslation(1f, 0f, 0f)
        controller.add(tap)
        assertTrue(scope.hasAnchorNear(near, controller))
        assertFalse(scope.hasAnchorNear(away, controller))

        val node = AnchorNode(engine, tap).also { nodes += it }
        roots += node
        assertTrue(scope.hasAnchorNear(near, controller))
        node.anchor = nativeObject(Anchor::class.java, session).also { anchorPoses[it] = away }
        assertFalse(scope.hasAnchorNear(near, controller))
        assertTrue(scope.hasAnchorNear(away, controller))

        controller.add(nativeObject(Anchor::class.java, session))
        assertTrue(scope.hasAnchorNear(near, controller))
        controller.clear()
        assertFalse(scope.hasAnchorNear(near, controller))
    }

    @Test
    fun `reticle follows the refined instant anchor without an AnchorNode`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val scope = reticleScope()
        val controller = PlacementController()
        val point = sessionObject(InstantPlacementPoint::class.java, session)
        val tap = nativeObject(Anchor::class.java, session)
        val held = nativeObject(Anchor::class.java, session)
        controller.instantPlacements[tap] = InstantPlacement(tap, point, held)
        controller.add(tap)

        anchorPoses[tap] = Pose.makeTranslation(0.5f, 0f, 0f)
        assertTrue(scope.hasAnchorNear(held.pose, controller))
        assertFalse(scope.hasAnchorNear(tap.pose, controller))

        instantMethod = InstantPlacementPoint.TrackingMethod.FULL_TRACKING
        anchorPoses[tap] = Pose.makeTranslation(0.8f, 0f, 0f)
        assertTrue(scope.hasAnchorNear(tap.pose, controller))
        assertFalse(scope.hasAnchorNear(held.pose, controller))
        controller.clear()
    }

    @Test
    fun `an instant point that already has depth gets a world anchor immediately`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val point = sessionObject(InstantPlacementPoint::class.java, session)
        instantMethod = InstantPlacementPoint.TrackingMethod.FULL_TRACKING
        val world = nativeObject(Anchor::class.java, session)
        trackableAnchors[point] = nativeObject(Anchor::class.java, session)
        worldAnchors.addLast(world)

        val result = checkNotNull(AutoPlacementCandidate(point, Pose.IDENTITY, null).createAnchor(session))

        assertSame(world, result.anchor)
        assertNull(result.pendingPoint)
        result.releaseAnchor()
        assertEquals(listOf(world), detached)
    }

    @Test
    fun `panning away through instant resolution and back never loses the object`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val point = sessionObject(InstantPlacementPoint::class.java, session)
        val held = nativeObject(Anchor::class.java, session)
        val resolved = nativeObject(Anchor::class.java, session)
        val tied = nativeObject(Anchor::class.java, session)
        trackableAnchors[point] = tied
        worldAnchors.addLast(held)
        worldAnchors.addLast(resolved)
        val state = AutoPlacementState().apply { requestPlacement() }
        state.onFrame(FrameInput(0L, true, false))
        lateinit var result: AutoPlacementResult
        val effect = state.onFrame(FrameInput(600L, true, false), estimatedAvailable = true, anchorPaused = false) {
            result = checkNotNull(AutoPlacementCandidate(point, Pose.IDENTITY, null).createAnchor(session))
            PlacementAttempt.APPROXIMATE
        }
        assertEquals(FrameEffect.PLACE, effect)
        assertSame(held, result.anchor)
        val node = AutomaticAnchorNode(engine, result, state) {}.also { nodes += it }
        result.anchorNode = node

        fun tick(ms: Long) {
            node.update(session, frame(session, ms * 1_000_000L))
            result.resolveEstimate(session, state, ms) { null } // No plane in view.
            val tracking = result.anchor.trackingState
            state.onFrame(
                FrameInput(ms, true, false, tracking == TrackingState.TRACKING),
                estimatedAvailable = false, anchorPaused = tracking == TrackingState.PAUSED,
            ) { error("Resolution must not place a second object") }
            assertEquals("Frame $ms", PlacementPhase.PLACED, state.phase)
            assertSame(result.anchor, node.anchor)
        }

        // The point leaves view. A world-origin correction still moves the held pose.
        instantState = TrackingState.PAUSED
        anchorStates[tied] = TrackingState.PAUSED
        anchorPoses[held] = Pose.makeTranslation(0.2f, 0f, 0f)
        updatedAnchors = listOf(held)
        tick(700L)
        updatedAnchors = emptyList()
        tick(1_500L)
        assertEquals(0.2f, node.pose.tx(), 1e-5f)
        assertFalse(state.isSettled)
        assertTrue(detached.isEmpty())

        // One valid depth sample while facing away, then the point pauses again mid-blend.
        instantState = TrackingState.TRACKING
        anchorStates[tied] = TrackingState.TRACKING
        instantMethod = InstantPlacementPoint.TrackingMethod.FULL_TRACKING
        tick(3_000L)
        assertTrue(state.isSettled)
        assertSame(resolved, result.anchor)
        assertNotSame(tied, result.anchor)
        assertNull(result.pendingPoint)
        assertEquals(1f, result.pose.tx(), 1e-5f)
        assertEquals(listOf(held), detached)
        instantState = TrackingState.PAUSED
        anchorStates[tied] = TrackingState.PAUSED
        tick(3_010L)
        assertEquals(0.2f, node.pose.tx(), 1e-5f)
        // A second origin correction shifts both ends of the blend by 0.1 m.
        anchorPoses[resolved] = Pose.makeTranslation(1.1f, 0f, 0f)
        tick(3_160L)
        assertEquals(0.7f, node.pose.tx(), 1e-5f)
        tick(3_310L)
        assertEquals(1.1f, node.pose.tx(), 1e-5f)
        tick(4_000L)
        tick(14_500L)
        instantState = TrackingState.TRACKING
        anchorStates[tied] = TrackingState.TRACKING
        tick(15_000L)
        assertSame(resolved, result.anchor)
        assertEquals(1.1f, node.pose.tx(), 1e-5f)
        assertEquals(1, state.placementsCreated)
        assertEquals(listOf(held), detached)
    }

    @Test
    fun `an off-polygon drag before refinement probes under the moved object`() =
        dragBeforeRefinement(interrupted = false)

    @Test
    fun `resolution waits for an interrupted off-polygon drag to commit`() =
        dragBeforeRefinement(interrupted = true)

    private fun finishDrag(node: AutomaticAnchorNode, target: AutoPlacementCandidate) {
        ReflectionHelpers.setField(node, "dragging", true)
        ReflectionHelpers.setField(node, "pending", target)
        val detector = MoveGestureDetector(context, object : MoveGestureDetector.SimpleOnMoveListener {})
        val event = MotionEvent.obtain(0L, 800L, MotionEvent.ACTION_UP, 0f, 0f, 0)
        try {
            node.onMoveEnd(detector, event)
        } finally {
            event.recycle()
        }
    }

    private fun dragBeforeRefinement(interrupted: Boolean) {
        arCore.resume(context, null)
        val session = arCore.session!!
        val point = sessionObject(InstantPlacementPoint::class.java, session)
        val held = nativeObject(Anchor::class.java, session)
        val moved = nativeObject(Anchor::class.java, session)
        worldAnchors.addLast(held)
        if (!interrupted) worldAnchors.addLast(moved)
        val start = Pose.makeTranslation(0f, -0.5f, -1f)
        val result = checkNotNull(AutoPlacementCandidate(point, start, null).createAnchor(session))
        val state = AutoPlacementState().apply { requestPlacement() }
        state.onFrame(FrameInput(0L, true, false))
        state.onFrame(FrameInput(600L, true, false), estimatedAvailable = true, anchorPaused = false) {
            PlacementAttempt.APPROXIMATE
        }
        val node = AutomaticAnchorNode(engine, result, state) {}.also { nodes += it }
        result.anchorNode = node
        node.update(session, frame(session, 700_000_000L))
        assertTrue(state.beginAdjustment())
        val target = Pose.makeTranslation(0.3f, -0.5f, -1f)
        finishDrag(node, AutoPlacementCandidate(null, target, null, offPolygonFloor = true))
        if (interrupted) {
            assertTrue(node.interruptedMove)
            worldAnchors.addLast(moved)
            instantMethod = InstantPlacementPoint.TrackingMethod.FULL_TRACKING
            result.resolveEstimate(session, state, 816L) { null }
            assertSame(held, result.anchor)
            android.os.SystemClock.sleep(100L)
            node.update(session, frame(session, 900_000_000L))
            assertFalse(node.interruptedMove)
        }
        assertSame(moved, result.anchor)
        assertNull(result.pendingPoint)
        assertFalse(state.isSettled)

        // The original point gains depth at the old location. Only the new location matters.
        instantMethod = InstantPlacementPoint.TrackingMethod.FULL_TRACKING
        result.resolveEstimate(session, state, 900L) { null }
        assertFalse(state.isSettled)
        val plane = nativeObject(Plane::class.java, session)
        val resolved = nativeObject(Anchor::class.java, session)
        trackableAnchors[plane] = resolved
        result.resolveEstimate(session, state, 999L) { error("Plane probe too early") }
        result.resolveEstimate(session, state, 1_000L) { pose ->
            assertSame(target, pose)
            AutoPlacementCandidate(plane, Pose.makeTranslation(pose.tx(), -0.7f, pose.tz()), null)
        }
        assertSame(plane, result.planeOrNull)
        assertSame(resolved, node.anchor)
        assertEquals(-0.7f, result.pose.ty(), 1e-5f)
        assertTrue(state.isSettled)
        assertFalse(state.isEstimated)
        assertEquals(1, state.placementsCreated)
        assertEquals(listOf(held, moved), detached)
    }

    private fun hit(support: Trackable, pose: Pose, meters: Float = 1.8f): HitResult = object : HitResult() {
        override fun getTrackable() = support
        override fun getHitPose() = pose
        override fun getDistance() = meters
    }

    private fun floorHit(support: Trackable, height: Float, x: Float = 0f) =
        hit(support, Pose.makeTranslation(x, height, -1.5f))

    private val viewport = IntSize(640, 480)

    private fun AutoPlacementState.observeFloor(frame: Frame, vararg planes: Plane) {
        onFloor(trackedFloorY(planes.toList()), frame.camera.pose.ty())
    }

    private fun AutoPlacementState.placeOn(session: ARSession, frame: Frame, plane: Plane): AutoPlacementResult {
        observeFloor(frame, plane)
        centerHit = floorHit(plane, plane.centerPose.ty())
        trackableAnchors[plane] = nativeObject(Anchor::class.java, session)
        val candidate = checkNotNull(findAutoPlacementSurface(frame, listOf(plane), viewport.width, viewport.height))
        requestPlacement()
        val result = checkNotNull(candidate.createAnchor(session))
        assertEquals(FrameEffect.PLACE, onFrame(FrameInput(0L, true, true)) {
            result.updateSupport(this)
            true
        })
        return result
    }

    @Test
    @Config(shadows = [DragCamera::class])
    fun `a flick in AutoPlacementScene stops at the table edge even with an offset grip`() =
        flickAcrossTable(automatic = true)

    @Test
    @Config(shadows = [DragCamera::class])
    fun `a flick never offers the floor behind the table to the app's onMove`() =
        flickAcrossTable(automatic = false)

    private fun flickAcrossTable(automatic: Boolean) = with(Flick(automatic)) {
        val table = nativeObject(Plane::class.java, session)
        planeCenters[table] = Pose.makeTranslation(0f, -0.25f, -1.5f)
        Shadow.extract<NativePlane>(table).rightEdge = 0.08f
        val landed = nativeObject(Anchor::class.java, session)
        trackableAnchors[table] = landed
        val moves = mutableListOf<Position>()
        node.onMove = { _, _, target -> moves.add(target) }

        // With the offset grip the pointer is still over the table when the base reaches the edge.
        release(gripMm = if (automatic) 20f else 0f) { x ->
            listOf(floorHit(table, -0.25f, x), floorHit(floor, -1f, x))
        }
        assertEquals("The finger moved it onto the table", -0.25f, node.pose.ty(), 1e-5f)
        moves.clear()
        step()
        val beforeEdge = node.pose.tx()
        assertTrue("It slides on the table", beforeEdge in 0.07f..0.075f)
        step()
        assertStoppedOn(landed)
        assertTrue(node.pose.tx() in beforeEdge..0.08f)
        assertEquals(-0.25f, node.pose.ty(), 1e-5f)
        assertTrue(moves.all { it.y == -0.25f && it.x <= 0.08f })
        assertEquals(node.pose.tx(), moves.last().x, 1e-5f)
    }

    @Test
    @Config(shadows = [DragCamera::class])
    fun `the app can veto a step on the same surface`() = with(Flick()) {
        release { x -> listOf(floorHit(floor, -1f, x)) }
        var offered = 0f
        node.onMove = { _, _, target ->
            offered = target.x
            false
        }
        step()
        assertTrue(offered > 0.07f)
        assertStoppedAt(0.048f, floorAnchor)
    }

    @Test
    @Config(shadows = [DragCamera::class])
    fun `a flick stops when the app's moveHitTest misses`() = with(Flick()) {
        release { x -> listOf(floorHit(floor, -1f, x)) }
        node.moveHitTest = { _, _ -> null }
        step()
        assertStoppedAt(0.048f, floorAnchor)
    }

    @Test
    @Config(shadows = [DragCamera::class])
    fun `a flick crosses the edge of a floor patch`() = with(Flick()) {
        Shadow.extract<NativePlane>(floor).rightEdge = 0.06f
        release { x -> listOf(floorHit(floor, -1f, x)) }
        assertFloorSlide(worldAnchor)
    }

    @Test
    @Config(shadows = [DragCamera::class])
    fun `a flick released past the floor polygon keeps sliding`() = with(Flick()) {
        Shadow.extract<NativePlane>(floor).rightEdge = 0.03f
        release { x -> listOf(floorHit(floor, -1f, x)) }
        assertFalse(floor.isPoseInPolygon(node.pose))
        assertFloorSlide(worldAnchor)
    }

    @Test
    @Config(shadows = [DragCamera::class])
    fun `an automatic floor slide keeps the permission to leave the polygon`() = with(Flick(automatic = true)) {
        state.allowsOffPolygonFloorDrag = true
        Shadow.extract<NativePlane>(floor).rightEdge = 0.03f
        release { x -> if (x <= 0.03f) listOf(floorHit(floor, -1f, x)) else emptyList() }
        assertFloorSlide(floorAnchor)
    }

    @Test
    @Config(shadows = [DragCamera::class])
    fun `automatic placement respects the floor polygon by default`() = with(Flick(automatic = true)) {
        Shadow.extract<NativePlane>(floor).rightEdge = 0.06f
        release { x -> listOf(floorHit(floor, -1f, x)) }
        step()
        assertStoppedOn(floorAnchor)
        assertTrue(node.pose.tx() <= 0.06f)
    }

    @Test
    @Config(shadows = [DragCamera::class])
    fun `depth alone stops a flick before it goes under a bed`() = flickTowardBed(automatic = false)

    @Test
    @Config(shadows = [DragCamera::class])
    fun `depth stops an automatic slide at a bed even without a floor hit`() = flickTowardBed(automatic = true)

    private fun flickTowardBed(automatic: Boolean) = with(Flick(automatic)) {
        val bed = sessionObject(DepthPoint::class.java, session)
        state.allowsOffPolygonFloorDrag = true
        release { x ->
            val ground = floorHit(floor, -1f, x)
            if (x < 0.08f) {
                listOf(ground)
            } else {
                val mattress = hit(bed, Pose.makeTranslation(x, -0.45f, -0.8f), 0.92f)
                if (automatic) listOf(mattress) else listOf(mattress, ground)
            }
        }
        step()
        val beforeBed = node.pose.tx()
        assertTrue(beforeBed in 0.07f..0.075f)
        step()
        assertStoppedAt(beforeBed, floorAnchor)
        assertEquals(-1f, node.pose.ty(), 1e-5f)
    }

    @Test
    @Config(shadows = [DragCamera::class])
    fun `a depth release accepts the floor but small steps cannot add up to another level`() = with(Flick()) {
        val depth = sessionObject(DepthPoint::class.java, session)
        val higher = nativeObject(Plane::class.java, session)
        Shadow.extract<NativePlane>(floor).rightEdge = 0.25f
        release { x ->
            when {
                x < 0.05f -> listOf(floorHit(depth, -1f, x))
                x < 0.08f -> listOf(floorHit(floor, -0.91f, x))
                else -> listOf(floorHit(higher, -0.82f, x))
            }
        }
        assertSame(depth, node.lastMoveTrackable)
        step()
        assertSame(floor, node.lastMoveTrackable)
        val beforeRise = node.pose.tx()
        assertTrue(beforeRise > 0.07f)
        step()
        assertStoppedAt(beforeRise, floorAnchor)
    }

    @Test
    @Config(shadows = [DragCamera::class])
    fun `a wall flick passes its patch but stops at a corner at the same height`() =
        flickAlongWall(corner = true)

    @Test
    @Config(shadows = [DragCamera::class])
    fun `a wall flick cannot jump to a parallel wall behind it`() =
        flickAlongWall(corner = false)

    private fun flickAlongWall(corner: Boolean) = with(Flick()) {
        val half = sqrt(0.5f)
        fun wallPose(x: Float, other: Boolean) = Pose(
            floatArrayOf(x, 0f, if (other && !corner) -2f else -1.5f),
            if (other && corner) floatArrayOf(0f, 0f, -half, half) else floatArrayOf(half, 0f, 0f, half),
        )
        fun wall(other: Boolean) = nativeObject(Plane::class.java, session).also {
            planeCenters[it] = wallPose(0f, other)
            Shadow.extract<NativePlane>(it).kind = Plane.Type.VERTICAL
        }
        val front = wall(false)
        val next = wall(true)
        Shadow.extract<NativePlane>(front).rightEdge = 0.06f
        release(facingWall = true) { x ->
            val other = x >= 0.08f
            listOf(hit(if (other) next else front, wallPose(x, other)))
        }
        step()
        val pastPatch = node.pose.tx()
        assertTrue(pastPatch > 0.07f)
        assertSame(front, node.lastMoveTrackable)
        step()
        assertStoppedAt(pastPatch, worldAnchor)
    }

    /** Real gesture delivery and inertia. At 60 Hz the base moves from 48 to 72 to 96 mm. */
    private inner class Flick(automatic: Boolean = false) {
        init {
            arCore.resume(context, null)
        }

        val session = arCore.session!!
        private val arFrame = frame(session, 0L)
        val floor = nativeObject(Plane::class.java, session)
        val state = AutoPlacementState()
        val floorAnchor = nativeObject(Anchor::class.java, session)
        val worldAnchor = nativeObject(Anchor::class.java, session)
        val node: AnchorNode
        private val view = View.wrap(1L).apply {
            viewport = Viewport(0, 0, 2000, 2000)
            camera = com.google.android.filament.Camera.wrap(1L)
        }
        private var ends = 0
        private val detector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onMoveEnd(detector: MoveGestureDetector, e: MotionEvent, node: Node?) { ends++ }
        }).apply { moveCoastSpace = ARMoveCoastSpace(view) }

        init {
            reportedPlanes[session] = listOf(floor)
            val result = state.placeOn(session, arFrame, floor)
            state.onCamera(Position())
            trackableAnchors[floor] = floorAnchor
            worldAnchors.add(worldAnchor)
            node = if (automatic) AutomaticAnchorNode(engine, result, state) {}
            else AnchorNode(engine, result.anchor).apply { isEditable = true }
            nodes += node
            node.update(session, arFrame)
            node.collisionSystem = CollisionSystem(view)
        }

        fun release(gripMm: Float = 0f, facingWall: Boolean = false, hits: (Float) -> List<HitResult>) {
            if (facingWall) Shadow.extract<DragCamera>(checkNotNull(view.camera)).facingWall = true
            Shadow.extract<NativeFrame>(arFrame).dragHits = { pixel -> hits((pixel - 1000f) / 1000f) }
            fun send(ms: Long, action: Int, x: Float) {
                val event = MotionEvent.obtain(1000L, 1000L + ms, action, 1000f + x - gripMm, 1000f, 0)
                detector.onTouchEvent(event, io.github.sceneview.collision.HitResult(node))
                event.recycle()
            }
            send(0, MotionEvent.ACTION_DOWN, -40f)
            send(16, MotionEvent.ACTION_MOVE, 0f)
            send(32, MotionEvent.ACTION_MOVE, 24f)
            send(48, MotionEvent.ACTION_MOVE, 48f)
            send(49, MotionEvent.ACTION_UP, 48f)
            assertTrue(detector.isCoasting)
            assertEquals(0.048f, node.pose.tx(), 1e-5f)
        }

        fun step() = detector.advanceInertia(1f / 60f)

        fun assertFloorSlide(anchor: Anchor) {
            step()
            assertTrue(node.pose.tx() > 0.07f)
            assertTrue(detector.isCoasting)
            detector.advanceInertia(2f)
            assertTrue(node.pose.tx() > 0.5f)
            assertEquals(-1f, node.pose.ty(), 1e-5f)
            assertStoppedOn(anchor)
        }

        fun assertStoppedAt(x: Float, anchor: Anchor) {
            assertEquals(x, node.pose.tx(), 1e-5f)
            assertStoppedOn(anchor)
        }

        fun assertStoppedOn(anchor: Anchor) {
            assertFalse(detector.isCoasting)
            assertEquals(1, ends)
            assertSame(anchor, node.anchor)
        }
    }

    @Test
    fun `a model that leaves with its anchor node during a drag makes no new anchor`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val node = anchorNode(session).apply { isEditable = true }
        node.update(session, frame(session, 0L))
        val model = Node(engine).apply {
            isEditable = true
            isPositionEditable = false
            parent = node
        }
        val unused = nativeObject(Anchor::class.java, session)
        worldAnchors.addLast(unused)
        val detector = MoveGestureDetector(context, object : MoveGestureDetector.SimpleOnMoveListener {})
        val event = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_MOVE, 0f, 0f, 0)

        assertTrue(model.onMoveBegin(detector, event))
        node.destroy()
        model.onMoveEnd(detector, event)
        event.recycle()

        assertSame("still to be made", unused, worldAnchors.singleOrNull())
    }

    @Test
    @Config(shadows = [DragCamera::class])
    fun `an object whose model is replaced during a gesture or its glide is placed again`() {
        // Where the fingers are, every 16 ms, in pixels around the object.
        val drag = List(6) { listOf(20f * it - 40f to 0f) }
        val pinch = List(8) { listOf(100f + 30f * it to 0f, -100f - 30f * it to 0f) }
        val twist = List(8) {
            val angle = 0.15f * it
            listOf(200f * cos(angle) to 200f * sin(angle), -200f * cos(angle) to -200f * sin(angle))
        }
        arCore.resume(context, null)
        val stuck = mutableListOf<String>()
        for ((name, path) in listOf("drag" to drag, "pinch" to pinch, "twist" to twist)) {
            if (!isPlacedAfter(path, replacedInGlide = false)) stuck += "$name, under the fingers"
            if (!isPlacedAfter(path, replacedInGlide = true)) stuck += "$name, in its glide"
        }
        assertEquals("still being adjusted", emptyList<String>(), stuck)
    }

    /** The real pivot of [AutoPlacementNode] on its anchor; another model takes the place of the one touched. */
    private fun isPlacedAfter(path: List<List<Pair<Float, Float>>>, replacedInGlide: Boolean): Boolean {
        val session = arCore.session!!
        val arFrame = frame(session, 0L)
        val floor = nativeObject(Plane::class.java, session)
        reportedPlanes[session] = listOf(floor)
        val state = AutoPlacementState()
        val placed = state.placeOn(session, arFrame, floor)
        trackableAnchors[floor] = nativeObject(Anchor::class.java, session)
        Shadow.extract<NativeFrame>(arFrame).dragHits = { x -> listOf(floorHit(floor, -1f, (x - 1000f) / 1000f)) }
        val view = View.wrap(1L).apply {
            viewport = Viewport(0, 0, 2000, 2000)
            camera = com.google.android.filament.Camera.wrap(1L)
        }
        val scope = ARSceneScope(
            engine = engine,
            modelLoader = allocateWithoutJni(io.github.sceneview.loaders.ModelLoader::class.java),
            materialLoader = allocateWithoutJni(MaterialLoader::class.java),
            environmentLoader = allocateWithoutJni(io.github.sceneview.loaders.EnvironmentLoader::class.java),
            _nodes = mutableStateListOf(),
        )
        var isPlaced = false
        var model by mutableStateOf(0)
        lateinit var shown: Node
        val gestures = GestureDetector(context, null)
        val dispatch = arTouchDispatcher(gestures, { listOf(io.github.sceneview.collision.HitResult(shown)) }, { _, _ -> false })
        var now = 1_000L
        fun send(action: Int, fingers: List<Pair<Float, Float>>) {
            val event = MotionEvent.obtain(
                1_000L, now, action, fingers.size,
                Array(fingers.size) { MotionEvent.PointerProperties().apply { id = it } },
                Array(fingers.size) {
                    MotionEvent.PointerCoords().apply {
                        x = 1000f + fingers[it].first
                        y = 1000f + fingers[it].second
                        pressure = 1f
                    }
                },
                0, 0, 1f, 1f, 0, 0, 0, 0,
            )
            dispatch(event)
            event.recycle()
        }

        withComposition({
            scope.AutoPlacementNode(placed, state) {
                key(model) {
                    Node(apply = {
                        isEditable = true
                        isPositionEditable = false
                        isRotationEditable = false
                        isScaleEditable = false
                        shown = this
                    })
                }
            }
        }) { rule ->
            val root = checkNotNull(placed.anchorNode)
            root.update(session, arFrame)
            root.collisionSystem = CollisionSystem(view)
            fun replaceModel() {
                val previous = shown
                model++
                rule.waitForIdle()
                assertTrue(previous.isDestroyed)
                assertNotSame(previous, shown)
            }
            val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
            send(MotionEvent.ACTION_DOWN, path[0].take(1))
            if (path[0].size > 1) send(MotionEvent.ACTION_POINTER_DOWN or second, path[0])
            for (fingers in path.drop(1)) {
                now += 16L
                send(MotionEvent.ACTION_MOVE, fingers)
            }
            assertEquals(PlacementPhase.ADJUSTING, state.phase)
            if (!replacedInGlide) replaceModel()
            now += 1L
            if (path[0].size > 1) send(MotionEvent.ACTION_POINTER_UP or second, path.last())
            send(MotionEvent.ACTION_UP, path.last().take(1))
            if (replacedInGlide) {
                assertTrue(gestures.isCoasting)
                replaceModel()
            }
            repeat(300) { gestures.advanceInertia(1f / 60f) }
            assertFalse(gestures.isCoasting)
            // On its anchor again, too: a drag holds the object away from it.
            isPlaced = state.phase == PlacementPhase.PLACED && root.updateAnchorPose
        }
        return isPlaced
    }

    private fun withComposition(content: @Composable () -> Unit, block: (ComposeContentTestRule) -> Unit) {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(
            ComponentName(app.packageName, ComponentActivity::class.java.name)
        )
        val rule = createComposeRule()
        val body = object : Statement() {
            override fun evaluate() {
                rule.setContent(content)
                rule.waitForIdle()
                block(rule)
            }
        }
        rule.apply(body, Description.createTestDescription(javaClass, "composition")).evaluate()
    }

    /** One millimeter per pixel, looking down at the floor or straight at the wall. */
    @Implements(com.google.android.filament.Camera::class)
    class DragCamera {
        var facingWall = false
        @Implementation fun getScaling(out: DoubleArray) = out.apply { fill(1.0) }
        @Implementation fun getCullingProjectionMatrix(out: DoubleArray) =
            out.apply { for (i in 0..15 step 5) this[i] = 1.0 }
        @Implementation fun getViewMatrix(out: DoubleArray) = out.apply {
            this[0] = 1.0
            this[15] = 1.0
            if (facingWall) {
                this[5] = 1.0
                this[10] = -1.0
                this[14] = -1.5
            } else {
                this[6] = -1.0
                this[9] = 1.0
                this[13] = 1.5
            }
        }
    }

    @Test
    fun `recenter accepts the central floor hit even with instant placement disabled`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val floor = nativeObject(Plane::class.java, session)
        centerHit = floorHit(floor, -1f)
        val frame = frame(session, 0L)
        val state = AutoPlacementState().apply { observeFloor(frame, floor) }
        val target = checkNotNull(floorCandidate(frame, state, viewport, InstantPlacementMode.DISABLED))
        assertSame(floor, target.planeOrNull)
        assertEquals(0f, target.pose.tx(), 1e-5f)
        assertEquals(-1.5f, target.pose.tz(), 1e-5f)
    }

    @Test
    fun `recenter cannot confirm a tabletop from its own placement height`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val frame = frame(session, 0L)
        val table = nativeObject(Plane::class.java, session)
        planeCenters[table] = Pose.makeTranslation(0f, -0.3f, -1.5f)
        val state = AutoPlacementState()
        val previous = state.placeOn(session, frame, table)
        assertNull(state.confirmedFloorHeight)
        assertNull(floorCandidate(frame, state, viewport, InstantPlacementMode.DISABLED, previous))
    }

    @Test
    fun `same-floor moveBy preserves seated recenter even with a lower tracked plane`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val frame = frame(session, 0L)
        val floor = nativeObject(Plane::class.java, session)
        val state = AutoPlacementState()
        val previous = state.placeOn(session, frame, floor)
        val node = AutomaticAnchorNode(engine, previous, state) {}.also { nodes += it }
        previous.anchorNode = node
        node.update(session, frame)
        val moved = nativeObject(Anchor::class.java, session)
        trackableAnchors[floor] = moved
        assertTrue(node.moveBy(0.1f, 0f))
        assertSame(moved, previous.anchor)
        assertEquals(-1f, state.confirmedFloorHeight)

        // Camera motion and later anchor corrections must not redefine the floor.
        cameraPose = Pose.makeTranslation(0f, -0.25f, 0f)
        anchorPoses[moved] = Pose.makeTranslation(0.1f, -1.04f, -1.5f)
        val lower = nativeObject(Plane::class.java, session)
        planeCenters[lower] = Pose.makeTranslation(0f, -1.15f, -1.5f)
        state.observeFloor(frame, lower, floor)
        assertNull(state.trackedFloorHeight)
        centerHit = floorHit(floor, -0.99f)
        val target = checkNotNull(floorCandidate(frame, state, viewport, InstantPlacementMode.DISABLED, previous))
        assertSame(floor, target.planeOrNull)
        trackableAnchors[floor] = nativeObject(Anchor::class.java, session)
        previous.relocateTo(checkNotNull(target.createAnchor(session)), state)
        assertEquals(-1f, state.confirmedFloorHeight)
        assertFalse(previous.unresolved)
    }

    @Test
    fun `a seated drag keeps the original floor across patches and clears it on a table`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val frame = frame(session, 0L)
        val floor = nativeObject(Plane::class.java, session)
        val state = AutoPlacementState()
        val result = state.placeOn(session, frame, floor)
        val node = AutomaticAnchorNode(engine, result, state) {}.also { nodes += it }
        result.anchorNode = node
        node.update(session, frame)
        cameraPose = Pose.makeTranslation(0f, -0.25f, 0f)
        fun dragTo(height: Float) {
            val plane = nativeObject(Plane::class.java, session)
            val target = Pose.makeTranslation(0.3f, height, -1f)
            planeCenters[plane] = target
            trackableAnchors[plane] = nativeObject(Anchor::class.java, session)
            state.observeFloor(frame, floor, plane)
            assertTrue(state.beginAdjustment())
            finishDrag(node, AutoPlacementCandidate(plane, target))
            assertSame(plane, result.planeOrNull)
        }
        dragTo(-0.985f)
        assertEquals(-1f, state.confirmedFloorHeight)
        dragTo(-0.4f)
        assertNull(state.confirmedFloorHeight)
        assertNull(floorCandidate(frame, state, viewport, InstantPlacementMode.DISABLED, result))
    }

    @Test
    fun `a paused floor uses a world anchor even when instant placement sees furniture`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val frame = frame(session, 0L)
        val floor = nativeObject(Plane::class.java, session)
        val state = AutoPlacementState()
        val previous = state.placeOn(session, frame, floor)
        pausedPlane = floor
        val table = nativeObject(Plane::class.java, session)
        planeCenters[table] = Pose.makeTranslation(0f, -0.3f, -1.5f)
        state.observeFloor(frame, floor, table)
        assertNull(state.trackedFloorHeight)
        centerHit = floorHit(table, -0.3f)
        instantMethod = InstantPlacementPoint.TrackingMethod.FULL_TRACKING
        instantHit = floorHit(sessionObject(InstantPlacementPoint::class.java, session), -0.3f)
        assertNull(floorCandidate(frame, state, viewport, InstantPlacementMode.DISABLED, previous))
        val target = checkNotNull(floorCandidate(frame, state, viewport, InstantPlacementMode.LOCAL_Y_UP, previous))
        assertEquals(0, instantProbes)
        val world = nativeObject(Anchor::class.java, session)
        worldAnchors.addLast(world)
        previous.relocateTo(checkNotNull(target.createAnchor(session)), state)
        assertSame(world, previous.anchor)
        assertNull(previous.trackable)
        assertEquals(0f, world.pose.tx(), 1e-5f)
        assertEquals(-1f, world.pose.ty(), 1e-5f)
        assertEquals(-1f, state.confirmedFloorHeight)
        probeHits = listOf(floorHit(table, -0.3f))
        assertNull(previous.planeUnderEstimate(frame, viewport, world.pose, state.confirmedFloorHeight))
    }

    @Test
    fun `recenter checks the hit against the original height in either plane order`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val frame = frame(session, 0L)
        val state = AutoPlacementState()
        val previous = state.placeOn(session, frame, nativeObject(Plane::class.java, session))
        val low = nativeObject(Plane::class.java, session)
        val high = nativeObject(Plane::class.java, session)
        planeCenters[low] = Pose.makeTranslation(0f, -1.015f, -1.5f)
        planeCenters[high] = Pose.makeTranslation(0f, -0.985f, -1.5f)
        centerHit = floorHit(high, -0.985f)
        for (order in listOf(listOf(low, high), listOf(high, low))) {
            state.observeFloor(frame, *order.toTypedArray())
            val target = floorCandidate(frame, state, viewport, InstantPlacementMode.DISABLED, previous)
            assertSame(high, target?.planeOrNull)
        }
        // A hit near the high patch can still be outside the confirmed band.
        centerHit = floorHit(high, -0.97f)
        assertNull(floorCandidate(frame, state, viewport, InstantPlacementMode.DISABLED, previous))
    }

    @Test
    fun `recenter rejects a central hit above the tracked floor`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val floor = nativeObject(Plane::class.java, session)
        val table = nativeObject(Plane::class.java, session)
        planeCenters[table] = Pose.makeTranslation(0f, -0.3f, -1.5f)
        centerHit = floorHit(table, -0.3f)
        val frame = frame(session, 0L)
        val state = AutoPlacementState().apply { observeFloor(frame, table, floor) }
        assertNull(floorCandidate(frame, state, viewport, InstantPlacementMode.DISABLED))
        val target = checkNotNull(floorCandidate(frame, state, viewport, InstantPlacementMode.LOCAL_Y_UP))
        assertNull(target.planeOrNull)
        assertEquals(-1f, target.pose.ty(), 1e-5f)
    }

    @Test
    fun `recenter misses the central ray and uses floor height without jumping to the plane centre`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val frame = frame(session, 0L)
        val floor = nativeObject(Plane::class.java, session)
        val state = AutoPlacementState().apply { observeFloor(frame, floor) }
        val target = checkNotNull(floorCandidate(frame, state, viewport, InstantPlacementMode.LOCAL_Y_UP))
        assertNull(target.planeOrNull)
        assertEquals(0f, target.pose.tx(), 1e-5f)
        assertEquals(-1f, target.pose.ty(), 1e-5f)
        assertNull(floorCandidate(frame, state, viewport, InstantPlacementMode.DISABLED))

        worldAnchors.addLast(nativeObject(Anchor::class.java, session))
        val result = AutoPlacementResult(nativeObject(Anchor::class.java, session), floor, Pose.IDENTITY)
        result.relocateTo(checkNotNull(target.createAnchor(session)), state)
        assertTrue(result.unresolved)
        assertNull(state.confirmedFloorHeight)
        assertNull(result.pendingPoint)

        // A table covers the object's pixel. Only the floor behind it can resolve this move.
        val table = nativeObject(Plane::class.java, session)
        planeCenters[table] = Pose.makeTranslation(0f, -0.3f, -1f)
        trackableAnchors[table] = nativeObject(Anchor::class.java, session)
        probeHits = listOf(floorHit(table, -0.3f))
        fun probe(now: Long) = result.resolveEstimate(session, state, now) {
            result.planeUnderEstimate(frame, viewport, it, state.confirmedFloorHeight)
        }
        for (now in 0L..4_950L step 150L) probe(now)
        assertFalse(state.isSettled)
        // The polygon reaches the object on the last frame, inside the usual probe interval.
        trackableAnchors[floor] = nativeObject(Anchor::class.java, session)
        probeHits = probeHits + floorHit(floor, -1f)
        probe(5_000L)
        assertSame(floor, result.planeOrNull)
        assertEquals(-1f, state.confirmedFloorHeight)
        assertTrue(state.isSettled)
        assertFalse(state.isEstimated)
    }

    @Test
    fun `a point gaining depth at the deadline wins over the guessed height`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val point = sessionObject(InstantPlacementPoint::class.java, session)
        val resolved = nativeObject(Anchor::class.java, session)
        worldAnchors.addLast(nativeObject(Anchor::class.java, session))
        worldAnchors.addLast(resolved)
        val result = checkNotNull(AutoPlacementCandidate(point, Pose.IDENTITY, null).createAnchor(session))
        val state = AutoPlacementState().apply { onPlacementAnchor(PlacementSource.ESTIMATED, settled = false) }
        for (now in 0L until 5_000L step 100L) result.resolveEstimate(session, state, now) { null }
        instantMethod = InstantPlacementPoint.TrackingMethod.FULL_TRACKING
        result.resolveEstimate(session, state, 5_000L) { error("The point has depth") }
        assertSame(resolved, result.anchor)
        assertTrue(state.isEstimated)
        assertTrue(state.isSettled)
        assertNull(result.planeOrNull)
    }

    @Test
    fun `a plane can still resolve the estimate when the final point anchor fails during backoff`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val point = sessionObject(InstantPlacementPoint::class.java, session)
        val held = nativeObject(Anchor::class.java, session)
        worldAnchors.addLast(held)
        val result = checkNotNull(AutoPlacementCandidate(point, Pose.IDENTITY, null).createAnchor(session))
        val state = AutoPlacementState().apply { onPlacementAnchor(PlacementSource.ESTIMATED, settled = false) }
        for (now in 0L..4_900L step 100L) result.resolveEstimate(session, state, now) { null }
        instantMethod = InstantPlacementPoint.TrackingMethod.FULL_TRACKING
        val refused = List(2) { nativeObject(Anchor::class.java, session) }
        refused.forEach {
            anchorStates[it] = TrackingState.PAUSED
            worldAnchors.addLast(it)
        }
        result.resolveEstimate(session, state, 4_950L) { error("Still retrying the point") }
        assertSame(held, result.anchor)
        val floor = nativeObject(Plane::class.java, session)
        trackableAnchors[floor] = nativeObject(Anchor::class.java, session)
        result.resolveEstimate(session, state, 5_000L) { AutoPlacementCandidate(floor, it) }
        assertSame(floor, result.planeOrNull)
        assertEquals(refused + held, detached)
        assertTrue(state.isSettled)
        assertFalse(state.isEstimated)
    }

    @Test
    fun `only eligible frames count toward five seconds including across a gap in delivery`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val point = sessionObject(InstantPlacementPoint::class.java, session)
        val held = nativeObject(Anchor::class.java, session)
        worldAnchors.addLast(held)
        val result = checkNotNull(AutoPlacementCandidate(point, Pose.IDENTITY, null).createAnchor(session))
        val state = AutoPlacementState().apply {
            estimatedFallbackMillis = 0L
            requestPlacement()
            onFrame(FrameInput(0L, true, false), estimatedAvailable = true, anchorPaused = false) {
                PlacementAttempt.APPROXIMATE
            }
        }
        var probes = 0
        fun tick(now: Long) {
            result.resolveEstimate(session, state, now) { probes++; null }
            assertFalse(state.isSettled)
        }
        for (now in 0L..2_000L step 10L) tick(now)
        assertEquals(21, probes)
        tick(12_000L) // No frames for ten seconds, even without a pause notification.
        assertTrue(state.beginAdjustment())
        result.resolveEstimate(session, state, 12_050L) { error("Adjusting") }
        state.endAdjustment()
        tick(12_100L)
        anchorStates[held] = TrackingState.PAUSED
        result.resolveEstimate(session, state, 12_150L) { error("Anchor paused") }
        anchorStates[held] = TrackingState.TRACKING
        tick(12_200L)
        result.pauseRefinement() // Camera tracking lost or session backgrounded.
        for (now in 12_300L until 15_300L step 10L) tick(now)
        val beforeDeadline = probes
        result.resolveEstimate(session, state, 15_300L) { probes++; null }
        assertEquals(beforeDeadline + 1, probes)
        assertTrue(state.isEstimated)
        assertTrue(state.isSettled)
        assertNull(result.pendingPoint)
        instantMethod = InstantPlacementPoint.TrackingMethod.FULL_TRACKING
        result.resolveEstimate(session, state, 15_400L) { error("Already settled") }
        assertSame(held, result.anchor)
        assertTrue(detached.isEmpty())
        result.releaseAnchor()
        assertEquals(listOf(held), detached)
    }

    @Test
    fun `a plane under the held pose can resolve a paused point without a model node`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val point = sessionObject(InstantPlacementPoint::class.java, session)
        val held = nativeObject(Anchor::class.java, session)
        worldAnchors.addLast(held)
        val result = checkNotNull(AutoPlacementCandidate(point, Pose.IDENTITY, null).createAnchor(session))
        val state = AutoPlacementState()
        val plane = nativeObject(Plane::class.java, session)
        val resolved = nativeObject(Anchor::class.java, session)
        trackableAnchors[plane] = resolved
        instantState = TrackingState.PAUSED
        val target = AutoPlacementCandidate(plane, Pose.makeTranslation(0f, -0.1f, 0f), null)

        // A refused anchor must not settle or detach the estimate.
        anchorStates[resolved] = TrackingState.PAUSED
        result.resolveEstimate(session, state, 0L) { target }
        assertSame(held, result.anchor)
        assertSame(point, result.pendingPoint)
        assertFalse(state.isSettled)
        assertEquals(listOf(resolved), detached)

        val retry = nativeObject(Anchor::class.java, session)
        trackableAnchors[plane] = retry
        result.resolveEstimate(session, state, 99L) { target }
        assertSame(held, result.anchor)
        result.resolveEstimate(session, state, 100L) { target }
        result.resolveEstimate(session, state, 116L) { error("A plane already owns this placement") }
        assertSame(plane, result.planeOrNull)
        assertSame(retry, result.anchor)
        assertTrue(state.isSettled)
        assertFalse(state.isEstimated)
        result.releaseAnchor()
        assertEquals(listOf(resolved, held, retry), detached)
    }

    @Test
    fun `an object drawn with the app's own AnchorNode stays under the finger that drags it`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val plane = nativeObject(Plane::class.java, session)
        val state = AutoPlacementState()
        val result = state.placeOn(session, frame(session, 0L), plane)
        val placed = result.anchor
        val node = AnchorNode(engine, placed).apply { isEditable = true }.also { nodes += it }
        assertFalse(result.replaceLostAnchor(session, state, 0L))
        assertFalse(result.replaceLostAnchor(session, state, 5_000L))
        trackableAnchors[plane] = nativeObject(Anchor::class.java, session)

        gesture { detector, event -> assertTrue(node.onMoveBegin(detector, event)) }
        assertEquals("The drag detaches the anchor it shares with the placement", listOf(placed), detached)
        anchorStates[placed] = TrackingState.STOPPED

        // A new `result.anchor` recomposes the content around a new node: the finger loses its own.
        for (now in 5_016L..20_000L step 1_000L) {
            assertFalse(result.replaceLostAnchor(session, state, now))
            assertSame("At $now ms", placed, result.anchor)
        }
    }

    private fun gesture(action: (MoveGestureDetector, MotionEvent) -> Unit) {
        val event = MotionEvent.obtain(0L, 5_010L, MotionEvent.ACTION_MOVE, 0f, 0f, 0)
        try {
            action(MoveGestureDetector(context, object : MoveGestureDetector.SimpleOnMoveListener {}), event)
        } finally {
            event.recycle()
        }
    }

    @Test
    fun `the scene follows the app's own AnchorNode to the anchor a drag gives it`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val floor = nativeObject(Plane::class.java, session)
        val table = nativeObject(Plane::class.java, session)
        planeCenters[table] = Pose.makeTranslation(0f, -0.3f, -1.5f)
        reportedPlanes[session] = listOf(floor, table)
        val state = AutoPlacementState()
        val result = state.placeOn(session, frame(session, 0L), floor)
        val placed = result.anchor
        val own = OwnNodePlacement(result, state)
        val node = AnchorNode(engine, placed).apply { isEditable = true }.also { nodes += it }
        node.ownNodePlacement = own
        fun tick(ms: Long): PlacementPhase {
            node.update(session, frame(session, ms * 1_000_000L))
            assertFalse(result.replaceLostAnchor(session, state, ms))
            state.onFrame(FrameInput(ms, true, false, result.anchorTrackingState == TrackingState.TRACKING))
            return state.phase
        }
        assertEquals(PlacementPhase.PLACED, tick(100L))

        val dragged = nativeObject(Anchor::class.java, session)
        trackableAnchors[table] = dragged
        gesture { detector, event ->
            node.onMoveBegin(detector, event)
            anchorStates[placed] = TrackingState.STOPPED
            for (ms in 200L..15_200L step 1_000L) assertEquals("At $ms ms", PlacementPhase.ADJUSTING, tick(ms))
            probeHits = listOf(floorHit(table, -0.3f))
            assertTrue(node.onMove(detector, event))
            node.onMoveEnd(detector, event)
        }
        for (ms in 16_000L..30_000L step 1_000L) assertEquals("At $ms ms", PlacementPhase.PLACED, tick(ms))
        assertSame(dragged, node.anchor)
        assertSame(table, result.planeOrNull)
        assertEquals(-0.3f, result.pose.ty(), 1e-5f)
        assertSame("Nothing is built again under key(result.anchor)", placed, result.anchor)

        // ARCore loses that anchor: this time, the object is lost.
        anchorStates[dragged] = TrackingState.STOPPED
        assertEquals(PlacementPhase.RECOVERING, tick(31_000L))
        anchorStates.remove(dragged)
        assertEquals(PlacementPhase.PLACED, tick(32_000L))

        // The app draws another product: its node finds the object where the drag left it.
        node.destroy()
        assertSame(dragged, result.anchor)
        assertEquals(listOf(placed), detached.distinct())
        assertEquals(TrackingState.TRACKING, result.anchorTrackingState)
        result.releaseAnchor()
        assertEquals(listOf(placed, dragged), detached.distinct())
    }

    @Test
    fun `recenter takes the object back from the app's own AnchorNode`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val floor = nativeObject(Plane::class.java, session)
        val state = AutoPlacementState()
        val result = state.placeOn(session, frame(session, 0L), floor)
        val node = AnchorNode(engine, result.anchor).apply { isEditable = true }.also { nodes += it }
        node.ownNodePlacement = OwnNodePlacement(result, state)
        node.update(session, frame(session, 100_000_000L))
        val dragged = nativeObject(Anchor::class.java, session)
        worldAnchors.addLast(dragged)
        gesture { detector, event ->
            node.onMoveBegin(detector, event)
            node.onMoveEnd(detector, event)
        }
        assertSame(dragged, node.anchor)
        assertSame("A drag that went nowhere keeps the plane", floor, result.planeOrNull)
        assertEquals(PlacementPhase.PLACED, state.phase)

        val recentered = nativeObject(Anchor::class.java, session)
        trackableAnchors[floor] = recentered
        result.relocateTo(checkNotNull(AutoPlacementCandidate(floor, Pose.IDENTITY).createAnchor(session)), state)
        assertSame(recentered, result.anchor)
        assertSame(recentered, result.objectAnchor)
        // The content moves to a node on the new anchor, and the old node leaves with its own.
        node.destroy()
        assertSame(recentered, result.anchor)
        assertTrue(dragged in detached)
        assertFalse(recentered in detached)
    }

    @Test
    fun `an anchor ARCore drops is replaced, whichever node draws the object`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val plane = nativeObject(Plane::class.java, session)
        val state = AutoPlacementState()
        val result = state.placeOn(session, frame(session, 0L), plane)
        val placed = result.anchor
        fun next() = nativeObject(Anchor::class.java, session).also { trackableAnchors[plane] = it }

        // No SceneView node holds the anchor: the app draws with its own.
        val second = next()
        assertFalse(result.replaceLostAnchor(session, state, 0L))
        anchorStates[placed] = TrackingState.PAUSED
        assertTrue("Too early to tell", result.replaceLostAnchor(session, state, 100L))
        assertFalse(result.replaceLostAnchor(session, state, 1_100L))
        assertSame(second, result.anchor)
        assertSame(plane, result.planeOrNull)

        // SceneView's own node never detaches its anchor to drag it: stopped means lost.
        val node = AutomaticAnchorNode(engine, result, state) {}.also { nodes += it }
        result.anchorNode = node
        val third = next()
        assertFalse(result.replaceLostAnchor(session, state, 1_116L))
        anchorStates[second] = TrackingState.STOPPED
        assertFalse(result.replaceLostAnchor(session, state, 1_132L))
        assertSame(third, result.anchor)
        assertSame(third, node.anchor)
        assertEquals(1, state.placementsCreated)
    }

    private inner class LostFloor {
        init {
            arCore.resume(context, null)
        }

        val session = arCore.session!!
        val state = AutoPlacementState()
        val floor = nativeObject(Plane::class.java, session)
        val result = state.placeOn(session, frame(session, 0L), floor)
        val original = result.anchor
        val node = AutomaticAnchorNode(engine, result, state) {}

        init {
            nodes += node
            result.anchorNode = node
            result.replaceLostAnchor(session, state, 0L)
            anchorStates[original] = TrackingState.STOPPED
            Shadow.extract<NativePlane>(floor).stopped = true
        }

        fun report(height: Float) = nativeObject(Plane::class.java, session).also {
            planeCenters[it] = Pose.makeTranslation(0.5f, height, -1f)
            trackableAnchors[it] = nativeObject(Anchor::class.java, session)
            reportedPlanes[session] = listOf(floor, it)
        }

        fun retry(now: Long) {
            result.replaceLostAnchor(session, state, now)
        }
    }

    @Test
    fun `a new floor takes over where the stopped floor held the object`() = with(LostFloor()) {
        val next = report(-0.96f)
        retry(100L)
        assertSame(next, result.planeOrNull)
        assertSame(trackableAnchors[next], result.anchor)
        assertSame(result.anchor, node.anchor)
        assertEquals(0f, result.anchor.pose.tx(), 0.001f)
        assertEquals(-0.96f, result.anchor.pose.ty(), 0.001f)
        assertEquals(-1.5f, result.anchor.pose.tz(), 0.001f)
        assertEquals(1, state.placementsCreated)
    }

    @Test
    fun `a table cannot take over from a stopped floor`() = with(LostFloor()) {
        report(-0.25f)
        retry(100L)
        assertSame(original, result.anchor)
    }

    @Test
    fun `a new floor must cover the last tracked position`() = with(LostFloor()) {
        Shadow.extract<NativePlane>(report(-1f)).rightEdge = -0.1f
        retry(100L)
        assertSame(original, result.anchor)
    }

    @Test
    fun `a stopped wall is replaced across a small gap but not around a corner`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val state = AutoPlacementState()
        val half = sqrt(0.5f)
        fun wall(z: Float, corner: Boolean = false) = nativeObject(Plane::class.java, session).also {
            Shadow.extract<NativePlane>(it).kind = Plane.Type.VERTICAL
            planeCenters[it] = Pose(
                floatArrayOf(0f, 0f, z),
                if (corner) floatArrayOf(0f, 0f, -half, half) else floatArrayOf(half, 0f, 0f, half),
            )
            trackableAnchors[it] = nativeObject(Anchor::class.java, session)
        }
        val old = wall(-1.5f)
        val result = checkNotNull(AutoPlacementCandidate(old, old.centerPose).createAnchor(session))
        val original = result.anchor
        result.replaceLostAnchor(session, state, 0L)
        anchorStates[original] = TrackingState.PAUSED
        Shadow.extract<NativePlane>(old).stopped = true
        reportedPlanes[session] = listOf(wall(-1.5f, corner = true), wall(-2f))
        result.replaceLostAnchor(session, state, 100L)
        result.replaceLostAnchor(session, state, 1_100L)
        assertSame(original, result.anchor)
        val next = wall(-1.54f)
        reportedPlanes[session] = listOf(next)
        result.replaceLostAnchor(session, state, 1_200L)
        assertSame(next, result.planeOrNull)
        assertEquals(-1.54f, result.anchor.pose.tz(), 0.001f)
    }

    @Test
    fun `a new floor can arrive during replacement backoff`() = with(LostFloor()) {
        report(-0.25f)
        retry(100L)
        retry(200L)
        val next = report(-1f)
        retry(399L)
        assertSame(original, result.anchor)
        retry(400L)
        assertSame(trackableAnchors[next], result.anchor)
    }

    @Test
    fun `a floor in a new world cannot recover the old placement`() = with(LostFloor()) {
        result.onCameraLost()
        report(-1f)
        retry(100L)
        assertSame(original, result.anchor)
    }

    @Test
    @Config(shadows = [
        SessionDependencyShadows.MaterialHandles::class,
        DepthColliderWiringTest.VertexBuffers::class,
        DepthColliderWiringTest.IndexBuffers::class,
        DepthColliderWiringTest.Renderables::class,
    ])
    fun `changing the reticle tint keeps all three materials live until disposal`() {
        val loader = MaterialLoader(engine, context)
        val live = ReflectionHelpers.getField<List<MaterialInstance>>(loader, "materialInstances")
        var tint by mutableStateOf(Color.White)
        composePlacedNode(content = { PlacementReticleVisual(loader, ReticlePhase.READY, tint) }) { _, rule ->
            val original = rule.runOnIdle {
                assertEquals(3, live.size)
                tint = Color.Red
                live.toList()
            }
            rule.runOnIdle { assertEquals(original, live) }
        }
        assertTrue(live.isEmpty())
        loader.destroy()
    }

    @Test
    fun `placed content that draws with its own entities grows to its full size`() {
        val drawn = OwnEntitiesNode(engine)
        composePlacedNode(content = { NodeLifecycle(drawn, null) }) { state, rule ->
            rule.runOnIdle {
                assertFalse(state.isContentPending)
                assertEquals(1f, checkNotNull(drawn.parent).scale.x, 1e-5f)
                assertTrue(drawn.isVisible)
            }
        }
    }

    @Test
    fun `placed content that is still loading waits out of sight, then plays its entrance`() {
        var loaded by mutableStateOf<Node?>(null)
        lateinit var group: Node
        composePlacedNode(
            content = { Node(apply = { group = this }) { loaded?.let { NodeLifecycle(it, null) } } },
        ) { state, rule ->
            fun scale() = checkNotNull(group.parent).scale.x
            rule.runOnIdle {
                assertTrue(state.isContentPending)
                assertFalse(group.isVisible)
                assertEquals(PlacementEntrance.START_FRACTION, scale(), 1e-5f)
                loaded = OwnEntitiesNode(engine)
            }
            // The next camera frame looks again.
            rule.runOnIdle { state.onCamera(Position(0f, 1.5f, 0f)) }
            rule.runOnIdle {
                assertFalse(state.isContentPending)
                assertTrue(group.isVisible)
                assertEquals(1f, scale(), 1e-5f)
            }
        }
    }

    /** Like an app's own node, or `SplatNode`: SceneView sees nothing to draw on it. */
    private class OwnEntitiesNode(engine: Engine) : Node(engine)

    /** Composes [content] in an `AutoPlacementNode` standing on a plane, then runs [whilePlaced]. */
    private fun composePlacedNode(
        content: @Composable NodeScope.() -> Unit,
        whilePlaced: (AutoPlacementState, ComposeContentTestRule) -> Unit,
    ) {
        arCore.resume(context, null)
        val session = arCore.session!!
        val state = AutoPlacementState()
        val result = state.placeOn(session, frame(session, 0L), nativeObject(Plane::class.java, session))
        val roots = mutableStateListOf<Node>()
        val scope = reticleScope(roots)
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(
            ComponentName(app.packageName, ComponentActivity::class.java.name)
        )
        val rule = createComposeRule()
        val body = object : Statement() {
            override fun evaluate() {
                rule.setContent { scope.AutoPlacementNode(result, state) { content() } }
                whilePlaced(state, rule)
            }
        }
        rule.apply(body, Description.createTestDescription(javaClass, "placed node")).evaluate()
        assertTrue(roots.isEmpty())
    }

    @Test
    fun `placement controllers release anchors before close and later disposal is safe`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val controller = PlacementController()
        val placedAnchor = nativeObject(Anchor::class.java, session)
        controller.add(placedAnchor)
        val autoAnchor = nativeObject(Anchor::class.java, session)
        val result = AutoPlacementResult(autoAnchor, nativeObject(Plane::class.java, session), Pose.IDENTITY, null)
        session.onClosing {
            controller.clear()
            result.releaseAnchor()
        }

        arCore.destroy()
        controller.clear()
        result.releaseAnchor()

        assertEquals(0, controller.count)
        assertEquals(listOf(placedAnchor, autoAnchor), detached)
    }

    @Test
    fun `the native test doubles reject frame and anchor access after close begins`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val frame = frame(session, 1_000_000_000L)
        val node = anchorNode(session)
        val plane = nativeObject(Plane::class.java, session)
        val face = nativeObject(AugmentedFace::class.java, session)
        arCore.destroy()

        assertThrows(IllegalStateException::class.java) { frame.timestamp }
        assertThrows(IllegalStateException::class.java) { node.anchor.detach() }
        assertThrows(IllegalStateException::class.java) { node.anchor.pose }
        assertThrows(IllegalStateException::class.java) { plane.trackingState }
        assertThrows(IllegalStateException::class.java) { face.trackingState }
        assertThrows(IllegalStateException::class.java) { face.meshVertices }
    }

    @Test
    fun `ending an automatic drag after a fatal update cancels pending movement safely`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val node = anchorNode(session, automatic = true)
        node.update(session, frame(session, 1_000_000_000L))
        val plane = nativeObject(Plane::class.java, session)
        ReflectionHelpers.setField(node, "pending", AutoPlacementCandidate(plane, Pose.IDENTITY, null))
        ReflectionHelpers.setField(node, "dragging", true)
        ReflectionHelpers.setField(node, "offset", floatArrayOf(1f, 0f, 0f))
        ReflectionHelpers.setField(node, "interruptedMove", true)
        updateFailure = FatalException("EGL context creation failed")
        assertNull(arCore.updateSessionOrNull())
        assertTrue(session.isClosed)

        val detector = MoveGestureDetector(context, object : MoveGestureDetector.SimpleOnMoveListener {})
        val event = MotionEvent.obtain(0L, 100L, MotionEvent.ACTION_UP, 0f, 0f, 0)
        val pendingAfterClose = ReflectionHelpers.getField<Any>(node, "pending")
        val offsetAfterClose = ReflectionHelpers.getField<Any>(node, "offset")
        val draggingAfterClose = ReflectionHelpers.getField<Boolean>(node, "dragging")
        val interruptedAfterClose = ReflectionHelpers.getField<Boolean>(node, "interruptedMove")
        try {
            node.onMoveEnd(detector, event)
            assertNull("Invalidation must clear the pending native candidate before the late event", pendingAfterClose)
            assertNull(offsetAfterClose)
            assertFalse(draggingAfterClose)
            assertFalse(interruptedAfterClose)
            assertNull(ReflectionHelpers.getField<Any>(node, "pending"))
            assertNull(ReflectionHelpers.getField<Any>(node, "offset"))
            assertFalse(ReflectionHelpers.getField<Boolean>(node, "dragging"))
            assertFalse(ReflectionHelpers.getField<Boolean>(node, "interruptedMove"))
        } finally {
            event.recycle()
        }
    }

    @Test
    fun `closing a session clears a frozen reticle hit and notifies its callback before close`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val changes = mutableListOf<HitResult?>()
        val reticle = ReticleNode(engine, 0f, 0f, onHitResultChanged = {
            assertFalse("The callback must run while its session is open", session.isClosed)
            changes += it
        }).apply { update = false }
        // Seed the retained native hit directly: this test targets the release setter,
        // without simulating ARCore's raycast or reading the hit's native pose.
        val hit = allocateWithoutJni(HitResult::class.java)
        ReflectionHelpers.setField(reticle, "hitResult", hit)
        reticle.trackable = nativeObject(Plane::class.java, session)
        arCore.onSessionClosing = {
            releaseSessionNodes(listOf(reticle))
            planes.resetSession()
        }
        try {
            updateFailure = FatalException("EGL context creation failed")
            assertNull(arCore.updateSessionOrNull())
            assertTrue(session.isClosed)
            assertNull(reticle.trackable)
            assertNull(reticle.hitResult)
            assertEquals(listOf<HitResult?>(null), changes)

            updateFailure = null
            arCore.retrySession()
            val replacement = arCore.session!!
            reticle.update(replacement, frame(replacement, 2_000_000_000L))
            assertNull("A frozen reticle must not retain a hit from the old session", reticle.hitResult)
        } finally {
            reticle.destroy()
        }
    }

    @Test
    fun `plane discovery clears its state and stops native reads after a fatal close`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val plane = nativeObject(Plane::class.java, session)
        reportedPlanes[session] = listOf(plane)
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(
            ComponentName(app.packageName, ComponentActivity::class.java.name)
        )
        val rule = createComposeRule()
        var detected: State<List<Plane>>? = null
        val body = object : Statement() {
            override fun evaluate() {
                rule.mainClock.autoAdvance = false
                rule.setContent { detected = rememberDetectedPlanes(session) }
                rule.mainClock.advanceTimeByFrame()
                var readsBeforeClose = 0
                rule.runOnIdle {
                    assertEquals(listOf(plane), detected!!.value)
                    assertTrue(nativeTrackableReads > 0)
                    readsBeforeClose = nativeTrackableReads
                    updateFailure = FatalException("EGL context creation failed")
                    assertNull(arCore.updateSessionOrNull())
                    assertTrue(session.isClosed)
                }
                repeat(3) { rule.mainClock.advanceTimeByFrame() }
                rule.runOnIdle {
                    assertTrue(detected!!.value.isEmpty())
                    assertEquals(readsBeforeClose, nativeTrackableReads)
                }
            }
        }
        rule.apply(body, Description.createTestDescription(javaClass, "closed plane discovery")).evaluate()
    }

    @Test
    fun `geospatial state clears and stops native reads after a fatal close`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        // Their real constructors run, so Robolectric attaches the shadows below.
        val earth = sessionObject(Earth::class.java, session)
        val cameraPose = sessionObject(GeospatialPose::class.java, session)
        reportedEarths[session] = earth
        cameraPoses[earth] = cameraPose
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(
            ComponentName(app.packageName, ComponentActivity::class.java.name)
        )
        val rule = createComposeRule()
        var earthState: State<Earth.EarthState?>? = null
        var pose: State<GeospatialPose?>? = null
        // Composed only after the close: the guard before the first frame must hold too.
        var composeLate by mutableStateOf(false)
        var lateEarthState: State<Earth.EarthState?>? = null
        var latePose: State<GeospatialPose?>? = null
        val body = object : Statement() {
            override fun evaluate() {
                rule.mainClock.autoAdvance = false
                rule.setContent {
                    earthState = rememberEarthState(session)
                    pose = rememberCameraGeospatialPose(session)
                    if (composeLate) {
                        lateEarthState = rememberEarthState(session)
                        latePose = rememberCameraGeospatialPose(session)
                    }
                }
                rule.mainClock.advanceTimeByFrame()
                var readsBeforeClose = 0
                rule.runOnIdle {
                    assertEquals(Earth.EarthState.ENABLED, earthState!!.value)
                    assertSame(cameraPose, pose!!.value)
                    assertTrue(nativeEarthReads > 0)
                    readsBeforeClose = nativeEarthReads
                    updateFailure = FatalException("EGL context creation failed")
                    assertNull(arCore.updateSessionOrNull())
                    assertTrue(session.isClosed)
                    composeLate = true
                }
                repeat(3) { rule.mainClock.advanceTimeByFrame() }
                rule.runOnIdle {
                    assertNull(earthState!!.value)
                    assertNull(pose!!.value)
                    assertNull(lateEarthState!!.value)
                    assertNull(latePose!!.value)
                    assertEquals(readsBeforeClose, nativeEarthReads)
                }
            }
        }
        rule.apply(body, Description.createTestDescription(javaClass, "closed geospatial state")).evaluate()
    }

    /**
     * The 2.x `ARScene(childNodes = rememberNodes())` shim (#5216). The node list outlives the scene,
     * so its owner destroys a placed `AnchorNode` only after `ARSceneView` closed the session.
     * Leaving the screen must release the anchor while the session is open, or that destroy()
     * detaches it through a closed session (the native crash of #4026).
     *
     * One composition, in `ARSceneView`'s order: the list owner, then the session-closing effect,
     * then the content. Compose forgets them in reverse, which is the order this pins.
     */
    @Test
    fun `a 2x childNodes anchor is released before the session closes when the scene leaves`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val placed = anchorNode(session)
        val stoppedWithOpenSession = mutableListOf<Boolean>()
        placed.onTrackingStateChanged = {
            if (it == TrackingState.STOPPED) stoppedWithOpenSession += !session.isClosed
        }

        composeCompat2xScene(
            session,
            owner = {
                @Suppress("DEPRECATION")
                io.github.sceneview.rememberNodes { add(placed) }
            },
            whileShown = { scopeNodes, _ -> assertSame(placed, scopeNodes.single()) },
        )

        assertTrue(session.isClosed)
        assertTrue(placed.isDestroyed)
        assertEquals(listOf(true), stoppedWithOpenSession)
        assertEquals(listOf(placed.anchor), detached)
    }

    /**
     * Same, for a node the caller took out of the list without destroying it (`childNodes.clear()`
     * before placing the next one, as agents write it). It left the scene's root list long before
     * the close, so only the shim can give its anchor back.
     */
    @Test
    fun `a 2x childNodes anchor removed without destroy is released before the session closes`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val removed = anchorNode(session)
        val kept = anchorNode(session)
        val childNodes = mutableStateListOf<Node>(removed)
        val stoppedWithOpenSession = mutableListOf<Boolean>()
        removed.onTrackingStateChanged = {
            if (it == TrackingState.STOPPED) stoppedWithOpenSession += !session.isClosed
        }

        composeCompat2xScene(
            session,
            owner = {
                // The caller destroys its nodes itself, after the scene has left.
                DisposableEffect(Unit) { onDispose { removed.destroy(); kept.destroy() } }
                childNodes
            },
            whileShown = { scopeNodes, rule ->
                assertSame(removed, scopeNodes.single())
                childNodes.clear()
                childNodes += kept
                rule.waitForIdle()
                assertSame(kept, scopeNodes.single())
                // Out of the list, not destroyed: still on its anchor, which may be listed again.
                assertTrue(detached.isEmpty())
                assertFalse(removed.isDestroyed)
            },
        )

        assertTrue(session.isClosed)
        assertTrue(removed.isDestroyed)
        assertTrue(kept.isDestroyed)
        assertEquals(listOf(true), stoppedWithOpenSession)
        assertEquals(setOf(removed.anchor, kept.anchor), detached.toSet())
        assertEquals(2, detached.size)
    }

    /**
     * Same, for a node a tap adds to the list in the very frame the scene leaves (#5216): no
     * composition ever attached it, so only the caller's list still names it when the shim goes.
     */
    @Test
    fun `a 2x childNodes anchor added in the frame the scene leaves is released before the close`() {
        arCore.resume(context, null)
        val session = arCore.session!!
        val placed = anchorNode(session)
        val late = anchorNode(session)
        val stoppedWithOpenSession = mutableListOf<Boolean>()
        late.onTrackingStateChanged = {
            if (it == TrackingState.STOPPED) stoppedWithOpenSession += !session.isClosed
        }
        lateinit var childNodes: MutableList<Node>

        composeCompat2xScene(
            session,
            owner = {
                @Suppress("DEPRECATION")
                io.github.sceneview.rememberNodes { add(placed) }.also { childNodes = it }
            },
            whileShown = { scopeNodes, _ -> assertSame(placed, scopeNodes.single()) },
            inLeavingFrame = { childNodes += late },
        )

        assertTrue(session.isClosed)
        assertTrue(late.isDestroyed)
        assertEquals(listOf(true), stoppedWithOpenSession)
        assertEquals(setOf(placed.anchor, late.anchor), detached.toSet())
        assertEquals(2, detached.size)
    }

    /**
     * Composes, in `ARSceneView`'s order, the 2.x list [owner], an effect that closes the session on
     * disposal (`ARSceneView`'s `DisposableEffect(lifecycle)`), then the shim as the content. Runs
     * [whileShown] (off the composition, outside `runOnIdle`), then takes the whole scene out.
     * [inLeavingFrame] runs in the same snapshot as the leave, so no composition sees its changes.
     */
    private fun composeCompat2xScene(
        session: ARSession,
        owner: @Composable () -> List<Node>,
        whileShown: (scopeNodes: List<Node>, rule: ComposeContentTestRule) -> Unit,
        inLeavingFrame: () -> Unit = {},
    ) {
        val scopeNodes = mutableStateListOf<Node>()
        val scope = ARSceneScope(
            engine = engine,
            modelLoader = allocateWithoutJni(io.github.sceneview.loaders.ModelLoader::class.java),
            materialLoader = allocateWithoutJni(io.github.sceneview.loaders.MaterialLoader::class.java),
            environmentLoader = allocateWithoutJni(io.github.sceneview.loaders.EnvironmentLoader::class.java),
            _nodes = scopeNodes,
        )
        // As in ARSceneView: the session close releases the scene's root nodes only.
        arCore.onSessionClosing = { releaseSessionNodes(scopeNodes.toList()) }
        var sceneShown by mutableStateOf(true)
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(
            ComponentName(app.packageName, ComponentActivity::class.java.name)
        )
        val rule = createComposeRule()
        val body = object : Statement() {
            override fun evaluate() {
                rule.setContent {
                    if (sceneShown) {
                        val childNodes = owner()
                        DisposableEffect(Unit) { onDispose { arCore.destroy() } }
                        scope.Compat2xARChildNodes(childNodes)
                    }
                }
                rule.waitForIdle()
                whileShown(scopeNodes, rule)
                rule.runOnIdle {
                    assertFalse(session.isClosed)
                    assertTrue(detached.isEmpty())
                    inLeavingFrame()
                    sceneShown = false
                }
                rule.runOnIdle { assertTrue(scopeNodes.isEmpty()) }
            }
        }
        rule.apply(body, Description.createTestDescription(javaClass, "2.x childNodes exit")).evaluate()
    }

    private fun anchorNode(session: ARSession, automatic: Boolean = false): AnchorNode {
        val anchor = nativeObject(Anchor::class.java, session)
        val node = if (automatic) {
            val result = AutoPlacementResult(anchor, nativeObject(Plane::class.java, session), Pose.IDENTITY, null)
            AutomaticAnchorNode(engine, result, AutoPlacementState()) {}
        } else {
            AnchorNode(engine, anchor)
        }
        return node.also { nodes += it }
    }

    private fun frame(session: ARSession, timestamp: Long): Frame =
        nativeObject(Frame::class.java, session).also {
            timestamps[it] = timestamp
            cameras[it] = nativeObject(Camera::class.java, session)
        }

    /** An ARCore wrapper whose only constructor is `(nativeHandle, session)`. */
    private fun <T : Any> sessionObject(type: Class<T>, session: ARSession): T =
        type.getDeclaredConstructor(java.lang.Long.TYPE, Session::class.java)
            .apply { isAccessible = true }
            .newInstance(nextNativeHandle++, session)
            .also { owners[it] = session }

    private fun <T : Any> nativeObject(type: Class<T>, session: ARSession): T =
        type.getDeclaredConstructor().apply { isAccessible = true }.newInstance().also {
            ReflectionHelpers.setField(it, "nativeHandle", nextNativeHandle++)
            owners[it] = session
        }

    @Implements(Session::class)
    class NativeSession {
        @RealObject private lateinit var real: Session
        @Implementation
        protected fun <T : com.google.ar.core.Trackable> getAllTrackables(type: Class<T>): Collection<T> {
            check(!(real as ARSession).isClosed) { "Native getAllTrackables after session close" }
            nativeTrackableReads++
            return (reportedPlanes[real] ?: emptyList()).map { requireNotNull(type.cast(it)) }
        }
        @Suppress("FunctionName", "UNUSED_PARAMETER")
        @Implementation
        protected fun __constructor__(context: Context, features: Set<Session.Feature>) = Unit
        @Implementation protected fun createAnchor(pose: Pose): Anchor =
            worldAnchors.removeFirst().also { anchorPoses[it] = pose }
        @Implementation protected fun resume() = Unit
        @Suppress("UNUSED_PARAMETER")
        @Implementation protected fun setDisplayGeometry(rotation: Int, width: Int, height: Int) = Unit
        @Implementation protected fun update(): Frame {
            updateFailure?.let { throw it }
            return checkNotNull(nextFrame)
        }
        @Implementation protected fun pause() = Unit
        @Implementation protected fun close() = Unit
        @Implementation protected fun getRecordingStatus(): RecordingStatus = RecordingStatus.NONE
        @Implementation protected fun getEarth(): Earth? {
            check(!(real as ARSession).isClosed) { "Native getEarth after session close" }
            nativeEarthReads++
            return reportedEarths[real]
        }
    }

    @Implements(Frame::class)
    class NativeFrame {
        @RealObject private lateinit var real: Frame
        var dragHits: ((Float) -> List<HitResult>)? = null
        @Implementation protected fun getTimestamp(): Long = open(real) { timestamps.getValue(real) }
        @Implementation protected fun getCamera(): Camera = open(real) { cameras.getValue(real) }
        @Implementation protected fun hitTest(x: Float, y: Float): List<HitResult> = open(real) {
            dragHits?.invoke(x) ?: if (x == 320f && y == 240f) listOfNotNull(centerHit) else probeHits
        }
        @Suppress("UNUSED_PARAMETER")
        @Implementation protected fun hitTestInstantPlacement(x: Float, y: Float, distance: Float): List<HitResult> =
            open(real) {
                instantProbes++
                listOfNotNull(instantHit)
            }
        @Implementation protected fun getUpdatedAnchors(): Collection<Anchor> = open(real) { updatedAnchors }
        @Suppress("UNUSED_PARAMETER")
        @Implementation protected fun <T> getUpdatedTrackables(type: Class<T>): Collection<T> =
            open(real) { emptyList() }
    }

    @Implements(Camera::class)
    class NativeCamera {
        @RealObject private lateinit var real: Camera
        @Implementation protected fun getTrackingState(): TrackingState = open(real) { TrackingState.TRACKING }
        @Implementation protected fun getPose(): Pose = open(real) { cameraPose }
        @Implementation protected fun getViewMatrix(matrix: FloatArray, offset: Int) =
            open(real) { Pose.IDENTITY.toMatrix(matrix, offset) }
        @Suppress("UNUSED_PARAMETER")
        @Implementation protected fun getProjectionMatrix(matrix: FloatArray, offset: Int, near: Float, far: Float) =
            open(real) { Pose.IDENTITY.toMatrix(matrix, offset) }
    }

    @Implements(Anchor::class)
    class NativeAnchor {
        @RealObject private lateinit var real: Anchor
        @Implementation protected fun getPose(): Pose = open(real) { anchorPoses[real] ?: Pose.IDENTITY }
        @Implementation protected fun getTrackingState(): TrackingState = open(real) {
            anchorStates[real] ?: TrackingState.TRACKING
        }
        @Implementation protected fun detach() = open(real) {
            detached += real
            anchorDetachFailure?.let { throw it }
        }
    }

    @Implements(InstantPlacementPoint::class)
    class NativeInstantPoint : NativeTrackable() {
        @RealObject private lateinit var real: InstantPlacementPoint
        @Implementation override fun getTrackingState(): TrackingState = open(real) { instantState }
        @Implementation protected fun getPose(): Pose = open(real) {
            check(instantState == TrackingState.TRACKING)
            Pose.makeTranslation(1f, 0f, 0f)
        }
        @Implementation protected fun getTrackingMethod(): InstantPlacementPoint.TrackingMethod =
            open(real) { instantMethod }
    }

    @Implements(Plane::class)
    class NativePlane : NativeTrackable() {
        @RealObject private lateinit var real: Plane
        var rightEdge = Float.POSITIVE_INFINITY
        var stopped = false
        var kind = Plane.Type.HORIZONTAL_UPWARD_FACING
        @Implementation protected fun getPolygon(): FloatBuffer = open(real) {
            val edge = if (rightEdge.isFinite()) rightEdge - real.centerPose.tx() else 1f
            FloatBuffer.wrap(floatArrayOf(-1f, -1f, edge, -1f, edge, 1f, -1f, 1f))
        }
        @Implementation override fun getTrackingState(): TrackingState = open(real) {
            when {
                stopped -> TrackingState.STOPPED
                real === pausedPlane -> TrackingState.PAUSED
                else -> TrackingState.TRACKING
            }
        }
        @Implementation protected fun isPoseInPolygon(pose: Pose): Boolean = open(real) { pose.tx() <= rightEdge }
        @Implementation protected fun getType(): Plane.Type = open(real) { kind }
        @Implementation protected fun getCenterPose(): Pose = open(real) {
            planeCenters[real] ?: Pose.makeTranslation(0.5f, -1f, -1f)
        }
        @Implementation protected fun getSubsumedBy(): Plane? = open(real) { null }
    }

    @Implements(className = "com.google.ar.core.TrackableBase", isInAndroidSdk = false)
    open class NativeTrackable {
        @RealObject private lateinit var real: Any
        @Implementation protected fun createAnchor(pose: Pose): Anchor = open(real) {
            trackableAnchors.getValue(real).also { anchorPoses[it] = pose }
        }
        @Implementation protected open fun getTrackingState(): TrackingState = open(real) {
            if (real is AugmentedFace) nativeFaceReads++
            TrackingState.TRACKING
        }
    }

    @Implements(Earth::class)
    class NativeEarth : NativeTrackable() {
        @RealObject private lateinit var real: Earth
        // Earth declares its own getTrackingState(), so TrackableBase's shadow never sees it.
        @Implementation override fun getTrackingState(): TrackingState = open(real) {
            nativeEarthReads++
            TrackingState.TRACKING
        }
        @Implementation protected fun getEarthState(): Earth.EarthState = open(real) {
            nativeEarthReads++
            Earth.EarthState.ENABLED
        }
        @Implementation protected fun getCameraGeospatialPose(): GeospatialPose = open(real) {
            nativeEarthReads++
            cameraPoses.getValue(real)
        }
    }

    @Implements(AugmentedFace::class)
    class NativeAugmentedFace : NativeTrackable() {
        @RealObject private lateinit var real: AugmentedFace
        @Implementation protected fun getCenterPose(): Pose = open(real) { Pose.IDENTITY }
        @Implementation protected fun getRegionPose(type: AugmentedFace.RegionType): Pose =
            open(real) { Pose.IDENTITY }

        // An initial TRACKING frame may have empty mesh buffers. Exercise real node updates
        // without GPU allocation; every face read still checks the native session lifetime.
        @Implementation protected fun getMeshTriangleIndices(): ShortBuffer = open(real) {
            nativeFaceReads++
            ShortBuffer.allocate(0)
        }
        @Implementation protected fun getMeshVertices(): FloatBuffer = open(real) {
            nativeFaceReads++
            FloatBuffer.allocate(0)
        }
        @Implementation protected fun getMeshNormals(): FloatBuffer = open(real) {
            nativeFaceReads++
            FloatBuffer.allocate(0)
        }
        @Implementation protected fun getMeshTextureCoordinates(): FloatBuffer = open(real) {
            nativeFaceReads++
            FloatBuffer.allocate(0)
        }
    }

    private companion object {
        val owners = IdentityHashMap<Any, ARSession>()
        val cameras = IdentityHashMap<Frame, Camera>()
        val timestamps = IdentityHashMap<Frame, Long>()
        val detached = mutableListOf<Anchor>()
        val anchorStates = IdentityHashMap<Anchor, TrackingState>()
        val anchorPoses = IdentityHashMap<Anchor, Pose>()
        val planeCenters = IdentityHashMap<Plane, Pose>()
        var cameraPose: Pose = Pose.IDENTITY
        var pausedPlane: Plane? = null
        var instantHit: HitResult? = null
        var instantProbes = 0
        var centerHit: HitResult? = null
        var probeHits: List<HitResult> = emptyList()
        val worldAnchors = ArrayDeque<Anchor>()
        val trackableAnchors = IdentityHashMap<Any, Anchor>()
        var updatedAnchors: Collection<Anchor> = emptyList()
        var instantState = TrackingState.TRACKING
        var instantMethod = InstantPlacementPoint.TrackingMethod.SCREENSPACE_WITH_APPROXIMATE_DISTANCE
        var anchorDetachFailure: Exception? = null
        var nextFrame: Frame? = null
        var updateFailure: Exception? = null
        var nextNativeHandle = 1L
        val reportedPlanes = IdentityHashMap<Session, List<Plane>>()
        var nativeTrackableReads = 0
        var nativeFaceReads = 0
        val reportedEarths = IdentityHashMap<Session, Earth>()
        val cameraPoses = IdentityHashMap<Earth, GeospatialPose>()
        var nativeEarthReads = 0

        fun <T> open(value: Any, block: () -> T): T {
            check(!owners.getValue(value).isClosed) { "Native access after session close: ${value.javaClass.simpleName}" }
            return block()
        }

        fun <T> allocateWithoutJni(type: Class<T>): T {
            val unsafeClass = Class.forName("sun.misc.Unsafe")
            val unsafe = unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
            return requireNotNull(type.cast(unsafeClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, type)))
        }
    }
}
