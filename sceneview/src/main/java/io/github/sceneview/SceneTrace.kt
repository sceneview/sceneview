package io.github.sceneview

import android.os.Trace

/**
 * Synchronous work only: `crossinline` refuses a suspending call, which could end the section on
 * another thread. Use constant section names so traces never include an app's asset paths.
 */
internal inline fun <T> traceScene(name: String, crossinline block: () -> T): T {
    Trace.beginSection(name)
    try {
        return block()
    } finally {
        Trace.endSection()
    }
}
