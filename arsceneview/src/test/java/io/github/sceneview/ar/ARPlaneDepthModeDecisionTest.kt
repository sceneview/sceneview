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

        // An actual host opt-out still releases implicit depth.
        val disabled = placementPlaneGuide(false, true, placedCount = 1, isDragging = true)
        assertFalse(disabled.visible)
        assertTrue(gate.shouldApply(disabled.depthKey()))
        assertEquals(Config.DepthMode.DISABLED, disabled.depthKey().resolve { true })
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
