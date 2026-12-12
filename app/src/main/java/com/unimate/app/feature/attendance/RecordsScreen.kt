package com.unimate.app.feature.attendance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.unimate.app.R
import com.unimate.app.data.repository.AttendanceRecord
import com.unimate.app.domain.AttendanceStatus
import com.unimate.app.domain.SessionMode
import com.unimate.app.domain.attendance.*
import com.unimate.app.domain.reminder.Answers
import com.unimate.app.domain.reminder.Question
import com.unimate.app.domain.reminder.Reason
import com.unimate.app.domain.reminder.Reply
import com.unimate.app.feature.calendar.CalendarChoice
import com.unimate.app.feature.reminder.displayReminderTime
import com.unimate.app.ui.components.*
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class RecordView { Subject, Daily, Weekly, Monthly, Semester }
private val actions = listOf(Correction.Attended, Correction.Absent, Correction.Cancel, Correction.Reopen, Correction.Intention, Correction.Notes)

internal fun Totals.displayPercentage(): String = percentage?.let {
    NumberFormat.getPercentInstance().apply { maximumFractionDigits = 1 }.format(it / 100)
} ?: "Unavailable"

private val AttendanceRecord.subject get() = listOf(slot.code, slot.title).filter(String::isNotBlank).joinToString(" · ")
private val AttendanceRecord.term get() = semester?.name ?: "Unknown semester"

private fun AttendanceRecord.lecture() = LectureDisplay(
    subject, "${slot.start}–${slot.end}", slot.room.ifBlank { "Room unspecified" },
    slot.kind.takeUnless { it == "Unknown" },
    when (slot.mode) { "Online" -> SessionMode.ONLINE; "Physical" -> SessionMode.PHYSICAL; else -> null },
)

@Composable
fun RecordsScreen(onDetails: (String) -> Unit, state: AttendanceState = AttendanceState.Ready(emptyList()),
    now: Long = System.currentTimeMillis(), report: com.unimate.app.feature.reports.ReportLink? = null) {
    var view by rememberSaveable { mutableStateOf(RecordView.Subject) }
    var filters by rememberSaveable { mutableStateOf(report != null) }
    var reasonEnabled by rememberSaveable { mutableStateOf(report?.reason != null) }
    val reason = report?.reason?.takeIf { reasonEnabled }
    var search by rememberSaveable { mutableStateOf("") }
    var semester by rememberSaveable { mutableStateOf(report?.filter?.semester) }
    var module by rememberSaveable { mutableStateOf(report?.filter?.subject?.module) }
    var start by rememberSaveable { mutableStateOf(report?.filter?.from?.toEpochDay()) }
    var end by rememberSaveable { mutableStateOf(report?.filter?.through?.toEpochDay()) }
    var status by rememberSaveable { mutableStateOf(report?.filter?.status) }
    var kind by rememberSaveable { mutableStateOf(report?.filter?.kind) }
    var mode by rememberSaveable { mutableStateOf(report?.filter?.mode) }
    if (state !is AttendanceState.Ready) {
        ScreenContent {
            if (state == AttendanceState.Loading) LoadingState() else ErrorState("Could not read attendance records.")
        }
        return
    }
    val records = state.records
    val filter = AttendanceFilter(semester, module, start?.let(LocalDate::ofEpochDay), end?.let(LocalDate::ofEpochDay),
        status, kind, mode, search)
    val selected = remember(records, filter, now, reason) {
        records.filter {
            val decision = it.decision(now)
            filter.matches(it.slot.semesterId, it.slot.moduleId, it.day, decision, it.slot.kind, it.slot.mode,
                "${it.subject} ${it.term} ${it.slot.room}") &&
                (reason?.matches(decision.status,decision.answers.actualReason,decision.answers.cancellationReason) ?: true)
        }
    }
    val history = selected.filter { it.endAt <= now || it.decision(now).status in setOf(AttendanceStatus.CANCELLED, AttendanceStatus.HOLIDAY) }
    val historicalIds = history.mapTo(hashSetOf()) { it.id }
    val future = selected.filterNot { it.id in historicalIds }.asReversed()
    val total = totals(history.map { it.decision(now) })
    val groups = history.groupBy {
        when (view) {
            RecordView.Subject -> it.slot.semesterId to it.slot.moduleId
            RecordView.Daily -> it.day
            RecordView.Weekly -> it.day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            RecordView.Monthly -> YearMonth.from(it.day)
            RecordView.Semester -> it.slot.semesterId
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            StatisticsGrid(listOf(
                Stat(R.drawable.ic_reports, "Confirmed attendance", total.displayPercentage()),
                Stat(R.drawable.ic_clock, stringResource(R.string.stat_pending), total.pending.toString(), AttendanceStatus.PENDING),
            ))
        }
        item {
            Panel {
                DetailRow("Attended / absent", "${total.attended} / ${total.absent}")
                DetailRow("Held confirmed", total.held.toString())
                reason?.let { SupportingText("${if(it.cancellation) "Cancellation" else "Actual absence"} reason · ${it.code?.label ?: "Unspecified"}") }
                DetailRow("Cancelled or closed", total.cancelled.toString())
                OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.qa_search_attendance)) }, singleLine = true)
                SecondaryButton(stringResource(R.string.records_filters), { filters = !filters }, icon = R.drawable.ic_filter)
                if (filters) {
                    val terms = records.distinctBy { it.slot.semesterId }
                    val modules = records.filter { semester == null || it.slot.semesterId == semester }.distinctBy { it.slot.moduleId }
                    CalendarChoice("Semester", listOf(null) + terms.map { it.slot.semesterId }, semester, { semester = it; module = null }) { id ->
                        terms.firstOrNull { it.slot.semesterId == id }?.term ?: "All semesters"
                    }
                    CalendarChoice("Module", listOf(null) + modules.map { it.slot.moduleId }, module, { module = it }) { id ->
                        modules.firstOrNull { it.slot.moduleId == id }?.subject ?: "All modules"
                    }
                    SectionHeader(stringResource(R.string.records_status))
                    SelectionPills(listOf(null) + AttendanceStatus.entries, status, { status = it }) {
                        stringResource(it?.label ?: R.string.records_any_status)
                    }
                    CalendarChoice("Session type", listOf(null, "Lecture", "Lab", "Tutorial", "Unknown"), kind, { kind = it }) { it ?: "All types" }
                    CalendarChoice("Delivery", listOf(null, "Online", "Physical", "Unknown"), mode, { mode = it }) { it ?: "All modes" }
                    DateField(stringResource(R.string.date_select_start), filter.from, { start=it.toEpochDay() })
                    DateField(stringResource(R.string.date_select_end), filter.through, { end=it.toEpochDay() })
                    if (start != null && end != null && requireNotNull(start) > requireNotNull(end)) {
                        ErrorState(stringResource(R.string.date_invalid_range))
                    }
                    SecondaryButton(stringResource(R.string.action_clear), {
                        search=""; semester=null; module=null; start=null; end=null; status=null; kind=null; mode=null; reasonEnabled=false
                    })
                }
            }
        }
        item {
            SelectionPills(RecordView.entries, view, { view = it }) {
                when (it) {
                    RecordView.Subject -> stringResource(R.string.records_by_subject)
                    RecordView.Daily -> stringResource(R.string.records_daily)
                    RecordView.Weekly -> "Weekly"
                    RecordView.Monthly -> stringResource(R.string.records_monthly)
                    RecordView.Semester -> stringResource(R.string.records_semester)
                }
            }
        }
        if (history.isEmpty()) item {
            EmptyState(stringResource(R.string.records_empty), stringResource(R.string.records_empty_body), R.drawable.ic_records)
        }
        groups.forEach { (group, entries) ->
            val first = entries.first()
            item {
                Panel {
                    val title = when (view) {
                        RecordView.Subject -> "${first.subject} · ${first.term}"
                        RecordView.Daily -> friendlyDate(first.day)
                        RecordView.Weekly -> "Week of ${friendlyDate(group as LocalDate)}"
                        RecordView.Monthly -> group.toString()
                        RecordView.Semester -> first.term
                    }
                    SectionHeader(title)
                    if (view == RecordView.Subject) {
                        val counts = totals(entries.map { it.decision(now) })
                        DetailRow("Confirmed attendance", counts.displayPercentage())
                        DetailRow("Held confirmed", counts.held.toString())
                        DetailRow("Attended / absent", "${counts.attended} / ${counts.absent}")
                        DetailRow("Pending / cancelled or closed", "${counts.pending} / ${counts.cancelled}")
                    }
                }
            }
            items(entries, key = { "history/${it.id}" }) { RecordRow(it, now) { onDetails(it.id) } }
        }
        if (future.isNotEmpty()) item { SectionHeader(stringResource(R.string.qa_upcoming_scheduled_sessions)) }
        items(future, key = { "upcoming/${it.id}" }) { RecordRow(it, now) { onDetails(it.id) } }
    }
}

@Composable
private fun RecordRow(record: AttendanceRecord, now: Long, open: () -> Unit) {
    Panel {
        SectionHeader(record.subject)
        SupportingText("${friendlyDate(record.day)} · ${record.slot.start}–${record.slot.end}")
        SupportingText("${record.term} · ${record.slot.kind} · ${record.slot.mode}")
        DecisionBadges(record, now)
        SecondaryButton(stringResource(R.string.records_detail), open)
    }
}

@Composable
private fun DecisionBadges(record: AttendanceRecord, now: Long) {
    val decision = record.decision(now)
    decision.status?.let { AttendanceBadge(it) } ?: SupportingText(stringResource(R.string.qa_scheduled))
    if (record.disposition == Disposition.Rescheduled && decision.status != AttendanceStatus.RESCHEDULED)
        AttendanceBadge(AttendanceStatus.RESCHEDULED)
}

@Composable
fun AttendanceRecordDetailsScreen(model: AttendanceViewModel?, id: String?,
    signatures: com.unimate.app.data.repository.SignatureRepository? = null,
) {
    val state = model?.state?.collectAsStateWithLifecycle()?.value
    val record = (state as? AttendanceState.Ready)?.records?.firstOrNull { it.id == id }
    if (model == null || record == null) {
        ScreenContent {
            when (state) {
                AttendanceState.Loading -> LoadingState()
                AttendanceState.Error -> ErrorState("Could not read attendance records.")
                else -> EmptyState(stringResource(R.string.records_empty), stringResource(R.string.records_detail_empty), R.drawable.ic_file)
            }
        }
        return
    }
    val now by model.clock.collectAsStateWithLifecycle()
    val historyFlow = remember(model, record.id) { model.repository.history(record.id) }
    val history by historyFlow.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    val decision = record.decision(now)
    val question = decision.question
    var correction by rememberSaveable(record.id) { mutableStateOf<Correction?>(null) }
    var rawReason by rememberSaveable(record.id, record.response?.updated, correction) { mutableStateOf<Reason?>(null) }
    var note by rememberSaveable(record.id, record.response?.updated, correction) {
        mutableStateOf(when (correction) {
            Correction.Notes -> visibleNote(decision.answers)
            Correction.Absent -> decision.answers.actualNote
            Correction.Cancel -> decision.answers.cancellationNote
            else -> ""
        })
    }
    var confirm by rememberSaveable(record.id) { mutableStateOf<Reply?>(null) }
    var busy by remember(record.id) { mutableStateOf(false) }
    var error by remember(record.id) { mutableStateOf(false) }
    fun save(reply: Reply, operation: Correction? = null) {
        busy = true
        scope.launch {
            try {
                val at = System.currentTimeMillis()
                val ok = if (operation == null) question != null &&
                    model.repository.answer(record, question, reply, rawReason, note, at)
                    else model.repository.amend(record, operation, rawReason, note, at)
                error = !ok
                if (ok) correction = null
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                error = true
            } finally { busy = false }
        }
    }
    confirm?.let { reply ->
        ConfirmationDialog("Save attendance change?", "Confirm the response for ${record.subject} on ${record.day}.",
            "Confirm", { confirm=null }, { confirm=null; save(reply, correction) })
    }
    ScreenContent {
        LectureCard(record.lecture())
        Panel {
            DetailRow(stringResource(R.string.semester_name), record.term)
            DetailRow(stringResource(R.string.record_date), friendlyDate(record.day))
            if (record.slot.originalDay != record.slot.day) DetailRow("Original date", record.slot.originalDay)
            DecisionBadges(record, now)
            AnswerFields(decision.answers)
            record.response?.let {
                DetailRow("Last response", displayReminderTime(it.updated))
                DetailRow("Source", history.firstOrNull()?.source ?: DecisionSource.Legacy.name)
            }
            history.lastOrNull()?.let { DetailRow("First response", displayReminderTime(it.recordedAt)) }
        }
        if (signatures != null) SignatureRecordPanel(signatures, record, now)
        if (question != null && correction == null) Panel {
            SectionHeader(question.prompt)
            if (question in setOf(Question.Availability, Question.PastAvailability, Question.Intention, Question.Actual)) {
                PrimaryButton(stringResource(R.string.qa_yes), { if (question == Question.Actual) confirm = Reply.Yes else save(Reply.Yes) }, enabled = !busy)
                SecondaryButton(stringResource(R.string.qa_no), { save(Reply.No) }, enabled = !busy)
            } else {
                Reasons(question == Question.Cancellation, rawReason, { rawReason = it }, note, { note = it })
                PrimaryButton(stringResource(R.string.qa_save_reason), {
                    if (question == Question.ActualAbsence || question == Question.Cancellation) confirm = Reply.Reason
                    else save(Reply.Reason)
                }, enabled = !busy && rawReason != null)
            }
        }
        Panel {
            SectionHeader(stringResource(R.string.qa_edit_record))
            val permitted = actions.filter {
                when (it) {
                    Correction.Attended, Correction.Absent -> decision.actual != Actual.Pending
                    Correction.Cancel -> record.live && decision.availability != Availability.Cancelled
                    Correction.Reopen -> record.response != null && (decision.availability == Availability.Cancelled || decision.actual != Actual.Pending)
                    Correction.Intention -> !decision.ended && decision.availability == Availability.Held && decision.intention != Intention.Undecided
                    Correction.Notes -> decision.actual != Actual.Pending || decision.availability == Availability.Cancelled || decision.intention == Intention.Skip
                }
            }
            if (permitted.isEmpty()) SupportingText(stringResource(R.string.qa_complete_the_current_question_to_add))
            SelectionPills<Correction?>(permitted, correction, { correction = it }) { it?.let(::correctionLabel).orEmpty() }
            correction?.let { operation ->
                val reasonRequired = operation in setOf(Correction.Absent, Correction.Cancel)
                if (reasonRequired) Reasons(operation == Correction.Cancel, rawReason, {rawReason=it}, note, {note=it})
                if (operation == Correction.Notes || operation == Correction.Attended) NoteField(note, {note=it})
                PrimaryButton(stringResource(R.string.qa_review_change), {confirm=Reply.Reason}, enabled=!busy && (!reasonRequired || rawReason!=null))
                SecondaryButton(stringResource(R.string.qa_close_editor), {correction=null})
            }
            if (error) ErrorState("The record changed or the response is no longer available. Review the latest state.")
        }
        if (history.isNotEmpty()) SectionHeader(stringResource(R.string.qa_response_and_correction_history))
        history.forEach { revision ->
            Panel {
                SectionHeader(revision.source)
                SupportingText(displayReminderTime(revision.recordedAt))
                SupportingText("${revision.slot.day} · ${revision.slot.start}–${revision.slot.end}")
                AnswerFields(revision.answers)
            }
        }
    }
}

private fun correctionLabel(value: Correction) = when (value) {
    Correction.Attended -> "Correct to attended"
    Correction.Absent -> "Correct to absent"
    Correction.Cancel -> "Confirm cancellation"
    Correction.Reopen -> "Reopen confirmation"
    Correction.Intention -> "Change intention"
    Correction.Notes -> "Edit note"
}

private fun visibleNote(answer: Answers) = when {
    answer.availability == "cancelled" -> answer.cancellationNote
    answer.actual in setOf("yes", "no") -> answer.actualNote
    else -> answer.intentionNote
}

@Composable
private fun AnswerFields(answers: Answers) {
    val decision = AttendanceDecision(answers, Disposition.Scheduled, true)
    DetailRow("Availability", decision.availability.name)
    DetailRow("Intention", decision.intention.name)
    DetailRow("Actual response", decision.actual.name)
    listOf(
        Triple("Cancellation", answers.cancellationReason, answers.cancellationNote),
        Triple("Intended absence", answers.intentionReason, answers.intentionNote),
        Triple("Actual attendance", answers.actualReason, answers.actualNote),
    ).forEach { (label, reason, note) ->
        val text = listOf(Reason.entries.firstOrNull { it.name == reason }?.label.orEmpty(), note)
            .filter(String::isNotBlank).joinToString(" · ")
        if (text.isNotBlank()) DetailRow(label, text)
    }
}

@Composable
private fun Reasons(cancellation: Boolean, selected: Reason?, select: (Reason?) -> Unit,
    note: String, change: (String) -> Unit) {
    SelectionPills<Reason?>(Reason.entries.filter { it.cancellation == cancellation }, selected, select) { it?.label.orEmpty() }
    NoteField(note, change)
}

@Composable
private fun NoteField(note: String, change: (String) -> Unit) {
    OutlinedTextField(note, { change(it.take(1000)) }, Modifier.fillMaxWidth(), label = {Text(stringResource(R.string.qa_optional_note))})
}
