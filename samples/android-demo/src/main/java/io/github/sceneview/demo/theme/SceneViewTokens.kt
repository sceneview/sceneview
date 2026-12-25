package io.github.sceneview.demo.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Compose translation of the non-colour, non-typography tokens in `DESIGN.md`.
 *
 * Names mirror the token names in `DESIGN.md` one-for-one — `Space.md` is `space-md` —
 * so a reader (human or AI) can move between the spec and the code without a lookup
 * table. Material 3 slot names stay on the Material side of the boundary: `Shape.kt`
 * writes `extraSmall = RoundedCornerShape(SceneViewTokens.Radius.xs)`, which reads as
 * the translation it is.
 *
 * An immutable object fits these application-wide constants better than a
 * CompositionLocal: none of the source tokens varies with composition. The few that differ
 * between light and dark ([Showroom], [DebugView]) are pairs of constants, and the screen
 * that draws them picks one from the theme it is in.
 */
@Immutable
object SceneViewTokens {
    /**
     * `stage-background`: the clear colour of a full-screen 3D stage, deliberately identical in
     * light and dark themes. The Model Viewer draws a themed [Showroom] instead.
     */
    object Stage {
        val background = Color(0xFF0B0F16)
    }

    /**
     * `DESIGN.md` — the studio showroom (`stage-studio-*`), shared with the web viewer's `/view`
     * studio: the room the Model Viewer stands every model in. A seamless cyclorama — the pool of
     * light under the subject, the floor carried into the horizon by the distance, the wall
     * darkening towards the top — so the subject is the only thing with an edge.
     *
     * [Light] is a white photo studio (Apple product pages, Sketchfab's light scenes); [Dark]
     * is a charcoal car showroom. The studio's lighting map (`studio_showroom_{light,dark}_2k.hdr`,
     * the web viewer's too) is the same room, so what the subject reflects is what the viewer
     * sees around it.
     */
    object Showroom {
        /** White studio: a near-white pool, the wall a step greyer towards the top. */
        val Light = ShowroomPalette(
            top = Color(0xFFCDD3DB),
            horizon = Color(0xFFE7EAEF),
            floor = Color(0xFFF2F4F7),
            pool = Color(0xFFFDFDFE),
        )

        /** Charcoal showroom: a blue-grey pool of light, the room falling to near-black above. */
        val Dark = ShowroomPalette(
            top = Color(0xFF0B0E13),
            horizon = Color(0xFF222833),
            floor = Color(0xFF2B323E),
            pool = Color(0xFF3A4250),
        )
    }

    /**
     * `DESIGN.md` — `stage-grid-minor` / `stage-grid-major`: the ground grid every 3D viewer of
     * the demo shares (`ViewerGroundGrid`). Colour and alpha both: the grid is drawn over
     * the floor, never instead of it.
     */
    object ViewerGrid {
        val LightMinor = Color(0x735C6780)
        val LightMajor = Color(0xBF5C6780)
        val DarkMinor = Color(0x388B95A6)
        val DarkMajor = Color(0x738B95A6)
    }

    /** `DESIGN.md` — Spatial Gallery overlay colours. */
    object SpatialGalleryColor {
        val stageScrimStart = Color.Transparent
        val stageScrimEnd = Color(0xE6000000)
        val glassSurfaceDark = Color(0x0DFFFFFF)
        val glassBorderLight = Color(0x14FFFFFF)
        val glassBorderDark = Color(0x14FFFFFF)
        val glassBorderWidth = 1.dp
    }

    /**
     * `DESIGN.md` — Liquid Glass, the "button glass" row, as the demo chrome uses it.
     *
     * Theme-independent on purpose: the chrome floats over a live Filament/ARCore
     * viewport, which is media, not a themed surface. White on media reads in both
     * themes, so the same values serve light and dark. There is no blur: a
     * `SurfaceView` cannot be sampled by a Compose render effect.
     *
     * ## Why 14 %, and not the 8 % web and iOS use
     *
     * 8 % white works where a real backdrop blur separates the panel from the media. Without
     * blur the fill has to do it alone, and it cannot: 8 % over the `#0B0F16` stage is 1.20:1,
     * and 1.14:1 over a 60 %-scrimmed camera feed. 14 % is the first fill that clears 1.25:1 on
     * both grounds with margin — 1.47:1 and 1.35:1 — while staying obviously glass.
     *
     * ## Why the edge is drawn outside the shape
     *
     * 1.25:1 is a *fill* bar. The line that tells you where a control begins is measured by
     * WCAG 1.4.11 at **3:1**. `Modifier.border` strokes inside the bounds, on top of the panel's
     * own white fill, where a white line is 1.03:1 whatever its opacity. The edge is therefore
     * [edgeRing] + [edgeHalo], painted outside the shape, on the media itself
     * (`Modifier.overMediaEdge(shape)`).
     */
    object Glass {
        /** `glass-surface` over media — white at 14 %. */
        val surface = Color(0x24FFFFFF)
        /** `glass-border` — a width only: the edge's colours are [edgeRing] and [edgeHalo]. */
        val borderWidth = 1.dp

        /**
         * `over-media-edge`, inner band — white at 36 %, 1 dp.
         *
         * White alone cannot reach 3:1 over a white wall (#F5F5F5): 36 % is 1.4:1, and raising
         * the opacity makes it worse. The edge therefore has two bands — this one plus
         * [edgeHalo] immediately outside it — so whichever band loses against the room, the
         * other one wins.
         */
        val edgeRing = Color(0x5CFFFFFF)

        /**
         * `over-media-edge`, outer band — black at 75 %, 1 dp, drawn **outside** the shape.
         * Read against the media, the pair is ≥ 3:1 on a white wall via the halo, and ≥ 3:1 on
         * a night scene via the ring.
         */
        val edgeHalo = Color(0xBF000000)

        /** Width of each of the two [edgeRing] / [edgeHalo] bands. */
        val edgeWidth = 1.dp
        /** Foreground on glass over media: always white. */
        val onGlass = Color.White
        /** Secondary foreground on glass — white at 72 %. */
        val onGlassMuted = Color(0xB8FFFFFF)
        /** `GlassIconButton` visual diameter. The touch target is [Layout.touchTarget]. */
        val iconButtonSize = 44.dp
        /** `GlassPill` height. */
        val pillHeight = 36.dp
        /** `GlassPill` horizontal content padding. */
        val pillPaddingHorizontal = 14.dp

        /**
         * `chrome-scrim` — the ground under the status bar, and only the status bar.
         *
         * White on media only reads when the media is dark, and a Filament scene is
         * whatever the demo authored: the contact-shadow studio is a near-white room,
         * where white system icons disappear entirely. The scaffold therefore lays this
         * wash inside the status-bar inset alone, never past it into the scene, where it
         * would darken the scene's own text too. 60 % black takes a white
         * background down to ~5.6:1 against white glyphs, so the icons read on the
         * brightest scene the demos ship and the strip stays unobtrusive on the darkest.
         */
        val scrim = Color(0x99000000)

        /**
         * `chrome-scrim-dock` — the `glass-ground` the scaffold provides to every glass
         * control: painted under its translucent fill, inside its own outline, so the
         * scene around the control stays clear.
         *
         * It is two points darker than [scrim] because a glass control's text does not
         * land on the ground directly: the dock's captions sit on the glass [surface]
         * fill — white at 14 % — and *that* sits on the ground. [scrim]'s own "~5.6:1"
         * is measured for glyphs directly on the wash; the glass fill lifts the ground
         * back up before the caption ever lands on it.
         *
         * Over a white scene, composing the real stack (white caption / white 14 % /
         * black α / white):
         *
         * ```
         * 60 %  scene 255 -> ground 102.0 -> glass 123.6  ->  white text  4.20:1   FAIL
         * 68 %  scene 255 -> ground  82.0 -> glass 106.4  ->  white text  5.37:1   pass
         * ```
         *
         * [scrim] stays at 60 %: the status-bar icons land on the wash directly and already
         * clear 4.5:1 there.
         */
        val scrimDock = Color(0xAD000000)

        /**
         * `glass-sheet`, light — `surface-container` at 88 %, with no scrim behind it.
         *
         * A settings sheet exists to be watched through: you drag a slider and look at what
         * it did to the scene. There is no blur (a `SurfaceView` cannot be sampled), so the
         * fill alone carries legibility. Composited over the three grounds a demo can put
         * behind it — the `#0B0F16` stage, a mid-grey scene, a white AR wall — `on-surface`
         * never drops under 13:1 and `on-surface-variant` never under 7.4:1. Lower values
         * pass on contrast too, but a lit model then reads through the chips as a second,
         * sharp image under the labels.
         */
        const val sheetAlphaLight = 0.88f

        /**
         * `glass-sheet`, dark — `surface-container` at 90 %. The worst ground flips in dark: a
         * dark sheet over a *white* scene, where 90 % holds `on-surface-variant` at 4.5:1 and
         * `on-surface` at 9.5:1.
         */
        const val sheetAlphaDark = 0.90f

        /**
         * `sheet-peek` — the resting detent of the demo settings sheet, as a fraction of
         * the window height. About a third: the header and the first controls are
         * in reach, and the upper two thirds — where every demo frames its hero — stay
         * visible and live. Dragging up reveals the rest; a sheet whose controls are
         * shorter than this hugs them instead.
         */
        const val sheetPeekFraction = 0.36f
    }

    /** The generated eight-style scale, with legacy names retained for existing screens. */
    object Type {
        val display = DesignTokens.Type.display
        val title = DesignTokens.Type.title
        val card = DesignTokens.Type.headline
        val body = DesignTokens.Type.body
        val label = DesignTokens.Type.label
        val caption = DesignTokens.Type.caption
        val micro = DesignTokens.Type.micro
        val figure = DesignTokens.Type.figure
    }

    /** Home screen colours that are not Material roles. */
    object HomeColor {
        /**
         * `outline-subtle` — the 1 dp card + header hairline, and the home search field's
         * unfocused border. The dark value tracks `outlineVariant` (2.38:1 on the page, 1.81:1
         * on a card), so the hairline is a boundary rather than a texture.
         */
        val outlineSubtleLight = Color(0xFFEBEDF0)
        val outlineSubtleDark = Color(0xFF46516A)
    }

    /** Home screen geometry — `home-*` tokens. */
    object Home {
        val headerHeight = 56.dp
        val markSize = 24.dp
        /** Gap between the header's leading glyph (mark or back arrow) and its title. */
        val markGap = 10.dp
        val contentPadding = Space.md
        val chipGap = 8.dp
        val gridBottomInset = 32.dp
        /**
         * Space above a catalogue section header — `space-lg`. Enough that the
         * header reads as belonging to the group under it rather than to the one above.
         */
        val sectionHeaderTopGap = 24.dp
        /** Space between a section header and its group of rows. */
        val sectionHeaderBottomGap = 12.dp
        val cardRadius = 20.dp
        val cardTextPaddingTop = 12.dp
        val cardTextPaddingHorizontal = 14.dp
        val cardTextPaddingBottom = 14.dp
        val cardOutlineWidth = 1.dp

        /** `card-media-aspect` — a catalogue card's picture is square. */
        const val cardMediaAspect = 1f

        /**
         * `card-glass-melt` — the band over which a card's sharp picture dissolves into its
         * frosted caption. There is no line between the two: the image turns into the glass.
         */
        val cardGlassMelt = 28.dp

        // ── Home list (`home-row-*`, `home-banner-*` in DESIGN.md) ────────────
        // Under the 3D header the Home is a list of pictures: each row is its demo's
        // capture, edge to edge, dissolving into the capture's own colour
        // (`home-row-ambient`), one vertical scroll, no carousel.

        /** `home-row-height` — the least height of a row; it grows with its text. */
        val rowHeight = 116.dp

        /** `home-row-radius` — every row's four corners (`card-radius`). */
        val rowRadius = 20.dp

        /** `home-row-gap` — page between two rows. */
        val rowGap = Space.sm

        /** `home-row-media` — the share of the row's width its picture fills, top to bottom. */
        const val rowMediaFraction = 0.5f

        /**
         * `home-row-dissolve` — where, across the picture, it starts dissolving into the
         * row's tint; it is gone at its trailing edge.
         */
        const val rowDissolveStart = 0.42f

        /**
         * Where the text starts, as a share of the row's width: inside the dissolve, where
         * the picture is down to about a tenth, so the two overlap without the picture
         * reaching the letters.
         */
        const val rowTextStartFraction = 0.44f

        /** Row text insets: `space-md` at the trailing edge, 14 dp above and below. */
        val rowTextPaddingEnd = 16.dp
        val rowTextPaddingVertical = 14.dp

        /** Title-to-subtitle gap inside a row; also the badge line to the title. */
        val rowTextGap = 4.dp

        /**
         * `home-badge` — the "New" / "Updated" / status pill, on its own line above a
         * row's title: `space-sm` across, 3 dp above and below, a 12 dp glyph.
         */
        val badgePaddingVertical = 3.dp
        val badgeIcon = 12.dp

        /** `home-row-min-width` — from two of these across, the list goes multi-column. */
        val rowMinWidth = 340.dp

        /** `home-banner-aspect` — a Featured row's picture, across the row's width. */
        const val bannerAspect = 2f

        /** `home-banner-dissolve` — where, down the picture, it starts dissolving. */
        const val bannerDissolveStart = 0.55f

        /** How far a banner's caption is pulled up into its picture's dissolve. */
        val bannerCaptionOverlap = 28.dp

        /** A banner caption's side insets. */
        val bannerTextPaddingHorizontal = 16.dp
    }

    /**
     * About screen geometry (`about-*` in `DESIGN.md`).
     *
     * The mark is the launcher icon, so its size is a product decision, not a spacing
     * one. 80 dp: big enough to be read as identity, small enough that the dark tile
     * does not become a hole punched in a light page, and that the support card stays
     * on the first screenful of a 411 x 891 dp phone.
     */
    object About {
        /** `ic_sceneview_hero` tile — the launcher icon at identity size. */
        val markSize = 80.dp
        /** Leading glyph of an action row. Smaller than the mark by an order. */
        val rowIcon = 20.dp
        /** Trailing affordance (open-in-new / chevron). */
        val rowAffordance = 16.dp
        /** Inset of a row divider, so it starts under the label, not under the icon. */
        val dividerInset = 48.dp
        /**
         * Launcher icon of an app in the "More apps" group, clipped to `radius-xs`.
         * Half the identity mark: these are other products, named but not featured.
         */
        val appIcon = 40.dp
        /** [dividerInset] for a row led by an [appIcon]: row padding + icon + gap. */
        val appDividerInset = 72.dp
    }

    /** `DESIGN.md` — Spring motion: `spring(dampingRatio 0.85, stiffness 450)`, one spring for press, sheets, dock. */
    object Spring {
        const val dampingRatio = 0.85f
        const val stiffness = 450f
        const val pressScale = 0.98f
    }

    /**
     * `DESIGN.md` — AR coaching overlay colours (`ar-scrim`, `on-ar-scrim`, …).
     *
     * These do **not** flip with the app theme the way a surface token does: the
     * ground behind an AR overlay is an arbitrary camera frame, so the pill stays
     * a dark scrim with white text in both themes, and only its opacity moves
     * (light mode is used outdoors more often, where the frame is brightest).
     * The accents are the dark-scheme values of the Material roles for the same
     * reason — they are read on black, never on `surface`.
     */
    object ArOverlay {
        val scrimLight = Color(0xF0000000)
        val scrimDark = Color(0xE0000000)
        val onScrim = Color(0xFFFFFFFF)

        /**
         * `ar-camera-dim` — the veil over the live camera under 3D Scan's coloured cloud:
         * dark enough that the cloud's own colours lead, light enough that what is
         * not scanned yet still reads on the camera behind and guides the next move. Black
         * at 55 % in both themes: the ground is the camera, not a `surface`.
         */
        val cameraDim = Color(0x8C000000)

        /**
         * `on-ar-scrim-dim` — secondary text on an AR overlay (labels, captions, the
         * body of an explanation card). White at 72 % in both themes, like [onScrim],
         * because the ground is a camera frame and not a `surface`.
         */
        val onScrimMuted = Color(0xB8FFFFFF)

        /**
         * Unlit track of a meter drawn on the scrim — the room-mapping segments of the
         * Cloud Anchor demo. `Button glass` from `DESIGN.md`: white at 8 %, the same
         * fill every other over-media element uses for "present but empty".
         */
        val meterTrack = Color(0x14FFFFFF)

        /** Transient work in progress — spinner accent. `primary` (dark value). */
        val accentProgress = Color(0xFFA4C1FF)

        /**
         * Foreground on a control *filled* with [accentProgress] — the dark-scheme
         * `onPrimary`, in both themes: the dock's accent disc, the Physics "Drop" button.
         * 7.3:1 on [accentProgress]. A filled over-media control takes this pair, never
         * `colorScheme.primary` / `onPrimary`, which change tint with the system theme while
         * the chrome around it stays fixed.
         */
        val onAccentProgress = Color(0xFF002F64)

        /** Waiting on the user to move the phone — `warning`. */
        val accentGuidance = Color(0xFFF59E0B)

        /**
         * A step just finished and needs no more of the user's effort — `success`. Distinct
         * from [accentProgress]: "Well mapped" is not merely further along than "Good enough",
         * it is the state that unblocks Host.
         */
        val accentSuccess = Color(0xFF16A34A)

        /** Broken until something changes — dark-scheme `error`. */
        val accentBlocked = Color(0xFFFFB4AB)

        /**
         * A capture is in progress — `danger`, the camera-app convention for "recording":
         * the live dot of the AR Recording card and the shutter disc. The only red
         * drawn over the camera, and there it never means an error.
         */
        val accentRecord = Color(0xFFEA4335)

        /**
         * `ar-mesh-ground` — the ground ARCore found (Streetscape terrain, a floor plane
         * marker) drawn **into** the camera image. A saturated azure rather than the
         * brand `primary`: #005bc1 sinks into a dim room and the dark-scheme #a4c1ff turns to
         * milk once blended over a white wall. Theme-independent, like every accent here —
         * the ground is the camera. Paired with [meshStructure], blue against orange: the one
         * hue pair that stays apart under every common colour-vision deficiency.
         */
        val meshGround = Color(0xFF1F8BFF)

        /**
         * `ar-mesh-structure` — what stands on the ground (Streetscape buildings, walls), drawn
         * into the camera image. Saturated orange, the complement of [meshGround]. Filmic
         * pushes it red over mid-grey and amber over a white wall; this hue sits in the middle.
         */
        val meshStructure = Color(0xFFFF7A1A)

        /**
         * `ar-mesh-fill-alpha` — the strength of a mesh overlay's tint: strong enough
         * that the colour leads on a bright wall, light enough that the room still reads.
         */
        const val MESH_FILL_ALPHA = 0.6f

        /**
         * `ar-points-settled` — a feature point ARCore is confident about. Vivid cyan;
         * the low end of the confidence ramp is [meshGround], the fresh end `warning`.
         */
        val pointsSettled = Color(0xFF00E5FF)

        /** Widest a coaching pill may grow — a long line stays one readable column. */
        val maxWidth = 480.dp

        /**
         * `card-min-width` — narrowest a decision card may be when it moves into the corner
         * beside the bottom chrome on a phone held sideways. Its title and each of
         * its buttons still hold on one line at this width; with less room than this the
         * card stays above the chrome instead.
         */
        val cardMinWidth = 192.dp

        /**
         * `action-label-min-width` — the least room a card's action label is given, per unit
         * of font scale. "Try again" breaks at its space and each word stays whole at
         * this width; with less, the label would break inside a word, so the card is not moved
         * into a corner that narrow.
         */
        val actionLabelMinWidth = 36.dp

        /**
         * `sdk-card-margin` — the margin the SDK's own AR cards (`ARCameraPermissionOverlay`,
         * `ARCoreAvailabilityOverlay`) keep around themselves, on every side. Not a
         * spacing this app chooses: a measurement of the SDK card, which the app needs to
         * place that card beside its chrome. `ArOverlaySdkCardTokensTest` measures the card
         * and fails when the SDK moves away from this value.
         */
        val sdkCardMargin = 24.dp

        /**
         * `sdk-card-action-insets` — everything the SDK's AR card puts on either side of its
         * action's label, both sides together: [sdkCardMargin], 20 dp of card padding and
         * 20 dp of button padding, twice. Measured by the same test.
         */
        val sdkCardActionInsets = 128.dp
    }

    /**
     * `DESIGN.md` — the over-media **mode pill** (`mode-pill-*`): Cosmos's "Starlight |
     * Spacetime" switch, stacked over the dock in the scaffold's `bottomOverlay` band.
     *
     * Opaque and theme-independent, like [ArOverlay]: it sits on a scene that goes from a
     * black sky to a lit grey sheet, so no glass fill reads on every ground. The container
     * (L 0.0135) clears 3:1 against any ground of luminance ≥ 0.14, and the outline (L 0.64)
     * against any ground ≤ 0.18 — together they cover every ground. White label on the
     * container 16.5:1; the selected segment's label 19.2:1.
     */
    object ModePill {
        val container = Color(0xFF1A1F28)
        val outline = Color(0xFFD1D2D4)
        val onContainer = Color(0xFFFFFFFF)
        val selectedContainer = Color(0xFFFFFFFF)
        val onSelected = Color(0xFF0B0F16)

        /** The outline's width: one hairline, opaque. */
        val outlineWidth = 1.dp
    }

    /**
     * `DESIGN.md` — AR Debug View: the in-app 3D view of the Rerun demo.
     *
     * Two palettes, one per ground. [Dark] is drawn on [Stage.background] — the live
     * camera's picture-in-picture, and the replay in dark theme. [Light] is drawn on the light
     * stage the replay takes in light theme (`surface-dim`, see [StageChrome.Light]). Every
     * colour is an existing palette value — one blue, faint to strong, for the trail, `warning` for what the
     * camera sees right now, `success` for anchors, the axis convention X red / Y green / Z blue.
     * The `glow` factors multiply a colour past 1.0 in linear light so bloom picks it up: only the
     * few "live" elements glow, so the eye lands on the present. On the light ground nothing
     * glows — bloom only brightens, and a haze on a light stage reads as a smudge — so the
     * present is carried by saturation instead.
     */
    object DebugView {
        /** On the dark stage. */
        val Dark = DebugPalette(
            // Trail, oldest → newest, one blue faint to strong: `gradient-hero-alt`'s
            // `#0D419D` → `mark-color` body `#3D7FD9` → `primary` (dark) `#A4C1FF`.
            trailOld = Color(0xFF0D419D),
            trailMid = Color(0xFF3D7FD9),
            trailNew = Color(0xFFA4C1FF),
            // Glows are held low: the room is the result, the tracking aids stand behind it.
            trailHeadGlow = 2.0f,
            // The live camera frustum, and the fainter history frusta left every 60 cm.
            frustum = Color(0xFFA4C1FF),
            frustumGlow = 1.4f,
            frustumFace = Color(0x24A4C1FF),
            keyframe = Color(0x40A4C1FF),
            // Map points: everything seen so far, dim white — the room emerges as a cloud.
            mapPoint = Color(0x8CFFFFFF),
            // Live points: what the camera sees this second — `warning`, glowing.
            livePoint = Color(0xFFF59E0B),
            livePointGlow = 1.4f,
            // Planes: translucent fill + solid outline, by orientation.
            floorFill = Color(0x29A4C1FF),
            floorOutline = Color(0xD9A4C1FF),
            wallFill = Color(0x24D2A8FF),
            wallOutline = Color(0xCCD2A8FF),
            otherFill = Color(0x1FFFFFFF),
            otherOutline = Color(0xB3FFFFFF),
            // Anchors — `success`: something the user placed and that holds.
            anchor = Color(0xFF16A34A),
            anchorGlow = 1.6f,
            // Floor grid: 25 cm minor, 1 m major, white at 16 % / 36 %, fading out round the room.
            gridMinor = Color(0x29FFFFFF),
            gridMajor = Color(0x5CFFFFFF),
            // Origin gizmo: X `danger`, Y `success`, Z `primary` (dark value).
            axisX = Color(0xFFEA4335),
            axisY = Color(0xFF16A34A),
            axisZ = Color(0xFFA4C1FF),
        )

        /**
         * On the light stage: the same meanings in the light scheme's values. The trail runs
         * one blue, `#BDD3FF` → `#3D7FD9` → `primary` (the oldest is the palest, as it is the
         * dimmest on the dark stage); the frustum and the floor planes take `primary`, the walls
         * `tertiary`; history points are `on-surface` at 55 %; the grid is `on-surface` at
         * 18 % / 40 %.
         */
        val Light = DebugPalette(
            // One blue, faint to strong: `mark-color` lid → body → `primary`.
            trailOld = Color(0xFFBDD3FF),
            trailMid = Color(0xFF3D7FD9),
            trailNew = Color(0xFF005BC1),
            trailHeadGlow = 1f,
            frustum = Color(0xFF005BC1),
            frustumGlow = 1f,
            frustumFace = Color(0x1F005BC1),
            keyframe = Color(0x4D005BC1),
            mapPoint = Color(0x8C1A1A2E),
            livePoint = Color(0xFFF59E0B),
            livePointGlow = 1f,
            floorFill = Color(0x1F005BC1),
            floorOutline = Color(0xD9005BC1),
            wallFill = Color(0x1F6446CD),
            wallOutline = Color(0xCC6446CD),
            otherFill = Color(0x141A1A2E),
            otherOutline = Color(0x991A1A2E),
            anchor = Color(0xFF16A34A),
            anchorGlow = 1f,
            gridMinor = Color(0x2E1A1A2E),
            gridMajor = Color(0x661A1A2E),
            axisX = Color(0xFFEA4335),
            axisY = Color(0xFF16A34A),
            axisZ = Color(0xFF005BC1),
        )

        /**
         * A phone on its side: under [compactStageHeight] the window has no height
         * to give a row above or under the room. The replay's timeline bar stands in the top
         * corner, [compactCardWidth] wide, and the room keeps the middle.
         */
        val compactStageHeight = 500.dp
        val compactCardWidth = 280.dp

        /** Picture-in-picture over the camera: portrait 3:4, like the phone it shows. */
        val pipWidth = 128.dp
        val pipHeight = 170.dp
    }

    /** `DESIGN.md` — Spacing scale (`space-*`). */
    object Space {
        val xs = 4.dp
        val sm = 8.dp
        val md = 16.dp
        val lg = 24.dp
        val xl = 32.dp
        val x2l = 48.dp
        val x3l = 64.dp
        val x4l = 96.dp
    }

    /** `DESIGN.md` — Corner radius scale (`radius-*`). */
    object Radius {
        val xs = 8.dp
        val sm = 12.dp
        val md = 16.dp
        val lg = 24.dp
        val xl = 28.dp
        val full = 9999.dp
    }

    /**
     * `DESIGN.md` — Shadows (`shadow-*`), as Compose elevation. A CSS multi-layer
     * shadow has no exact Compose twin; these are the `shadowElevation` values
     * whose blur radius matches the spec's dominant layer (sm 3px, md 12px, lg 40px).
     */
    object Elevation {
        val sm = 1.dp
        val md = 4.dp
        val lg = 12.dp
    }

    /** `DESIGN.md` — Motion durations (`duration-*`). */
    object Duration {
        const val shortMillis = 200
        const val mediumMillis = 350
        const val longMillis = 700
        /** The one fade (`tween(300, FastOutSlowIn)`). */
        const val fadeMillis = 300
        /**
         * `motion-handover` — the loading cover giving way to the first rendered
         * frame. Short on purpose: the scene is already there, so every
         * extra millisecond of fade is the user waiting on a veil, not on work.
         */
        const val handoverMillis = 150
    }

    /**
     * Demo-chrome motion: one spring, one fade.
     *
     * The spring drives dock show/hide and press scale; the fade drives every
     * opacity change in the chrome (chrome toggle, menu, preview crossfade uses
     * [Duration.mediumMillis]). Nothing else animates.
     */
    object Motion {
        const val springDampingRatio = 0.85f
        const val springStiffness = 450f
        const val fadeMillis = 300
        /** Press scale on dock items and glass buttons. */
        const val pressScale = 0.97f

        fun <T> spring(): SpringSpec<T> = spring(
            dampingRatio = springDampingRatio,
            stiffness = springStiffness,
        )

        fun <T> fade(): TweenSpec<T> = tween(
            durationMillis = fadeMillis,
            easing = FastOutSlowInEasing,
        )

        /** `motion-focus`: the camera re-framing as full screen opens or closes. */
        const val focusMillis = 600

        fun <T> focus(): TweenSpec<T> = tween(
            durationMillis = focusMillis,
            easing = Ease.expressive,
        )

        /**
         * `motion-container`: a Home card growing into its demo's screen (container
         * transform), and shrinking back into it on Back — the predictive-back gesture
         * seeks this same tween under the finger.
         */
        const val containerMillis = 450

        /**
         * `motion-fade-through`: how long the outgoing content of a fade-through owns the
         * frame (a tab, a card's face during [containerMillis]). Material's split: the old
         * content is gone before the new one arrives, so no frame shows both at full opacity.
         */
        const val fadeThroughOutMillis = 90

        fun <T> container(): TweenSpec<T> = tween(
            durationMillis = containerMillis,
            easing = Ease.expressive,
        )
    }

    /** `DESIGN.md` — Easing curves (`ease-*`). */
    object Ease {
        val expressive = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    }

    /** `DESIGN.md` — Layout constants. */
    object Layout {
        /** Minimum touch target (M3 / WCAG). */
        val touchTarget = 48.dp
        /** Height of the demo dock (`HorizontalFloatingToolbar`). */
        val dockHeight = 64.dp
        /** Dock items are [touchTarget] square; their icons are this size. */
        val dockIconSize = 22.dp
        /**
         * `dock-accent` — visual diameter of the dock's filled accent disc. Its touch
         * target stays [touchTarget]. 40 dp inside the 64 dp dock leaves **12 dp on
         * every side** — the same air as the first labelled item has from the leading
         * end (8 dp toolbar padding + the item's 4 dp inset).
         */
        val dockAccentSize = 40.dp
        val viewerEnvironmentTile = 72.dp
        val viewerAnimationButton = 48.dp
        val selectedOutlineWidth = 2.dp
        /**
         * The 1 dp `outlineVariant` hairline that separates a container from the
         * container behind it, where the tonal step alone cannot: nesting two deep
         * (page → sheet → tile) leaves 1.17:1 at the dark end, short of the 1.25:1 a
         * fill needs to read. See the ramp note in `Color.kt`.
         */
        val hairlineWidth = 1.dp
        val heroStageHeight = 360.dp
        const val mediaAspect = 1.25f
    }
}
