package io.github.sceneview.demo.ui.viewer

/** Only the standalone viewer resets entrance progress; home stays at one on every frame. */
internal fun holdViewerRecenter(isHomeScene: Boolean, qaMode: Boolean): Boolean = !isHomeScene && !qaMode
