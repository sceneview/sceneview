package io.github.sceneview.math

/**
 * Computes the `centerOrigin` translation: the offset that moves the point of a model's
 * bounding box selected by [origin] (normalized AABB coordinates, `-1..1` per axis, `0` = AABB
 * center) onto the node's local origin.
 *
 * The anchor point in unscaled model space is `center + origin * halfExtent`; negating it and
 * applying the node [scale] yields the parent-space translation that cancels it out. Using the
 * AABB [center] (not just the extents) makes the alignment correct for assets whose bounding
 * box is not authored centered on their pivot.
 *
 * `ModelNode.centerOrigin` calls this on Android and on the web. SceneViewSwift does not depend on
 * this module: its `centerOriginTranslation` is a copy, and both test suites check the same table of
 * values.
 */
fun centerOriginTranslation(
    center: Position,
    halfExtent: Size,
    scale: Scale,
    origin: Position
): Position = -(center + origin * halfExtent) * scale
