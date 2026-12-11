// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q04 of the 2026-12-09 agent measurement. Claude Sonnet 5.5, with no tools or
// project context, was asked: "Sceneform is deprecated. What should I use instead for AR on Android?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: fillMaxSize, Composable, Modifier, Engine, ARScene, ModelLoader.
// - Private stub engine: Engine.
// - Private stub modelLoader: ModelLoader.
// - Composable wrapper SonnetQ04Fixture().
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.sonnet.q04

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.google.android.filament.Engine
import io.github.sceneview.ar.ARScene
import io.github.sceneview.loaders.ModelLoader

@Composable
private fun SonnetQ04Fixture() {
    ARScene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        planeRenderer = true,
        onSessionUpdated = { session, frame -> /* ... */ }
    )
}

private lateinit var engine: Engine

private lateinit var modelLoader: ModelLoader
