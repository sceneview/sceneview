package io.github.sceneview.demo.demos.internal
import io.github.sceneview.demo.demos.internal.EnglishDemoStrings


import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM unit tests for [RerunSaveUx] — the headless-testable core of the Rerun
 * Debug demo's "Save & Share recording" gating (issue
 * [#2658](https://github.com/sceneview/sceneview/issues/2658)).
 *
 * Pins two behaviours a user hit on a real wireless-debugging device without a
 * sidecar, without needing an emulator:
 *   - the CTA is disabled until the bridge is connected, so it never leads
 *     straight to a failure dialog ([rerunSaveActionUx]);
 *   - a failure never surfaces the bridge's internal reason string
 *     ([rerunSaveFailureMessage]).
 */
class RerunSaveUxTest {

    @Test
    fun `local save and legacy file viewer links cannot be shared`() {
        for (url in listOf(
            null,
            "file:///home/dev/recording.rrd",
            "https://sceneview.dev/rerun/?url=file%3A%2F%2F%2Fhome%2Fdev%2Fa.rrd",
            "https://sceneview.dev/rerun/?url=file:///home/dev/a.rrd",
        )) {
            assertEquals(null, rerunShareableViewerUrl(url))
        }
    }

    @Test
    fun `public HTTPS recording keeps its viewer link`() {
        for (recording in listOf(
            "https%3A%2F%2Fexample.com%2Frecording.rrd",
            "https://example.com/recording.rrd",
        )) {
            val url = "https://sceneview.dev/rerun/?url=$recording"
            assertEquals(url, rerunShareableViewerUrl(url))
        }
    }

    @Test
    fun `missing malformed and unsupported recording URLs cannot be shared`() {
        for (url in listOf(
            "",
            "not a URL",
            "https://sceneview.dev/rerun/",
            "https://sceneview.dev/rerun/?url=%zz",
            "https://sceneview.dev/rerun/?url=http://example.com/recording.rrd",
            "https://sceneview.dev/rerun/?url=https:///recording.rrd",
            "https://sceneview.dev/rerun/?url=https://example.com/model.glb",
            "http://sceneview.dev/rerun/?url=https://example.com/recording.rrd",
        )) {
            assertEquals(null, rerunShareableViewerUrl(url))
        }
    }

    // ── rerunSaveActionUx: connection gating ────────────────────────────────

    @Test
    fun `disconnected disables the button and states why inline`() {
        val ux = rerunSaveActionUx(EnglishDemoStrings, sharing = false, isConnected = false)
        assertFalse("save must be disabled with no reachable sidecar", ux.enabled)
        assertTrue(
            "the disabled label must name the reason so the CTA isn't a mystery",
            ux.label.contains("connect a computer", ignoreCase = true),
        )
    }

    @Test
    fun `connected and idle enables the normal save action`() {
        val ux = rerunSaveActionUx(EnglishDemoStrings, sharing = false, isConnected = true)
        assertTrue("save must be enabled once the sidecar is connected", ux.enabled)
        assertEquals("Save & Share recording", ux.label)
    }

    @Test
    fun `in-flight save is disabled and beats the connected state`() {
        // `sharing` wins over `isConnected` — no double-tap while a save is in flight.
        val ux = rerunSaveActionUx(EnglishDemoStrings, sharing = true, isConnected = true)
        assertFalse(ux.enabled)
        assertEquals("Saving on your computer…", ux.label)
    }

    // ── rerunSaveFailureMessage: never leak internal jargon ─────────────────

    @Test
    fun `bridge not-connected reason is replaced with actionable setup copy`() {
        // The exact internal string RerunBridge returns when it isn't connected.
        val msg = rerunSaveFailureMessage(EnglishDemoStrings, "bridge not connected — call connect() first")
        assertFalse(
            "must not leak the internal 'call connect() first' jargon",
            msg.contains("connect()"),
        )
        assertTrue(
            "must point the user at the recorder script / adb reverse setup",
            msg.contains("adb reverse") && msg.contains("rerun-bridge.py"),
        )
    }

    @Test
    fun `control write failed reason never reaches the UI`() {
        val msg = rerunSaveFailureMessage(EnglishDemoStrings, "control write failed: Broken pipe")
        assertFalse(msg.contains("control write failed"))
        assertFalse(msg.contains("Broken pipe"))
        assertTrue(msg.contains("adb reverse"))
    }

    @Test
    fun `null and blank reasons degrade to the setup explanation`() {
        for (reason in listOf(null, "", "   ")) {
            val msg = rerunSaveFailureMessage(EnglishDemoStrings, reason)
            assertTrue("reason=$reason should still be actionable", msg.contains("adb reverse"))
        }
    }

    @Test
    fun `live-mode sidecar gets its own targeted message`() {
        val msg = rerunSaveFailureMessage(EnglishDemoStrings, "sidecar is in live mode; restart with --save")
        assertTrue("live-mode failure must mention --save", msg.contains("--save"))
        assertFalse("still no internal jargon", msg.contains("connect()"))
    }
}
