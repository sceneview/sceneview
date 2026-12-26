package io.github.sceneview.ar

import com.google.ar.core.Config
import io.github.sceneview.ar.camera.usesModelDepth
import io.github.sceneview.ar.scene.SceneUnderstanding
import io.github.sceneview.ar.scene.applyModelDepthOcclusion
import io.github.sceneview.ar.scene.resolvePlaneVisibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ARPlaneDepthModeDecisionTest {
    @Test
    fun `tap placement and two drag adjustments leave the session depth key unchanged`() {
        fun PlacementPlaneGuide.depthKey() = planeDepthConfigurationKey(
            depthMode = null,
            planeDepthOcclusion = true,
            planesVisible = resolvePlaneVisibility(enabled, sceneUnderstanding = null),
        )

        val discovery = placementPlaneGuide(true, true, placedCount = 0)
        assertTrue(discovery.visible)
        val initial = discovery.depthKey()
        assertEquals(Config.DepthMode.AUTOMATIC, initial.resolve { true })
        assertTrue(initial.planeOnly)
        val gate = ChangeGate(initial)

        // First placement, then two drag/release cycles.
        for (dragging in listOf(false, true, false, true, false)) {
            val guide = placementPlaneGuide(true, true, placedCount = 1, isDragging = dragging)
            assertEquals(dragging, guide.visible)
            assertFalse(gate.shouldApply(guide.depthKey()))
        }

        // An actual host opt-out is a new request. A running session keeps its depth (see below).
        val disabled = placementPlaneGuide(false, true, placedCount = 1, isDragging = true)
        assertFalse(disabled.visible)
        assertTrue(gate.shouldApply(disabled.depthKey()))
        assertEquals(Config.DepthMode.DISABLED, disabled.depthKey().resolve { true })
    }

    @Test
    fun `hiding the marks after a placement never switches a running session's depth off`() {
        // ARSceneView(planeRenderer = anchor == null), as docs/docs/performance.md shows it.
        fun request(placed: Boolean) = planeDepthConfigurationKey(
            depthMode = null,
            planeDepthOcclusion = true,
            planesVisible = resolvePlaneVisibility(planeRenderer = !placed, sceneUnderstanding = null),
        )

        var depth = request(placed = false).resolve { true }
        assertEquals(Config.DepthMode.AUTOMATIC, depth)
        for (placed in listOf(true, false, true)) {
            val change = request(placed).onRunningSession(depth) { true }
            assertFalse("ARCore can crash in ms_depth on this configure()", change.reconfigure)
            assertEquals(Config.DepthMode.AUTOMATIC, change.mode)
            // Still the marks' depth: it must not start to occlude models or catch drags.
            assertTrue(change.planeOnly)
            assertFalse(usesModelDepth(true, false, change.planeOnly))
            depth = change.mode
        }
    }

    @Test
    fun `no implicit request ever switches a running session's depth off`() {
        for (current in Config.DepthMode.values()) {
            for (occlusion in listOf(false, true)) {
                for (visible in listOf(false, true)) {
                    val change = planeDepthConfigurationKey(null, occlusion, visible).onRunningSession(current) { true }
                    if (current != Config.DepthMode.DISABLED) {
                        assertTrue("$current $occlusion $visible", change.mode != Config.DepthMode.DISABLED)
                    }
                }
            }
        }
        // Marks that were never shown leave depth off.
        val hidden = planeDepthConfigurationKey(null, true, planesVisible = false)
        assertEquals(
            LiveDepthChange(Config.DepthMode.DISABLED, reconfigure = false, planeOnly = false),
            hidden.onRunningSession(Config.DepthMode.DISABLED) { error("Hidden marks never probe depth") },
        )
    }

    @Test
    fun `a typed mode or a callback still decides on a running session`() {
        val typed = planeDepthConfigurationKey(Config.DepthMode.DISABLED, true)
        assertEquals(
            LiveDepthChange(Config.DepthMode.DISABLED, reconfigure = true, planeOnly = false),
            typed.onRunningSession(Config.DepthMode.AUTOMATIC) { true },
        )
        val callback = planeDepthConfigurationKey(null, true, hasSessionConfiguration = true)
        assertEquals(
            LiveDepthChange(Config.DepthMode.DISABLED, reconfigure = true, planeOnly = false),
            callback.onRunningSession(Config.DepthMode.AUTOMATIC) { true },
        )
    }

    @Test
    fun `ARSceneView asks the running-session rule before it touches ARCore's depth`() {
        val source = File("src/main/java/io/github/sceneview/ar/ARSceneView.kt").readText()
        val effect = source.substringAfter("LaunchedEffect(depthRequest) {").substringBefore("val instantPlacementModeGate")
        assertTrue(effect.contains("val change = depthRequest.onRunningSession(session.config.depthMode)"))
        assertTrue(effect.substringBefore("val applied = session.configure").trimEnd().endsWith("if (change.reconfigure) {"))
        // A depth mode ARCore refuses leaves the flag of the mode that still runs.
        assertTrue(
            effect.substringAfter("if (!applied) return@LaunchedEffect")
                .contains("session.planeOnlyDepth = change.planeOnly")
        )
    }

    @Test
    fun `hidden marks never probe depth including the front camera face flow`() {
        for (renderer in listOf(false, true)) {
            for (group in listOf(null, SceneUnderstanding.Full, SceneUnderstanding.Minimal)) {
                val visible = resolvePlaneVisibility(renderer, group)
                val request = planeDepthConfigurationKey(null, true, visible)
                var probes = 0
                val mode = request.resolve {
                    probes++
                    true
                }
                assertEquals(if (visible) 1 else 0, probes)
                assertEquals(if (visible) Config.DepthMode.AUTOMATIC else Config.DepthMode.DISABLED, mode)
            }
        }
        val face = planeDepthConfigurationKey(null, true, planesVisible = false, hasSessionConfiguration = true)
        assertEquals(Config.DepthMode.DISABLED, face.resolve { error("Front camera depth probe") })
    }

    @Test
    fun `implicit automatic never supplies camera depth even with grouped or custom flags on`() {
        val implicit = planeDepthConfigurationKey(null, true)
        val explicit = planeDepthConfigurationKey(Config.DepthMode.AUTOMATIC, true)
        assertEquals(implicit.resolve { true }, explicit.resolve { true })
        for (group in listOf(null, SceneUnderstanding(), SceneUnderstanding.Full, SceneUnderstanding(occlusion = false))) {
            var streamFlag = true
            applyModelDepthOcclusion(group) { streamFlag = it }
            for (people in listOf(false, true)) {
                assertFalse(usesModelDepth(streamFlag, people, implicit.planeOnly))
                assertEquals(streamFlag || people, usesModelDepth(streamFlag, people, explicit.planeOnly))
            }
        }
    }

    @Test
    fun `callback receives disabled baseline and retains its mode through visibility changes`() {
        val callback = planeDepthConfigurationKey(null, true, hasSessionConfiguration = true)
        assertEquals(Config.DepthMode.DISABLED, callback.resolve { true })
        assertTrue(callback.callbackOwnsDepth)
        assertTrue(usesModelDepth(true, false, callback.planeOnly))
        assertEquals(callback, planeDepthConfigurationKey(null, false, false, true))
        val gate = ChangeGate(planeDepthConfigurationKey(null, true, planesVisible = true))
        assertTrue(gate.shouldApply(planeDepthConfigurationKey(null, true, planesVisible = false)))
        assertTrue(gate.shouldApply(callback))
    }

    @Test
    fun `implicit plane depth preserves both previous model occlusion values without a write`() {
        assertEquals(Config.DepthMode.AUTOMATIC, resolvePlaneDepthMode(null, true, true))
        for (previous in listOf(false, true)) {
            var modelOcclusion = previous
            var writes = 0
            // Run the same rule ARSceneView runs on recomposition while plane depth toggles.
            for (planes in listOf(true, false, true)) {
                resolvePlaneDepthMode(null, true, planes)
                applyModelDepthOcclusion(null) { modelOcclusion = it; writes++ }
                assertEquals(previous, modelOcclusion)
            }
            assertEquals("Implicit plane depth cannot touch a custom stream", 0, writes)
        }
    }

    @Test
    fun `explicit grouped model occlusion wins independently of every plane depth request`() {
        for (requested in listOf(null) + Config.DepthMode.values()) {
            for (planes in listOf(false, true)) {
                for (optIn in listOf(false, true)) {
                    resolvePlaneDepthMode(requested, true, planes)
                    var modelOcclusion = !optIn
                    applyModelDepthOcclusion(SceneUnderstanding(occlusion = optIn)) {
                        modelOcclusion = it
                    }
                    assertEquals(optIn, modelOcclusion)
                }
            }
        }
    }

    @Test
    fun `plane-only toggles preserve callback-disabled depth with an explicit automatic request`() {
        val requested = Config.DepthMode.AUTOMATIC
        val gate = ChangeGate(planeDepthConfigurationKey(requested, true))
        // sessionConfiguration overrides the typed AUTOMATIC request on session creation.
        var configured = Config.DepthMode.DISABLED
        var reconfigurations = 0
        listOf(true, false, true).forEach { planeOcclusion ->
            if (gate.shouldApply(planeDepthConfigurationKey(requested, planeOcclusion))) {
                configured = resolvePlaneDepthMode(requested, true, planeOcclusion)
                reconfigurations++
            }
            assertEquals(Config.DepthMode.DISABLED, configured)
        }
        assertEquals(0, reconfigurations)
    }

    @Test
    fun `plane flag never reconfigures any unchanged explicit depth mode`() {
        Config.DepthMode.values().forEach { requested ->
            val gate = ChangeGate(planeDepthConfigurationKey(requested, true))
            assertFalse(gate.shouldApply(planeDepthConfigurationKey(requested, true, planesVisible = false)))
            assertFalse(gate.shouldApply(planeDepthConfigurationKey(requested, false)))
            assertFalse(gate.shouldApply(planeDepthConfigurationKey(requested, true)))
        }
    }

    @Test
    fun `implicit depth still follows plane toggles and genuine typed changes still apply`() {
        val gate = ChangeGate(planeDepthConfigurationKey(null, true))
        assertFalse(gate.shouldApply(planeDepthConfigurationKey(null, true)))
        assertTrue(gate.shouldApply(planeDepthConfigurationKey(null, false)))
        assertTrue(gate.shouldApply(planeDepthConfigurationKey(null, true)))
        assertTrue(gate.shouldApply(planeDepthConfigurationKey(Config.DepthMode.AUTOMATIC, true)))
        assertFalse(gate.shouldApply(planeDepthConfigurationKey(Config.DepthMode.AUTOMATIC, false)))
        assertTrue(gate.shouldApply(planeDepthConfigurationKey(Config.DepthMode.DISABLED, false)))
        assertTrue(gate.shouldApply(planeDepthConfigurationKey(null, false)))
    }

    @Test
    fun `implicit depth follows support and plane opt-out`() {
        listOf(
            Triple(true, true, Config.DepthMode.AUTOMATIC),
            Triple(true, false, Config.DepthMode.DISABLED),
            Triple(false, true, Config.DepthMode.DISABLED),
            Triple(false, false, Config.DepthMode.DISABLED),
        ).forEach { (automaticDepthSupported, planeDepthOcclusion, expected) ->
            assertEquals(
                "supported=$automaticDepthSupported, planeDepthOcclusion=$planeDepthOcclusion",
                expected,
                resolvePlaneDepthMode(
                    requestedDepthMode = null,
                    automaticDepthSupported = automaticDepthSupported,
                    planeDepthOcclusion = planeDepthOcclusion,
                ),
            )
        }
    }

    @Test
    fun `every explicit depth mode wins across support and plane opt-out`() {
        Config.DepthMode.values().forEach { requestedDepthMode ->
            listOf(true, false).forEach { automaticDepthSupported ->
                listOf(true, false).forEach { planeDepthOcclusion ->
                    assertEquals(
                        "requested=$requestedDepthMode, supported=$automaticDepthSupported, " +
                            "planeDepthOcclusion=$planeDepthOcclusion",
                        requestedDepthMode,
                        resolvePlaneDepthMode(
                            requestedDepthMode = requestedDepthMode,
                            automaticDepthSupported = automaticDepthSupported,
                            planeDepthOcclusion = planeDepthOcclusion,
                        ),
                    )
                }
            }
        }
    }
}
