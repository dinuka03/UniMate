package com.unimate.app.ui.components

import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.unimate.app.R
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private const val MILLIS_PER_DAY = 86_400_000L

@Composable
fun friendlyDate(date: LocalDate, style: FormatStyle = FormatStyle.FULL): String =
    date.format(DateTimeFormatter.ofLocalizedDate(style).withLocale(LocalConfiguration.current.locales[0]))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(
    label: String,
    value: LocalDate?,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    SecondaryButton(
        label = if (value == null) label else stringResource(R.string.field_value, label, friendlyDate(value, FormatStyle.MEDIUM)),
        onClick = { open = true },
        modifier = modifier,
        icon = R.drawable.ic_calendar,
    )
    if (open) {
        val size = LocalWindowInfo.current.containerSize
        val compact = with(LocalDensity.current) { size.width.toDp() < 360.dp || size.height.toDp() < 480.dp }
        val state = rememberDatePickerState(
            initialSelectedDateMillis = value?.toEpochDay()?.times(MILLIS_PER_DAY),
            initialDisplayMode = if (compact) {
                DisplayMode.Input
            } else {
                DisplayMode.Picker
            },
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(
                    enabled = state.selectedDateMillis != null,
                    onClick = {
                        state.selectedDateMillis?.let { onSelect(LocalDate.ofEpochDay(it / MILLIS_PER_DAY)) }
                        open = false
                    },
                ) {
                    Text(stringResource(R.string.date_choose))
                }
            },
            dismissButton = {
                TextButton(onClick = { open = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        ) {
            DatePicker(state)
        }
    }
}
