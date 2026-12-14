package com.unimate.app.feature.timetable

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.unimate.app.R
import com.unimate.app.ui.components.CompactAction
import com.unimate.app.ui.components.LectureDisplay
import com.unimate.app.ui.components.Panel
import com.unimate.app.ui.components.ScreenContent
import com.unimate.app.ui.components.SectionHeader
import com.unimate.app.ui.components.SelectionPills
import com.unimate.app.ui.components.SessionCard
import com.unimate.app.ui.components.SettingsRow
import com.unimate.app.ui.components.SupportingText
import com.unimate.app.ui.components.friendlyDate
import java.time.LocalDate
import java.time.format.FormatStyle
import java.time.temporal.WeekFields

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
    semesterName: String? = null,
    onSemesters: () -> Unit = onManage,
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
    val firstDay = date.with(WeekFields.of(LocalConfiguration.current.locales[0]).dayOfWeek(), 1)
    val increment = if (view == TimetableView.WEEK) 7L else 1L
    ScreenContent(compact = true) {
        SectionHeader(semesterName ?: stringResource(R.string.home_no_semester))
        val importLabel = stringResource(R.string.action_import)
        val semestersLabel = stringResource(R.string.semester_manage)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < 265.dp || LocalDensity.current.fontScale >= 1.5f) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompactAction(importLabel, R.drawable.ic_upload, onImport, Modifier.fillMaxWidth())
                    CompactAction(semestersLabel, R.drawable.ic_calendar, onSemesters, Modifier.fillMaxWidth())
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompactAction(importLabel, R.drawable.ic_upload, onImport, Modifier.weight(1f))
                    CompactAction(semestersLabel, R.drawable.ic_calendar, onSemesters, Modifier.weight(1f))
                }
            }
        }
        SelectionPills(TimetableView.entries, view, { view = it }) { stringResource(it.label) }
        Panel(compact = true) {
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
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val scroll = maxWidth < 336.dp
                    Row(if (scroll) Modifier.horizontalScroll(rememberScrollState()) else Modifier.fillMaxWidth()) {
                        repeat(7) { index ->
                            val day = firstDay.plusDays(index.toLong())
                            CalendarDay(day, day == date, {
                                selectedDay = day.toEpochDay()
                                view = TimetableView.DAY
                            }, if (scroll) Modifier.width(48.dp) else Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        val weekDays = if (view == TimetableView.WEEK && semesterActive) (0L..6L).map(firstDay::plusDays) else listOf(date)
        val lectures = weekDays.flatMap { day -> lecturesOn(day).mapIndexed { index, lecture -> Triple(day,index,lecture) } }
        if (lectures.isEmpty()) {
            Panel(compact = true) {
                SectionHeader(stringResource(R.string.calendar_no_lectures))
                if (!semesterActive) SupportingText(stringResource(R.string.timetable_empty))
            }
        } else {
            lectures.groupBy { it.first }.forEach { (day, rows) ->
                if (weekDays.size > 1) SectionHeader(friendlyDate(day))
                rows.forEach { (_, index, lecture) -> SessionCard(lecture, onLecture?.let { { it(day, index) } }) }
            }
        }
        Panel(compact = true) {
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
