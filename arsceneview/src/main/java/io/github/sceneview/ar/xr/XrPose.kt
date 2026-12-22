package io.github.sceneview.ar.xr

import io.github.sceneview.math.Position

/** Reads an XR pose's translation reflectively, returning `null` for an unreadable pose. */
internal fun Any.readPosePosition(): Position? = runCatching {
    val translation = javaClass.getMethod("getTranslation").invoke(this)
    val x = translation.javaClass.getMethod("getX").invoke(translation) as Float
    val y = translation.javaClass.getMethod("getY").invoke(translation) as Float
    val z = translation.javaClass.getMethod("getZ").invoke(translation) as Float
    Position(x = x, y = y, z = z)
}.getOrNull()
