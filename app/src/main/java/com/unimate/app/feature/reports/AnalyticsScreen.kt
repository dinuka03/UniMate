package com.unimate.app.feature.reports

import com.unimate.app.R
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.unimate.app.domain.AttendanceStatus
import com.unimate.app.domain.analytics.*
import com.unimate.app.domain.calendar.occurrences
import com.unimate.app.domain.reminder.Reason
import com.unimate.app.feature.calendar.CalendarChoice
import com.unimate.app.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

internal fun percent(value: Double?): String = value?.let {
    NumberFormat.getPercentInstance().apply { maximumFractionDigits = 2 }.format(it / 100)
} ?: "Unavailable"

internal fun targetLabel(target: Int) = percent(target / 100.0)

internal fun Risk.label() = when (this) {
    Risk.Unavailable -> "Attendance unavailable"
    Risk.OnTrack -> "Meets target"
    Risk.NearTarget -> "Near target"
    Risk.BelowTarget -> "Below target"
    Risk.Unreachable -> "Target unreachable on current schedule"
}

data class ReportReason(val cancellation: Boolean, val code: Reason?) {
    fun matches(status: AttendanceStatus?, actualReason: String, cancellationReason: String): Boolean {
        val applicable = if (cancellation) status in setOf(AttendanceStatus.CANCELLED, AttendanceStatus.HOLIDAY)
            else status == AttendanceStatus.ABSENT
        val value = if (cancellation) cancellationReason else actualReason
        return applicable && Reason.entries.firstOrNull { it.name == value && it.cancellation == cancellation } == code
    }
}

data class ReportLink(val filter: ReportFilter, val reason: ReportReason? = null)
private enum class ReportTab { Overview, Trends, Reasons, Signatures }
private enum class Period { Semester, Daily, Weekly, Monthly, Custom }
private enum class Sorting { Module, Percentage, Absences, Risk }
private data class ReportData(val summary: ReportSummary, val subjects: List<SubjectReport>, val points: List<TrendPoint>,
    val riskSubjects: List<SubjectReport>, val recent: String?, val unassigned: Int)

@Composable
fun AnalyticsScreen(state: AnalyticsState, request: SubjectKey?, onRecords: (ReportLink) -> Unit,
    onCalculator: (Long?, SubjectKey?) -> Unit, onTargets: (Long?, SubjectKey?) -> Unit,
    setMonthly: (Boolean) -> Unit,
    signatureModel: AnalyticsViewModel? = null,
) {
    var semesterPick by rememberSaveable(request?.semester) { mutableStateOf(request?.semester) }
    var allTerms by rememberSaveable(request?.semester) { mutableStateOf(false) }
    var modulePick by rememberSaveable(request?.module) { mutableStateOf(request?.module) }
    var tab by rememberSaveable { mutableStateOf(ReportTab.Overview) }
    var period by rememberSaveable { mutableStateOf(Period.Semester) }
    var focusDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var customFrom by rememberSaveable { mutableStateOf<Long?>(null) }
    var customThrough by rememberSaveable { mutableStateOf<Long?>(null) }
    var kind by rememberSaveable { mutableStateOf<String?>(null) }
    var mode by rememberSaveable { mutableStateOf<String?>(null) }
    var status by rememberSaveable { mutableStateOf<AttendanceStatus?>(null) }
    var controls by rememberSaveable { mutableStateOf(false) }
    var order by rememberSaveable { mutableStateOf(Sorting.Module) }
    var cumulative by rememberSaveable { mutableStateOf(false) }
    val showSignatures = tab == ReportTab.Signatures && signatureModel != null
    val signatureState = if (showSignatures) signatureModel.signatures
        .collectAsStateWithLifecycle(SignatureAnalyticsState()).value else null

    val term = if (allTerms) null else semesterPick ?: state.activeSemester
    val semester = state.semesters.find { it.id == term }
    val today = state.today(term)
    val day = focusDay?.let(LocalDate::ofEpochDay) ?: today
    val firstOfWeek = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val dates = when (period) {
        Period.Semester -> null to null
        Period.Daily -> day to day
        Period.Weekly -> firstOfWeek to firstOfWeek.plusDays(6)
        Period.Monthly -> day.withDayOfMonth(1) to YearMonth.from(day).atEndOfMonth()
        Period.Custom -> customFrom?.let(LocalDate::ofEpochDay) to customThrough?.let(LocalDate::ofEpochDay)
    }
    val available = remember(state.rows, term) { state.rows.filter { term == null || it.subject.semester == term }
        .filter { it.subject.module > 0 }.distinctBy { it.subject } }
    val subject = available.firstOrNull { it.subject.module == modulePick }?.subject
    val filter = ReportFilter(term, subject, dates.first, dates.second, kind, mode, status)
    var output by remember(filter, state.settings.preferMonthlyTrend) { mutableStateOf<ReportData?>(null) }
    LaunchedEffect(state, filter, showSignatures) {
        if (!showSignatures) output = withContext(Dispatchers.Default) { calculateReport(state, filter) }
    }
    LazyColumn(Modifier.fillMaxSize().testTag("reports:content"), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(16.dp)) {
        item {
            SelectionPills(ReportTab.entries.filter { signatureModel != null || it != ReportTab.Signatures }, tab, {tab=it}) {
                if (it == ReportTab.Signatures) stringResource(R.string.signature_analytics_tab) else it.name
            }
            Panel {
                val allSemesters = if (showSignatures) stringResource(R.string.signature_all_semesters) else "All semesters"
                val archived = if (showSignatures) stringResource(R.string.signature_archived) else "Archived"
                val periodName = if (showSignatures) stringResource(period.signatureLabel) else period.name
                SectionHeader(semester?.let { it.name + if (it.archived) " · $archived" else "" } ?: allSemesters)
                SupportingText(listOfNotNull(periodName, subject?.let { available.firstOrNull { row -> row.subject == it }?.subjectLabel },
                    dates.first?.toString(), dates.second?.takeUnless { it == dates.first }?.toString(), kind.takeUnless { showSignatures },
                    mode.takeUnless { showSignatures }, status?.name?.lowercase().takeUnless { showSignatures }).joinToString(" · "))
                val filterLabel = if (showSignatures) stringResource(if (controls) R.string.signature_hide_filters else R.string.signature_filters)
                    else if (controls) "Hide report filters" else "Report filters"
                SecondaryButton(filterLabel, {controls=!controls})
                if (controls) {
                    CalendarChoice(if (showSignatures) stringResource(R.string.semester_name) else "Semester", listOf(null, 0L) + state.semesters.map { it.id },
                        if (allTerms) 0L else semesterPick, { allTerms=it==0L; semesterPick=it?.takeUnless { id -> id == 0L }; modulePick=null }) { id ->
                        when (id) {
                            null -> if (showSignatures) stringResource(R.string.settings_active_semester) else "Active semester"
                            0L -> allSemesters
                            else -> state.semesters.find { it.id == id }?.let { it.name + if(it.archived) " · $archived" else "" }.orEmpty()
                        }
                    }
                    CalendarChoice(if (showSignatures) stringResource(R.string.release_ui_subject) else "Subject", listOf(null) + available.map { it.subject.module }, modulePick, {modulePick=it}) { id ->
                        available.firstOrNull { it.subject.module == id }?.subjectLabel
                            ?: if (showSignatures) stringResource(R.string.signature_all_modules) else "All subjects"
                    }
                    SelectionPills(Period.entries, period, {period=it}) { if (showSignatures) stringResource(it.signatureLabel) else it.name }
                    if (period in setOf(Period.Daily,Period.Weekly,Period.Monthly)) DateField(
                        if (showSignatures) stringResource(R.string.signature_report_date) else "Report date", day, {focusDay=it.toEpochDay()})
                    if (period==Period.Custom) {
                        DateField(if (showSignatures) stringResource(R.string.signature_from) else "From", dates.first, {customFrom=it.toEpochDay()})
                        DateField(if (showSignatures) stringResource(R.string.signature_through) else "Through", dates.second, {customThrough=it.toEpochDay()})
                    }
                    if (!showSignatures) {
                        CalendarChoice("Session type",listOf(null,"Lecture","Lab","Tutorial","Unknown"),kind,{kind=it}) {it ?: "All types"}
                        CalendarChoice("Delivery mode",listOf(null,"Online","Physical","Unknown"),mode,{mode=it}) {it ?: "All modes"}
                        CalendarChoice("Attendance status", listOf(null)+AttendanceStatus.entries, status, {status=it}) {
                            it?.name?.lowercase()?.replaceFirstChar(Char::uppercase) ?: "All statuses"
                        }
                    }
                    SecondaryButton(stringResource(R.string.qa_reset_filters), {
                        allTerms=false; semesterPick=null; modulePick=null; period=Period.Semester
                        focusDay=null; customFrom=null; customThrough=null; kind=null; mode=null; status=null
                    })
                }
                if (!filter.valid) ErrorState(if (showSignatures) stringResource(R.string.release_ui_enter_a_valid_date_range)
                    else "Choose an end date on or after the start date.")
                if (!showSignatures) {
                    SecondaryButton(stringResource(R.string.qa_open_matching_records), {onRecords(ReportLink(filter))}, enabled=filter.valid)
                    SecondaryButton(stringResource(R.string.qa_smart_attendance_calculator), {onCalculator(term,subject)})
                    SecondaryButton(stringResource(R.string.qa_attendance_targets_and_warnings), {onTargets(term,subject)})
                }
            }
        }
        if (showSignatures) {
            if (filter.valid) signatureAnalyticsItems(requireNotNull(signatureState), filter, signatureModel.preferences::saveSignatureTarget)
            return@LazyColumn
        }
        val data = output
        if (state.failed) item { ErrorState("Could not read attendance reports.") }
        else if (state.loading || data == null) item { LoadingState() }
        else if (filter.valid) when (tab) {
            ReportTab.Overview -> {
                item {
                    Panel {
                        SectionHeader(stringResource(R.string.qa_confirmed_attendance))
                        DetailRow("Attendance", percent(data.summary.counts.percentage))
                        DetailRow("Selected target", targetLabel(state.settings.target(term,subject)))
                        DetailRow("Attended / absent", "${data.summary.counts.attended} / ${data.summary.counts.absent}")
                        DetailRow("Pending confirmations", data.summary.counts.pending.toString())
                        DetailRow("Cancelled lectures", data.summary.cancelled.toString())
                        DetailRow("Closed lectures / no-lecture days", "${data.summary.closed} / ${data.summary.closureDays}")
                        DetailRow("Rescheduled sessions",data.summary.rescheduled.toString())
                        DetailRow("Remaining scheduled sessions",data.summary.remaining.toString())
                        if (data.unassigned > 0) DetailRow("Records with unavailable module details",data.unassigned.toString())
                        data.recent?.let { SupportingText(it) }
                    }
                }
                item {
                    val pairs = listOf(AttendanceStatus.ATTENDED to data.summary.counts.attended, AttendanceStatus.ABSENT to data.summary.counts.absent)
                    CompositionChart("Attendance composition", pairs.map { (status,count) ->
                        ChartSlice(status.name.lowercase().replaceFirstChar(Char::uppercase),count,attendanceColor(status))
                    }) { onRecords(ReportLink(filter.copy(status=pairs[it].first))) }
                }
                item {
                    val pairs = listOf(AttendanceStatus.PENDING to data.summary.counts.pending,
                        AttendanceStatus.CANCELLED to data.summary.cancelled, AttendanceStatus.HOLIDAY to data.summary.closed)
                    CompositionChart("Pending and excluded sessions", pairs.map { (status,count) ->
                        ChartSlice(status.name.lowercase().replaceFirstChar(Char::uppercase), count, attendanceColor(status))
                    }) { onRecords(ReportLink(filter.copy(status=pairs[it].first))) }
                }
                item {
                    Panel {
                        SectionHeader(stringResource(R.string.qa_upcoming_attendance_risk))
                        SupportingText("Forecasts use the selected semester and subject, with future timetable sessions and no historical date, status, type, or delivery filter.")
                        if (data.riskSubjects.none { it.risk == Risk.BelowTarget || it.risk == Risk.Unreachable || it.risk == Risk.NearTarget })
                            SupportingText("No confirmed subject currently needs attention in this scope.")
                        else data.riskSubjects.filter { it.risk in setOf(Risk.BelowTarget,Risk.Unreachable,Risk.NearTarget) }
                            .take(8).forEach { DetailRow(it.label, "${it.risk.label()} · ${forecastAction(it.forecast)}") }
                    }
                }
                item {
                    SectionHeader(stringResource(R.string.qa_subject_comparison))
                    SelectionPills(Sorting.entries, order, {order=it}) { it.name }
                }
                val sorted = when (order) {
                    Sorting.Module -> data.subjects
                    Sorting.Percentage -> data.subjects.sortedByDescending { it.summary.counts.percentage ?: -1.0 }
                    Sorting.Absences -> data.subjects.sortedByDescending { it.summary.counts.absent }
                    Sorting.Risk -> {
                        val forecastRisk = data.riskSubjects.associate { it.key to it.risk }
                        data.subjects.sortedByDescending { forecastRisk[it.key]?.ordinal ?: 0 }
                    }
                }
                if (sorted.isEmpty()) item { SupportingText("No module-level records match these filters.") }
                items(sorted, key={ it.key.preferenceKey }) { item ->
                    Panel {
                        SectionHeader(item.label)
                        SupportingText(state.semesters.find { it.id == item.key.semester }?.name ?: "Semester unavailable")
                        val rate = item.summary.counts.percentage
                        val meets = (rate ?: 0.0) >= item.target / 100.0
                        ComparisonBar(rate,item.target,attendanceColor(if(meets) AttendanceStatus.ATTENDED else AttendanceStatus.ABSENT))
                        DetailRow("Confirmed / target", "${percent(rate)} / ${targetLabel(item.target)}")
                        DetailRow("Attended / absent", "${item.summary.counts.attended} / ${item.summary.counts.absent}")
                        DetailRow("Pending / cancelled or closed", "${item.summary.counts.pending} / ${item.summary.counts.cancelled}")
                        DetailRow("Remaining in this selection",item.summary.remaining.toString())
                        if (subject != item.key) SecondaryButton(stringResource(R.string.qa_view_subject_report), { modulePick=item.key.module; semesterPick=item.key.semester; allTerms=false })
                        SecondaryButton(stringResource(R.string.qa_subject_records), {onRecords(ReportLink(filter.copy(semester=item.key.semester, subject=item.key)))})
                    }
                }
            }
            ReportTab.Trends -> {
                item {
                    Panel {
                        SelectionPills(listOf(false,true), state.settings.preferMonthlyTrend, setMonthly) {if(it) "Monthly" else "Weekly"}
                        SelectionPills(listOf(false,true), cumulative, {cumulative=it}) {if(it) "Cumulative" else "Per period"}
                        TrendGraph(data.points,cumulative)
                        SupportingText("Weeks start Monday. Gaps are periods without confirmed attendance. The chart displays the latest 52 periods.")
                    }
                }
                items(data.points.asReversed(),key={it.start.toString()}) { point ->
                    Panel {
                        val last = if(state.settings.preferMonthlyTrend) YearMonth.from(point.start).atEndOfMonth() else point.start.plusDays(6)
                        DetailRow(point.start.toString(), percent(if(cumulative) point.cumulative else point.period))
                        val scopedFrom = maxOf(filter.from ?: point.start, if (cumulative) data.points.first().start else point.start)
                        val scopedThrough = minOf(filter.through ?: last, last)
                        SecondaryButton(stringResource(R.string.qa_period_records), {onRecords(ReportLink(filter.copy(from=scopedFrom,through=scopedThrough)))})
                    }
                }
            }
            ReportTab.Reasons -> {
                item { ReasonChart("Actual absence reasons",data.summary.absenceReasons, false, filter,onRecords) }
                item { ReasonChart("Lecture cancellation and closure reasons",data.summary.cancellationReasons, true, filter,onRecords) }
            }
            ReportTab.Signatures -> Unit
        }
    }
}

private val Period.signatureLabel: Int get() = when (this) {
    Period.Semester -> R.string.signature_full_semester
    Period.Daily -> R.string.cal_repeat_daily
    Period.Weekly -> R.string.cal_repeat_weekly
    Period.Monthly -> R.string.cal_repeat_monthly
    Period.Custom -> R.string.signature_custom_dates
}

@Composable
private fun ReasonChart(title: String, data: List<ReasonCount>, cancellation: Boolean, filter: ReportFilter,
    open: (ReportLink) -> Unit,
) {
    val colors = listOf(AttendanceStatus.ABSENT, AttendanceStatus.RESCHEDULED, AttendanceStatus.HOLIDAY,
        AttendanceStatus.PENDING, AttendanceStatus.ATTENDED, AttendanceStatus.CANCELLED).map { attendanceColor(it) }
    CompositionChart(title, data.mapIndexed { index, item ->
        ChartSlice(item.reason?.label ?: "Unspecified", item.count, colors[index % colors.size])
    }) { index ->
        open(ReportLink(filter, ReportReason(cancellation,data[index].reason)))
    }
}

internal fun forecastAction(value: Forecast): String = when {
    value.best == null -> "No confirmed or remaining sessions"
    !value.achievable -> "Best possible ${percent(value.best)}"
    value.remaining == 0 -> "No remaining sessions"
    value.required == 0L -> "No future attendance required for this target"
    else -> "Attend at least ${value.required} of ${value.remaining} remaining"
}

private fun calculateReport(state: AnalyticsState, filter: ReportFilter): ReportData {
    val rows = state.rows.filter(filter::matches)
    val base = state.rows.filter { filter.semester == null || it.subject.semester == filter.semester }
        .filter { filter.subject == null || filter.subject == it.subject }
    val semester = state.semesters.find { it.id == filter.semester }
    val first = filter.from ?: semester?.start?.let(LocalDate::parse) ?: (rows.minOfOrNull { it.day } ?: state.today(filter.semester))
    val last = minOf(filter.through ?: semester?.end?.let(LocalDate::parse) ?: state.today(filter.semester), state.today(filter.semester))
    val summary = summarize(rows,state.now)
    val closureEnd = filter.through ?: semester?.end?.let(LocalDate::parse) ?: last
    val closureDays = if (semester != null && filter.subject == null && filter.kind == null && filter.mode == null &&
        filter.status in setOf(null,AttendanceStatus.HOLIDAY) && closureEnd >= first) {
        (state.closures.filter { it.details.semesterId == null || it.details.semesterId == semester.id }
            .flatMap { event -> event.occurrences(first,closureEnd).flatMap { occurrence ->
                generateSequence(maxOf(first,occurrence.date)) { it.plusDays(1) }
                    .takeWhile { it <= minOf(closureEnd,occurrence.lastOccupiedDate) }
            }.toList() }.toSet() + rows.filter { it.status==AttendanceStatus.HOLIDAY }.map { it.day }).size
    } else summary.closureDays
    val today = state.today(filter.semester)
    val week = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val current = summarize(base.filter { it.day in week..today },state.now).counts.percentage
    val previous = summarize(base.filter { it.day in week.minusWeeks(1)..week.minusDays(1) },state.now).counts.percentage
    val insight = when {
        summary.counts.pending > 0 -> "${summary.counts.pending} past sessions still need confirmation."
        current != null && previous != null && current > previous -> "Confirmed attendance is higher so far this week than last week."
        else -> null
    }
    return ReportData(summary.copy(closureDays=closureDays),subjectReports(rows,state.now,state.settings),
        trend(rows,first,last,state.settings.preferMonthlyTrend),subjectReports(base,state.now,state.settings),insight,
        rows.count { it.subject.module <= 0 })
}
