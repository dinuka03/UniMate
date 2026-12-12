package com.unimate.app.feature.reports

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.unimate.app.R
import com.unimate.app.domain.analytics.*
import com.unimate.app.ui.components.*
import java.text.NumberFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun LazyListScope.signatureAnalyticsItems(
    state: SignatureAnalyticsState,
    filter: ReportFilter,
    saveTarget: suspend (Long?, SubjectKey?, Int?) -> Unit,
) {
    if (state.loading) {
        item { LoadingState() }
        return
    }
    if (state.failed) {
        item { ErrorState(stringResource(R.string.signature_analytics_failed)) }
        return
    }
    val rows = signatureSelection(state.rows, filter)
    val summary = summarizeSignatures(rows)
    val modules = rows.groupBy { it.subject }.entries.sortedBy { it.value.first().label }
    item("signature-summary") {
        Panel {
            SectionHeader(stringResource(R.string.signature_rate))
            SupportingText(stringResource(R.string.signature_personal_records))
            SignatureCounts(summary)
        }
    }
    item("signature-chart") {
        val scheme = MaterialTheme.colorScheme
        ChartPanel(stringResource(R.string.signature_composition), AttendanceChart.DONUT, listOf(
            ChartValue(stringResource(R.string.signature_signed), summary.signed, scheme.primary),
            ChartValue(stringResource(R.string.signature_not_signed), summary.notSigned, scheme.error),
            ChartValue(stringResource(R.string.signature_pending), summary.pending, scheme.tertiary),
            ChartValue(stringResource(R.string.signature_not_applicable), summary.notApplicable, scheme.outline),
        ), emptyText = stringResource(R.string.signature_chart_empty))
    }
    if (modules.isNotEmpty()) item("signature-modules") { SectionHeader(stringResource(R.string.signature_module_breakdown)) }
    items(modules, key = { "signature-module/${it.key.preferenceKey}" }) { (module, moduleRows) ->
        val totals = summarizeSignatures(moduleRows)
        val target = state.targets.target(module.semester, module)
        Panel {
            SectionHeader(moduleRows.first().label)
            SignatureCounts(totals)
            val goal = signaturePercent(target / 100.0)
            DetailRow(stringResource(R.string.signature_personal_target), goal)
            if (totals.rate != null) ComparisonBar(totals.rate, target, MaterialTheme.colorScheme.primary,
                stringResource(R.string.signature_chart_target, signaturePercent(totals.rate), goal))
        }
    }
    item("signature-calculator") {
        SignatureCalculator(summary, state.targets, filter.semester, filter.subject, saveTarget)
    }
}

@Composable
private fun SignatureCounts(summary: SignatureSummary) {
    DetailRow(stringResource(R.string.signature_rate), signaturePercent(summary.rate))
    DetailRow(stringResource(R.string.signature_signed), summary.signed.toString())
    DetailRow(stringResource(R.string.signature_not_signed), summary.notSigned.toString())
    DetailRow(stringResource(R.string.signature_pending), summary.pending.toString())
    DetailRow(stringResource(R.string.signature_not_applicable), summary.notApplicable.toString())
}

@Composable
internal fun SignatureCalculator(
    summary: SignatureSummary, targets: SignatureTargets, semester: Long?, module: SubjectKey?,
    saveTarget: suspend (Long?, SubjectKey?, Int?) -> Unit,
) {
    val saved = targets.target(semester, module)
    val configured = targets.configured(semester, module)
    var target by rememberSaveable(semester, module, saved) { mutableStateOf(targetInput(saved)) }
    var remaining by rememberSaveable(semester, module, summary.future) { mutableStateOf(summary.future.toString()) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val desired = basisPoints(target)
    val future = remaining.toIntOrNull()?.takeIf { it in 0..100_000 }
    val result = if (desired != null && future != null) summary.forecast(desired, future) else null
    fun save(value: Int?) {
        if (busy) return
        busy = true
        scope.launch {
            try { saveTarget(semester, module, value); failed = false }
            catch (error: Exception) {
                if (error is CancellationException) throw error
                failed = true
            } finally { busy = false }
        }
    }
    Panel {
        SectionHeader(stringResource(R.string.signature_calculator))
        DetailRow(stringResource(R.string.signature_personal_target), signaturePercent(saved / 100.0))
        SupportingText(stringResource(when {
            module != null -> R.string.signature_target_module
            semester != null -> R.string.signature_target_semester
            else -> R.string.signature_target_global
        }))
        TargetField(target) { target = it }
        PrimaryButton(stringResource(R.string.signature_save_target), { desired?.let(::save) }, enabled = !busy && desired != null)
        if ((semester != null || module != null) && configured != null) {
            SecondaryButton(stringResource(R.string.qa_use_inherited_target), { save(null) }, enabled = !busy)
        }
        NumberField(stringResource(R.string.signature_assumed_future), remaining) { remaining = it }
        SupportingText(stringResource(R.string.signature_forecast_assumptions))
        if (failed) ErrorState(stringResource(R.string.signature_target_save_failed))
        if (result == null) ErrorState(stringResource(R.string.signature_invalid_forecast))
        else {
            val unavailable = stringResource(R.string.signature_rate_na)
            val outcome = when {
                result.best == null -> R.string.signature_rate_na
                result.achievable -> R.string.signature_target_achievable
                else -> R.string.signature_target_unreachable
            }
            DetailRow(stringResource(R.string.signature_target_outcome), stringResource(outcome))
            DetailRow(stringResource(R.string.signature_required), if (result.best == null) unavailable else result.required.toString())
            DetailRow(stringResource(R.string.signature_allowed_unsigned), result.canMiss?.toString() ?: unavailable)
            DetailRow(stringResource(R.string.signature_best_projection), signaturePercent(result.best))
            DetailRow(stringResource(R.string.signature_worst_projection), signaturePercent(result.worst))
        }
    }
}

@Composable
private fun signaturePercent(value: Double?): String = if (value == null) stringResource(R.string.signature_rate_na) else {
    val locale = LocalConfiguration.current.locales[0]
    remember(locale, value) {
        NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 2 }.format(value / 100)
    }
}
