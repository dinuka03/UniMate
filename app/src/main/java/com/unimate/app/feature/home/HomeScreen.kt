package com.unimate.app.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.unimate.app.R
import com.unimate.app.domain.AttendanceStatus
import com.unimate.app.ui.components.EmptyState
import com.unimate.app.ui.components.ErrorState
import com.unimate.app.ui.components.LoadingState
import com.unimate.app.ui.components.LectureCard
import com.unimate.app.ui.components.LectureDisplay
import com.unimate.app.ui.components.Panel
import com.unimate.app.ui.components.ScreenContent
import com.unimate.app.ui.components.SectionHeader
import com.unimate.app.ui.components.Stat
import com.unimate.app.ui.components.StatisticsGrid
import com.unimate.app.ui.components.SupportingText
import com.unimate.app.ui.components.friendlyDate
import java.time.LocalDateTime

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
)

@Composable
fun HomeScreen(
    uiState: HomeUiState,
    onImport: () -> Unit,
    now: LocalDateTime = LocalDateTime.now(),
    schedule: DashboardSchedule? = null,
    reminders: @Composable () -> Unit = {},
) {
    ScreenContent {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val greeting = when (now.hour) {
                in 0..11 -> R.string.greeting_morning
                in 12..16 -> R.string.greeting_afternoon
                else -> R.string.greeting_evening
            }
            Text(
                stringResource(greeting),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            SupportingText(friendlyDate(now.toLocalDate()))
        }
        Surface(
            shape = MaterialTheme.shapes.small.copy(all = CornerSize(12.dp)),
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ) {
            Text(
                schedule?.semester ?: stringResource(R.string.home_no_semester),
                Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                style = MaterialTheme.typography.labelLarge,
            )
        }

        if (schedule == null) {
            EmptyState(
                stringResource(R.string.home_empty_title),
                stringResource(R.string.home_import_body),
                R.drawable.ic_calendar,
                stringResource(R.string.action_import),
                onImport,
            )
        }

        StatisticsGrid(
            listOf(
                Stat(R.drawable.ic_calendar, stringResource(R.string.home_today), schedule?.today?.size?.toString()),
                Stat(R.drawable.ic_check, stringResource(R.string.stat_attended), schedule?.attending?.toString(), AttendanceStatus.ATTENDED),
                Stat(R.drawable.ic_close, stringResource(R.string.stat_absent), schedule?.notAttending?.toString(), AttendanceStatus.ABSENT),
                Stat(R.drawable.ic_clock, stringResource(R.string.stat_pending), schedule?.pending?.toString(), AttendanceStatus.PENDING),
            ),
        )

        if (schedule?.planningAttend != null) Panel {
            com.unimate.app.ui.components.DetailRow(stringResource(R.string.ui_planning_to_attend), schedule.planningAttend.toString())
            com.unimate.app.ui.components.DetailRow(stringResource(R.string.ui_planning_to_miss), schedule.planningSkip.toString())
            com.unimate.app.ui.components.DetailRow(stringResource(R.string.ui_cancelled_or_closed), schedule.cancelled.toString())
        }
        reminders()
        SectionHeader(stringResource(R.string.home_next_lecture))
        val next = schedule?.next
        if (next != null) LectureCard(next)
        else Panel { SupportingText(stringResource(R.string.home_no_next_lecture), Modifier.fillMaxWidth()) }

        SectionHeader(stringResource(R.string.home_today_lectures))
        if (schedule?.today.isNullOrEmpty()) {
            Panel { SupportingText(stringResource(R.string.calendar_no_lectures)) }
        } else {
            schedule.today.forEach { LectureCard(it) }
        }

        when (uiState) {
            HomeUiState.Loading -> LoadingState()
            HomeUiState.Unavailable -> ErrorState(stringResource(R.string.home_load_failure))
            is HomeUiState.Ready -> {
                if (uiState.semesters.isNotEmpty()) {
                    SectionHeader(stringResource(R.string.home_semesters))
                    uiState.semesters.forEach { semester ->
                        Panel { Text(semester.name, style = MaterialTheme.typography.titleMedium) }
                    }
                }
            }
        }
    }
}
