package io.github.sceneview.demo.ui.viewer

import android.util.Log
import io.github.sceneview.demo.BuildConfig
import io.github.sceneview.math.Position

/** Distances are orbit radii in scene units; `after` is the accepted flight destination. */
internal fun traceDoubleTap(screen: String, closeUp: Boolean, before: Float, after: Float, target: Position) {
    if (BuildConfig.DEBUG) {
        Log.d("SVDoubleTap", "screen=$screen decision=${if (closeUp) "closeUp" else "home"} " +
            "before=$before after=$after target=(${target.x},${target.y},${target.z})")
    }
}
