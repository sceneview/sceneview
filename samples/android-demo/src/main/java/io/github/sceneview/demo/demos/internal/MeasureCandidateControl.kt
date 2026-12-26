package io.github.sceneview.demo.demos.internal

/** The aim on screen, replaced at every camera frame: what the add button commits. */
internal class MeasureCandidateControl<T> {
    var current: T? = null
        private set

    fun update(candidate: T?) { current = candidate }
}
