package io.github.sceneview.compose

/** What loading this source was doing, as [SceneViewerError.message] and the log say it. */
internal fun ModelSource.loadDescription(): String = when (this) {
    is ModelSource.Asset -> "loading asset '$path'"
    is ModelSource.Bytes -> "parsing ${bytes.size} in-memory bytes"
    is ModelSource.Url -> "downloading $url"
}
