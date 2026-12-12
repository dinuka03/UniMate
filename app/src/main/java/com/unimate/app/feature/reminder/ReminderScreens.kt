package com.unimate.app.feature.reminder

import com.unimate.app.R
import com.unimate.app.data.local.SignatureStatus
import com.unimate.app.feature.attendance.SignatureChoices
import androidx.compose.ui.res.stringResource
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.unimate.app.domain.reminder.*
import com.unimate.app.ui.components.*
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

data class ReminderUi(val engine: ReminderEngine, val platform: AndroidReminders, val permissionRevision: Int)
data class ReminderLink(val today: Boolean, val occurrenceId: String?, val nonce: Long,
    val subject: com.unimate.app.domain.analytics.SubjectKey? = null,
    val reports: Boolean = false,
    val lecture: String? = null,
)

internal fun displayReminderTime(epoch: Long): String =
    Instant.ofEpochMilli(epoch).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT))

@Composable
fun ReminderSettings(ui: ReminderUi) {
    val context = LocalContext.current
    val settings by ui.engine.preferences.settings.collectAsStateWithLifecycle(NoticeSettings())
    val scope = rememberCoroutineScope()
    var message by rememberSaveable { mutableStateOf("") }
    var permissionResult by rememberSaveable { mutableIntStateOf(0) }
    val permitted = remember(ui.permissionRevision, permissionResult) { ui.platform.allowed() }
    val exact = remember(ui.permissionRevision) { ui.platform.exactAvailable() }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permissionResult++
        scope.launch { ui.engine.refresh() }
    }
    val change: ((NoticeSettings) -> NoticeSettings) -> Unit = { update ->
        scope.launch {
            try {
                ui.engine.preferences.change(update)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                message = "Could not save notification settings."
            }
        }
    }
    fun openSettings(action: String, extras: Intent.() -> Unit) {
        try {
            context.startActivity(Intent(action).apply(extras))
        } catch (_: android.content.ActivityNotFoundException) {
            message = "This Android settings screen is unavailable."
        }
    }
    ScreenContent {
        Panel {
            SectionHeader(stringResource(R.string.qa_delivery))
            NoticeToggle("Enable UniMate reminders", settings.enabled) { v -> change { it.copy(enabled=v) } }
            SupportingText(if (permitted) "Android notifications allowed" else "Android notifications disabled. Confirmations are still available in UniMate.")
            if (Build.VERSION.SDK_INT >= 33 && !permitted) {
                SecondaryButton(stringResource(R.string.qa_allow_notifications), { request.launch(Manifest.permission.POST_NOTIFICATIONS) })
            }
            SecondaryButton(stringResource(R.string.qa_android_notification_settings), {
                openSettings(Settings.ACTION_APP_NOTIFICATION_SETTINGS) { putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName) }
            })
            SupportingText(if (exact) "Exact alarm access available" else "Inexact delivery. Android may delay reminders.")
            if (Build.VERSION.SDK_INT >= 31 && !exact) SecondaryButton(stringResource(R.string.qa_allow_exact_alarm_timing), {
                openSettings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM) { data = Uri.parse("package:${context.packageName}") }
            })
            SecondaryButton(stringResource(R.string.qa_send_test_notification), {
                message = if (ui.platform.test()) "Test notification submitted to Android." else "Allow notifications first."
            })
            if (message.isNotBlank()) InfoStrip(message)
        }
        Panel {
            SectionHeader(stringResource(R.string.qa_morning_timetable))
            NoticeToggle("Morning summary", settings.morning) { v -> change { it.copy(morning=v) } }
            TimeSetting("Morning time", settings.morningMinute) { v -> change { it.copy(morningMinute=v) } }
            DayOfWeek.entries.forEach { day ->
                val bit = 1 shl (day.value - 1)
                NoticeToggle(day.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault()),
                    settings.weekdays and bit != 0) { v -> change {
                        it.copy(weekdays = if (v) it.weekdays or bit else it.weekdays and bit.inv())
                    } }
            }
            NoticeToggle("Include days without lectures", settings.emptyMorning) { v -> change { it.copy(emptyMorning=v) } }
            NoticeToggle("Include holiday-only days", settings.holidayMorning) { v -> change { it.copy(holidayMorning=v) } }
        }
        Panel {
            SectionHeader(stringResource(R.string.qa_lecture_confirmations))
            NoticeToggle("Pre-lecture reminder", settings.before) { v -> change { it.copy(before=v) } }
            IntervalSetting("Minutes before lecture", settings.beforeMinutes, listOf(5,10,15,30,60)) { v ->
                change { it.copy(beforeMinutes=v) }
            }
            NoticeToggle("Post-lecture confirmation", settings.after) { v -> change { it.copy(after=v) } }
            NoticeToggle("Automatically repeat unanswered questions", settings.repeat) { v -> change { it.copy(repeat=v) } }
            IntervalSetting("Repeat interval in minutes", settings.repeatMinutes, listOf(5,10,15,30,60,120)) { v ->
                change { it.copy(repeatMinutes=v) }
            }
            SelectionPills(RepeatLimit.entries, settings.limit, { v -> change { it.copy(limit=v) } }) {
                when (it) {
                    RepeatLimit.Three -> "3 reminders"
                    RepeatLimit.Five -> "5 reminders"
                    RepeatLimit.EndOfDay -> "End of lecture day"
                    RepeatLimit.UntilConfirmed -> "Until confirmed"
                }
            }
            IntervalSetting("Default snooze in minutes", settings.snoozeMinutes, listOf(5,15,30,60)) { v ->
                change { it.copy(snoozeMinutes=v) }
            }
        }
        Panel {
            SectionHeader(stringResource(R.string.qa_quiet_hours))
            NoticeToggle("Defer reminders during quiet hours", settings.quiet) { v -> change { it.copy(quiet=v) } }
            TimeSetting("Quiet hours start", settings.quietStart) { v -> change { it.copy(quietStart=v) } }
            TimeSetting("Quiet hours end", settings.quietEnd) { v -> change { it.copy(quietEnd=v) } }
        }
        Panel {
            SectionHeader(stringResource(R.string.qa_academic_events_and_summaries))
            NoticeToggle("Calendar event reminders", settings.events) { v -> change { it.copy(events=v) } }
            NoticeToggle("Daily activity summary", settings.daily) { v -> change { it.copy(daily=v) } }
            TimeSetting("Daily summary time", settings.dailyMinute) { v -> change { it.copy(dailyMinute=v) } }
            NoticeToggle("Sunday activity summary", settings.weekly) { v -> change { it.copy(weekly=v) } }
            TimeSetting("Sunday summary time", settings.weeklyMinute) { v -> change { it.copy(weeklyMinute=v) } }
        }
    }
}

@Composable
private fun NoticeToggle(label: String, value: Boolean, update: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(value, update)
    }
}

@Composable
private fun TimeSetting(label: String, minute: Int, save: (Int) -> Unit) {
    var value by rememberSaveable(minute) { mutableStateOf(localTime(minute).toString()) }
    val parsed = runCatching { LocalTime.parse(value) }.getOrNull()?.takeIf { value.length == 5 }
    OutlinedTextField(value, { value=it.take(5) }, Modifier.fillMaxWidth(), label={Text("$label (HH:mm)")}, singleLine=true)
    SecondaryButton(stringResource(R.string.qa_save_time), { parsed?.let { save(it.hour * 60 + it.minute) } },
        enabled = parsed != null && parsed != localTime(minute))
}

@Composable
private fun IntervalSetting(label: String, interval: Int, choices: List<Int>, save: (Int) -> Unit) {
    var value by rememberSaveable(interval) { mutableStateOf(interval.toString()) }
    SupportingText(label)
    SelectionPills(choices, interval, save) { "$it min" }
    OutlinedTextField(value, { value=it.filter(Char::isDigit).take(4) }, Modifier.fillMaxWidth(),
        label={Text("Custom minutes (1–1440)")}, singleLine=true)
    val custom = value.toIntOrNull()?.takeIf { it in 1..1440 }
    SecondaryButton(stringResource(R.string.qa_save_interval), { custom?.let(save) }, enabled=custom != null && custom != interval)
}

@Composable
fun HomeReminders(ui: ReminderUi, countdownMinutes: Long?, open: (String?) -> Unit) {
    val overview by ui.engine.overview.collectAsStateWithLifecycle()
    val now = System.currentTimeMillis()
    val pending = overview.queue.filter {
        it.lecture != null && (it.cadence.attempts > 0 || it.cadence.snooze != null || it.availableAt?.let { at -> at <= now } == true)
    }
    val permitted = remember(ui.permissionRevision) { ui.platform.allowed() }
    Panel {
        SectionHeader(stringResource(R.string.qa_reminders))
        countdownMinutes?.let {
            val label = if (it < 1) "Starting now" else "${it / 60} h ${it % 60} min"
            DetailRow("Next lecture", label)
        }
        overview.next?.let { DetailRow("Next reminder", displayReminderTime(it)) }
        DetailRow("Pending confirmations", pending.size.toString())
        if (!permitted) InfoStrip("Android notifications are disabled.")
        val first = pending.firstOrNull()?.lecture?.id
        SecondaryButton(if (first == null) "Notification Center" else "Respond to confirmation", {open(first)})
    }
}

@Composable
fun ChangeIntentionButton(ui: ReminderUi, id: String, open: () -> Unit) {
    val scope = rememberCoroutineScope()
    var message by remember(id) { mutableStateOf("") }
    SecondaryButton(stringResource(R.string.qa_update_attendance_intention), {
        scope.launch {
            try {
                if (ui.engine.changeIntention(id)) open()
                else message = "Confirm lecture availability first, while the session is still in progress or upcoming."
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                message = "Could not open the attendance intention."
            }
        }
    })
    if (message.isNotBlank()) SupportingText(message)
}

private enum class CenterTab { Pending, Upcoming, History }

@Composable
fun ReminderCenter(ui: ReminderUi, initialOccurrence: String?, onLectureDetails: (String) -> Unit, onSettings: () -> Unit) {
    val data by ui.engine.overview.collectAsStateWithLifecycle()
    val history by ui.engine.history.collectAsStateWithLifecycle(emptyList())
    var tab by rememberSaveable { mutableStateOf(CenterTab.Pending) }
    var selected by rememberSaveable(initialOccurrence) { mutableStateOf(initialOccurrence) }
    val candidate = data.queue.firstOrNull { it.lecture?.id == selected && selected != null }
    if (candidate != null) {
        BackHandler { selected=null }
        ConfirmationCard(ui, candidate, onLectureDetails) { selected=null }
        return
    }
    val now = System.currentTimeMillis()
    val pending = data.queue.filter { it.lecture != null && (it.cadence.attempts > 0 || it.cadence.snooze != null || it.availableAt?.let { time -> time <= now } == true) }
    val upcoming = data.queue.filter { it.at != null && it !in pending }.sortedBy { it.at }
    ScreenContent {
        SectionHeader(stringResource(R.string.qa_notification_center))
        SecondaryButton(stringResource(R.string.qa_notification_settings), onSettings)
        if (!ui.platform.allowed()) InfoStrip("Android notifications are disabled. You can still respond here.")
        SelectionPills(CenterTab.entries, tab, {tab=it}) {it.name}
        when (tab) {
            CenterTab.Pending, CenterTab.Upcoming -> {
                val rows = if (tab == CenterTab.Pending) pending else upcoming
                if (rows.isEmpty()) SupportingText(if (tab == CenterTab.Pending) "No pending confirmations." else "No upcoming reminders.")
                rows.take(60).forEach { item ->
                    Panel {
                        SectionHeader(item.title)
                        SupportingText(if (item.combined) stringResource(item.confirmationLabel)
                            else item.question?.prompt ?: item.body.lineSequence().first())
                        item.at?.let { DetailRow("Next reminder", displayReminderTime(it)) }
                        if (item.cadence.attempts > 0) DetailRow("Delivery attempts", item.cadence.attempts.toString())
                        item.cadence.last?.let { DetailRow("Last reminder attempt", displayReminderTime(it)) }
                        if (item.cadence.snooze != null) DetailRow("Status", "Snoozed")
                        item.lecture?.let { SecondaryButton(stringResource(R.string.qa_open_confirmation), {selected=it.id}) }
                    }
                }
            }
            CenterTab.History -> {
                if (history.isEmpty()) SupportingText(stringResource(R.string.qa_delivery_attempts_and_completed_confirmations_will))
                history.forEach { item ->
                    Panel {
                        SectionHeader(item.title)
                        DetailRow("Status", item.status)
                        DetailRow("Attempts", item.attempts.toString())
                        item.lastAttempt?.let { DetailRow("Last attempt", displayReminderTime(it)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfirmationCard(ui: ReminderUi, item: Candidate, onLectureDetails: (String) -> Unit, back: () -> Unit) {
    val scope = rememberCoroutineScope()
    val question = item.question
    val yesNo = question in setOf(Question.Availability, Question.PastAvailability, Question.Intention, Question.Actual)
    var reason by rememberSaveable(item.key, question) { mutableStateOf<Reason?>(null) }
    var note by rememberSaveable(item.key, question) { mutableStateOf("") }
    var showSnooze by rememberSaveable(item.key) { mutableStateOf(false) }
    var busy by remember(item.key) { mutableStateOf(false) }
    var failed by remember(item.key) { mutableStateOf(false) }
    fun send(reply: Reply, duration: Int? = null, editSchedule: Boolean = false) {
        busy=true
        scope.launch {
            try {
                failed = !ui.engine.respond(item.key, reply, reason=reason, note=note, snoozeMinutes=duration,
                    expectedQuestion=question, expectedRevision=item.actionRevision)
                if (!failed && reply == Reply.Snooze) back()
                if (!failed && editSchedule) item.lecture?.id?.let(onLectureDetails)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                failed=true
            } finally { busy=false }
        }
    }
    fun sign(status: SignatureStatus) {
        busy = true
        scope.launch {
            try { failed = !ui.engine.respondSignature(item.key, status, item.actionRevision) }
            catch (error: Exception) {
                if (error is CancellationException) throw error
                failed = true
            } finally { busy = false }
        }
    }
    ScreenContent {
        Panel {
            SectionHeader(item.title)
            SupportingText(item.body)
            val prompt = if (item.combined) when (question) {
                Question.PastAvailability -> R.string.signature_lecture_held
                Question.Cancellation -> R.string.lecture_cancel_question
                Question.Actual -> R.string.lecture_did_attend
                Question.ActualAbsence -> R.string.lecture_absence_after_question
                else -> null
            } else null
            (prompt?.let { stringResource(it) } ?: question?.prompt)?.let {
                Text(it, style=MaterialTheme.typography.titleMedium)
            }
            if (yesNo) {
                val actual = item.combined && question == Question.Actual
                PrimaryButton(stringResource(if (actual) R.string.stat_attended else R.string.qa_yes), {send(Reply.Yes)}, enabled=!busy)
                SecondaryButton(stringResource(if (actual) R.string.stat_absent else R.string.qa_no), {send(Reply.No)}, enabled=!busy)
            } else if (question != null) {
                val reasons = Reason.entries.filter { it.cancellation == (question == Question.Cancellation) }
                SelectionPills<Reason?>(reasons, reason, { reason=it }) { it?.label.orEmpty() }
                OutlinedTextField(note, {note=it.take(1000)}, Modifier.fillMaxWidth(), label={Text(stringResource(R.string.qa_optional_note))})
                PrimaryButton(stringResource(R.string.qa_confirm_reason), {send(Reply.Reason)}, enabled=!busy && reason!=null)
                if (reason == Reason.Postponed) SecondaryButton(stringResource(R.string.qa_confirm_and_open_timetable_details),
                    { send(Reply.Reason, editSchedule = true) }, enabled = !busy)
            }
            if (item.signaturePending) {
                SectionHeader(stringResource(R.string.signature_question))
                SignatureChoices(enabled = !busy, onSelect = ::sign)
            }
            if (question != Question.Cancellation || !item.combined) SecondaryButton(stringResource(R.string.qa_remind_later), {showSnooze=!showSnooze}, enabled=!busy)
            if(showSnooze && (question != Question.Cancellation || !item.combined)) {
                PrimaryButton(stringResource(R.string.qa_use_default_snooze), {send(Reply.Snooze)}, enabled=!busy)
                IntervalSetting("Snooze for", 0, listOf(5,15,30,60)) { if(!busy) send(Reply.Snooze,it) }
            }
            if(failed) ErrorState(stringResource(R.string.signature_confirmation_failed))
        }
        SecondaryButton(stringResource(R.string.qa_back_to_notification_center), back)
    }
}

internal val Candidate.confirmationLabel: Int get() = when (question) {
    Question.PastAvailability -> R.string.signature_confirm_lecture
    Question.Cancellation -> R.string.lecture_cancel_question
    null -> R.string.signature_question
    else -> if (signaturePending) R.string.signature_confirm_both else if (question == Question.ActualAbsence)
        R.string.lecture_absence_after_question else R.string.lecture_did_attend
}
