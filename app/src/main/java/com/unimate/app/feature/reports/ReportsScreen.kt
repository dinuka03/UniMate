package com.unimate.app.feature.reports

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.unimate.app.R
import com.unimate.app.domain.AttendanceStatus
import com.unimate.app.feature.attendance.displayPercentage
import com.unimate.app.ui.components.DetailRow
import com.unimate.app.ui.components.InfoStrip
import com.unimate.app.ui.components.Panel
import com.unimate.app.ui.components.ScreenContent
import com.unimate.app.ui.components.SectionHeader
import com.unimate.app.ui.components.SelectionPills
import com.unimate.app.ui.components.SettingsRow
import com.unimate.app.ui.components.Stat
import com.unimate.app.ui.components.StatisticsGrid
import com.unimate.app.ui.components.SupportingText

private enum class ReportView(val label: Int) { OVERVIEW(R.string.reports_overview), TRENDS(R.string.reports_trends) }

data class AttendanceReport(
    val percentage: Int,
    val attended: Int,
    val absent: Int,
    val cancelled: Int,
    val pending: Int,
    val target: Int?,
    val breakdown: List<ChartValue>,
    val subjects: List<ChartValue>,
    val weeks: List<ChartValue>,
)

@Composable
fun ReportsScreen(onCalculator: () -> Unit, report: AttendanceReport? = null,
    totals: com.unimate.app.domain.attendance.Totals? = null,
) {
    var view by rememberSaveable { mutableStateOf(ReportView.OVERVIEW) }
    ScreenContent {
        SelectionPills(ReportView.entries, view, { view = it }) { stringResource(it.label) }
        StatisticsGrid(
            listOf(
                Stat(R.drawable.ic_reports, stringResource(if (totals != null) R.string.qa_confirmed_attendance else R.string.stat_overall),
                    totals?.displayPercentage() ?: report?.let { stringResource(R.string.reports_percent_value, it.percentage) }),
                Stat(R.drawable.ic_check, stringResource(R.string.stat_attended), (totals?.attended ?: report?.attended)?.toString(), AttendanceStatus.ATTENDED),
                Stat(R.drawable.ic_close, stringResource(R.string.stat_absent), (totals?.absent ?: report?.absent)?.toString(), AttendanceStatus.ABSENT),
                Stat(R.drawable.ic_calendar, stringResource(R.string.stat_cancelled), (totals?.cancelled ?: report?.cancelled)?.toString(), AttendanceStatus.CANCELLED),
                Stat(R.drawable.ic_clock, stringResource(R.string.stat_pending), (totals?.pending ?: report?.pending)?.toString(), AttendanceStatus.PENDING),
            ),
        )
        when (view) {
            ReportView.OVERVIEW -> {
                ChartPanel(stringResource(R.string.reports_breakdown), AttendanceChart.DONUT, report?.breakdown.orEmpty())
                ChartPanel(stringResource(R.string.reports_by_subject), AttendanceChart.BAR, report?.subjects.orEmpty())
            }
            ReportView.TRENDS -> ChartPanel(stringResource(R.string.reports_weekly), AttendanceChart.LINE, report?.weeks.orEmpty())
        }
        Panel {
            SectionHeader(stringResource(R.string.reports_table))
            if (report?.subjects.isNullOrEmpty()) SupportingText(stringResource(R.string.reports_empty))
            else report.subjects.forEach { DetailRow(it.label, it.displayValue) }
        }
        Panel {
            val target = report?.target
            DetailRow(
                stringResource(R.string.reports_target),
                if (target == null) stringResource(R.string.reports_no_target)
                else stringResource(R.string.reports_percent_value, target),
            )
            SettingsRow(
                stringResource(R.string.reports_calculator), stringResource(R.string.planned),
                R.drawable.ic_reports, onCalculator,
            )
        }
    }
}

@Composable
fun AttendanceCalculatorScreen() {
    var total by rememberSaveable { mutableStateOf("") }
    var attended by rememberSaveable { mutableStateOf("") }
    var target by rememberSaveable { mutableStateOf("") }
    ScreenContent {
        InfoStrip(stringResource(R.string.reports_calculator_body))
        Panel {
            NumericField(total, R.string.reports_total_lectures) { total = it }
            NumericField(attended, R.string.reports_attended_lectures) { attended = it }
            NumericField(target, R.string.reports_target_percent) { target = it }
        }
    }
}

@Composable
private fun NumericField(value: String, label: Int, onValue: (String) -> Unit) {
    OutlinedTextField(
        value, { value -> if (value.all(Char::isDigit)) onValue(value) },
        Modifier.fillMaxWidth(),
        label = { Text(stringResource(label)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}
