package io.github.sceneview.demo.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Paper and ink: identical in every product. Only the paper tint and signature change. */
object Atelier {
    val Ink = Color(0xFF1B1A17)
    val InkText = Color(0xFFF2EFE8)
    val Surface = Color(0xFFF7F5F1)
    val SurfaceHigh = Color(0xFFE4E0D8)
    val Hairline = Color(0xFFD6D1C7)
    val HairlineStrong = Color(0xFF8A857B)
    val Muted = Color(0xFF5E5A52)
    val InkSurface = Color(0xFF26241F)
    val InkHairline = Color(0xFF3A372F)
    val InkMuted = Color(0xFFA8A296)
}

/** One per product: a graphic colour and an AA text colour on its paper. */
@Immutable
data class Signature(val paper: Color, val accent: Color, val accentText: Color, val verb: String) {
    companion object {
        val SceneView = Signature(Color(0xFFE8EAED), Color(0xFF1346D1), Color(0xFF1346D1), "Render")
        val ArViewer = Signature(Color(0xFFEDE6DD), Color(0xFFB86A3C), Color(0xFF94522A), "Create")
        val WillItFit = Signature(Color(0xFFEEEBE5), Color(0xFFC64220), Color(0xFFA8361A), "Measure")
        val Shopify3D = Signature(Color(0xFFF3F2EE), Color(0xFF0B6E41), Color(0xFF0B6E41), "Sell")
    }
}

val LocalSignature = staticCompositionLocalOf { Signature.SceneView }
internal val LocalAtelierMono = staticCompositionLocalOf<FontFamily> { FontFamily.Monospace }

/** Downloadable families with platform-family fallbacks selected by the demo theme. */
@Immutable
data class AtelierFonts(val display: FontFamily, val ui: FontFamily, val mono: FontFamily)

/** Rule 1: the main action is ink. The signature never fills a large area. */
@Composable
fun InkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        modifier = modifier,
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** The 6–8 dp dot that says which product you are in. */
@Composable
fun SignatureDot(modifier: Modifier = Modifier, size: Int = 7) {
    Box(modifier.size(size.dp).clip(CircleShape).background(LocalSignature.current.accent))
}

/** Dot + verb in display italic: "• Measure". */
@Composable
fun SignatureVerb(modifier: Modifier = Modifier) {
    val signature = LocalSignature.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        SignatureDot()
        Spacer(Modifier.width(8.dp))
        Text(
            signature.verb,
            style = MaterialTheme.typography.headlineMedium.copy(fontStyle = FontStyle.Italic),
            color = signature.accentText,
        )
    }
}

/** "Fig. n" under a 3D view, followed by one sentence about the object. */
@Composable
fun FigCaption(number: Int, text: String, modifier: Modifier = Modifier) {
    Row(
        modifier.padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            "Fig. $number",
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = MaterialTheme.typography.displayLarge.fontFamily,
                fontStyle = FontStyle.Italic,
            ),
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A measurement on a signature pill. Dimension lines use the same accent. */
@Composable
fun MeasureChip(value: String, modifier: Modifier = Modifier) {
    Text(
        value,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(LocalSignature.current.accentText)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelSmall.copy(
            fontFamily = LocalAtelierMono.current,
            fontWeight = FontWeight.Medium,
        ),
        color = Color.White,
    )
}
