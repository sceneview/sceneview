package io.github.sceneview.demo.demos

import io.github.sceneview.math.Position
import io.github.sceneview.math.Size

/**
 * Tight scene-space bounds measured from all 162,766 decoded POSITION vertices of Car Concept.
 * gltfio rotates each primitive's accessor AABB instead, putting its lower face 0.159 m below
 * the wheel contact. Grounding that loose box leaves the rendered tyres 17 mm above the floor
 * at the preview's scale. Keep these measurements tied to the GLB by ContactShadowGroundingTest.
 */
internal val CONTACT_CAR_BOUNDS_MIN = Position(-1.2714083f, -0.0002410775f, -1.9402312f)
internal val CONTACT_CAR_BOUNDS_MAX = Position(1.2709127f, 1.1486551f, 2.4171548f)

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
    val scale = sizeMeters / (2f * maxOf(halfExtent.x, halfExtent.y, halfExtent.z))
    return ContactShadowGrounding(
        scale = scale,
        offset = Position(-center.x * scale, -(center.y - halfExtent.y) * scale, -center.z * scale),
        height = 2f * halfExtent.y * scale,
    )
}
