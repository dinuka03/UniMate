package com.unimate.app.feature.reports

import com.unimate.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.*
import com.unimate.app.domain.analytics.Risk
import com.unimate.app.domain.analytics.SubjectReport
import com.unimate.app.domain.analytics.subjectReports
import com.unimate.app.domain.analytics.summarize
import com.unimate.app.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun HomeAnalytics(state: AnalyticsState, open: () -> Unit) {
    val term = state.activeSemester ?: return
    var result by remember(term) { mutableStateOf<HomeInsight?>(null) }
    LaunchedEffect(state,term) {
        result = withContext(Dispatchers.Default) {
            val rows = state.rows.filter { it.subject.semester == term }
            val summary = summarize(rows,state.now)
            val risks = subjectReports(rows,state.now,state.settings).filter { it.risk in setOf(Risk.BelowTarget,Risk.Unreachable) }
            HomeInsight(summary.counts.percentage, summary.counts.pending, summary.remaining, risks.size, risks.firstOrNull())
        }
    }
    val insight = result ?: return
    Panel {
        SectionHeader(stringResource(R.string.qa_attendance_insights))
        DetailRow(stringResource(R.string.ui_confirmed_personal_target), "${percent(insight.percentage)} / ${targetLabel(state.settings.target(term))}")
        DetailRow(stringResource(R.string.ui_pending_remaining), "${insight.pending} / ${insight.remaining}")
        DetailRow(stringResource(R.string.ui_subjects_below_target), insight.riskCount.toString())
        insight.risk?.let { SupportingText("${it.label} · ${forecastAction(it.forecast)}") }
        SecondaryButton(stringResource(R.string.qa_open_reports), open)
    }
}

private data class HomeInsight(val percentage: Double?, val pending: Int, val remaining: Int,
    val riskCount: Int, val risk: SubjectReport?)
