package com.unimate.app.feature.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.unimate.app.R
import com.unimate.app.domain.calendar.EventCategory
import com.unimate.app.domain.calendar.EventOccurrence
import com.unimate.app.domain.calendar.EventStatus
import com.unimate.app.domain.calendar.LectureImpact
import com.unimate.app.domain.calendar.RepeatFrequency
import com.unimate.app.feature.productivity.label
import com.unimate.app.ui.components.Panel
import com.unimate.app.ui.components.SecondaryButton
import com.unimate.app.ui.components.SectionHeader
import com.unimate.app.ui.components.SupportingText
import com.unimate.app.ui.components.UniIcon
import com.unimate.app.ui.components.friendlyDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal enum class EventColor(val light: Color, val dark: Color) {
    GREEN(Color(0xFF087240), Color(0xFF86DBA7)),
    RED(Color(0xFFA72C38), Color(0xFFFFAFB6)),
    AMBER(Color(0xFF805200), Color(0xFFFFD27F)),
    PURPLE(Color(0xFF6C3C91), Color(0xFFDDBDFF)),
    BLUE(Color(0xFF235E9A), Color(0xFF9DCDFF)),
    TEAL(Color(0xFF006D69), Color(0xFF76DAD0)),
    GRAY(Color(0xFF565E59), Color(0xFFC0C9C3)),
}

internal enum class CategoryStyle(val label: Int, val icon: Int, val color: EventColor) {
    PUBLIC_HOLIDAY(R.string.cal_public_holiday, R.drawable.ic_gift, EventColor.RED),
    POYA_DAY(R.string.cal_poya_day, R.drawable.ic_moon, EventColor.RED),
    UNIVERSITY_HOLIDAY(R.string.cal_university_holiday, R.drawable.ic_university, EventColor.RED),
    SPECIAL_DAY(R.string.cal_special_day, R.drawable.ic_star, EventColor.AMBER),
    LECTURE(R.string.cal_lecture, R.drawable.ic_lecture, EventColor.GREEN),
    ONLINE_LECTURE(R.string.cal_online_lecture, R.drawable.ic_online, EventColor.GREEN),
    LAB(R.string.cal_lab, R.drawable.ic_lab, EventColor.BLUE),
    TUTORIAL(R.string.cal_tutorial, R.drawable.ic_tutorial, EventColor.PURPLE),
    EXAMINATION(R.string.cal_examination, R.drawable.ic_exam, EventColor.PURPLE),
    QUIZ(R.string.cal_quiz, R.drawable.ic_quiz, EventColor.PURPLE),
    ASSIGNMENT(R.string.cal_assignment, R.drawable.ic_assignment, EventColor.BLUE),
    PROJECT_DEADLINE(R.string.cal_project_deadline, R.drawable.ic_deadline, EventColor.BLUE),
    SEMESTER_START(R.string.cal_semester_start, R.drawable.ic_flag, EventColor.GREEN),
    SEMESTER_END(R.string.cal_semester_end, R.drawable.ic_finish, EventColor.GREEN),
    PERSONAL_EVENT(R.string.cal_personal, R.drawable.ic_personal, EventColor.AMBER),
    PRACTICAL_SUBMISSION(R.string.task_practical, R.drawable.ic_practical_submission, EventColor.BLUE),
    PRESENTATION(R.string.task_presentation, R.drawable.ic_presentation, EventColor.PURPLE),
    OTHER(R.string.cal_other, R.drawable.ic_dots, EventColor.GRAY),
}

internal val EventCategory.style: CategoryStyle get() = CategoryStyle.valueOf(name)

@Composable
internal fun EventColor.display(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() < .35f) dark else light

internal val EventOccurrence.color: EventColor
    get() = if (event.details.status == EventStatus.CANCELLED) EventColor.GRAY else event.details.category.style.color

internal val EventStatus.label: Int get() = if (this == EventStatus.CANCELLED) R.string.cal_cancelled else R.string.cal_scheduled

internal val RepeatFrequency.label: Int get() = when (this) {
    RepeatFrequency.NONE -> R.string.cal_repeat_none
    RepeatFrequency.DAILY -> R.string.cal_repeat_daily
    RepeatFrequency.WEEKLY -> R.string.cal_repeat_weekly
    RepeatFrequency.MONTHLY -> R.string.cal_repeat_monthly
    RepeatFrequency.YEARLY -> R.string.cal_repeat_yearly
}

internal val LectureImpact.label: Int get() = when (this) {
    LectureImpact.UNSPECIFIED -> R.string.cal_impact_unknown
    LectureImpact.NO_LECTURES -> R.string.cal_impact_no_lectures
    LectureImpact.EXCEPTION -> R.string.cal_impact_exception
}

@Composable
internal fun localizedTime(value: LocalTime): String =
    value.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(LocalConfiguration.current.locales[0]))

@Composable
internal fun occurrenceTimeLabel(occurrence: EventOccurrence): String {
    val details = occurrence.event.details
    if (occurrence.event.task != null) return details.endTime?.let { stringResource(R.string.planner_due, localizedTime(it)) }
        ?: stringResource(R.string.planner_due_date)
    if (details.allDay) return stringResource(R.string.cal_all_day)
    return stringResource(
        R.string.cal_event_time,
        details.startTime?.let { localizedTime(it) }.orEmpty(),
        details.endTime?.let { localizedTime(it) }.orEmpty(),
    )
}

@Composable
internal fun occurrenceDateLabel(occurrence: EventOccurrence): String {
    val start = friendlyDate(occurrence.date, FormatStyle.MEDIUM)
    return if (occurrence.date == occurrence.endDate) start else stringResource(
        R.string.date_range, start, friendlyDate(occurrence.endDate, FormatStyle.MEDIUM),
    )
}

@Composable
internal fun EventCard(occurrence: EventOccurrence, onOpen: () -> Unit, showDate: Boolean = true,
    attendance: com.unimate.app.domain.AttendanceStatus? = null,
    rescheduled: Boolean = false,
) {
    val item = occurrence.event.details
    val color = occurrence.color.display()
    Panel(Modifier.clickable(role = Role.Button, onClick = onOpen), compact = true) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
            Box(
                Modifier.size(32.dp).background(color.copy(alpha = .14f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.material3.Icon(
                    androidx.compose.ui.res.painterResource(item.category.style.icon),
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionHeader(item.title)
                if (showDate) SupportingText(occurrenceDateLabel(occurrence))
                SupportingText(occurrenceTimeLabel(occurrence))
                if (item.description.isNotBlank()) SupportingText(item.description)
                occurrence.event.task?.let { task ->
                    SupportingText(stringResource(task.status.label))
                }
                if (rescheduled && attendance != com.unimate.app.domain.AttendanceStatus.RESCHEDULED)
                    com.unimate.app.ui.components.AttendanceBadge(com.unimate.app.domain.AttendanceStatus.RESCHEDULED)
                if (attendance != null) com.unimate.app.ui.components.AttendanceBadge(attendance)
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = color.copy(alpha = .14f),
                    contentColor = color,
                ) {
                    Text(
                        stringResource(item.category.style.label),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                if (item.status == EventStatus.CANCELLED && attendance != com.unimate.app.domain.AttendanceStatus.CANCELLED) {
                    com.unimate.app.ui.components.AttendanceBadge(com.unimate.app.domain.AttendanceStatus.CANCELLED)
                }
            }
            UniIcon(R.drawable.ic_chevron, Modifier.size(18.dp))
        }
    }
}

@Composable
internal fun <T> CalendarChoice(label: String, options: List<T>, selected: T, onSelect: (T) -> Unit, text: @Composable (T) -> String) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        SupportingText(label)
        Box(Modifier.fillMaxWidth()) {
            SecondaryButton(text(selected), { open = true }, Modifier.fillMaxWidth())
            if (options.isNotEmpty()) {
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    options.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(text(option)) },
                            onClick = {
                                open = false
                                onSelect(option)
                            },
                            trailingIcon = { if (option == selected) UniIcon(R.drawable.ic_check) },
                        )
                    }
                }
            }
        }
    }
}
