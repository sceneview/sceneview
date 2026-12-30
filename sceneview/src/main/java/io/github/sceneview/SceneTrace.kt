package io.github.sceneview

import android.os.Trace

/** Synchronous work only. Use constant section names so traces never include an app's asset paths. */
internal inline fun <T> traceScene(name: String, block: () -> T): T {
    Trace.beginSection(name)
    try {
        return block()
    } finally {
        Trace.endSection()
    }
}
