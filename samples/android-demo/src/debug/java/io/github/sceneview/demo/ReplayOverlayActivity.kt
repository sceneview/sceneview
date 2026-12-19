package io.github.sceneview.demo

import android.app.Activity

/** Transparent stand-in for a share sheet. Android owns the host's pause and resume. */
class ReplayOverlayActivity : Activity() {
    override fun onResume() {
        super.onResume()
        window.decorView.postDelayed({ finish() }, 1_000L)
    }
}
