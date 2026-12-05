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
) {
    var view by rememberSaveable { mutableStateOf(TimetableView.WEEK) }
    var selectedDay by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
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
        val lectures = lecturesOn(date)
        if (lectures.isEmpty()) {
            EmptyState(
                stringResource(R.string.calendar_no_lectures),
                stringResource(R.string.timetable_empty),
                R.drawable.ic_calendar,
                stringResource(R.string.action_import),
                onImport,
            )
        } else {
            lectures.forEach { LectureCard(it) }
        }
        Panel {
            SettingsRow(stringResource(R.string.cal_open_calendar), icon = R.drawable.ic_month_grid, onClick = onCalendar)
            SettingsRow(stringResource(R.string.timetable_manage), icon = R.drawable.ic_settings, onClick = onManage)
        }
    }
}

@Composable
fun TimetableEditorScreen(onImport: () -> Unit) {
    ScreenContent {
        EmptyState(
            stringResource(R.string.home_empty_title), stringResource(R.string.timetable_edit_planned),
            R.drawable.ic_calendar, stringResource(R.string.action_import), onImport,
        )
    }
}

@Composable
fun TimetableManagementScreen(onImport: () -> Unit, onSemesters: () -> Unit, onEdit: () -> Unit, onDetails: () -> Unit) {
    ScreenContent {
        Panel {
            SettingsRow(stringResource(R.string.action_import), icon = R.drawable.ic_upload, onClick = onImport)
            SettingsRow(stringResource(R.string.semester_manage), icon = R.drawable.ic_calendar, onClick = onSemesters)
            SettingsRow(stringResource(R.string.timetable_edit), stringResource(R.string.planned), R.drawable.ic_settings, onEdit)
            SettingsRow(stringResource(R.string.lecture_details), icon = R.drawable.ic_file, onClick = onDetails)
        }
    }
}

@Composable
fun SemesterManagementScreen(state: HomeUiState, onImport: () -> Unit) {
    ScreenContent {
        when (state) {
            HomeUiState.Loading -> LoadingState()
            HomeUiState.Unavailable -> ErrorState(stringResource(R.string.home_load_failure))
            is HomeUiState.Ready -> {
                if (state.semesters.isEmpty()) {
                    EmptyState(
                        stringResource(R.string.semester_empty), stringResource(R.string.semester_planned),
                        R.drawable.ic_calendar, stringResource(R.string.action_import), onImport,
                    )
                } else {
                    SectionHeader(stringResource(R.string.home_semesters))
                    state.semesters.forEach { Panel { Text(it.name, style = MaterialTheme.typography.titleMedium) } }
                    SupportingText(stringResource(R.string.semester_planned))
                }
            }
        }
    }
}
