package io.github.sceneview.demo.demos.internal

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

internal fun objectMeasureChip(axis: ObjectDimension, value: ObjectMeasureValue?): String =
    "${axis.symbol}: ${objectMeasureNumber(value)}" + if (value != null) " mm" else ""

internal fun objectMeasureStatus(strings: io.github.sceneview.demo.common.DemoStrings, axis: ObjectDimension, value: ObjectMeasureValue): String =
    strings.get(when (value.provenance) {
        ObjectMeasureProvenance.Manual -> R.string.object_dimension_manual
        ObjectMeasureProvenance.Measured -> R.string.object_dimension_measured
    }, axis.label(strings))

internal fun objectMeasureInputError(input: String, edited: Boolean): Boolean =
    edited && parseObjectMillimeters(input) == null

@Composable
internal fun <P> MeasureObjectCard(
    measure: ObjectMeasure<P>,
    depthSupported: Boolean,
    message: String?,
    onChange: (ObjectMeasure<P>) -> Unit,
) {
    val strings = io.github.sceneview.demo.common.demoStrings()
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
                    Text(stringResource(R.string.ui_hold_the_phone_50_60_cm_from_the_object_and_move_slightly_sideway))
                    Text(stringResource(R.string.ui_aim_at_two_ends_of_each_dimension_on_the_object_change_your_viewp), style = MaterialTheme.typography.bodySmall)
                    if (!depthSupported) Text(stringResource(R.string.ui_depth_is_not_available_yet_you_can_enter_dimensions_manually), style = MaterialTheme.typography.bodySmall)
                }
                ObjectMeasureStage.Capture -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        ObjectDimension.entries.forEach { axis ->
                            TextButton(onClick = { onChange(measure.select(axis)) }, modifier = Modifier.weight(1f)) {
                                Text(objectMeasureChip(axis, measure.dimension(axis).value))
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
                        TextButton(onClick = { editing = measure.selected }) { Text(stringResource(R.string.ui_edit_mm)) }
                    }
                }
                ObjectMeasureStage.Review -> {
                    Text(
                        ObjectDimension.entries.joinToString(" × ") { objectMeasureNumber(measure.dimension(it).value) } + " mm",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    ObjectDimension.entries.forEach { axis ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            val value = measure.dimension(axis).value
                            TextButton(onClick = { editing = axis }, modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.ui_1_s_2_s_mm , axis.label(strings), objectMeasureNumber(value)) + if (value?.provenance == ObjectMeasureProvenance.Manual) stringResource(R.string.ui_manual) else "", color = MaterialTheme.colorScheme.onSurface)
                            }
                            TextButton(onClick = { onChange(measure.repeat(axis)) }) { Text(stringResource(R.string.ui_repeat)) }
                        }
                    }
                }
            }
        }
    }
    editing?.let { axis ->
        var input by remember(axis) { mutableStateOf(measure.dimension(axis).value?.let { objectMeasureNumber(it) }.orEmpty()) }
        var edited by remember(axis) { mutableStateOf(false) }
        val parsed = parseObjectMillimeters(input)
        val inputError = objectMeasureInputError(input, edited)
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(R.string.ui_1_s_in_millimeters , axis.label(strings))) },
            text = {
                OutlinedTextField(
                    value = input, onValueChange = { input = it; edited = true }, singleLine = true,
                    label = { Text(stringResource(R.string.ui_millimeters)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = inputError,
                    supportingText = { Text(if (inputError) stringResource(R.string.ui_enter_a_number_above_0) else stringResource(R.string.ui_saved_as_manual)) },
                )
            },
            confirmButton = { TextButton(enabled = parsed != null, onClick = {
                parsed?.let { onChange(measure.correct(axis, it)) }
                editing = null
            }) { Text(stringResource(R.string.scan_result_rename_save)) } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.hd_pack_dialog_cancel)) } },
        )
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
