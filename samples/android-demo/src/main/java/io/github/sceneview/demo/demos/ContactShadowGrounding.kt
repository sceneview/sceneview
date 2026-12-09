package io.github.sceneview.demo.demos

import io.github.sceneview.math.Position
import io.github.sceneview.math.Size

/** A fitted subject whose bottom-centre is at the parent's origin, independent of its asset pivot. */
internal data class ContactShadowGrounding(
    val scale: Float,
    val offset: Position,
    val height: Float,
)

/** Apply this pose below the yaw/motion parent, so turning an off-centre asset keeps its base fixed. */
internal fun contactShadowGrounding(
    center: Position,
    halfExtent: Size,
    sizeMeters: Float,
): ContactShadowGrounding {
    val longest = 2f * maxOf(halfExtent.x, halfExtent.y, halfExtent.z)
    val scale = if (longest.isFinite() && longest > 0f) sizeMeters / longest else 1f
    return ContactShadowGrounding(
        scale = scale,
        offset = Position(-center.x * scale, -(center.y - halfExtent.y) * scale, -center.z * scale),
        height = 2f * halfExtent.y * scale,
    )
}
