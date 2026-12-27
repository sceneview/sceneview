// Split out of NodeEditingOverlay.kt so each file's single top-level class matches its name
// (detekt MatchingDeclarationName) — same package, so imports are unaffected.
package io.github.sceneview.gesture

import androidx.compose.ui.graphics.Color

/**
 * Colors used by [NodeEditingOverlay].
 *
 * The camera image can be bright or dark in either theme. The default blue contrasts
 * with both black and white. The overlay outlines each mark in a contrasting color
 * derived from its tint, including custom colors.
 */
data class NodeEditingOverlayColors(
    /** Rotation ring / arc and active-gesture accents. */
    val accent: Color = Color(0xFF6288FF),
    /** Selection ring (gesture-idle). */
    val selection: Color = Color.White,
    /** Badge pill background — near-opaque dark scrim over the camera feed. */
    val badgeBackground: Color = Color(0xE6000000),
    /** Badge pill hairline. */
    val badgeBorder: Color = Color(0x29FFFFFF),
    /** Badge text. */
    val badgeText: Color = Color.White,
    /** Border/text tint while the pinch is pressing against `editableScaleRange`. */
    val limit: Color = Color(0xFFFFB4AB),
    /** Soft contact shadow under the node while dragging. */
    val shadow: Color = Color(0x80000000),
)
