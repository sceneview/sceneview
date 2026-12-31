package io.github.sceneview.node

/**
 * Adds [step] to what [Node.internalOnFrame] runs on each frame, after what is already there, and
 * returns what takes it out again.
 *
 * `internalOnFrame` is one slot, and two components can want it on the same node: a
 * `rememberModelAnimationState` and a `PhysicsNode`. Each used to save the slot, wrap it, and put
 * the saved value back when it left. Leaving in the order they came then dropped the one that
 * stayed. Here a step that leaves under another one only stops running, and is unlinked once the
 * steps above it have left too.
 */
internal fun Node.addInternalFrameStep(step: (frameTimeNanos: Long) -> Unit): () -> Unit {
    val link = InternalFrameStep(previous = internalOnFrame, step = step)
    internalOnFrame = link
    return {
        link.removed = true
        var top = internalOnFrame
        while (top is InternalFrameStep && top.removed) top = top.previous
        internalOnFrame = top
    }
}

private class InternalFrameStep(
    val previous: ((Long) -> Unit)?,
    private val step: (Long) -> Unit,
) : (Long) -> Unit {
    var removed = false

    override fun invoke(frameTimeNanos: Long) {
        previous?.invoke(frameTimeNanos)
        if (!removed) step(frameTimeNanos)
    }
}
