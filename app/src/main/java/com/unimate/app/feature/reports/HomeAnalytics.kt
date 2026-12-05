package com.unimate.app.feature.reports

import androidx.compose.runtime.*
import com.unimate.app.domain.analytics.Risk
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
            HomeInsight(summary.counts.percentage,summary.counts.pending,summary.remaining,risks.size,risks.firstOrNull()?.let { "${it.label} · ${forecastAction(it.forecast)}" })
        }
    }
    val insight = result ?: return
    Panel {
        SectionHeader("Attendance insights")
        DetailRow("Confirmed / personal target", "${percent(insight.percentage)} / ${targetLabel(state.settings.target(term))}")
        DetailRow("Pending / remaining", "${insight.pending} / ${insight.remaining}")
        DetailRow("Subjects below target", insight.riskCount.toString())
        insight.message?.let { SupportingText(it) }
        SecondaryButton("Open reports", open)
    }
}

private data class HomeInsight(val percentage: Double?, val pending: Int, val remaining: Int, val riskCount: Int, val message: String?)
