package com.unimate.app.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.unimate.app.R
import com.unimate.app.domain.AttendanceStatus
import com.unimate.app.ui.components.CompactAction
import com.unimate.app.ui.components.ErrorState
import com.unimate.app.ui.components.LectureDisplay
import com.unimate.app.ui.components.LoadingState
import com.unimate.app.ui.components.Panel
import com.unimate.app.ui.components.ScreenContent
import com.unimate.app.ui.components.SectionHeader
import com.unimate.app.ui.components.SessionCard
import com.unimate.app.ui.components.SupportingText
import com.unimate.app.ui.components.attendanceColor
import com.unimate.app.ui.components.friendlyDate
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.FormatStyle

data class DashboardSchedule(
    val semester: String,
    val today: List<LectureDisplay>,
    val next: LectureDisplay?,
    val attending: Int?,
    val notAttending: Int?,
    val pending: Int?,
    val planningAttend: Int? = null,
    val planningSkip: Int? = null,
    val cancelled: Int? = null,
    val nextDate: LocalDate? = null,
)

@Composable
fun HomeScreen(
    uiState: HomeUiState,
    onImport: () -> Unit,
    now: LocalDateTime = LocalDateTime.now(),
    schedule: DashboardSchedule? = null,
    onPlanner: (() -> Unit)? = null,
    onRecords: (() -> Unit)? = null,
    onBackup: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    reminders: @Composable () -> Unit = {},
) {
    ScreenContent(compact = true) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SupportingText(friendlyDate(now.toLocalDate()))
            SectionHeader(schedule?.semester ?: stringResource(R.string.home_no_semester))
        }
        val next = schedule?.next
        if (next != null) {
            SessionCard(next, onNext, featured = true,
                date = schedule.nextDate?.takeUnless { it == now.toLocalDate() }?.let { friendlyDate(it, FormatStyle.MEDIUM) })
        } else {
            Panel(compact = true) {
                SectionHeader(stringResource(R.string.home_next_lecture))
                SupportingText(stringResource(R.string.home_no_next_lecture))
            }
        }
        val actions = listOfNotNull(
            Triple(R.string.action_import, R.drawable.ic_upload, onImport),
            onPlanner?.let { Triple(R.string.academic_planner, R.drawable.ic_assignment, it) },
            onRecords?.let { Triple(R.string.nav_records, R.drawable.ic_records, it) },
            onBackup?.let { Triple(R.string.backup_title, R.drawable.ic_file, it) },
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = if (maxWidth < 265.dp || LocalDensity.current.fontScale >= 1.5f) 1 else 2
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                actions.chunked(columns).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { (label, icon, action) ->
                            CompactAction(stringResource(label), icon, action, Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        if (schedule != null) {
            Panel(compact = true) {
                SectionHeader(stringResource(R.string.home_attendance_today))
                AttendanceOverview(schedule)
                listOf(
                    R.string.ui_planning_to_attend to schedule.planningAttend,
                    R.string.ui_planning_to_miss to schedule.planningSkip,
                    R.string.ui_cancelled_or_closed to schedule.cancelled,
                ).forEach { (label, value) ->
                    if (value != null && value > 0) SupportingText("${stringResource(label)} · $value")
                }
            }
        }

        SectionHeader(stringResource(R.string.home_today_lectures))
        if (schedule?.today.isNullOrEmpty()) {
            SupportingText(stringResource(if (schedule == null) R.string.home_import_body else R.string.calendar_no_lectures))
        } else {
            schedule.today.forEach { SessionCard(it) }
        }
        reminders()

        when (uiState) {
            HomeUiState.Loading -> LoadingState()
            HomeUiState.Unavailable -> ErrorState(stringResource(R.string.home_load_failure))
            is HomeUiState.Ready -> if (uiState.semesters.isNotEmpty()) {
                SectionHeader(stringResource(R.string.home_semesters))
                uiState.semesters.forEach { semester -> SupportingText(semester.name) }
            }
        }
    }
}

@Composable
private fun AttendanceOverview(schedule: DashboardSchedule) {
    val counts = listOf(
        Triple(R.string.stat_attended, schedule.attending, AttendanceStatus.ATTENDED),
        Triple(R.string.stat_absent, schedule.notAttending, AttendanceStatus.ABSENT),
        Triple(R.string.stat_pending, schedule.pending, AttendanceStatus.PENDING),
    )
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth < 260.dp || LocalDensity.current.fontScale >= 1.5f) 1 else 3
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            counts.chunked(columns).forEach { group ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    group.forEach { (label, value, status) ->
                        val color = attendanceColor(status)
                        Surface(Modifier.weight(1f), shape = MaterialTheme.shapes.small, color = color.copy(alpha = .10f)) {
                            Column(Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
                                Text(value?.toString() ?: stringResource(R.string.no_value),
                                    color = color, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
