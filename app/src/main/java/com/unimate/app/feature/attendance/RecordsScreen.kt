package com.unimate.app.feature.attendance

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.unimate.app.R
import com.unimate.app.data.repository.AttendanceRecord
import com.unimate.app.data.repository.SignatureRepository
import com.unimate.app.data.local.SignatureStatus
import com.unimate.app.domain.AttendanceStatus
import com.unimate.app.domain.SessionMode
import com.unimate.app.domain.attendance.*
import com.unimate.app.domain.reminder.Answers
import com.unimate.app.domain.reminder.Question
import com.unimate.app.domain.reminder.Reason
import com.unimate.app.domain.reminder.Reply
import com.unimate.app.domain.timetable.Delivery
import com.unimate.app.domain.timetable.Kind
import com.unimate.app.feature.calendar.CalendarChoice
import com.unimate.app.feature.reminder.displayReminderTime
import com.unimate.app.feature.reminder.label
import com.unimate.app.feature.reminder.labelRes
import com.unimate.app.feature.timetable.label
import com.unimate.app.ui.components.*
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.catch

private enum class RecordView { Subject, Daily, Weekly, Monthly, Semester }
private val actions = listOf(Correction.Attended, Correction.Absent, Correction.Cancel, Correction.Reopen, Correction.Intention, Correction.Notes)

@Composable
internal fun Totals.displayPercentage(): String = percentage?.let {
    NumberFormat.getPercentInstance(LocalConfiguration.current.locales[0]).apply { maximumFractionDigits = 1 }.format(it / 100)
} ?: stringResource(R.string.signature_unavailable)

private val AttendanceRecord.subject get() = listOf(slot.code, slot.title).filter(String::isNotBlank).joinToString(" · ")
@Composable
private fun AttendanceRecord.term() = semester?.name ?: stringResource(R.string.ui_unknown_semester)

@Composable
private fun AttendanceRecord.lecture() = LectureDisplay(
    subject, "${slot.start}–${slot.end}", slot.room.ifBlank { stringResource(R.string.ui_room_unspecified) },
    Kind.entries.firstOrNull { it.name == slot.kind && it != Kind.Unknown }?.let { stringResource(it.label) },
    when (slot.mode) { "Online" -> SessionMode.ONLINE; "Physical" -> SessionMode.PHYSICAL; else -> null },
)

@Composable
fun RecordsScreen(onDetails: (String) -> Unit, state: AttendanceState = AttendanceState.Ready(emptyList()),
    now: Long = System.currentTimeMillis(), report: com.unimate.app.feature.reports.ReportLink? = null,
    signatures: SignatureRepository? = null,
) {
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
            if (state == AttendanceState.Loading) LoadingState() else ErrorState(stringResource(R.string.ui_could_not_read_attendance_records))
        }
        return
    }
    val records = state.records
    val signatureRecords = signatures?.let { repository ->
        remember(repository, now, semester) {
            repository.reportChanges.map {
                repository.records(now, semester).associateBy { it.occurrenceId }
            }.catch {
                if (it !is java.io.IOException && it !is android.database.SQLException) throw it
                emit(emptyMap())
            }
        }.collectAsStateWithLifecycle(initialValue = emptyMap()).value
    }.orEmpty()
    fun signatureStatus(record: AttendanceRecord) =
        signatureRecords[record.id]?.takeIf { it.timing == record.slot.timing }?.status
    val filter = AttendanceFilter(semester, module, start?.let(LocalDate::ofEpochDay), end?.let(LocalDate::ofEpochDay),
        status, kind, mode, search)
    val selected = remember(records, filter, now, reason) {
        records.filter {
            val decision = it.decision(now)
            filter.matches(it.slot.semesterId, it.slot.moduleId, it.day, decision, it.slot.kind, it.slot.mode,
                "${it.subject} ${it.semester?.name.orEmpty()} ${it.slot.room}") &&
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
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        item {
            Panel(compact = true) {
                OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.qa_search_attendance)) },
                    singleLine = true, leadingIcon = { UniIcon(R.drawable.ic_search) })
                SecondaryButton(stringResource(R.string.records_filters), { filters = !filters }, icon = R.drawable.ic_filter)
                reason?.let {
                    SupportingText(stringResource(
                        if (it.cancellation) R.string.record_cancellation_reason else R.string.record_absence_reason,
                        stringResource(it.code?.labelRes ?: R.string.ui_unspecified),
                    ))
                }
                if (filters) {
                    val terms = records.distinctBy { it.slot.semesterId }
                    val modules = records.filter { semester == null || it.slot.semesterId == semester }.distinctBy { it.slot.moduleId }
                    CalendarChoice(stringResource(R.string.release_ui_semester), listOf(null) + terms.map { it.slot.semesterId }, semester, { semester = it; module = null }) { id ->
                        terms.firstOrNull { it.slot.semesterId == id }?.term() ?: stringResource(R.string.signature_all_semesters)
                    }
                    CalendarChoice(stringResource(R.string.signature_export_module), listOf(null) + modules.map { it.slot.moduleId }, module, { module = it }) { id ->
                        modules.firstOrNull { it.slot.moduleId == id }?.subject ?: stringResource(R.string.ui_all_modules)
                    }
                    SectionHeader(stringResource(R.string.records_status))
                    SelectionPills(listOf(null) + AttendanceStatus.entries, status, { status = it }) {
                        stringResource(it?.label ?: R.string.records_any_status)
                    }
                    CalendarChoice(stringResource(R.string.ui_session_type), listOf(null) + Kind.entries,
                        Kind.entries.firstOrNull { it.name == kind }, { kind = it?.name }) { stringResource(it?.label ?: R.string.ui_all_types) }
                    CalendarChoice(stringResource(R.string.ui_delivery_mode), listOf(null) + Delivery.entries,
                        Delivery.entries.firstOrNull { it.name == mode }, { mode = it?.name }) { stringResource(it?.label ?: R.string.ui_all_modes) }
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
            MetricStrip(
                stringResource(R.string.qa_confirmed_attendance) to total.displayPercentage(),
                stringResource(R.string.attendance_confirmed_count) to (total.attended + total.absent).toString(),
                stringResource(R.string.ui_held_confirmed) to total.held.toString(),
                stringResource(R.string.stat_pending) to total.pending.toString(),
                stringResource(R.string.ui_attended_absent) to "${total.attended} / ${total.absent}",
                stringResource(R.string.ui_cancelled_or_closed) to total.cancelled.toString(),
            )
        }
        item {
            SelectionPills(RecordView.entries, view, { view = it }) {
                when (it) {
                    RecordView.Subject -> stringResource(R.string.records_by_subject)
                    RecordView.Daily -> stringResource(R.string.records_daily)
                    RecordView.Weekly -> stringResource(R.string.cal_repeat_weekly)
                    RecordView.Monthly -> stringResource(R.string.records_monthly)
                    RecordView.Semester -> stringResource(R.string.records_semester)
                }
            }
        }
        if (history.isEmpty()) item {
            Panel(compact = true) {
                SectionHeader(stringResource(R.string.records_empty))
                SupportingText(stringResource(R.string.records_empty_body))
            }
        }
        groups.forEach { (group, entries) ->
            val first = entries.first()
            item {
                Panel(compact = true) {
                    val title = when (view) {
                        RecordView.Subject -> if (semester == null) "${first.subject} · ${first.term()}" else first.subject
                        RecordView.Daily -> friendlyDate(first.day)
                        RecordView.Weekly -> stringResource(R.string.records_week_of, friendlyDate(group as LocalDate, FormatStyle.MEDIUM))
                        RecordView.Monthly -> group.toString()
                        RecordView.Semester -> first.term()
                    }
                    SectionHeader(title)
                    if (view == RecordView.Subject) {
                        val counts = totals(entries.map { it.decision(now) })
                        MetricStrip(
                            stringResource(R.string.qa_confirmed_attendance) to counts.displayPercentage(),
                            stringResource(R.string.ui_held_confirmed) to counts.held.toString(),
                            stringResource(R.string.ui_attended_absent) to "${counts.attended} / ${counts.absent}",
                            stringResource(R.string.ui_pending_cancelled_or_closed) to "${counts.pending} / ${counts.cancelled}",
                        )
                    }
                }
            }
            items(entries, key = { "history/${it.id}" }) {
                RecordRow(it, now, signatureStatus(it), showTerm = view != RecordView.Subject && view != RecordView.Semester) { onDetails(it.id) }
            }
        }
        if (future.isNotEmpty()) item { SectionHeader(stringResource(R.string.qa_upcoming_scheduled_sessions)) }
        items(future, key = { "upcoming/${it.id}" }) { RecordRow(it, now, signatureStatus(it)) { onDetails(it.id) } }
    }
}

@Composable
private fun RecordRow(record: AttendanceRecord, now: Long, signature: SignatureStatus?, showTerm: Boolean = true, open: () -> Unit) {
    val details = stringResource(R.string.records_detail)
    Panel(Modifier.clickable(role = Role.Button, onClickLabel = details, onClick = open), compact = true) {
        Text(record.subject, style = MaterialTheme.typography.titleSmall)
        SupportingText("${friendlyDate(record.day)} · ${record.slot.start}–${record.slot.end}")
        val kind = Kind.entries.firstOrNull { it.name == record.slot.kind } ?: Kind.Unknown
        val mode = Delivery.entries.firstOrNull { it.name == record.slot.mode } ?: Delivery.Unknown
        SupportingText(listOfNotNull(record.term().takeIf { showTerm }, stringResource(kind.label), stringResource(mode.label)).joinToString(" · "))
        DecisionBadges(record, now)
        if (signature != null) {
            SupportingText(stringResource(R.string.record_signature_value, stringResource(signature.label)))
        }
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
                AttendanceState.Error -> ErrorState(stringResource(R.string.ui_could_not_read_attendance_records))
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
        ConfirmationDialog(stringResource(R.string.ui_save_attendance_change),
            stringResource(R.string.record_confirm_change, record.subject, friendlyDate(record.day, FormatStyle.MEDIUM)),
            stringResource(R.string.ui_confirm), { confirm=null }, { confirm=null; save(reply, correction) })
    }
    ScreenContent {
        LectureCard(record.lecture())
        Panel {
            DetailRow(stringResource(R.string.semester_name), record.term())
            DetailRow(stringResource(R.string.record_date), friendlyDate(record.day))
            if (record.slot.originalDay != record.slot.day) DetailRow(stringResource(R.string.ui_original_date), record.slot.originalDay)
            DecisionBadges(record, now)
            AnswerFields(decision.answers)
            record.response?.let {
                DetailRow(stringResource(R.string.ui_last_response), displayReminderTime(it.updated))
                DetailRow(stringResource(R.string.ui_source), stringResource(sourceLabel(history.firstOrNull()?.source)))
            }
            history.lastOrNull()?.let { DetailRow(stringResource(R.string.ui_first_response), displayReminderTime(it.recordedAt)) }
        }
        if (signatures != null) SignatureRecordPanel(signatures, record, now)
        if (question != null && correction == null) Panel {
            SectionHeader(stringResource(question.label))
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
            SelectionPills<Correction?>(permitted, correction, { correction = it }) { it?.let { stringResource(it.label) }.orEmpty() }
            correction?.let { operation ->
                val reasonRequired = operation in setOf(Correction.Absent, Correction.Cancel)
                if (reasonRequired) Reasons(operation == Correction.Cancel, rawReason, {rawReason=it}, note, {note=it})
                if (operation == Correction.Notes || operation == Correction.Attended) NoteField(note, {note=it})
                PrimaryButton(stringResource(R.string.qa_review_change), {confirm=Reply.Reason}, enabled=!busy && (!reasonRequired || rawReason!=null))
                SecondaryButton(stringResource(R.string.qa_close_editor), {correction=null})
            }
            if (error) ErrorState(stringResource(R.string.record_response_changed))
        }
        if (history.isNotEmpty()) SectionHeader(stringResource(R.string.qa_response_and_correction_history))
        history.forEach { revision ->
            Panel {
                SectionHeader(stringResource(sourceLabel(revision.source)))
                SupportingText(displayReminderTime(revision.recordedAt))
                SupportingText("${revision.slot.day} · ${revision.slot.start}–${revision.slot.end}")
                AnswerFields(revision.answers)
            }
        }
    }
}

private val Correction.label: Int get() = when (this) {
    Correction.Attended -> R.string.ui_correct_to_attended
    Correction.Absent -> R.string.ui_correct_to_absent
    Correction.Cancel -> R.string.ui_confirm_cancellation
    Correction.Reopen -> R.string.ui_reopen_confirmation
    Correction.Intention -> R.string.ui_change_intention
    Correction.Notes -> R.string.ui_edit_note
}

internal fun sourceLabel(source: String?): Int = when (DecisionSource.entries.firstOrNull { it.name == source }) {
    DecisionSource.InApp -> R.string.record_source_app
    DecisionSource.Notification -> R.string.record_source_notification
    DecisionSource.Correction -> R.string.record_source_correction
    DecisionSource.Legacy, null -> R.string.record_source_legacy
}

private fun visibleNote(answer: Answers) = when {
    answer.availability == "cancelled" -> answer.cancellationNote
    answer.actual in setOf("yes", "no") -> answer.actualNote
    else -> answer.intentionNote
}

@Composable
private fun AnswerFields(answers: Answers) {
    val decision = AttendanceDecision(answers, Disposition.Scheduled, true)
    DetailRow(stringResource(R.string.ui_availability), stringResource(when (decision.availability) {
        Availability.Unknown -> R.string.ui_unknown
        Availability.Held -> R.string.record_held
        Availability.Cancelled -> R.string.cal_cancelled
    }))
    DetailRow(stringResource(R.string.ui_intention), stringResource(when (decision.intention) {
        Intention.Undecided -> R.string.record_undecided
        Intention.Attend -> R.string.record_intend_attend
        Intention.Skip -> R.string.record_intend_skip
    }))
    DetailRow(stringResource(R.string.ui_actual_response), stringResource(when (decision.actual) {
        Actual.Pending -> R.string.stat_pending
        Actual.Attended -> R.string.stat_attended
        Actual.Absent -> R.string.stat_absent
    }))
    listOf(
        Triple(stringResource(R.string.lecture_cancellation), answers.cancellationReason, answers.cancellationNote),
        Triple(stringResource(R.string.ui_intended_absence), answers.intentionReason, answers.intentionNote),
        Triple(stringResource(R.string.lecture_actual), answers.actualReason, answers.actualNote),
    ).forEach { (label, reason, note) ->
        val text = listOf(Reason.entries.firstOrNull { it.name == reason }?.let { stringResource(it.labelRes) }.orEmpty(), note)
            .filter(String::isNotBlank).joinToString(" · ")
        if (text.isNotBlank()) DetailRow(label, text)
    }
}

@Composable
private fun Reasons(cancellation: Boolean, selected: Reason?, select: (Reason?) -> Unit,
    note: String, change: (String) -> Unit) {
    SelectionPills<Reason?>(Reason.entries.filter { it.cancellation == cancellation }, selected, select) {
        it?.let { stringResource(it.labelRes) }.orEmpty()
    }
    NoteField(note, change)
}

@Composable
private fun NoteField(note: String, change: (String) -> Unit) {
    OutlinedTextField(note, { change(it.take(1000)) }, Modifier.fillMaxWidth(), label = {Text(stringResource(R.string.qa_optional_note))})
}
