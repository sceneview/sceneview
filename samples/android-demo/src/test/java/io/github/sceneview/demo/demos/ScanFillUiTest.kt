package io.github.sceneview.demo.demos

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.demos.internal.BakePhoto
import io.github.sceneview.demo.demos.internal.DebugPose
import io.github.sceneview.demo.demos.internal.DenseCloud
import io.github.sceneview.demo.demos.internal.ReplayLens
import io.github.sceneview.demo.demos.internal.RerunScanModel
import io.github.sceneview.demo.demos.internal.ScanScope
import io.github.sceneview.demo.demos.internal.model.ModelPhoto
import io.github.sceneview.demo.demos.internal.model.ModelPhotos
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** "Fill in the gaps" on a scan's result: who is offered it, what it says as it works, and how it ends. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScanFillUiTest {
    @get:Rule
    val rule = createComposeRule()

    private val model = RerunScanModel(RerunScanModel.Kind.Mesh, ByteArray(12), FloatArray(6), 1, 3)

    @Test
    fun `a cupboard, a room and a home are offered it, with photos and surfels to fit them on`() {
        val photo = ModelPhoto(DebugPose(0f, 0f, 0f)) { BakePhoto(DebugPose(0f, 0f, 0f), 1, 1, IntArray(1)) }
        val photos = ModelPhotos(ReplayLens.Default, listOf(photo))
        val cloud = DenseCloud(FloatArray(3), IntArray(1), FloatArray(3))
        val source = RerunModelSource.Surfels(cloud, photos)
        assertEquals(
            listOf(ScanScope.Space, ScanScope.Room, ScanScope.Home),
            ScanScope.entries.filter { canFillGaps(it, source) },
        )
        assertFalse(canFillGaps(ScanScope.Room, null))
        assertFalse("no photos", canFillGaps(ScanScope.Room, RerunModelSource.Surfels(cloud)))
        assertFalse("no normals", canFillGaps(ScanScope.Room, RerunModelSource.Surfels(DenseCloud(FloatArray(3), IntArray(1)), photos)))
    }

    @Test
    fun `it says what it is doing, and stops when asked`() {
        var step by mutableStateOf<ScanFillStep>(ScanFillStep.Preparing(40))
        var cancelled = 0
        var dismissed = 0
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                Box(Modifier.width(360.dp)) { ScanFillCard(step, onCancel = { cancelled++ }, onDismiss = { dismissed++ }) }
            }
        }
        rule.onNodeWithText("Downloading, first time only · 40%").assertIsDisplayed()
        step = ScanFillStep.Reading(33, 100)
        rule.onNodeWithText("Reading your photos · 34 of 100").assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(1, cancelled)
        step = ScanFillStep.Failed(ScanFillFailure.Offline)
        rule.onNodeWithText("The download didn't finish. Check your connection and try again.").assertIsDisplayed()
        rule.onNodeWithText("OK").performClick()
        assertEquals(1, dismissed)
        step = ScanFillStep.Idle
        rule.onNodeWithTag(SCAN_FILL_CARD_TAG).assertDoesNotExist()
    }

    @Test
    fun `the model it made is kept, then shown`() {
        val fill = ScanFill(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        var saved: RerunScanModel? = null
        fill.run(ScanFillStep.Preparing(), save = { saved = it }) { report ->
            report(ScanFillStep.Building)
            model
        }
        until { !fill.step.busy }
        assertSame(model, saved)
        assertSame(model, fill.model)
        assertEquals(ScanFillStep.Idle, fill.step)
    }

    @Test
    fun `a failure leaves the model alone and says why, a heap with no room included`() {
        val fill = ScanFill(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        val why = mapOf(IOException("offline") to ScanFillFailure.Offline, OutOfMemoryError() to ScanFillFailure.Unfinished)
        for ((thrown, failure) in why) {
            fill.run(ScanFillStep.Preparing(), save = { error("nothing to save") }) { throw thrown }
            until { !fill.step.busy }
            assertEquals(ScanFillStep.Failed(failure), fill.step)
            assertNull(fill.model)
        }
        fill.run(ScanFillStep.Preparing(), save = { throw IOException("disk full") }) { model }
        until { !fill.step.busy }
        assertEquals("not kept, not shown", ScanFillStep.Failed(ScanFillFailure.Unfinished), fill.step)
        assertNull(fill.model)
        fill.run(ScanFillStep.Removing, save = {}) { throw OutOfMemoryError() }
        until { !fill.step.busy }
        assertEquals(ScanFillStep.Failed(ScanFillFailure.NotRemoved), fill.step)
        fill.dismiss()
        assertEquals(ScanFillStep.Idle, fill.step)
    }

    @Test
    fun `stopped, it says and keeps nothing more`() {
        val fill = ScanFill(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        val reading = CountDownLatch(1)
        val stopped = CountDownLatch(1)
        val over = CountDownLatch(1)
        fill.run(ScanFillStep.Preparing(), save = { error("stopped") }) { report ->
            reading.countDown()
            stopped.await(5, TimeUnit.SECONDS)
            try {
                report(ScanFillStep.Reading(1, 2))
            } finally {
                over.countDown()
            }
            model
        }
        assertTrue(reading.await(5, TimeUnit.SECONDS))
        fill.cancel()
        stopped.countDown()
        assertTrue(over.await(5, TimeUnit.SECONDS))
        assertEquals(ScanFillStep.Idle, fill.step)
        assertNull(fill.model)
    }

    private fun until(done: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!done()) {
            check(System.nanoTime() < end) { "still going" }
            Thread.sleep(5)
        }
    }
}
