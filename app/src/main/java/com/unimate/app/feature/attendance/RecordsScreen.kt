package com.unimate.app.feature.attendance

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.unimate.app.R
import com.unimate.app.domain.AttendanceStatus
import com.unimate.app.ui.components.AttendanceBadge
import com.unimate.app.ui.components.DateField
import com.unimate.app.ui.components.DetailRow
import com.unimate.app.ui.components.EmptyState
import com.unimate.app.ui.components.ErrorState
import com.unimate.app.ui.components.LectureCard
import com.unimate.app.ui.components.LectureDisplay
import com.unimate.app.ui.components.Panel
import com.unimate.app.ui.components.ScreenContent
import com.unimate.app.ui.components.SecondaryButton
import com.unimate.app.ui.components.SectionHeader
import com.unimate.app.ui.components.SelectionPills
import com.unimate.app.ui.components.SettingsRow
import com.unimate.app.ui.components.Stat
import com.unimate.app.ui.components.StatisticsGrid
import com.unimate.app.ui.components.friendlyDate
import com.unimate.app.ui.components.label
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

data class AttendanceRecordDisplay(
    val lecture: LectureDisplay,
    val subject: String,
    val semester: String,
    val date: LocalDate,
    val status: AttendanceStatus,
)

private enum class RecordView(val label: Int) {
    SUBJECT(R.string.records_by_subject), DAILY(R.string.records_daily),
    MONTHLY(R.string.records_monthly), SEMESTER(R.string.records_semester),
}

@Composable
fun RecordsScreen(onDetails: () -> Unit, records: List<AttendanceRecordDisplay> = emptyList()) {
    var view by rememberSaveable { mutableStateOf(RecordView.SUBJECT) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf<AttendanceStatus?>(null) }
    var startDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var endDay by rememberSaveable { mutableStateOf<Long?>(null) }
    ScreenContent {
        StatisticsGrid(
            listOf(
                Stat(R.drawable.ic_reports, stringResource(R.string.stat_overall)),
                Stat(R.drawable.ic_clock, stringResource(R.string.stat_pending), status = AttendanceStatus.PENDING),
            ),
        )
        SelectionPills(RecordView.entries, view, { view = it }) { stringResource(it.label) }
        SecondaryButton(stringResource(R.string.records_filters), { showFilters = !showFilters }, icon = R.drawable.ic_filter)
        if (showFilters) {
            Panel {
                SectionHeader(stringResource(R.string.records_status))
                SelectionPills(listOf(null) + AttendanceStatus.entries, status, { status = it }) {
                    stringResource(it?.label ?: R.string.records_any_status)
                }
                status?.let { AttendanceBadge(it) }
                DateField(stringResource(R.string.date_select_start), startDay?.let(LocalDate::ofEpochDay), { startDay = it.toEpochDay() }, Modifier.fillMaxWidth())
                DateField(stringResource(R.string.date_select_end), endDay?.let(LocalDate::ofEpochDay), { endDay = it.toEpochDay() }, Modifier.fillMaxWidth())
                val start = startDay
                val end = endDay
                if (start != null && end != null && end < start) ErrorState(stringResource(R.string.date_invalid_range))
                SecondaryButton(stringResource(R.string.action_clear), {
                    status = null
                    startDay = null
                    endDay = null
                })
            }
        }
        SectionHeader(stringResource(view.label))
        val filtered = records
            .filter {
                val day = it.date.toEpochDay()
                (status == null || status == it.status) &&
                    (startDay?.let { start -> day >= start } ?: true) &&
                    (endDay?.let { end -> day <= end } ?: true)
            }
            .sortedByDescending { it.date }
        if (filtered.isEmpty()) {
            EmptyState(
                stringResource(R.string.records_empty), stringResource(R.string.records_empty_body),
                R.drawable.ic_records,
            )
        } else {
            filtered.groupBy { record ->
                when (view) {
                    RecordView.SUBJECT -> record.subject
                    RecordView.DAILY -> friendlyDate(record.date)
                    RecordView.MONTHLY -> YearMonth.from(record.date)
                        .format(DateTimeFormatter.ofPattern("LLLL yyyy", Locale.getDefault()))
                    RecordView.SEMESTER -> record.semester
                }
            }.forEach { (group, entries) ->
                SectionHeader(group)
                entries.forEach { AttendanceRecordCard(it) }
            }
        }
        Panel {
            SettingsRow(stringResource(R.string.records_detail), icon = R.drawable.ic_file, onClick = onDetails)
        }
    }
}

@Composable
fun AttendanceRecordDetailsScreen(record: AttendanceRecordDisplay? = null) {
    ScreenContent {
        if (record == null) {
            EmptyState(
                stringResource(R.string.records_empty), stringResource(R.string.records_detail_empty),
                R.drawable.ic_file,
            )
        } else {
            AttendanceRecordCard(record)
        }
    }
}

@Composable
private fun AttendanceRecordCard(record: AttendanceRecordDisplay) {
    LectureCard(record.lecture)
    Panel {
        DetailRow(stringResource(R.string.semester_name), record.semester)
        DetailRow(stringResource(R.string.record_date), friendlyDate(record.date))
        AttendanceBadge(record.status)
    }
}
