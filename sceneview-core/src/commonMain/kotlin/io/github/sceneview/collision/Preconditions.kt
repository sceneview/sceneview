// Derived from Google Sceneform (Apache-2.0), modified by the SceneView contributors.
package io.github.sceneview.collision

/**
 * Static convenience methods that help a method or constructor check whether it was invoked
 * correctly.
 */
object Preconditions {
    fun <T> checkNotNull(reference: T?): T {
        if (reference == null) {
            throw NullPointerException()
        }
        return reference
    }

    fun <T> checkNotNull(reference: T?, errorMessage: Any): T {
        if (reference == null) {
            throw NullPointerException(errorMessage.toString())
        }
        return reference
    }

    fun checkElementIndex(index: Int, size: Int) {
        checkElementIndex(index, size, "index")
    }

    fun checkElementIndex(index: Int, size: Int, desc: String) {
        if (index < 0 || index >= size) {
            throw IndexOutOfBoundsException(badElementIndex(index, size, desc))
        }
    }

    fun checkState(expression: Boolean) {
        if (!expression) {
            throw IllegalStateException()
        }
    }

    fun checkState(expression: Boolean, errorMessage: Any?) {
        if (!expression) {
            throw IllegalStateException(errorMessage.toString())
        }
    }

    private fun badElementIndex(index: Int, size: Int, desc: String): String = when {
        index < 0 -> "$desc ($index) must not be negative"
        size < 0 -> throw IllegalArgumentException("negative size: $size")
        else -> "$desc ($index) must be less than size ($size)"
    }
}
