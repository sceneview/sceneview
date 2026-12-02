package io.github.sceneview.geometries

/**
 * The production buffer allocation path, independent of JNI so tests can use fake GPU handles.
 * Matching layouts upload into the very same [buffers]; a changed layout allocates once and
 * publishes the replacement before notifying consumers. Failed allocations leave state intact.
 */
internal class GeometryBufferAllocation<B>(
    layout: GeometryBufferLayout,
    buffers: B,
) {
    var layout: GeometryBufferLayout = layout
        private set
    var buffers: B = buffers
        private set

    fun update(
        layout: GeometryBufferLayout,
        upload: (B) -> Unit,
        allocate: () -> B,
        onReplaced: (previous: B, current: B) -> Unit,
    ) {
        if (layout == this.layout) {
            upload(buffers)
        } else {
            val replacement = allocate()
            val previous = buffers
            buffers = replacement
            this.layout = layout
            onReplaced(previous, replacement)
        }
    }
}
