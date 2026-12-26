package io.github.sceneview.demo

import androidx.compose.ui.graphics.Color
import io.github.sceneview.demo.theme.SceneViewTokens

/**
 * SceneView brand palette, mirrored from `DESIGN.md` — the same tokens the website and docs
 * use. Every 3D demo (spheres, cubes, lines, shapes…) draws from these constants instead of
 * `Color.Red` / `Color.Green` defaults so the rendered scene matches the product identity.
 *
 * Source of truth: `DESIGN.md` → "Colors" table.
 *
 * ```
 * primary        #005bc1   SceneView blue
 * accent         #6446cd   hero-gradient end (purple)
 * tint-light     #a4c1ff   dark-mode primary / light tint
 * tint-soft      #d2a8ff   dark-mode gradient end
 * warning        #f59e0b   highlight — a picked / selected 3D object (token alias)
 * surface-dim    #161B22   dark surface — used for grounding planes
 * ```
 */
object SceneViewColors {
    /** Primary brand blue — #005bc1. The SceneView colour. */
    val Primary = Color(0xFF005BC1)

    /** Hero-gradient end — #6446cd. The purple the brand gradient fades into. */
    val Accent = Color(0xFF6446CD)

    /** Light-tint blue — #a4c1ff. Dark-mode primary, also used as the third ramp colour. */
    val TintLight = Color(0xFFA4C1FF)

    /** Soft-tint purple — #d2a8ff. Dark-mode gradient end, also the fourth ramp colour. */
    val TintSoft = Color(0xFFD2A8FF)

    /**
     * Highlight amber — the colour of a picked or selected 3D object. Not a new colour: it is the
     * existing `warning` accent, [SceneViewTokens.ArOverlay.accentGuidance] (#f59e0b), the closest
     * warm token to DESIGN.md `info`. Warm, so it can never be mistaken for any [Ramp4] swatch,
     * which are all blues and purples.
     */
    val Highlight: Color get() = SceneViewTokens.ArOverlay.accentGuidance

    /** Dark surface — #161B22. Used for ground planes and neutral backdrops in demos. */
    val SurfaceDim = Color(0xFF161B22)

    /**
     * Light neutral — #e9ecef, DESIGN.md `surface-container-highest` (light). A lit floor or
     * plinth that brand-blue objects read against; [SurfaceDim] swallows them.
     */
    val SurfaceLight = Color(0xFFE9ECEF)

    /**
     * Four-colour ramp used whenever a demo needs a palette of distinct but on-brand swatches
     * (PhysicsDemo spheres, GeometryDemo primitives, LinesPathsDemo lines, …). Walks from
     * [Primary] to [TintSoft] so adjacent elements always contrast enough to read.
     */
    val Ramp4 = listOf(Primary, Accent, TintLight, TintSoft)

    /**
     * Face-mesh overlay tint — [Primary] at alpha 0.55.
     *
     * The ARCore face mesh is worn on a live selfie preview that is often backlit and dark. At
     * 0.4 a *lit* mesh's specular sweep — the cue that says "fitted 3D topology" rather than
     * "blue filter" — washes out against it; 0.55 keeps the real face readable underneath while
     * giving the shading something to sit on.
     */
    val FaceMeshOverlay = Primary.copy(alpha = 0.55f)

    /**
     * Semi-transparent TintLight — used for landscape-scale AR geometry (streetscape
     * buildings) where a very low alpha is needed so the camera feed shows through.
     */
    val LandscapeOverlay = TintLight.copy(alpha = 0.3f)
}
