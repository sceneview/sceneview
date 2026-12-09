package io.github.sceneview.compose

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

internal actual val modelDownloadDispatcher: CoroutineDispatcher = Dispatchers.IO
