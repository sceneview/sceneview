package io.github.sceneview.demo.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * The colours of one AR Debug View palette — see [SceneViewTokens.DebugView].
 *
 * The `*Glow` factors multiply the colour past 1.0 in linear light so bloom picks it up; 1 is
 * flat.
 */
@Immutable
class DebugPalette(
    val trailOld: Color,
    val trailMid: Color,
    val trailNew: Color,
    val trailHeadGlow: Float,
    val frustum: Color,
    val frustumGlow: Float,
    val frustumFace: Color,
    val keyframe: Color,
    val mapPoint: Color,
    val livePoint: Color,
    val livePointGlow: Float,
    val floorFill: Color,
    val floorOutline: Color,
    val wallFill: Color,
    val wallOutline: Color,
    val otherFill: Color,
    val otherOutline: Color,
    val anchor: Color,
    val anchorGlow: Float,
    val gridMinor: Color,
    val gridMajor: Color,
    val axisX: Color,
    val axisY: Color,
    val axisZ: Color,
)

/**
 * The colours of one Model Viewer showroom — see [SceneViewTokens.Showroom]. The studio only
 * darkens outwards from the subject: [pool], [floor], [horizon], [top].
 *
 * All four are what reaches the screen (sRGB): the stage pre-compensates them for the tone
 * mapper and for the studio lighting, so a token is the colour a capture reads back.
 */
@Immutable
class ShowroomPalette(
    /** `stage-studio-top`: the wall high above the subject, the top of the frame. */
    val top: Color,
    /** `stage-studio-horizon`: where the floor turns into the wall, with no line. */
    val horizon: Color,
    /** `stage-studio-floor`: the floor away from the subject, before the distance takes it. */
    val floor: Color,
    /** `stage-studio-pool`: the pool of light the subject stands in. */
    val pool: Color,
)

// 3:1 or more on the glass of each ground, as an icon needs.
private val LiveEmeraldOnDark = Color(0xFF2CE094)
private val LiveEmeraldOnLight = Color(0xFF0E9F6E)

/**
 * `DESIGN.md` — Themed stage (#4080): the ground a [io.github.sceneview.demo.DemoScaffold] stage
 * is drawn on, and the chrome that floats over it.
 *
 * Every demo's stage is media — a Filament scene or the camera — and its chrome is the
 * theme-independent glass of [Media]. The Rerun demo is the exception: its stage is a view the
 * app draws itself (the replay, the landing page), so it can follow the theme. In light theme it
 * takes [Light]: the ground is `surface-dim`, the chrome is `glass-sheet` (`surface-container`
 * at 88 %) with `on-surface` glyphs, the controls carry their own light ground,
 * and the status bar keeps the theme's dark icons. In dark theme it keeps [Media], so the
 * dark replay is the one it always was.
 *
 * A demo opts in with `DemoScaffold(themedStage = true)`; anything under it reads the palette
 * from [LocalStageChrome].
 */
@Immutable
class StageChrome(
    /** The stage's own ground, behind and around the scene. */
    val ground: Color,
    /** Fill of a glass control (back button, identity pill, dock). */
    val glass: Color,
    val onGlass: Color,
    val onGlassMuted: Color,
    /** `over-media-edge`, the ring and the halo outside it. */
    val edgeRing: Color,
    val edgeHalo: Color,
    /** Ground limited to the system status-bar inset. */
    val scrim: Color,
    /** Local ground behind translucent glass controls. */
    val scrimDock: Color,
    /** Fill of an overlay card (a HUD, a timeline), and its text. */
    val card: Color,
    val onCard: Color,
    val onCardMuted: Color,
    /** An unlit track or dot on a card: "present but empty". */
    val track: Color,
    /** The one filled accent (the dock's accent disc, a primary action) and its foreground. */
    val accent: Color,
    val onAccent: Color,
    /** The green of "live": the dot of Home's render badge and the icon of its code line. */
    val liveAccent: Color,
    /** Whether the status bar needs white icons over this chrome. */
    val lightStatusIcons: Boolean,
    /** The 3D view's palette on this ground. */
    val debug: DebugPalette,
) {
    companion object {
        /** Media: the dark, theme-independent chrome of every demo. */
        val Media = StageChrome(
            ground = SceneViewTokens.Stage.background,
            glass = SceneViewTokens.Glass.surface,
            onGlass = SceneViewTokens.Glass.onGlass,
            onGlassMuted = SceneViewTokens.Glass.onGlassMuted,
            edgeRing = SceneViewTokens.Glass.edgeRing,
            edgeHalo = SceneViewTokens.Glass.edgeHalo,
            scrim = SceneViewTokens.Glass.scrim,
            scrimDock = SceneViewTokens.Glass.scrimDock,
            card = SceneViewTokens.ArOverlay.scrimDark,
            onCard = SceneViewTokens.ArOverlay.onScrim,
            onCardMuted = SceneViewTokens.ArOverlay.onScrimMuted,
            track = SceneViewTokens.ArOverlay.meterTrack,
            accent = SceneViewTokens.ArOverlay.accentProgress,
            onAccent = SceneViewTokens.ArOverlay.onAccentProgress,
            liveAccent = LiveEmeraldOnDark,
            lightStatusIcons = true,
            debug = SceneViewTokens.DebugView.Dark,
        )

        /**
         * Light: `surface-dim` ground, `glass-sheet` chrome, `on-surface` text (13:1 on the
         * glass), `on-surface-dim` secondary text (8.9:1), a 12 % `on-surface` edge, and the
         * light scheme's `primary` as the accent.
         */
        val Light = StageChrome(
            ground = md_theme_light_surfaceDim,
            glass = md_theme_light_surfaceContainer.copy(alpha = 0.88f),
            onGlass = md_theme_light_onSurface,
            onGlassMuted = md_theme_light_onSurfaceVariant,
            edgeRing = md_theme_light_onSurface.copy(alpha = 0.12f),
            edgeHalo = Color.Transparent,
            scrim = md_theme_light_surfaceDim.copy(alpha = 0.60f),
            scrimDock = md_theme_light_surfaceDim.copy(alpha = 0.68f),
            card = md_theme_light_surfaceContainer.copy(alpha = 0.88f),
            onCard = md_theme_light_onSurface,
            onCardMuted = md_theme_light_onSurfaceVariant,
            track = md_theme_light_onSurface.copy(alpha = 0.08f),
            accent = md_theme_light_primary,
            onAccent = md_theme_light_onPrimary,
            liveAccent = LiveEmeraldOnLight,
            lightStatusIcons = false,
            debug = SceneViewTokens.DebugView.Light,
        )

        /** Light stage surfaces follow the active app scheme, including Atelier. */
        fun light(colors: ColorScheme) = StageChrome(
            ground = colors.surfaceDim,
            glass = colors.surfaceContainer.copy(alpha = 0.88f),
            onGlass = colors.onSurface,
            onGlassMuted = colors.onSurfaceVariant,
            edgeRing = colors.onSurface.copy(alpha = 0.12f),
            edgeHalo = Color.Transparent,
            scrim = colors.surfaceDim.copy(alpha = 0.60f),
            scrimDock = colors.surfaceDim.copy(alpha = 0.68f),
            card = colors.surfaceContainer.copy(alpha = 0.88f),
            onCard = colors.onSurface,
            onCardMuted = colors.onSurfaceVariant,
            track = colors.onSurface.copy(alpha = 0.08f),
            // The brand blue, as in the dark theme: the dock is one identity in both.
            accent = colors.secondary,
            onAccent = colors.onSecondary,
            liveAccent = LiveEmeraldOnLight,
            lightStatusIcons = false,
            debug = SceneViewTokens.DebugView.Light,
        )
    }
}

/** The stage chrome in effect: [StageChrome.Media] unless a themed stage provides another. */
val LocalStageChrome = staticCompositionLocalOf { StageChrome.Media }

/** The stage chrome for the current theme: [StageChrome.Light] in light, [StageChrome.Media] in dark. */
@Composable
fun themedStageChrome(): StageChrome {
    val colors = MaterialTheme.colorScheme
    return if (colors.surface.luminance() < 0.5f) StageChrome.Media else remember(colors) { StageChrome.light(colors) }
}
