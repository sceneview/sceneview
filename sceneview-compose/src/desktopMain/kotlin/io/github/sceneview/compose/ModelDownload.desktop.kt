package io.github.sceneview.compose

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.IO_PARALLELISM_PROPERTY_NAME
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.Executor

private const val MAX_DESKTOP_DOWNLOADS = 64
private val desktopDownloadPermits = downloadPermits(System.getProperty(IO_PARALLELISM_PROPERTY_NAME))

internal fun downloadPermits(ioParallelism: String?): Semaphore =
    Semaphore(minOf(ioParallelism?.toInt() ?: MAX_DESKTOP_DOWNLOADS, MAX_DESKTOP_DOWNLOADS))

internal suspend fun fetchDesktopModelBytes(url: String, permits: Semaphore = desktopDownloadPermits): ByteArray =
    permits.withPermit { fetchModelBytes(url) }

// On JDK 21, disconnect can wait for the HTTP body's read lock. Interrupting a virtual
// thread closes its socket and releases that lock even if the server never sends another byte.
internal actual val modelDownloadDispatcher: CoroutineDispatcher =
    Executor { Thread.startVirtualThread(it) }.asCoroutineDispatcher()
