package io.github.sceneview.demo

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.semantics.clearAndSetSemantics

/** The latest intent opts in explicitly; release builds always keep the normal home. */
internal fun resolveQaCleanHomeFrame(
    requested: Boolean,
    debugBuild: Boolean = BuildConfig.DEBUG,
): Boolean = debugBuild && requested

/** Keep placement and measured camera clearances identical while suppressing overlay pixels. */
internal fun Modifier.cleanHomeFrameOverlay(clean: Boolean): Modifier =
    if (clean) drawWithContent {}.clearAndSetSemantics {} else this
