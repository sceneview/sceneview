package io.github.sceneview.demo.demos

import io.github.sceneview.core.threemf.ThreeMfUnit
import org.junit.Assert.*
import org.junit.Test

class ViewerDecisionsTest {
    @Test fun `an opened file never requests the watch or a stale URL as a stand-in`() {
        assertNull(viewerModelLocation("file", null, null, "watch"))
        assertNull(viewerModelLocation("file", "previous", null, "watch"))
        assertEquals("file", viewerModelLocation("file", "file", null, "watch"))
        assertEquals("watch", viewerModelLocation(null, null, null, "watch"))
        assertEquals("scan", viewerModelLocation(null, null, "scan", "watch"))
        assertEquals("url", viewerModelLocation(null, "url", null, "watch"))
    }

    @Test fun `home offers recovery on a failed model or capture and on a stalled first frame`() {
        assertEquals(HomeStage.Loading, resolveHomeStage(ready = false, failed = false, timedOut = false))
        assertEquals(HomeStage.Error, resolveHomeStage(ready = false, failed = true, timedOut = false))
        assertEquals(HomeStage.Error, resolveHomeStage(ready = false, failed = false, timedOut = true))
        assertEquals(HomeStage.Ready, resolveHomeStage(ready = true, failed = false, timedOut = true))
    }

    @Test fun `AR needs the visible model a handoff and confirmed support`() {
        assertFalse(canViewInAr(false, true, true))
        assertFalse(canViewInAr(true, null, true))
        assertFalse(canViewInAr(true, false, true))
        assertFalse(canViewInAr(true, true, false))
        assertTrue(canViewInAr(true, true, true))
    }

    @Test fun `idle Back belongs to navigation and only standalone Back restores a model`() {
        val idle = ViewerPanels(animationBarOpen = false, listOf("Animation 1"), sheetVisible = false)
        assertFalse(idle.backEnabled(standalone = true, modelSwapped = false))
        assertTrue(idle.backEnabled(standalone = true, modelSwapped = true))
        assertFalse(idle.backEnabled(standalone = false, modelSwapped = false))
        assertFalse(idle.backEnabled(standalone = false, modelSwapped = true))
    }

    @Test fun `first Back after Animate then Car Concept restores the watch`() {
        fun afterAnimate(clips: List<String>) =
            ViewerPanels(animationBarOpen = true, clips, sheetVisible = false)

        assertTrue(afterAnimate(listOf("Animation 1")).handlesBack)
        val car = afterAnimate(emptyList())
        assertFalse(car.animationBarVisible)
        assertTrue(car.backEnabled(standalone = true, modelSwapped = true))
        var model = "Car Concept"
        viewerBackAction(
            closePanel = if (car.handlesBack) ({ fail("Invisible animation bar took Back") }) else null,
            previousLevel = { model = "watch" },
            exit = { fail("Left the viewer") },
        )()
        assertEquals("watch", model)
        assertFalse(car.backEnabled(standalone = false, modelSwapped = true))
    }

    @Test fun `Animate stays open between two animated models`() {
        val openOnWatch = animationBarOpenAfterPresentation(wasOpen = true, listOf("Animation 1"))
        assertTrue(animationBarOpenAfterPresentation(openOnWatch, listOf("Walk")))
    }

    @Test fun `returning to the watch after Car Concept leaves Animate closed`() {
        val watchClips = listOf("Animation 1")
        val openOnWatch = animationBarOpenAfterPresentation(wasOpen = true, watchClips)
        val openOnCar = animationBarOpenAfterPresentation(openOnWatch, emptyList())
        assertFalse(openOnCar)
        val openOnReturn = animationBarOpenAfterPresentation(openOnCar, watchClips)
        val panels = ViewerPanels(openOnReturn, watchClips, sheetVisible = false)
        assertFalse(panels.animationBarVisible)
        assertFalse(panels.backEnabled(standalone = true, modelSwapped = false))
    }

    @Test fun `an unanswered unit sheet stops taking Back when the suggestion disappears`() {
        fun takesBack(suggestedUnit: ThreeMfUnit?): Boolean {
            val suggestion = unitSheetSuggestion(
                suggestedUnit, modelPresented = true, unitAnswered = false, qaMode = false,
            )
            val panels = ViewerPanels(animationBarOpen = false, emptyList(), sheetVisible = suggestion != null)
            return panels.backEnabled(standalone = true, modelSwapped = false)
        }

        assertTrue(takesBack(ThreeMfUnit.METER))
        assertFalse(takesBack(null))
    }

    @Test fun `a visible sheet or animation bar takes Back on Home and in the standalone viewer`() {
        val sheet = ViewerPanels(animationBarOpen = true, emptyList(), sheetVisible = true)
        val animatedPick = ViewerPanels(animationBarOpen = true, listOf("Walk"), sheetVisible = false)
        assertTrue(animatedPick.animationBarVisible)
        for (standalone in listOf(false, true)) {
            assertTrue(sheet.backEnabled(standalone, modelSwapped = false))
            assertTrue(animatedPick.backEnabled(standalone, modelSwapped = false))
        }
    }

    @Test fun `Back closes the panel before stepping out of Park or restoring the default model`() {
        val actions = mutableListOf<String>()
        val close = { actions += "panel" }
        val exit = { actions += "exit" }
        for (step in listOf("single", "default")) {
            val previous = { actions += step }
            viewerBackAction(close, previous, exit)()
            viewerBackAction(null, previous, exit)()
        }
        viewerBackAction(null, null, exit)()
        assertEquals(listOf("panel", "single", "panel", "default", "exit"), actions)
    }

    @Test fun `home says animate from the poster to the first live frame`() {
        assertTrue(dockAnimates(emptyList(), home = true, presented = false))
        assertTrue(dockAnimates(listOf("Fly"), home = true, presented = true))
        assertFalse(dockAnimates(emptyList(), home = true, presented = true))
        assertFalse(dockAnimates(emptyList(), home = false, presented = false))
    }
}
