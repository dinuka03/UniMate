package com.unimate.app.feature.timetable

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.unimate.app.R
import com.unimate.app.ui.components.Panel
import com.unimate.app.ui.components.ScreenContent
import com.unimate.app.ui.components.SectionHeader
import com.unimate.app.ui.components.SupportingText
import com.unimate.app.ui.components.UniIcon
import com.unimate.app.ui.components.friendlyDate
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

@Composable
fun CalendarScreen() {
    val today = LocalDate.now()
    var selection by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    val selected = LocalDate.ofEpochDay(selection)
    val month = YearMonth.from(selected)
    val locale = Locale.getDefault()
    val firstDay = WeekFields.of(locale).firstDayOfWeek
    val days = monthDays(month, firstDay)
    ScreenContent {
        Panel {
            DateNavigator(
                month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)),
                { selection = selected.minusMonths(1).toEpochDay() },
                { selection = selected.plusMonths(1).toEpochDay() },
            )
            Row(Modifier.fillMaxWidth()) {
                repeat(7) { index ->
                    Text(
                        firstDay.plus(index.toLong()).getDisplayName(TextStyle.NARROW, locale),
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            androidx.compose.foundation.layout.Column(Modifier.selectableGroup()) {
                days.chunked(7).forEach { week ->
                    Row(Modifier.fillMaxWidth()) {
                        week.forEach { day ->
                            if (day == null) Spacer(Modifier.weight(1f))
                            else CalendarDay(day, day == selected, { selection = day.toEpochDay() }, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        Panel {
            SectionHeader(friendlyDate(selected))
            SupportingText(stringResource(R.string.calendar_no_lectures))
        }
    }
}

internal fun monthDays(month: YearMonth, firstDay: java.time.DayOfWeek): List<LocalDate?> {
    val offset = (month.atDay(1).dayOfWeek.value - firstDay.value + 7) % 7
    val length = offset + month.lengthOfMonth()
    return List(((length + 6) / 7) * 7) { index ->
        (index - offset + 1).takeIf { it in 1..month.lengthOfMonth() }?.let(month::atDay)
    }
}

@Composable
fun DateNavigator(label: String, onPrevious: () -> Unit, onNext: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        IconButton(onPrevious) { UniIcon(R.drawable.ic_chevron, Modifier.rotate(180f), stringResource(R.string.action_previous)) }
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        IconButton(onNext) { UniIcon(R.drawable.ic_chevron, description = stringResource(R.string.action_next)) }
    }
}

@Composable
fun CalendarDay(day: LocalDate, selected: Boolean, onSelect: () -> Unit, modifier: Modifier = Modifier) {
    val description = friendlyDate(day)
    Box(
        modifier.heightIn(min = 48.dp)
            .selectable(selected, role = Role.RadioButton, onClick = onSelect)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.size(34.dp),
            shape = MaterialTheme.shapes.small,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
