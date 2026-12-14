package com.unimate.app.feature.reports

import com.unimate.app.R
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.unimate.app.domain.AttendanceStatus
import com.unimate.app.domain.analytics.*
import com.unimate.app.domain.calendar.occurrences
import com.unimate.app.domain.reminder.Reason
import com.unimate.app.domain.timetable.Delivery
import com.unimate.app.domain.timetable.Kind
import com.unimate.app.feature.calendar.CalendarChoice
import com.unimate.app.feature.reminder.labelRes
import com.unimate.app.feature.timetable.label
import com.unimate.app.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import java.time.format.FormatStyle

@Composable
internal fun percent(value: Double?): String = value?.let {
    NumberFormat.getPercentInstance(LocalConfiguration.current.locales[0]).apply { maximumFractionDigits = 2 }.format(it / 100)
} ?: stringResource(R.string.signature_unavailable)

@Composable
internal fun targetLabel(target: Int) = percent(target / 100.0)

@Composable
internal fun Risk.label() = when (this) {
    Risk.Unavailable -> stringResource(R.string.ui_attendance_unavailable)
    Risk.OnTrack -> stringResource(R.string.ui_meets_target)
    Risk.NearTarget -> stringResource(R.string.widget_near_target)
    Risk.BelowTarget -> stringResource(R.string.widget_below_target)
    Risk.Unreachable -> stringResource(R.string.ui_target_unreachable_on_current_schedule)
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
private enum class ReportTab(val label: Int) {
    Overview(R.string.reports_overview), Trends(R.string.ui_trends), Reasons(R.string.ui_reasons),
    Signatures(R.string.signature_analytics_tab)
}
private enum class Period { Semester, Daily, Weekly, Monthly, Custom }
private enum class Sorting(val label: Int) {
    Module(R.string.signature_export_module), Percentage(R.string.ui_percentage),
    Absences(R.string.ui_absences), Risk(R.string.ui_risk)
}
private data class ReportData(val summary: ReportSummary, val subjects: List<SubjectReport>, val points: List<TrendPoint>,
    val riskSubjects: List<SubjectReport>, val attendanceImproved: Boolean, val unassigned: Int)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalyticsScreen(state: AnalyticsState, request: SubjectKey?, onRecords: (ReportLink) -> Unit,
    onCalculator: (Long?, SubjectKey?) -> Unit, onTargets: (Long?, SubjectKey?) -> Unit,
    setMonthly: (Boolean) -> Unit,
    signatureModel: AnalyticsViewModel? = null,
    onExport: (() -> Unit)? = null,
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
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LazyColumn(Modifier.fillMaxSize().testTag("reports:content"), state = list,
        verticalArrangement = Arrangement.spacedBy(7.dp), contentPadding = PaddingValues(14.dp, 8.dp)) {
        item {
            SelectionPills(ReportTab.entries.filter { signatureModel != null || it != ReportTab.Signatures }, tab, {tab=it}) {
                stringResource(it.label)
            }
            Panel(compact = true) {
                val allSemesters = stringResource(R.string.signature_all_semesters)
                val archived = stringResource(R.string.signature_archived)
                val periodName = if (period == Period.Semester && !showSignatures) stringResource(R.string.release_ui_semester)
                    else stringResource(period.signatureLabel)
                SectionHeader(semester?.let { it.name + if (it.archived) " · $archived" else "" } ?: allSemesters)
                val filtersSummary = if (showSignatures) emptyList() else listOfNotNull(
                    Kind.entries.firstOrNull { it.name == kind }?.let { stringResource(it.label) },
                    Delivery.entries.firstOrNull { it.name == mode }?.let { stringResource(it.label) },
                    status?.let { stringResource(it.label) },
                )
                SupportingText(listOfNotNull(periodName, subject?.let { available.firstOrNull { row -> row.subject == it }?.subjectLabel },
                    dates.first?.let { friendlyDate(it, FormatStyle.MEDIUM) },
                    dates.second?.takeUnless { it == dates.first }?.let { friendlyDate(it, FormatStyle.MEDIUM) })
                    .plus(filtersSummary).joinToString(" · "))
                val filterLabel = if (showSignatures) stringResource(if (controls) R.string.signature_hide_filters else R.string.signature_filters)
                    else if (controls) stringResource(R.string.ui_hide_report_filters) else stringResource(R.string.ui_report_filters)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SecondaryButton(filterLabel, { controls = !controls }, icon = R.drawable.ic_filter)
                    onExport?.let { SecondaryButton(stringResource(R.string.export_title), it, icon = R.drawable.ic_file) }
                    if (showSignatures && signatureState?.loading == false && !signatureState.failed && filter.valid) {
                        SecondaryButton(stringResource(R.string.signature_calculator), {
                            val last = list.layoutInfo.totalItemsCount - 1
                            if (last > 0) scope.launch { list.scrollToItem(last) }
                        })
                    }
                }
                if (controls) {
                    CalendarChoice(if (showSignatures) stringResource(R.string.semester_name) else stringResource(R.string.release_ui_semester), listOf(null, 0L) + state.semesters.map { it.id },
                        if (allTerms) 0L else semesterPick, { allTerms=it==0L; semesterPick=it?.takeUnless { id -> id == 0L }; modulePick=null }) { id ->
                        when (id) {
                            null -> stringResource(R.string.settings_active_semester)
                            0L -> allSemesters
                            else -> state.semesters.find { it.id == id }?.let { it.name + if(it.archived) " · $archived" else "" }.orEmpty()
                        }
                    }
                    CalendarChoice(stringResource(R.string.release_ui_subject), listOf(null) + available.map { it.subject.module }, modulePick, {modulePick=it}) { id ->
                        available.firstOrNull { it.subject.module == id }?.subjectLabel
                            ?: if (showSignatures) stringResource(R.string.signature_all_modules) else stringResource(R.string.ui_all_subjects)
                    }
                    SelectionPills(Period.entries, period, {period=it}) {
                        stringResource(if (it == Period.Semester && !showSignatures) R.string.release_ui_semester else it.signatureLabel)
                    }
                    if (period in setOf(Period.Daily,Period.Weekly,Period.Monthly)) DateField(
                        stringResource(R.string.signature_report_date), day, {focusDay=it.toEpochDay()})
                    if (period==Period.Custom) {
                        DateField(stringResource(R.string.signature_from), dates.first, {customFrom=it.toEpochDay()})
                        DateField(stringResource(R.string.signature_through), dates.second, {customThrough=it.toEpochDay()})
                    }
                    if (!showSignatures) {
                        CalendarChoice(stringResource(R.string.ui_session_type), listOf(null) + Kind.entries,
                            Kind.entries.firstOrNull { it.name == kind }, {kind=it?.name}) { stringResource(it?.label ?: R.string.ui_all_types) }
                        CalendarChoice(stringResource(R.string.ui_delivery_mode), listOf(null) + Delivery.entries,
                            Delivery.entries.firstOrNull { it.name == mode }, {mode=it?.name}) { stringResource(it?.label ?: R.string.ui_all_modes) }
                        CalendarChoice(stringResource(R.string.ui_attendance_status), listOf(null)+AttendanceStatus.entries, status, {status=it}) {
                            stringResource(it?.label ?: R.string.records_any_status)
                        }
                    }
                    SecondaryButton(stringResource(R.string.qa_reset_filters), {
                        allTerms=false; semesterPick=null; modulePick=null; period=Period.Semester
                        focusDay=null; customFrom=null; customThrough=null; kind=null; mode=null; status=null
                    })
                }
                if (!filter.valid) ErrorState(if (showSignatures) stringResource(R.string.release_ui_enter_a_valid_date_range)
                    else stringResource(R.string.ui_choose_an_end_date_on_or_after_the_start_date))
                if (!showSignatures) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SecondaryButton(stringResource(R.string.report_calculator_action), {onCalculator(term,subject)})
                        SecondaryButton(stringResource(R.string.report_targets_action), {onTargets(term,subject)})
                        SecondaryButton(stringResource(R.string.qa_open_matching_records), {onRecords(ReportLink(filter))}, enabled=filter.valid)
                    }
                }
            }
        }
        if (showSignatures) {
            if (filter.valid) signatureAnalyticsItems(requireNotNull(signatureState), filter, signatureModel.preferences::saveSignatureTarget)
            return@LazyColumn
        }
        val data = output
        if (state.failed) item { ErrorState(stringResource(R.string.ui_could_not_read_attendance_reports)) }
        else if (state.loading || data == null) item { LoadingState() }
        else if (filter.valid) when (tab) {
            ReportTab.Overview -> {
                item {
                    Panel(compact = true) {
                        SectionHeader(stringResource(R.string.qa_confirmed_attendance))
                        val counts = data.summary.counts
                        MetricStrip(
                            stringResource(R.string.lecture_attendance) to percent(counts.percentage),
                            stringResource(R.string.attendance_confirmed_count) to (counts.attended + counts.absent).toString(),
                            stringResource(R.string.ui_held_confirmed) to counts.held.toString(),
                            stringResource(R.string.ui_selected_target) to targetLabel(state.settings.target(term,subject)),
                            stringResource(R.string.ui_attended_absent) to "${counts.attended} / ${counts.absent}",
                            stringResource(R.string.ui_pending_confirmations) to counts.pending.toString(),
                            stringResource(R.string.ui_cancelled_lectures) to data.summary.cancelled.toString(),
                            stringResource(R.string.ui_closed_lectures_no_lecture_days) to "${data.summary.closed} / ${data.summary.closureDays}",
                            stringResource(R.string.ui_rescheduled_sessions) to data.summary.rescheduled.toString(),
                            stringResource(R.string.ui_remaining_scheduled_sessions) to data.summary.remaining.toString(),
                        )
                        if (data.unassigned > 0) DetailRow(stringResource(R.string.ui_records_with_unavailable_module_details),data.unassigned.toString())
                        val pending = data.summary.counts.pending
                        if (pending > 0) SupportingText(stringResource(R.string.report_pending_past, pending))
                        else if (data.attendanceImproved) SupportingText(stringResource(R.string.report_weekly_improvement))
                    }
                }
                item {
                    val pairs = listOf(AttendanceStatus.ATTENDED to data.summary.counts.attended, AttendanceStatus.ABSENT to data.summary.counts.absent)
                    CompositionChart(stringResource(R.string.ui_attendance_composition), pairs.map { (status,count) ->
                        ChartSlice(stringResource(status.label), count, attendanceColor(status))
                    }) { onRecords(ReportLink(filter.copy(status=pairs[it].first))) }
                }
                item {
                    val pairs = listOf(AttendanceStatus.PENDING to data.summary.counts.pending,
                        AttendanceStatus.CANCELLED to data.summary.cancelled, AttendanceStatus.HOLIDAY to data.summary.closed)
                    CompositionChart(stringResource(R.string.ui_pending_and_excluded_sessions), pairs.map { (status,count) ->
                        ChartSlice(stringResource(status.label), count, attendanceColor(status))
                    }) { onRecords(ReportLink(filter.copy(status=pairs[it].first))) }
                }
                item {
                    Panel(compact = true) {
                        SectionHeader(stringResource(R.string.qa_upcoming_attendance_risk))
                        SupportingText(stringResource(R.string.report_forecast_scope))
                        if (data.riskSubjects.none { it.risk == Risk.BelowTarget || it.risk == Risk.Unreachable || it.risk == Risk.NearTarget })
                            SupportingText(stringResource(R.string.report_no_subject_risk))
                        else data.riskSubjects.filter { it.risk in setOf(Risk.BelowTarget,Risk.Unreachable,Risk.NearTarget) }
                            .take(8).forEach { DetailRow(it.label, "${it.risk.label()} · ${forecastAction(it.forecast)}") }
                    }
                }
                item {
                    SectionHeader(stringResource(R.string.qa_subject_comparison))
                    SelectionPills(Sorting.entries, order, {order=it}) { stringResource(it.label) }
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
                if (sorted.isEmpty()) item { SupportingText(stringResource(R.string.ui_no_module_level_records_match_these_filters)) }
                items(sorted, key={ it.key.preferenceKey }) { item ->
                    Panel(compact = true) {
                        SectionHeader(item.label)
                        if (term == null) SupportingText(state.semesters.find { it.id == item.key.semester }?.name
                            ?: stringResource(R.string.ui_semester_unavailable))
                        val rate = item.summary.counts.percentage
                        val meets = (rate ?: 0.0) >= item.target / 100.0
                        ComparisonBar(rate,item.target,attendanceColor(if(meets) AttendanceStatus.ATTENDED else AttendanceStatus.ABSENT))
                        MetricStrip(
                            stringResource(R.string.ui_confirmed_target) to "${percent(rate)} / ${targetLabel(item.target)}",
                            stringResource(R.string.ui_attended_absent) to "${item.summary.counts.attended} / ${item.summary.counts.absent}",
                            stringResource(R.string.ui_pending_cancelled_or_closed) to "${item.summary.counts.pending} / ${item.summary.counts.cancelled}",
                            stringResource(R.string.ui_remaining_in_this_selection) to item.summary.remaining.toString(),
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (subject != item.key) SecondaryButton(stringResource(R.string.qa_view_subject_report), { modulePick=item.key.module; semesterPick=item.key.semester; allTerms=false })
                            SecondaryButton(stringResource(R.string.qa_subject_records), {onRecords(ReportLink(filter.copy(semester=item.key.semester, subject=item.key)))})
                        }
                    }
                }
            }
            ReportTab.Trends -> {
                item {
                    Panel {
                        SelectionPills(listOf(false,true), state.settings.preferMonthlyTrend, setMonthly) {if(it) stringResource(R.string.cal_repeat_monthly) else stringResource(R.string.cal_repeat_weekly)}
                        SelectionPills(listOf(false,true), cumulative, {cumulative=it}) {if(it) stringResource(R.string.ui_cumulative) else stringResource(R.string.ui_per_period)}
                        TrendGraph(data.points,cumulative)
                        SupportingText(stringResource(R.string.report_trend_note))
                    }
                }
                items(data.points.asReversed(),key={it.start.toString()}) { point ->
                    Panel {
                        val last = if(state.settings.preferMonthlyTrend) YearMonth.from(point.start).atEndOfMonth() else point.start.plusDays(6)
                        DetailRow(friendlyDate(point.start, FormatStyle.MEDIUM), percent(if(cumulative) point.cumulative else point.period))
                        val scopedFrom = maxOf(filter.from ?: point.start, if (cumulative) data.points.first().start else point.start)
                        val scopedThrough = minOf(filter.through ?: last, last)
                        SecondaryButton(stringResource(R.string.qa_period_records), {onRecords(ReportLink(filter.copy(from=scopedFrom,through=scopedThrough)))})
                    }
                }
            }
            ReportTab.Reasons -> {
                item { ReasonChart(stringResource(R.string.ui_actual_absence_reasons),data.summary.absenceReasons, false, filter,onRecords) }
                item { ReasonChart(stringResource(R.string.ui_lecture_cancellation_and_closure_reasons),data.summary.cancellationReasons, true, filter,onRecords) }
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
        ChartSlice(stringResource(item.reason?.labelRes ?: R.string.ui_unspecified), item.count, colors[index % colors.size])
    }) { index ->
        open(ReportLink(filter, ReportReason(cancellation,data[index].reason)))
    }
}

@Composable
internal fun forecastAction(value: Forecast): String = when {
    value.best == null -> stringResource(R.string.ui_no_confirmed_or_remaining_sessions)
    !value.achievable -> stringResource(R.string.report_best_possible, percent(value.best))
    value.remaining == 0 -> stringResource(R.string.ui_no_remaining_sessions)
    value.required == 0L -> stringResource(R.string.ui_no_future_attendance_required_for_this_target)
    else -> stringResource(R.string.report_attend_minimum, value.required, value.remaining)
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
    val attendanceImproved = current != null && previous != null && current > previous
    return ReportData(summary.copy(closureDays=closureDays),subjectReports(rows,state.now,state.settings),
        trend(rows,first,last,state.settings.preferMonthlyTrend),subjectReports(base,state.now,state.settings),attendanceImproved,
        rows.count { it.subject.module <= 0 })
}
