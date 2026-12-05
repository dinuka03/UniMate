package com.unimate.app.feature.timetable

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.unimate.app.R
import com.unimate.app.feature.home.HomeUiState
import com.unimate.app.ui.components.EmptyState
import com.unimate.app.ui.components.ErrorState
import com.unimate.app.ui.components.LoadingState
import com.unimate.app.ui.components.LectureCard
import com.unimate.app.ui.components.LectureDisplay
import com.unimate.app.ui.components.Panel
import com.unimate.app.ui.components.ScreenContent
import com.unimate.app.ui.components.SectionHeader
import com.unimate.app.ui.components.SelectionPills
import com.unimate.app.ui.components.SettingsRow
import com.unimate.app.ui.components.SupportingText
import com.unimate.app.ui.components.friendlyDate
import java.time.LocalDate
import java.time.format.FormatStyle
import java.time.temporal.WeekFields
import java.util.Locale

private enum class TimetableView(val label: Int) { WEEK(R.string.timetable_week), DAY(R.string.timetable_day) }

@Composable
fun TimetableScreen(
    onImport: () -> Unit,
    onCalendar: () -> Unit,
    onManage: () -> Unit,
    lecturesOn: (LocalDate) -> List<LectureDisplay> = { emptyList() },
    onLecture: ((LocalDate,Int)->Unit)? = null,
    semesterActive: Boolean = false,
    today: LocalDate = LocalDate.now(),
    todayRequest: Long? = null,
) {
    var view by rememberSaveable { mutableStateOf(TimetableView.WEEK) }
    var selectedDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    androidx.compose.runtime.LaunchedEffect(todayRequest) {
        if (todayRequest != null) {
            selectedDay = today.toEpochDay()
            view = TimetableView.DAY
        }
    }
    val date = LocalDate.ofEpochDay(selectedDay)
    val firstDay = date.with(WeekFields.of(Locale.getDefault()).dayOfWeek(), 1)
    val increment = if (view == TimetableView.WEEK) 7L else 1L
    ScreenContent {
        SelectionPills(TimetableView.entries, view, { view = it }) { stringResource(it.label) }
        Panel {
            DateNavigator(
                label = if (view == TimetableView.WEEK) {
                    stringResource(R.string.date_range, friendlyDate(firstDay, FormatStyle.MEDIUM), friendlyDate(firstDay.plusDays(6), FormatStyle.MEDIUM))
                } else {
                    friendlyDate(date)
                },
                onPrevious = { selectedDay -= increment },
                onNext = { selectedDay += increment },
            )
            if (view == TimetableView.WEEK) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    repeat(7) { index ->
                        val day = firstDay.plusDays(index.toLong())
                        CalendarDay(day, day == date, { selectedDay = day.toEpochDay() }, Modifier.weight(1f))
                    }
                }
                SupportingText(friendlyDate(date))
            }
        }
        val weekDays = if (view == TimetableView.WEEK && semesterActive) (0L..6L).map(firstDay::plusDays) else listOf(date)
        val lectures = weekDays.flatMap { day -> lecturesOn(day).mapIndexed { index, lecture -> Triple(day,index,lecture) } }
        if (lectures.isEmpty()) {
            EmptyState(
                stringResource(R.string.calendar_no_lectures),
                if (semesterActive) friendlyDate(date) else stringResource(R.string.timetable_empty),
                R.drawable.ic_calendar,
                stringResource(R.string.action_import),
                onImport,
            )
        } else {
            lectures.groupBy { it.first }.forEach { (day, rows) ->
                if (weekDays.size > 1) SectionHeader(friendlyDate(day))
                rows.forEach { (_, index, lecture) -> LectureCard(lecture,onLecture?.let { { it(day,index) } }) }
            }
        }
        Panel {
            SettingsRow(stringResource(R.string.cal_open_calendar), icon = R.drawable.ic_month_grid, onClick = onCalendar)
            SettingsRow(stringResource(R.string.timetable_manage), icon = R.drawable.ic_settings, onClick = onManage)
        }
    }
}

@Composable
fun TimetableManagementScreen(onImport: () -> Unit, onSemesters: () -> Unit, onEdit: () -> Unit) {
    ScreenContent {
        Panel {
            SettingsRow(stringResource(R.string.action_import), icon = R.drawable.ic_upload, onClick = onImport)
            SettingsRow(stringResource(R.string.semester_manage), icon = R.drawable.ic_calendar, onClick = onSemesters)
            SettingsRow(stringResource(R.string.timetable_edit), null, R.drawable.ic_settings, onEdit)
        }
    }
}
