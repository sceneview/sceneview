@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.sceneview.demo.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import io.github.sceneview.demo.R
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.sample.ui.StudioSliderColors
import io.github.sceneview.sample.ui.StudioSliderDefaults

/**
 * Liquid-glass chrome for surfaces that float over a live 3D / AR viewport
 * (`DESIGN.md` "Liquid Glass", button-glass row; `final-spec.md` §3).
 *
 * Theme-independent by design: the scene underneath is media, so the chrome is
 * white-on-media in both light and dark. There is deliberately **no blur** — the
 * viewport is a `SurfaceView`, which a Compose render effect cannot sample, so a
 * blur would read as a grey smear over black. An 8 % white fill plus a 1 dp 8 %
 * white border is what survives that constraint.
 *
 * Every colour and size here is a [SceneViewTokens] token.
 */
/**
 * `over-media-edge` — the two-band boundary of a control that floats over live media.
 *
 * WCAG 1.4.11 asks 3:1 for the visual information needed to identify a component. A
 * single white line cannot deliver that over a camera frame, because the frame is not a
 * colour we chose: 36 % white is 1.4:1 on a white wall, and 75 % black is 1.5:1 on a night
 * scene. Two adjacent bands can, because the room can only lose to one of them at a time —
 * the white ring carries the dark grounds, the black halo carries the bright ones.
 *
 * Both are painted **outside** the element's fill, which is the other half of the fix.
 * `Modifier.border` strokes inside the bounds, over the element's own 14 % white glass:
 * white-on-glass is 1.03:1, so the old border was invisible by construction whatever its
 * opacity. Here the ring straddles the boundary (half on the fill, half on the media) and
 * the halo sits entirely on the media, 1 dp further out.
 *
 * Apply it **before** any `clip`/`background` in the chain — it draws past the layout
 * bounds on purpose, and a clip earlier in the chain would cut the halo off:
 *
 * ```
 * Modifier.overMediaEdge(shape).clip(shape).background(SceneViewTokens.Glass.surface)
 * ```
 */
fun Modifier.overMediaEdge(
    shape: Shape,
    ring: Color = SceneViewTokens.Glass.edgeRing,
    halo: Color = SceneViewTokens.Glass.edgeHalo,
): Modifier = drawWithContent {
    drawContent()
    val band = SceneViewTokens.Glass.edgeWidth.toPx()
    drawOutline(
        outline = shape.createOutline(size, layoutDirection, this),
        color = ring,
        style = Stroke(width = band),
    )
    translate(left = -band, top = -band) {
        drawOutline(
            outline = shape.createOutline(
                Size(size.width + 2 * band, size.height + 2 * band),
                layoutDirection,
                this,
            ),
            color = halo,
            style = Stroke(width = band),
        )
    }
}

/**
 * What a glass element paints under itself when nothing else says. `DemoScaffold` provides a
 * ground cut to each control's outline, leaving the surrounding scene and its overlays clear.
 */
val LocalGlassGround = compositionLocalOf { Color.Transparent }

/** [ground] is painted under the translucent glass, inside the same shape. */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(SceneViewTokens.Radius.full),
    ground: Color = LocalGlassGround.current,
    content: @Composable () -> Unit,
) {
    val chrome = LocalStageChrome.current
    Box(
        modifier = modifier
            .overMediaEdge(shape, chrome.edgeRing, chrome.edgeHalo)
            .clip(shape)
            .background(ground)
            .background(chrome.glass),
        // Centred, not the Box default of top-start (#3835). A caller that raises the
        // surface's minimum size — `GlassActionPill` lifts a 36 dp pill to the 48 dp
        // touch target — got its content pinned to the top 36 dp, 12 dp off the
        // pill's vertical centre. A wrap-content surface is unaffected.
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides chrome.onGlass) {
            content()
        }
    }
}

/**
 * 44 dp glass circle carrying a white icon, inside a 48 dp touch target.
 *
 * [contentDescription] is applied to the clickable node so accessibility and UI
 * automation (Maestro `tapOn: "Navigate back"`) see one button with one label.
 */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    ground: Color = LocalGlassGround.current,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) SceneViewTokens.Motion.pressScale else 1f,
        animationSpec = SceneViewTokens.Motion.spring(),
        label = "glass-press",
    )
    Box(
        modifier = modifier
            .size(SceneViewTokens.Layout.touchTarget)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = false, radius = SceneViewTokens.Glass.iconButtonSize / 2),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            modifier = Modifier
                .size(SceneViewTokens.Glass.iconButtonSize)
                .graphicsLayer { scaleX = scale; scaleY = scale },
            shape = CircleShape,
            ground = ground,
        ) {
            Box(Modifier.size(SceneViewTokens.Glass.iconButtonSize), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = LocalStageChrome.current.onGlass.copy(alpha = if (enabled) 1f else 0.38f),
                )
            }
        }
    }
}

/**
 * 36 dp tall glass pill with 14 dp horizontal padding — the identity pill and
 * any other short, read-only label floating over the scene.
 */
@Composable
fun GlassPill(
    modifier: Modifier = Modifier,
    ground: Color = LocalGlassGround.current,
    content: @Composable RowScope.() -> Unit,
) {
    GlassSurface(modifier = modifier, ground = ground) {
        Row(
            modifier = Modifier
                .heightIn(min = SceneViewTokens.Glass.pillHeight)
                .padding(horizontal = SceneViewTokens.Glass.pillPaddingHorizontal),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/**
 * A [GlassPill] that is a button: glyph + one short label, with the same press
 * spring and the same white-on-media treatment as [GlassIconButton].
 *
 * The pill — not a dock item — is the shape for an action that must stay
 * visible over the scene without claiming one of the four labelled dock slots
 * (`DESIGN.md` "Floating Dock": at most four items plus the accent). [icon] is
 * replaced by an indeterminate spinner while [loading], so the pill neither
 * resizes nor greys out while the action resolves.
 *
 * [contentDescription] is the accessible name and defaults to [label]; pass the
 * longer phrase when the visible label is a shortened one.
 *
 * [subject], when set, leads the label as "subject · label" and is the part that
 * ellipsizes at large font scales: the status in [label] always stays whole.
 */
@Composable
fun GlassActionPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    progress: Float? = null,
    subject: String? = null,
    contentDescription: String = subject?.let {
        stringResource(R.string.glass_pill_subject_label, it, label)
    } ?: label,
) {
    val accessibleName = contentDescription
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) SceneViewTokens.Motion.pressScale else 1f,
        animationSpec = SceneViewTokens.Motion.spring(),
        label = "glass-pill-press",
    )
    GlassPill(
        modifier = modifier
            .heightIn(min = SceneViewTokens.Layout.touchTarget)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            // Clipped BEFORE the click, so the ripple follows the capsule instead
            // of painting the square bounds `GlassSurface` clips a step later.
            .clip(RoundedCornerShape(SceneViewTokens.Radius.full))
            .clickable(
                interactionSource = interaction,
                indication = ripple(),
                enabled = enabled && !loading,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { this.contentDescription = accessibleName },
    ) {
        Box(
            modifier = Modifier.size(SceneViewTokens.Layout.dockIconSize),
            contentAlignment = Alignment.Center,
        ) {
            if (loading && progress != null) {
                // Determinate once the byte count is known (#3825): a ring that fills says
                // how long is left, which the morphing indicator cannot.
                NarrationProgressRing(
                    progress = progress,
                    modifier = Modifier.size(SceneViewTokens.Layout.dockIconSize),
                    color = LocalStageChrome.current.onGlass,
                    // The track is the `over-media-edge` ring: the same white that outlines every
                    // element over media, so the unfilled arc reads without a new colour.
                    trackColor = LocalStageChrome.current.edgeRing,
                )
            } else if (loading) {
                LoadingIndicator(
                    modifier = Modifier.size(SceneViewTokens.Layout.dockIconSize),
                    color = LocalStageChrome.current.onGlass,
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(SceneViewTokens.Layout.dockIconSize),
                    tint = LocalStageChrome.current.onGlass,
                )
            }
        }
        Spacer(Modifier.size(SceneViewTokens.Space.sm))
        if (subject != null) {
            Text(
                text = subject,
                // Takes only the width it needs, and gives it up first when the pill is too narrow.
                modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.labelLarge,
                color = LocalStageChrome.current.onGlass,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.glass_pill_subject_separator),
                style = MaterialTheme.typography.labelLarge,
                color = LocalStageChrome.current.onGlass,
                maxLines = 1,
            )
        }
        // While loading, the label is the narration of the step in flight (#3825).
        NarrationText(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = LocalStageChrome.current.onGlass,
            maxLines = 1,
        )
    }
}

/** Shared [StudioSliderColors] for sliders floating on a [LocalStageChrome] glass surface. */
@Composable
internal fun stageSliderColors(
    inactiveTrackAlpha: Float = 0.22f,
): StudioSliderColors {
    val chrome = LocalStageChrome.current
    return StudioSliderDefaults.colors(
        thumbColor = chrome.accent,
        activeTrackColor = chrome.accent,
        inactiveTrackColor = chrome.onGlass.copy(alpha = inactiveTrackAlpha),
        disabledThumbColor = chrome.onGlassMuted,
        disabledActiveTrackColor = chrome.onGlassMuted,
        disabledInactiveTrackColor = chrome.track,
    )
}
