package io.github.sceneview.demo.demos

import android.animation.ValueAnimator
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import io.github.sceneview.core.threemf.ThreeMfUnit
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.EntranceCameraManipulator
import io.github.sceneview.demo.OpenedModel
import io.github.sceneview.demo.theme.LocalMotionEnabled
import io.github.sceneview.demo.ui.viewer.OpeningMoveCameraManipulator
import io.github.sceneview.demo.ui.viewer.ViewerDoubleTapCamera
import io.github.sceneview.demo.ui.viewer.rememberViewerDoubleTap
import io.github.sceneview.demo.ui.viewer.rememberViewerOpeningMove
import io.github.sceneview.math.Position
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ModelViewerStateTest {
    @get:Rule val rule = createComposeRule()
    @get:Rule val files = TemporaryFolder()

    @After
    fun clearSettings() {
        DemoSettings.openedModel = null
        DemoSettings.initialTab = null
        DemoSettings.qaMode = false
    }

    private fun staged(name: String) =
        OpenedModel(Uri.fromFile(files.newFile(name)).toString(), "bracket.stl")

    @Test
    fun conversionFinishesInParkAndBackUsesTheNewScaleForAr() {
        val original = staged("original.stl")
        val converted = staged("converted.glb")
        val conversion = CompletableDeferred<OpenedModel>()
        var convertingName: String? = null
        DemoSettings.openedModel = original
        lateinit var viewer: ModelViewerState
        rule.setContent { viewer = rememberModelViewerState(null) }

        rule.runOnIdle {
            assertNull(DemoSettings.openedModel)
            val file = viewer.file
            assertEquals(original, file.openedFile.value)
            assertFalse(file.unitAnswered.value)
            file.reopenAt(ThreeMfUnit.METER) { name ->
                convertingName = name
                conversion.await()
            }
        }
        rule.runOnIdle {
            assertEquals(original.displayName, convertingName)
            assertTrue(viewer.file.converting)
            assertFalse(viewer.file.unitAnswered.value)
            viewer.mode.value = ModelViewerMode.Multi
        }
        rule.runOnIdle {
            assertEquals(ModelViewerMode.Multi, viewer.mode.value)
            conversion.complete(converted)
        }
        rule.runOnIdle {
            assertEquals(converted, viewer.file.openedFile.value)
            viewer.mode.value = ModelViewerMode.Single
        }
        rule.runOnIdle {
            val file = viewer.file
            assertEquals(converted, file.openedFile.value)
            assertEquals(converted.location, file.streamedFileUrl.value)
            assertEquals(ThreeMfUnit.METER, file.loadedUnit.value)
            assertTrue(file.unitAnswered.value)
            assertFalse(file.converting)
            val handoff = viewerPlacementHandoff(
                viewer.selectedModel.value, file.streamedFileUrl.value, file.openedFile.value,
                longestSideMeters = 2f,
            )
            assertEquals(converted.location, handoff?.location)
            assertEquals(2f, handoff?.openedSizeMeters)
        }
    }

    // Run StateRestorationTester on API 35. API 34's BaseBundle throws if GC clears
    // the backing Parcel after the last lazy value is read, before Compose can restore.
    @Test
    @Config(sdk = [35])
    fun recreationDuringConversionLeavesTheOriginalUnitUnanswered() {
        val original = staged("part.stl")
        DemoSettings.openedModel = original
        val restoration = StateRestorationTester(rule)
        val conversion = CompletableDeferred<OpenedModel>()
        lateinit var viewer: ModelViewerState
        restoration.setContent { viewer = rememberModelViewerState(null) }
        rule.runOnIdle { viewer.file.reopenAt(ThreeMfUnit.METER) { conversion.await() } }
        rule.runOnIdle { assertTrue(viewer.file.converting) }
        restoration.emulateSavedInstanceStateRestore()
        rule.runOnIdle {
            assertEquals(original, viewer.file.openedFile.value)
            assertEquals(ThreeMfUnit.Default, viewer.file.loadedUnit.value)
            assertFalse(viewer.file.converting)
            assertFalse(viewer.file.unitAnswered.value)
        }
    }

    @Test
    fun pickingAModelInParkDiscardsALateConversion() {
        DemoSettings.openedModel = staged("part.stl")
        val conversion = CompletableDeferred<OpenedModel>()
        lateinit var viewer: ModelViewerState
        rule.setContent { viewer = rememberModelViewerState(null) }
        rule.runOnIdle { viewer.file.reopenAt(ThreeMfUnit.METER) { conversion.await() } }
        rule.runOnIdle { viewer.mode.value = ModelViewerMode.Multi }
        rule.runOnIdle {
            viewer.select(BUNDLED_VIEWER_MODELS.first())
            viewer.mode.value = ModelViewerMode.Single
            conversion.complete(staged("late.glb"))
        }
        rule.runOnIdle {
            assertNull(viewer.file.openedFile.value)
            assertNull(viewer.file.streamedFileUrl.value)
            assertEquals(ThreeMfUnit.Default, viewer.file.loadedUnit.value)
        }
    }

    @Test
    @Config(sdk = [35])
    fun parkSurvivesRecreationWithoutConsumingAnotherLaunchTab() {
        val restoration = StateRestorationTester(rule)
        DemoSettings.initialTab = 1
        lateinit var viewer: ModelViewerState
        restoration.setContent { viewer = rememberModelViewerState(null) }
        rule.runOnIdle {
            assertEquals(ModelViewerMode.Multi, viewer.mode.value)
            assertNull(DemoSettings.initialTab)
            DemoSettings.initialTab = 0
        }
        restoration.emulateSavedInstanceStateRestore()
        rule.runOnIdle {
            assertEquals(ModelViewerMode.Multi, viewer.mode.value)
            assertEquals(0, DemoSettings.initialTab)
        }
    }

    @Test
    @Config(sdk = [35])
    fun parkRestoresTheFileUntilAnExplicitPickReplacesIt() {
        val opened = staged("part.stl")
        DemoSettings.openedModel = opened
        val restoration = StateRestorationTester(rule)
        lateinit var viewer: ModelViewerState
        restoration.setContent { viewer = rememberModelViewerState(null) }
        rule.runOnIdle { viewer.mode.value = ModelViewerMode.Multi }
        restoration.emulateSavedInstanceStateRestore()
        rule.runOnIdle {
            assertEquals(ModelViewerMode.Multi, viewer.mode.value)
            assertEquals(opened, viewer.file.openedFile.value)
            assertEquals(opened.location, viewer.file.streamedFileUrl.value)
            assertFalse(viewer.file.unitAnswered.value)
            // The first catalogue item is already selected behind the file.
            viewer.select(BUNDLED_VIEWER_MODELS.first())
            viewer.mode.value = ModelViewerMode.Single
        }
        rule.runOnIdle {
            assertNull(viewer.file.openedFile.value)
            assertNull(viewer.file.streamedFileUrl.value)
            assertEquals(BUNDLED_VIEWER_MODELS.first(), viewer.selectedModel.value)
        }
    }

    @Test
    fun homeLeavesTheStandaloneLaunchAndFileAlone() {
        val opened = staged("pending.stl")
        DemoSettings.openedModel = opened
        DemoSettings.initialTab = 1
        val home = HomeModelViewerState()
        lateinit var viewer: ModelViewerState
        rule.setContent { viewer = rememberModelViewerState(home) }
        rule.runOnIdle {
            assertEquals(ModelViewerMode.Single, viewer.mode.value)
            assertNull(viewer.file.openedFile.value)
            assertEquals(opened, DemoSettings.openedModel)
            assertEquals(1, DemoSettings.initialTab)
        }
    }

    @Test
    fun reducingMotionAfterTheFirstFrameSnapsTheNextModelIntoPlace() {
        DemoSettings.qaMode = false
        assertTrue(ValueAnimator.areAnimatorsEnabled())
        val motion = mutableStateOf(true)
        val first = Position(0f, 0f, 2f)
        val second = Position(0f, 0f, 6f)
        val eye = mutableStateOf(first)
        val target = Position(0f)
        val source = EntranceCameraManipulator(eye = { eye.value }, target = { target }, progress = { 1f })
        lateinit var camera: ViewerDoubleTapCamera
        rule.setContent {
            CompositionLocalProvider(LocalMotionEnabled provides motion.value) {
                camera = rememberViewerDoubleTap(
                    screen = "model-viewer", source = source,
                    homeEye = { eye.value }, homeTarget = { target }, key = eye.value,
                )
            }
        }
        val originalCamera = rule.runOnIdle {
            assertEquals(first, camera.getTransform().position)
            motion.value = false
            eye.value = second
            camera
        }
        rule.runOnIdle {
            assertSame(originalCamera, camera)
            assertFalse(camera.isFlying)
            assertEquals(second, camera.getTransform().position)
        }
    }

    @Test
    fun motionOffShowsTheRestingCameraEvenBeforeTheFirstReadyFrame() {
        DemoSettings.qaMode = false
        val target = Position(0f, 0f, 0f)
        val rest = Position(0f, 0f, 2f)
        val inner = EntranceCameraManipulator(eye = { rest }, target = { target }, progress = { 1f })
        val ready = mutableStateOf(false)
        var flights = 0
        lateinit var camera: OpeningMoveCameraManipulator
        rule.setContent {
            CompositionLocalProvider(LocalMotionEnabled provides false) {
                camera = rememberViewerOpeningMove(inner, target, "bracket", ready.value) { flights++ }
            }
        }
        rule.runOnIdle {
            assertEquals(0f, camera.remaining, 0f)
            assertEquals(inner.getTransform().position, camera.getTransform().position)
            ready.value = true
        }
        rule.runOnIdle {
            assertEquals(0f, camera.remaining, 0f)
            assertEquals(0, flights)
        }
    }
}
