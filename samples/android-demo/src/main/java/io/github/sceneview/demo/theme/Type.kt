package io.github.sceneview.demo.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.googlefonts.Font
import androidx.compose.ui.text.googlefonts.GoogleFont
import androidx.compose.ui.unit.em
import io.github.sceneview.demo.R

/** The original SceneView type scale, retained for the one-line Atelier rollback. */
val SceneViewTypography = Typography(
    displayLarge = SceneViewTokens.Type.display,
    displayMedium = SceneViewTokens.Type.display,
    displaySmall = SceneViewTokens.Type.display,
    headlineLarge = SceneViewTokens.Type.title,
    headlineMedium = SceneViewTokens.Type.title,
    headlineSmall = SceneViewTokens.Type.title,
    titleLarge = SceneViewTokens.Type.title,
    titleMedium = SceneViewTokens.Type.card,
    titleSmall = SceneViewTokens.Type.card,
    bodyLarge = SceneViewTokens.Type.body,
    bodyMedium = SceneViewTokens.Type.body,
    bodySmall = SceneViewTokens.Type.body,
    labelLarge = SceneViewTokens.Type.caption,
    labelMedium = SceneViewTokens.Type.caption,
    labelSmall = SceneViewTokens.Type.caption,
)

private val GoogleFontsProvider = GoogleFont.Provider(
    providerAuthority = "com.google.android.gms.fonts",
    providerPackage = "com.google.android.gms",
    certificates = R.array.com_google_android_gms_fonts_certs,
)

private val Newsreader = GoogleFont("Newsreader")
private val Inter = GoogleFont("Inter")
private val JetBrainsMono = GoogleFont("JetBrains Mono")

private val NewsreaderFamily = FontFamily(
    Font(Newsreader, GoogleFontsProvider, FontWeight.Normal),
    Font(Newsreader, GoogleFontsProvider, FontWeight.Normal, FontStyle.Italic),
)

private val InterFamily = FontFamily(
    Font(Inter, GoogleFontsProvider, FontWeight.Normal),
    Font(Inter, GoogleFontsProvider, FontWeight.Medium),
    Font(Inter, GoogleFontsProvider, FontWeight.SemiBold),
)

/** JetBrains Mono is opt-in for measurements; captions deliberately remain UI sans. */
val AtelierMono = FontFamily(
    Font(JetBrainsMono, GoogleFontsProvider, FontWeight.Normal),
    Font(JetBrainsMono, GoogleFontsProvider, FontWeight.Medium),
)

/**
 * Uses downloadable families only when the verified Play Services provider is available.
 * Devices without it render immediately with platform Serif / Default / Monospace families.
 */
@Composable
internal fun rememberAtelierFonts(): AtelierFonts {
    val context = LocalContext.current
    val providerAvailable = remember(context) {
        runCatching {
            context.packageManager.resolveContentProvider("com.google.android.gms.fonts", 0)
                ?.packageName == "com.google.android.gms"
        }.getOrDefault(false)
    }
    return if (providerAvailable) {
        AtelierFonts(NewsreaderFamily, InterFamily, AtelierMono)
    } else {
        AtelierFonts(FontFamily.Serif, FontFamily.Default, FontFamily.Monospace)
    }
}

/** Atelier families applied to the demo's existing sizes and line heights. */
internal fun atelierTypography(fonts: AtelierFonts) = Typography(
    displayLarge = SceneViewTokens.Type.display.copy(
        fontFamily = fonts.display,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-0.018).em,
    ),
    displayMedium = SceneViewTokens.Type.display.copy(
        fontFamily = fonts.display,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-0.018).em,
    ),
    displaySmall = SceneViewTokens.Type.display.copy(
        fontFamily = fonts.display,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-0.018).em,
    ),
    headlineLarge = SceneViewTokens.Type.title.copy(
        fontFamily = fonts.display,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-0.018).em,
    ),
    headlineMedium = SceneViewTokens.Type.title.copy(
        fontFamily = fonts.display,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-0.018).em,
    ),
    headlineSmall = SceneViewTokens.Type.title.copy(
        fontFamily = fonts.display,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-0.018).em,
    ),
    titleLarge = SceneViewTokens.Type.title.copy(fontFamily = fonts.ui),
    titleMedium = SceneViewTokens.Type.card.copy(fontFamily = fonts.ui),
    titleSmall = SceneViewTokens.Type.card.copy(fontFamily = fonts.ui),
    bodyLarge = SceneViewTokens.Type.body.copy(fontFamily = fonts.ui),
    bodyMedium = SceneViewTokens.Type.body.copy(fontFamily = fonts.ui),
    bodySmall = SceneViewTokens.Type.body.copy(fontFamily = fonts.ui),
    labelLarge = SceneViewTokens.Type.caption.copy(fontFamily = fonts.ui),
    labelMedium = SceneViewTokens.Type.caption.copy(fontFamily = fonts.ui),
    labelSmall = SceneViewTokens.Type.caption.copy(fontFamily = fonts.ui),
)
