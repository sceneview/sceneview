package io.github.sceneview.splat

import androidx.compose.runtime.Composable
import io.github.sceneview.core.splat.SplatCloud

/**
 * Load a scan from an asset, file or URL. Delegates to [io.github.sceneview.rememberSplatCloud].
 * Its String overload remains more specific when both packages are imported with a star.
 */
@Composable
fun rememberSplatCloud(fileLocation: CharSequence): SplatCloud? =
    io.github.sceneview.rememberSplatCloud(fileLocation.toString())
