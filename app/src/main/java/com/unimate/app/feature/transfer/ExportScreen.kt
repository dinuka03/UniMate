package com.unimate.app.feature.transfer

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.unimate.app.R
import androidx.compose.ui.unit.dp
import com.unimate.app.UniMateApplication
import com.unimate.app.domain.analytics.ReportFilter
import com.unimate.app.domain.analytics.SubjectKey
import com.unimate.app.feature.reports.AnalyticsState
import com.unimate.app.ui.components.LabeledCheckbox
import com.unimate.app.ui.components.ScreenContent
import com.unimate.app.ui.components.ActionRow
import com.unimate.app.ui.components.Panel
import com.unimate.app.ui.components.PrimaryButton
import com.unimate.app.ui.components.SecondaryButton
import com.unimate.app.ui.components.SectionHeader
import com.unimate.app.ui.components.SelectionPills
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.time.DayOfWeek
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ExportScreen(app: UniMateApplication, state: AnalyticsState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pdf by rememberSaveable { mutableStateOf(true) }
    var kind by rememberSaveable { mutableStateOf(CsvReport.History) }
    var semester by rememberSaveable { mutableStateOf<Long?>(state.activeSemester) }
    var subjectTerm by rememberSaveable { mutableStateOf<Long?>(null) }
    var subjectModule by rememberSaveable { mutableStateOf<Long?>(null) }
    val subject = subjectTerm?.let { term -> subjectModule?.let { SubjectKey(term, it) } }
    val today = state.today(semester)
    var period by rememberSaveable { mutableStateOf("Full semester") }
    var start by rememberSaveable { mutableStateOf("") }
    var end by rememberSaveable { mutableStateOf("") }
    var reasons by rememberSaveable { mutableStateOf(false) }
    var notes by rememberSaveable { mutableStateOf(false) }
    var sections by remember { mutableStateOf(ReportSection.entries.toSet() - ReportSection.Signatures) }
    var data by remember { mutableStateOf<ByteArray?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val from = when (period) {
        "Daily" -> today
        "Weekly" -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        "Monthly" -> today.withDayOfMonth(1)
        "Custom" -> runCatching { LocalDate.parse(start) }.getOrNull()
        else -> null
    }
    val through = when (period) {
        "Daily" -> today
        "Weekly" -> from?.plusDays(6)
        "Monthly" -> today.with(TemporalAdjusters.lastDayOfMonth())
        "Custom" -> runCatching { LocalDate.parse(end) }.getOrNull()
        else -> null
    }
    val filter = ReportFilter(semester = semester, subject = subject, from = from, through = through)
    val valid = filter.valid && (period != "Custom" || from?.year in 1900..2100 && through?.year in 1900..2100)
    val includeSignatures = if (pdf) ReportSection.Signatures in sections else kind.signatureLabel != null
    val attendanceOutput = if (pdf) sections.any { it != ReportSection.Signatures } else kind.signatureLabel == null
    fun operate(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = ""
        scope.launch {
            try { block() }
            catch (error: Exception) {
                if (error is CancellationException) throw error
                message = context.getString(R.string.release_ui_export_failed_check_the_selected_dates_and_available_st)
            } finally { busy = false }
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) data?.let { bytes -> operate { saveDocument(context, uri, bytes); message = context.getString(R.string.release_ui_report_saved) } }
        data = null
    }
    fun generate(share: Boolean) = operate {
        val reportName = if (includeSignatures && !attendanceOutput) "signatures" else "attendance"
        val name = "UniMate-$reportName-$today.${if (pdf) "pdf" else "csv"}"
        val mime = if (pdf) "application/pdf" else "text/csv"
        val bytes = withContext(Dispatchers.IO) {
            val signatures = if (includeSignatures) SignatureExport(app.signatureRepository.reportRows(state.now, notes)) {
                context.getString(it)
            } else null
            if (pdf) reportPdf(state, filter, sections, reasons, notes, signatures)
            else reportCsv(state, filter, kind, reasons,
                if (kind == CsvReport.Planner) app.calendarRepository.observeTasks().first() else emptyList(), subject?.module, notes, signatures)
        }
        if (share) shareDocument(context, name, mime, bytes)
        else { data = bytes; save.launch(name) }
    }
    ScreenContent(compact = true) {
        Panel(compact = true) {
            SectionHeader(stringResource(R.string.release_ui_format))
            SelectionPills(listOf("PDF", "CSV"), if (pdf) "PDF" else "CSV", { pdf = it == "PDF" }) { it }
            if (!pdf) ExportChoice(stringResource(R.string.release_ui_csv_content), kind, CsvReport.entries,
                { entry -> stringResource(entry.label) }) { kind = it }
            ExportChoice(stringResource(R.string.release_ui_semester), semester, listOf(null) + state.semesters.map { it.id },
                { id -> state.semesters.find { it.id == id }?.name ?: stringResource(R.string.signature_all_semesters) }) {
                semester = it; subjectTerm = null; subjectModule = null
            }
            val subjects = state.rows.filter { semester == null || it.subject.semester == semester }.distinctBy { it.subject }
            ExportChoice(stringResource(R.string.release_ui_subject), subject, listOf(null) + subjects.map { it.subject }, { key ->
                subjects.find { it.subject == key }?.subjectLabel ?: stringResource(R.string.signature_all_modules)
            }) { subjectTerm = it?.semester; subjectModule = it?.module }
            ExportChoice(stringResource(R.string.release_ui_dates), period, listOf("Full semester", "Daily", "Weekly", "Monthly", "Custom"),
                { value -> stringResource(when (value) {
                    "Daily" -> R.string.cal_repeat_daily
                    "Weekly" -> R.string.cal_repeat_weekly
                    "Monthly" -> R.string.cal_repeat_monthly
                    "Custom" -> R.string.signature_custom_dates
                    else -> R.string.signature_full_semester
                }) }) { period = it }
            if (period == "Custom") {
                OutlinedTextField(start, { start = it }, label = { Text(stringResource(R.string.release_ui_from_yyyy_mm_dd)) }, isError = start.isNotEmpty() && from == null)
                OutlinedTextField(end, { end = it }, label = { Text(stringResource(R.string.release_ui_through_yyyy_mm_dd)) }, isError = end.isNotEmpty() && through == null)
            }
        }
        if (attendanceOutput) {
            LabeledCheckbox(stringResource(R.string.include_reasons), reasons) { reasons = it }
        }
        if (pdf || kind != CsvReport.SignatureSummary) {
            LabeledCheckbox(stringResource(R.string.include_notes), notes) { notes = it }
        }
        if (pdf) ReportSection.entries.forEach { part ->
            LabeledCheckbox(stringResource(part.label), part in sections) { checked ->
                sections = if (checked) sections + part else sections - part
            }
        }
        if (attendanceOutput) {
            Text(stringResource(R.string.export_matching_attendance, state.rows.count(filter::matches)))
        }
        if (!valid) Text(stringResource(R.string.release_ui_enter_a_valid_date_range))
        val ready = !busy && !state.loading && !state.failed && valid && (!pdf || sections.isNotEmpty())
        ActionRow {
            PrimaryButton(stringResource(R.string.save_report), { generate(false) }, icon = R.drawable.ic_file, enabled = ready)
            SecondaryButton(stringResource(R.string.share_report), { generate(true) }, enabled = ready)
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message)
    }
}

private val ReportSection.label: Int get() = when (this) {
    ReportSection.Summary -> R.string.export_attendance_summary
    ReportSection.Subjects -> R.string.export_subject_summaries
    ReportSection.Composition -> R.string.ui_attendance_composition
    ReportSection.Bars -> R.string.qa_subject_comparison
    ReportSection.Weekly -> R.string.export_weekly_trends
    ReportSection.Monthly -> R.string.export_monthly_trends
    ReportSection.History -> R.string.export_attendance_history
    ReportSection.Absence -> R.string.export_absence_reasons
    ReportSection.Cancellation -> R.string.export_cancellation_reasons
    ReportSection.Forecasts -> R.string.export_targets_forecasts
    ReportSection.Pending -> R.string.ui_pending_confirmations
    ReportSection.Signatures -> R.string.signature_export_section
}

private val CsvReport.label: Int get() = when (this) {
    CsvReport.History -> R.string.export_attendance_records
    CsvReport.Subjects -> R.string.export_subject_summaries
    CsvReport.Semester -> R.string.export_semester_summary
    CsvReport.Planner -> R.string.export_planner_tasks
    CsvReport.SignatureSummary -> R.string.signature_export_summary
    CsvReport.SignatureRecords -> R.string.signature_export_records
}

@Composable
internal fun <T> ExportChoice(label: String, selected: T, choices: List<T>, itemName: @Composable (T) -> String = { it.toString() },
    choose: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }) { Text("$label · ${itemName(selected)}") }
        DropdownMenu(expanded, { expanded = false }) {
            choices.forEach { value -> DropdownMenuItem(text = { Text(itemName(value)) }, onClick = { choose(value); expanded = false }) }
        }
    }
}
