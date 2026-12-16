@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.sceneview.demo.ui.viewer

import io.github.sceneview.demo.demos.internal.MeasureUnitSystem
import io.github.sceneview.demo.demos.internal.formatMeasureLength
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import io.github.sceneview.demo.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.core.threemf.ThreeMfUnit
import io.github.sceneview.demo.common.DemoModalBottomSheet
import io.github.sceneview.demo.theme.SceneViewTokens
import java.util.Locale

/**
 * The scale question for a unit-less file — #3543.
 *
 * STL, OBJ and PLY record no length unit, so SceneView reads them in millimetres like the slicers
 * that write most of them. A mesh a couple of units across is almost certainly a metre-authored
 * export instead, and reading it as millimetres puts a 2 mm object on screen: technically the
 * documented default, practically an empty-looking room. Rather than assume in silence, the viewer
 * says what it did and offers the other reading, with both sizes spelled out so the answer is
 * obvious without knowing what a "unit" is.
 *
 * Asked once per opened file, and only when [io.github.sceneview.core.threemf.ModelUnitGuess] has
 * something to offer. Declining is a real answer: the framing works at either size (the viewer
 * frames whatever it loads, at any order of magnitude), so nothing is broken by keeping
 * millimetres.
 *
 * @param loadedExtentMeters Longest side of what is currently on screen, in metres.
 * @param suggested          The unit being offered.
 * @param loadedUnit         The unit the file was read in.
 */
@Composable
fun ModelUnitSheet(
    loadedExtentMeters: Float,
    suggested: ThreeMfUnit,
    loadedUnit: ThreeMfUnit,
    onOpenAt: (ThreeMfUnit) -> Unit,
    onDismiss: () -> Unit,
) {
    val locale = LocalLocale.current.platformLocale
    val suggestedExtent = loadedExtentMeters / loadedUnit.meters * suggested.meters
    DemoModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = SceneViewTokens.Radius.xl, topEnd = SceneViewTokens.Radius.xl),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(SceneViewTokens.Space.md).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
        ) {
            Text(stringResource(R.string.ui_looks_like_meters), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.ui_this_file_carries_no_unit_so_it_opened_in_millimeters_1_s_across , formatSize(loadedExtentMeters, locale)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = { onOpenAt(suggested) },
                modifier = Modifier.fillMaxWidth().padding(top = SceneViewTokens.Space.xs),
            ) { Text(stringResource(R.string.ui_open_at_real_size_1_s , formatSize(suggestedExtent, locale))) }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.ui_keep_1_s , formatSize(loadedExtentMeters, locale)))
            }
        }
    }
}

/** Keep a millimetre-authored part distinguishable from a zero-sized mesh. */
internal fun formatSize(meters: Float, locale: Locale): String =
    if (!meters.isFinite() || meters < 0.01f) {
        formatMeasureLength(meters, MeasureUnitSystem.forLocale(locale), locale, millimeterPrecision = true)
    } else {
        formatMeasureLength(meters, locale)
    }
