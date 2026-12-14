package com.unimate.app.feature.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.unimate.app.R
import com.unimate.app.domain.calendar.EventOccurrence
import com.unimate.app.domain.calendar.calendarYears
import com.unimate.app.feature.timetable.monthDays
import com.unimate.app.ui.components.ErrorState
import com.unimate.app.ui.components.friendlyDate
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity

@Composable
internal fun monthLabel(month: YearMonth): String =
    month.format(DateTimeFormatter.ofPattern("LLLL yyyy", LocalConfiguration.current.locales[0]))

@Composable
internal fun MonthGrid(
    selected: LocalDate,
    today: LocalDate,
    events: List<EventOccurrence>,
    onSelect: (LocalDate) -> Unit,
) {
    val month = YearMonth.from(selected)
    val monthOccurrences = remember(month, events) {
        val first = month.atDay(1)
        val last = month.atEndOfMonth()
        buildMap<LocalDate, MutableList<EventOccurrence>> {
            events.forEach { event ->
                var date = maxOf(first, event.date)
                val through = minOf(last, event.lastOccupiedDate)
                while (!date.isAfter(through)) {
                    getOrPut(date) { mutableListOf() }.add(event)
                    date = date.plusDays(1)
                }
            }
        }
    }
    val locale = LocalConfiguration.current.locales[0]
    val digits = remember(locale) { NumberFormat.getIntegerInstance(locale).apply { isGroupingUsed = false } }
    Row(Modifier.fillMaxWidth()) {
        DayOfWeek.entries.forEach { weekday ->
            val full = weekday.getDisplayName(TextStyle.FULL, locale)
            Text(
                weekday.getDisplayName(if (LocalDensity.current.fontScale >= 1.3f) TextStyle.NARROW else TextStyle.SHORT, locale),
                modifier = Modifier.weight(1f).semantics { contentDescription = full },
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
        }
    }
    Column(Modifier.selectableGroup()) {
        monthDays(month, DayOfWeek.MONDAY).chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    if (day == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        val onDay = monthOccurrences[day].orEmpty()
                        MonthDay(
                            day, digits.format(day.dayOfMonth), day == selected, day == today,
                            onDay, { onSelect(day) }, Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthDay(
    date: LocalDate,
    number: String,
    selected: Boolean,
    today: Boolean,
    events: List<EventOccurrence>,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val count = pluralStringResource(R.plurals.cal_event_count, events.size, events.size)
    val dateLabel = friendlyDate(date)
    val description = if (events.isEmpty()) dateLabel else stringResource(R.string.cal_day_event_count, dateLabel, count)
    val todayLabel = stringResource(R.string.cal_today)
    val firstColor = events.firstOrNull()?.color?.display()
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.heightIn(min = 48.dp)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .semantics {
                contentDescription = description
                if (today) stateDescription = todayLabel
            }.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        val background = when {
            selected -> colors.primary
            today -> colors.primaryContainer
            firstColor != null -> firstColor.copy(alpha = .13f)
            else -> Color.Transparent
        }
        Surface(
            color = background,
            contentColor = if (selected) colors.onPrimary else colors.onSurface,
            shape = MaterialTheme.shapes.small,
        ) {
            Text(
                number, modifier = Modifier.padding(horizontal = 5.dp, vertical = 3.dp),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected || today) FontWeight.Bold else FontWeight.Normal,
            )
        }
        val indicators = events.map { it.color }.distinct()
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            indicators.take(3).forEach { color ->
                Box(Modifier.size(4.dp).background(color.display(), CircleShape))
            }
            if (indicators.size > 3) {
                Text(
                    stringResource(R.string.cal_more_indicators, indicators.size - 3),
                    style = MaterialTheme.typography.labelSmall, maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun MonthPicker(month: YearMonth, onDismiss: () -> Unit, onSelect: (YearMonth) -> Unit) {
    var pickedMonth by rememberSaveable { mutableStateOf(month.month) }
    var yearText by rememberSaveable { mutableStateOf(month.year.toString()) }
    val year = yearText.toIntOrNull()?.takeIf { it in calendarYears }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cal_pick_month)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CalendarChoice(stringResource(R.string.cal_pick_month), Month.entries, pickedMonth, { pickedMonth = it }) {
                    it.getDisplayName(TextStyle.FULL_STANDALONE, LocalConfiguration.current.locales[0])
                }
                OutlinedTextField(
                    yearText, { if (it.length <= 4 && it.all(Char::isDigit)) yearText = it },
                    label = { Text(stringResource(R.string.cal_year)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                if (year == null) ErrorState(stringResource(R.string.cal_invalid_year))
            }
        },
        confirmButton = {
            TextButton(enabled = year != null, onClick = { year?.let { onSelect(YearMonth.of(it, pickedMonth)) } }) {
                Text(stringResource(R.string.action_done))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
