package io.github.sceneview.demo.theme

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontFamily

/** The platform face and the same eight styles used by direct token consumers. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
val SceneViewTypography = Typography(
    displayLarge = SceneViewTokens.Type.display.copy(fontFamily = FontFamily.Default),
    displayMedium = SceneViewTokens.Type.display.copy(fontFamily = FontFamily.Default),
    displaySmall = SceneViewTokens.Type.display.copy(fontFamily = FontFamily.Default),
    headlineLarge = SceneViewTokens.Type.title.copy(fontFamily = FontFamily.Default),
    headlineMedium = SceneViewTokens.Type.title.copy(fontFamily = FontFamily.Default),
    headlineSmall = SceneViewTokens.Type.title.copy(fontFamily = FontFamily.Default),
    titleLarge = SceneViewTokens.Type.title.copy(fontFamily = FontFamily.Default),
    titleMedium = SceneViewTokens.Type.card.copy(fontFamily = FontFamily.Default),
    titleSmall = SceneViewTokens.Type.card.copy(fontFamily = FontFamily.Default),
    bodyLarge = SceneViewTokens.Type.body.copy(fontFamily = FontFamily.Default),
    bodyMedium = SceneViewTokens.Type.body.copy(fontFamily = FontFamily.Default),
    bodySmall = SceneViewTokens.Type.caption.copy(fontFamily = FontFamily.Default),
    labelLarge = SceneViewTokens.Type.label.copy(fontFamily = FontFamily.Default),
    labelMedium = SceneViewTokens.Type.caption.copy(fontFamily = FontFamily.Default),
    labelSmall = SceneViewTokens.Type.micro.copy(fontFamily = FontFamily.Default),
    // Expressive components must stay on the same scale as ordinary Material slots.
    displayLargeEmphasized = SceneViewTokens.Type.display.copy(fontFamily = FontFamily.Default),
    displayMediumEmphasized = SceneViewTokens.Type.display.copy(fontFamily = FontFamily.Default),
    displaySmallEmphasized = SceneViewTokens.Type.display.copy(fontFamily = FontFamily.Default),
    headlineLargeEmphasized = SceneViewTokens.Type.title.copy(fontFamily = FontFamily.Default),
    headlineMediumEmphasized = SceneViewTokens.Type.title.copy(fontFamily = FontFamily.Default),
    headlineSmallEmphasized = SceneViewTokens.Type.title.copy(fontFamily = FontFamily.Default),
    titleLargeEmphasized = SceneViewTokens.Type.title.copy(fontFamily = FontFamily.Default),
    titleMediumEmphasized = SceneViewTokens.Type.card.copy(fontFamily = FontFamily.Default),
    titleSmallEmphasized = SceneViewTokens.Type.card.copy(fontFamily = FontFamily.Default),
    bodyLargeEmphasized = SceneViewTokens.Type.body.copy(fontFamily = FontFamily.Default),
    bodyMediumEmphasized = SceneViewTokens.Type.body.copy(fontFamily = FontFamily.Default),
    bodySmallEmphasized = SceneViewTokens.Type.caption.copy(fontFamily = FontFamily.Default),
    labelLargeEmphasized = SceneViewTokens.Type.label.copy(fontFamily = FontFamily.Default),
    labelMediumEmphasized = SceneViewTokens.Type.caption.copy(fontFamily = FontFamily.Default),
    labelSmallEmphasized = SceneViewTokens.Type.micro.copy(fontFamily = FontFamily.Default),
)

/** Platform monospace, reserved for measurements. */
val AtelierMono = FontFamily.Monospace
