package io.github.sceneview.demo.common

import android.view.View
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** Robolectric normally gives the composition the whole window, with neither bar. */
internal fun ComposeContentTestRule.showCameraTestBars(host: View) {
    val bar = with(density) { 24.dp.roundToPx() }
    val insets = WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, bar, 0, 0))
        .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, bar))
        .build()
    runOnUiThread { ViewCompat.dispatchApplyWindowInsets(host, insets) }
    waitForIdle()
}
