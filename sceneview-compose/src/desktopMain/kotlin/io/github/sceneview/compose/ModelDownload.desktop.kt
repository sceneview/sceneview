package io.github.sceneview.compose

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executor

// On JDK 21, disconnect can wait for the HTTP body's read lock. Interrupting a virtual
// thread closes its socket and releases that lock even if the server never sends another byte.
internal actual val modelDownloadDispatcher: CoroutineDispatcher =
    Executor { Thread.startVirtualThread(it) }.asCoroutineDispatcher()
