package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoStrings
import java.net.URI
import java.net.URLDecoder

/*
 * The Rerun demo's "Save & Share recording" to a computer: offered only while one is connected,
 * since a save can only fail without it, and a failed save says what to do next.
 */

/** Derived on-screen state of the "Save & Share recording" button. */
data class RerunSaveActionUx(
    val label: String,
    val enabled: Boolean,
)

/** A save in flight comes first; without a computer, the disabled button's label says why. */
fun rerunSaveActionUx(strings: DemoStrings, sharing: Boolean, isConnected: Boolean): RerunSaveActionUx = when {
    sharing -> RerunSaveActionUx(label = strings.get(R.string.ui_saving_on_your_computer), enabled = false)
    !isConnected -> RerunSaveActionUx(label = strings.get(R.string.ui_connect_a_computer_to_save), enabled = false)
    else -> RerunSaveActionUx(label = strings.get(R.string.ui_save_share_recording), enabled = true)
}

/** Only offer viewer links backed by HTTPS recordings, including with older sidecars. */
internal fun rerunShareableViewerUrl(viewerUrl: String?): String? = runCatching {
    val viewer = URI(viewerUrl ?: return null)
    if (!viewer.scheme.equals("https", ignoreCase = true) || viewer.host == null) return null
    val encodedRecording = viewer.rawQuery.orEmpty().split('&')
        .firstOrNull { it.startsWith("url=") }?.substringAfter('=') ?: return null
    val recording = URI(URLDecoder.decode(encodedRecording, "UTF-8"))
    viewerUrl.takeIf {
        recording.scheme.equals("https", ignoreCase = true) && recording.host != null &&
            recording.path.orEmpty().endsWith(".rrd", ignoreCase = true)
    }
}.getOrNull()

/**
 * What the "Couldn't save" dialog says for a [io.github.sceneview.ar.rerun.RerunBridge.ShareResult.reason].
 * Never the reason itself, written for developers (`"call connect() first"`, `"control write failed: …"`):
 * every failure reads as the setup to check, except a recorder reached but started without `--save`.
 */
fun rerunSaveFailureMessage(strings: DemoStrings, reason: String?): String {
    val r = reason.orEmpty()
    return when {
        r.contains("live mode", ignoreCase = true) || r.contains("--save", ignoreCase = true) ->
            strings.get(R.string.ui_the_recorder_on_your_computer_was_started_without_save_so_it_can)

        else ->
            strings.get(R.string.ui_the_phone_lost_its_connection_to_the_recorder_on_your_computer_pl)
    }
}
