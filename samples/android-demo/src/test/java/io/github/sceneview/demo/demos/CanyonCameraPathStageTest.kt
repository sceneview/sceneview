package io.github.sceneview.demo.demos

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import io.github.sceneview.demo.DemoContentIssue
import io.github.sceneview.demo.FirstFrameState
import io.github.sceneview.demo.demos.internal.CanyonFilmAction
import io.github.sceneview.demo.demos.internal.CanyonFilmEffect
import io.github.sceneview.demo.demos.internal.CanyonSkyStage
import io.github.sceneview.demo.demos.internal.rememberCanyonSkyStage
import io.github.sceneview.demo.demos.internal.resolveCanyonCanFly
import io.github.sceneview.demo.demos.internal.resolveCanyonFilmAction
import io.github.sceneview.demo.demos.internal.shouldAttachHeadlightPool
import kotlinx.coroutines.CompletableDeferred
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CanyonCameraPathStageTest {
    @get:Rule
    val composeRule = createComposeRule()

    private class FakeSky(val file: String)

    @Test
    fun `film dispatch fails when sceneReady arrives via failed drone, sky, or canyon`() {
        assertEquals(
            CanyonFilmAction.Wait,
            resolveCanyonFilmAction(
                sceneReady = false,
                contentIssue = null,
                hasSky = true,
                hasCanyon = true,
                hasDrone = false,
            ),
        )
        assertTrue(
            resolveCanyonFilmAction(
                sceneReady = true,
                contentIssue = DemoContentIssue.Failed,
                hasSky = true,
                hasCanyon = true,
                hasDrone = false,
            ) is CanyonFilmAction.Fail,
        )
        assertTrue(
            resolveCanyonFilmAction(
                sceneReady = true,
                contentIssue = null,
                hasSky = true,
                hasCanyon = true,
                hasDrone = false,
            ) is CanyonFilmAction.Fail,
        )
        assertTrue(
            resolveCanyonFilmAction(
                sceneReady = true,
                contentIssue = null,
                hasSky = false,
                hasCanyon = true,
                hasDrone = true,
            ) is CanyonFilmAction.Fail,
        )
        assertEquals(
            CanyonFilmAction.Record,
            resolveCanyonFilmAction(
                sceneReady = true,
                contentIssue = null,
                hasSky = true,
                hasCanyon = true,
                hasDrone = true,
            ),
        )
    }

    @Test
    fun `an unreadable initial HDR fails firstFrame instead of spinning forever`() {
        val rendered = mutableStateOf(false)
        val firstFrame = FirstFrameState(rendered)
        lateinit var stage: CanyonSkyStage<FakeSky>

        composeRule.setContent {
            stage = rememberCanyonSkyStage(
                owner = "engine",
                wantedDark = false,
                lightFile = "day.hdr",
                darkFile = "dusk.hdr",
                firstFrame = firstFrame,
                release = {},
                load = { null }, // Present in assets conceptually, but undecodable.
            )
        }
        composeRule.waitForIdle()
        firstFrame.onFrame(16_000_000L)
        firstFrame.onFrame(32_000_000L)
        composeRule.waitForIdle()

        assertNull(stage.sky)
        assertEquals(DemoContentIssue.Failed, stage.contentIssue.value)
        assertTrue("sceneReady must release Continuous rendering on HDR decode failure", firstFrame.sceneReady.value)
        assertTrue(
            resolveCanyonFilmAction(
                sceneReady = firstFrame.sceneReady.value,
                contentIssue = stage.contentIssue.value,
                hasSky = stage.sky != null,
                hasCanyon = true,
                hasDrone = true,
            ) is CanyonFilmAction.Fail,
        )
    }

    @Test
    fun `theme flip holds day lighting until dusk HDR lands and recovers coherently on failure`() {
        val daySky = FakeSky("day.hdr")
        val duskSky = FakeSky("dusk.hdr")
        val duskDeferred = CompletableDeferred<FakeSky?>()
        var wantedDark by mutableStateOf(false)
        val firstFrame = FirstFrameState(mutableStateOf(false))
        lateinit var stage: CanyonSkyStage<FakeSky>

        composeRule.setContent {
            stage = rememberCanyonSkyStage(
                owner = "engine",
                wantedDark = wantedDark,
                lightFile = "day.hdr",
                darkFile = "dusk.hdr",
                firstFrame = firstFrame,
                release = {},
                load = { file ->
                    if (file == "day.hdr") daySky else duskDeferred.await()
                },
            )
        }
        composeRule.waitForIdle()
        firstFrame.onFrame(16_000_000L)
        firstFrame.onFrame(32_000_000L)
        composeRule.waitForIdle()

        assertSame(daySky, stage.sky)
        assertFalse(stage.isDark)
        assertNull(stage.contentIssue.value)

        // Flip to dark while dusk HDR is still decoding: sky AND lighting stay coherent Day.
        wantedDark = true
        composeRule.waitForIdle()
        assertSame(daySky, stage.sky)
        assertFalse("lighting switched before dusk HDR landed", stage.isDark)

        // Complete dusk HDR: sky and isDark flip together cleanly.
        duskDeferred.complete(duskSky)
        composeRule.waitForIdle()
        assertSame(duskSky, stage.sky)
        assertTrue(stage.isDark)
    }

    @Test
    fun `failed replacement HDR keeps the coherent previous sky and lighting`() {
        val daySky = FakeSky("day.hdr")
        var wantedDark by mutableStateOf(false)
        val firstFrame = FirstFrameState(mutableStateOf(false))
        lateinit var stage: CanyonSkyStage<FakeSky>

        composeRule.setContent {
            stage = rememberCanyonSkyStage(
                owner = "engine",
                wantedDark = wantedDark,
                lightFile = "day.hdr",
                darkFile = "dusk.hdr",
                firstFrame = firstFrame,
                release = {},
                load = { file -> if (file == "day.hdr") daySky else null },
            )
        }
        composeRule.waitForIdle()
        firstFrame.onFrame(16_000_000L)
        firstFrame.onFrame(32_000_000L)
        composeRule.waitForIdle()
        assertSame(daySky, stage.sky)
        assertFalse(stage.isDark)

        wantedDark = true
        composeRule.waitForIdle()

        assertSame(daySky, stage.sky)
        assertFalse("failed dusk HDR must leave Day lighting matched to Day sky", stage.isDark)
        assertEquals(DemoContentIssue.Failed, stage.contentIssue.value)
    }

    @Test
    fun `film effect invokes fail once instead of record when drone failed before sceneReady`() {
        var records = 0
        val failures = mutableListOf<Throwable>()
        var sceneReady by mutableStateOf(false)
        var contentIssue by mutableStateOf<DemoContentIssue?>(null)
        var hasDrone by mutableStateOf(false)

        composeRule.setContent {
            CanyonFilmEffect(
                playerKey = "player",
                action = resolveCanyonFilmAction(
                    sceneReady = sceneReady,
                    contentIssue = contentIssue,
                    hasSky = true,
                    hasCanyon = true,
                    hasDrone = hasDrone,
                ),
                onRecord = { records += 1 },
                onFail = { failures += it },
            )
        }
        composeRule.waitForIdle()
        assertEquals(0, records)
        assertTrue(failures.isEmpty())

        contentIssue = DemoContentIssue.Failed
        sceneReady = true
        composeRule.waitForIdle()

        assertEquals(0, records)
        assertEquals(1, failures.size)
        assertTrue(failures.single().message!!.contains("drone model"))
    }

    @Test
    fun `round-trip while initial HDR fails still reports Failed and releases sceneReady`() {
        val dayDeferred = CompletableDeferred<FakeSky?>()
        val duskDeferred = CompletableDeferred<FakeSky?>()
        val duskSky = FakeSky("dusk.hdr")
        var wantedDark by mutableStateOf(false)
        val firstFrame = FirstFrameState(mutableStateOf(false))
        lateinit var stage: CanyonSkyStage<FakeSky>

        composeRule.setContent {
            stage = rememberCanyonSkyStage(
                owner = "engine",
                wantedDark = wantedDark,
                lightFile = "day.hdr",
                darkFile = "dusk.hdr",
                firstFrame = firstFrame,
                release = {},
                load = { file -> if (file == "day.hdr") dayDeferred.await() else duskDeferred.await() },
            )
        }
        composeRule.waitForIdle()
        firstFrame.onFrame(16_000_000L)
        firstFrame.onFrame(32_000_000L)

        // Flip to dark while day is still loading, fail day, then flip back to day before dusk lands.
        wantedDark = true
        composeRule.waitForIdle()
        dayDeferred.complete(null)
        composeRule.waitForIdle()
        wantedDark = false
        composeRule.waitForIdle()
        duskDeferred.complete(duskSky)
        composeRule.waitForIdle()
        firstFrame.onFrame(48_000_000L)
        composeRule.waitForIdle()

        assertNull(stage.sky)
        assertTrue("returning to failed day HDR must not hang sceneReady", firstFrame.sceneReady.value)
        assertEquals(DemoContentIssue.Failed, stage.contentIssue.value)

        // Switching to valid dusk HDR recovers both sky and error card cleanly.
        wantedDark = true
        composeRule.waitForIdle()
        assertSame(duskSky, stage.sky)
        assertTrue(stage.isDark)
        assertNull(stage.contentIssue.value)
    }

    @Test
    fun `error card clears when switching back to a valid theme after a failed swap`() {
        val daySky = FakeSky("day.hdr")
        var wantedDark by mutableStateOf(false)
        val firstFrame = FirstFrameState(mutableStateOf(false))
        lateinit var stage: CanyonSkyStage<FakeSky>

        composeRule.setContent {
            stage = rememberCanyonSkyStage(
                owner = "engine",
                wantedDark = wantedDark,
                lightFile = "day.hdr",
                darkFile = "dusk.hdr",
                firstFrame = firstFrame,
                release = {},
                load = { file -> if (file == "day.hdr") daySky else null },
            )
        }
        composeRule.waitForIdle()
        firstFrame.onFrame(16_000_000L)
        firstFrame.onFrame(32_000_000L)
        composeRule.waitForIdle()
        assertSame(daySky, stage.sky)

        wantedDark = true
        composeRule.waitForIdle()
        assertEquals(DemoContentIssue.Failed, stage.contentIssue.value)

        wantedDark = false
        composeRule.waitForIdle()
        assertSame(daySky, stage.sky)
        assertFalse(stage.isDark)
        assertNull("returning to working day HDR must clear temporary dusk error", stage.contentIssue.value)
    }

    @Test
    fun `flight controls and dusk headlight wait for a loaded drone even after sceneReady`() {
        assertFalse(resolveCanyonCanFly(sceneReady = true, hasDrone = false))
        assertFalse(resolveCanyonCanFly(sceneReady = false, hasDrone = true))
        assertTrue(resolveCanyonCanFly(sceneReady = true, hasDrone = true))

        assertFalse(shouldAttachHeadlightPool(skyDark = false, hasDrone = true))
        assertFalse(shouldAttachHeadlightPool(skyDark = true, hasDrone = false))
        assertTrue(shouldAttachHeadlightPool(skyDark = true, hasDrone = true))
    }
}
