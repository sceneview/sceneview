package io.github.sceneview.demo.demos.internal

import java.util.Locale
import androidx.compose.ui.res.stringResource
import io.github.sceneview.demo.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.math.RoundingMode

private fun ObjectDimension.label(strings: io.github.sceneview.demo.common.DemoStrings): String = strings.get(when (this) {
    ObjectDimension.Length -> R.string.object_dimension_length
    ObjectDimension.Width -> R.string.object_dimension_width
    ObjectDimension.Height -> R.string.object_dimension_height
})

internal fun objectMeasureNumber(value: ObjectMeasureValue?): String = value?.let {
    BigDecimal.valueOf(it.millimeters).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
} ?: "—"

private fun objectLength(value: ObjectMeasureValue?, units: MeasureUnitSystem, locale: Locale): String =
    value?.let { formatMeasureLength((it.millimeters / 1000).toFloat(), units, locale, millimeterPrecision = true) } ?: "—"

internal fun objectMeasureChip(axis: ObjectDimension, value: ObjectMeasureValue?, units: MeasureUnitSystem, locale: Locale): String =
    "${axis.symbol}: ${objectLength(value, units, locale)}"

internal fun objectInputMillimeters(input: String, units: MeasureUnitSystem): Double? {
    val number = parseObjectMillimeters(input) ?: return null
    return if (units == MeasureUnitSystem.Imperial) (number * MILLIMETERS_PER_INCH).takeIf { it.isFinite() } else number
}

internal fun objectMeasureStatus(strings: io.github.sceneview.demo.common.DemoStrings, axis: ObjectDimension, value: ObjectMeasureValue): String =
    strings.get(when (value.provenance) {
        ObjectMeasureProvenance.Manual -> R.string.object_dimension_manual
        ObjectMeasureProvenance.Measured -> R.string.object_dimension_measured
    }, axis.label(strings))

internal fun objectMeasureInputError(parsed: Double?, edited: Boolean): Boolean = edited && parsed == null

@Composable
internal fun <P> MeasureObjectCard(
    measure: ObjectMeasure<P>,
    depthSupported: Boolean,
    message: String?,
    onChange: (ObjectMeasure<P>) -> Unit,
    units: MeasureUnitSystem,
) {
    val strings = io.github.sceneview.demo.common.demoStrings()
    val locale = strings.locale
    var editing by remember { mutableStateOf<ObjectDimension?>(null) }
    val maxCardHeight = if (measure.stage == ObjectMeasureStage.Review) 280.dp else
        (LocalConfiguration.current.screenHeightDp / 2 - 120).coerceIn(96, 280).dp
    Surface(
        modifier = Modifier.padding(horizontal = 16.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = maxCardHeight).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                when (measure.stage) {
                    ObjectMeasureStage.Prepare -> stringResource(R.string.ui_prepare_object_measurement)
                    ObjectMeasureStage.Capture -> stringResource(R.string.ui_capture_1_s_2_s_of_3 , measure.selected.label(strings).lowercase(), measure.selected.ordinal + 1)
                    ObjectMeasureStage.Review -> stringResource(R.string.ui_review_l_w_h)
                },
                style = MaterialTheme.typography.titleMedium,
            )
            Text(stringResource(R.string.object_measure_uncertainty), style = MaterialTheme.typography.bodySmall)
            message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            when (measure.stage) {
                ObjectMeasureStage.Prepare -> {
                    Text(stringResource(R.string.object_measure_distance_hint,
                        formatMeasureLength(0.5f, units, locale), formatMeasureLength(0.6f, units, locale)))
                    Text(stringResource(R.string.ui_aim_at_two_ends_of_each_dimension_on_the_object_change_your_viewp), style = MaterialTheme.typography.bodySmall)
                    if (!depthSupported) Text(stringResource(R.string.ui_depth_is_not_available_yet_you_can_enter_dimensions_manually), style = MaterialTheme.typography.bodySmall)
                }
                ObjectMeasureStage.Capture -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        ObjectDimension.entries.forEach { axis ->
                            TextButton(onClick = { onChange(measure.select(axis)) }, modifier = Modifier.weight(1f)) {
                                Text(objectMeasureChip(axis, measure.dimension(axis).value, units, locale))
                            }
                        }
                    }
                    val dimension = measure.dimension()
                    Text(
                        if (dimension.value != null) objectMeasureStatus(strings, measure.selected, dimension.value)
                        else stringResource(R.string.ui_aim_at_endpoint_1_s_of_2_on_the_object_then_tap_capture , dimension.endpoints.size + 1),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row {
                        TextButton(onClick = { onChange(measure.undo()) }, enabled = dimension.endpoints.isNotEmpty() || dimension.value != null) { Text(stringResource(R.string.demo_ar_measure_action_undo)) }
                        TextButton(onClick = { onChange(measure.repeat(measure.selected)) }) { Text(stringResource(R.string.ui_repeat)) }
                        TextButton(onClick = { editing = measure.selected }) { Text(stringResource(R.string.object_edit)) }
                    }
                }
                ObjectMeasureStage.Review -> {
                    Text(
                        ObjectDimension.entries.joinToString(" × ") { objectLength(measure.dimension(it).value, units, locale) },
                        style = MaterialTheme.typography.titleLarge,
                    )
                    ObjectDimension.entries.forEach { axis ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            val value = measure.dimension(axis).value
                            TextButton(onClick = { editing = axis }, modifier = Modifier.weight(1f)) {
                                val label = stringResource(
                                    R.string.object_dimension_value, axis.label(strings), objectLength(value, units, locale),
                                )
                                val suffix = if (value?.provenance == ObjectMeasureProvenance.Manual) {
                                    stringResource(R.string.ui_manual)
                                } else ""
                                Text(label + suffix, color = MaterialTheme.colorScheme.onSurface)
                            }
                            TextButton(onClick = { onChange(measure.repeat(axis)) }) { Text(stringResource(R.string.ui_repeat)) }
                        }
                    }
                }
            }
        }
    }
    editing?.let { axis ->
        val editor = remember(axis, units, locale) {
            ObjectMeasureEditor(measure.dimension(axis).value, units, locale)
        }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(axis.label(strings)) },
            text = { editor.Field() },
            confirmButton = {
                editor.SaveButton(
                    onCorrect = { onChange(measure.correct(axis, it)) },
                    onDismiss = { editing = null },
                )
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.hd_pack_dialog_cancel)) } },
        )
    }
}

/** One edit session. Returning to the initial text preserves the exact value and its provenance. */
internal class ObjectMeasureEditor(
    private val original: ObjectMeasureValue?,
    private val units: MeasureUnitSystem,
    locale: Locale,
) {
    private val initial = original?.let { objectLength(it, units, locale).substringBeforeLast(' ') }.orEmpty()
    private var input by mutableStateOf(initial)
    private val edited get() = input != initial
    private val parsed get() = if (edited) objectInputMillimeters(input, units) else original?.millimeters

    @Composable
    fun Field() {
        val inputError = objectMeasureInputError(parsed, edited)
        val imperial = units == MeasureUnitSystem.Imperial
        OutlinedTextField(
            value = input, onValueChange = { input = it }, singleLine = true,
            label = { Text(stringResource(if (imperial) R.string.object_inches else R.string.ui_millimeters)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            isError = inputError,
            supportingText = {
                if (inputError) Text(stringResource(R.string.ui_enter_a_number_above_0))
                else if (edited) Text(stringResource(R.string.ui_saved_as_manual))
            },
        )
    }

    @Composable
    fun SaveButton(onCorrect: (Double) -> Unit, onDismiss: () -> Unit) {
        TextButton(enabled = parsed != null, onClick = {
            if (edited) parsed?.let(onCorrect)
            onDismiss()
        }) { Text(stringResource(R.string.scan_result_rename_save)) }
    }
}

@Composable
internal fun <P> MeasureObjectButton(measure: ObjectMeasure<P>, onChange: (ObjectMeasure<P>) -> Unit, onCapture: () -> Unit) {
    Button(onClick = {
        when (measure.stage) {
            ObjectMeasureStage.Prepare -> onChange(measure.start())
            ObjectMeasureStage.Capture -> if (measure.dimension().value != null) onChange(measure.next()) else onCapture()
            ObjectMeasureStage.Review -> onChange(ObjectMeasure())
        }
    }, modifier = Modifier.padding(top = 12.dp)) {
        Text(when (measure.stage) {
            ObjectMeasureStage.Prepare -> stringResource(R.string.ui_start_capture)
            ObjectMeasureStage.Capture -> if (measure.dimension().value != null) {
                if (measure.complete) stringResource(R.string.ui_review_dimensions) else stringResource(R.string.ui_next_dimension)
            } else stringResource(R.string.ui_capture_endpoint_1_s , measure.dimension().endpoints.size + 1)
            ObjectMeasureStage.Review -> stringResource(R.string.ui_new_object)
        })
    }
}
