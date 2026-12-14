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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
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

@Composable
internal fun displayReminderTime(epoch: Long): String =
    Instant.ofEpochMilli(epoch).atZone(ZoneId.systemDefault()).format(
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(LocalConfiguration.current.locales[0]),
    )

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
                message = context.getString(R.string.reminder_settings_save_failed)
            }
        }
    }
    fun openSettings(action: String, extras: Intent.() -> Unit) {
        try {
            context.startActivity(Intent(action).apply(extras))
        } catch (_: android.content.ActivityNotFoundException) {
            message = context.getString(R.string.reminder_android_settings_unavailable)
        }
    }
    ScreenContent(compact = true) {
        Panel(compact = true) {
            SectionHeader(stringResource(R.string.qa_delivery))
            NoticeToggle(stringResource(R.string.ui_enable_unimate_reminders), settings.enabled) { v -> change { it.copy(enabled=v) } }
            SupportingText(if (permitted) stringResource(R.string.ui_android_notifications_allowed) else stringResource(R.string.reminder_permission_fallback))
            if (Build.VERSION.SDK_INT >= 33 && !permitted) {
                SecondaryButton(stringResource(R.string.qa_allow_notifications), { request.launch(Manifest.permission.POST_NOTIFICATIONS) })
            }
            SecondaryButton(stringResource(R.string.qa_android_notification_settings), {
                openSettings(Settings.ACTION_APP_NOTIFICATION_SETTINGS) { putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName) }
            })
            SupportingText(if (exact) stringResource(R.string.ui_exact_alarm_access_available) else stringResource(R.string.ui_inexact_delivery_android_may_delay_reminders))
            if (Build.VERSION.SDK_INT >= 31 && !exact) SecondaryButton(stringResource(R.string.qa_allow_exact_alarm_timing), {
                openSettings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM) { data = Uri.parse("package:${context.packageName}") }
            })
            SecondaryButton(stringResource(R.string.qa_send_test_notification), {
                message = context.getString(if (ui.platform.test()) R.string.reminder_test_submitted else R.string.reminder_allow_first)
            })
            if (message.isNotBlank()) InfoStrip(message)
        }
        Panel(compact = true) {
            SectionHeader(stringResource(R.string.qa_morning_timetable))
            NoticeToggle(stringResource(R.string.ui_morning_summary), settings.morning) { v -> change { it.copy(morning=v) } }
            TimeSetting(stringResource(R.string.ui_morning_time), settings.morningMinute) { v -> change { it.copy(morningMinute=v) } }
            DayOfWeek.entries.forEach { day ->
                val bit = 1 shl (day.value - 1)
                NoticeToggle(day.getDisplayName(java.time.format.TextStyle.FULL, LocalConfiguration.current.locales[0]),
                    settings.weekdays and bit != 0) { v -> change {
                        it.copy(weekdays = if (v) it.weekdays or bit else it.weekdays and bit.inv())
                    } }
            }
            NoticeToggle(stringResource(R.string.ui_include_days_without_lectures), settings.emptyMorning) { v -> change { it.copy(emptyMorning=v) } }
            NoticeToggle(stringResource(R.string.ui_include_holiday_only_days), settings.holidayMorning) { v -> change { it.copy(holidayMorning=v) } }
        }
        Panel(compact = true) {
            SectionHeader(stringResource(R.string.qa_lecture_confirmations))
            NoticeToggle(stringResource(R.string.ui_pre_lecture_reminder), settings.before) { v -> change { it.copy(before=v) } }
            IntervalSetting(stringResource(R.string.ui_minutes_before_lecture), settings.beforeMinutes, listOf(5,10,15,30,60)) { v ->
                change { it.copy(beforeMinutes=v) }
            }
            NoticeToggle(stringResource(R.string.ui_post_lecture_confirmation), settings.after) { v -> change { it.copy(after=v) } }
            NoticeToggle(stringResource(R.string.ui_automatically_repeat_unanswered_questions), settings.repeat) { v -> change { it.copy(repeat=v) } }
            IntervalSetting(stringResource(R.string.ui_repeat_interval_in_minutes), settings.repeatMinutes, listOf(5,10,15,30,60,120)) { v ->
                change { it.copy(repeatMinutes=v) }
            }
            SelectionPills(RepeatLimit.entries, settings.limit, { v -> change { it.copy(limit=v) } }) {
                when (it) {
                    RepeatLimit.Three -> stringResource(R.string.ui_3_reminders)
                    RepeatLimit.Five -> stringResource(R.string.ui_5_reminders)
                    RepeatLimit.EndOfDay -> stringResource(R.string.ui_end_of_lecture_day)
                    RepeatLimit.UntilConfirmed -> stringResource(R.string.ui_until_confirmed)
                }
            }
            IntervalSetting(stringResource(R.string.ui_default_snooze_in_minutes), settings.snoozeMinutes, listOf(5,15,30,60)) { v ->
                change { it.copy(snoozeMinutes=v) }
            }
        }
        Panel(compact = true) {
            SectionHeader(stringResource(R.string.qa_quiet_hours))
            NoticeToggle(stringResource(R.string.ui_defer_reminders_during_quiet_hours), settings.quiet) { v -> change { it.copy(quiet=v) } }
            TimeSetting(stringResource(R.string.ui_quiet_hours_start), settings.quietStart) { v -> change { it.copy(quietStart=v) } }
            TimeSetting(stringResource(R.string.ui_quiet_hours_end), settings.quietEnd) { v -> change { it.copy(quietEnd=v) } }
        }
        Panel(compact = true) {
            SectionHeader(stringResource(R.string.qa_academic_events_and_summaries))
            NoticeToggle(stringResource(R.string.ui_calendar_event_reminders), settings.events) { v -> change { it.copy(events=v) } }
            NoticeToggle(stringResource(R.string.ui_daily_activity_summary), settings.daily) { v -> change { it.copy(daily=v) } }
            TimeSetting(stringResource(R.string.ui_daily_summary_time), settings.dailyMinute) { v -> change { it.copy(dailyMinute=v) } }
            NoticeToggle(stringResource(R.string.ui_sunday_activity_summary), settings.weekly) { v -> change { it.copy(weekly=v) } }
            TimeSetting(stringResource(R.string.ui_sunday_summary_time), settings.weeklyMinute) { v -> change { it.copy(weeklyMinute=v) } }
        }
    }
}

@Composable
private fun NoticeToggle(label: String, value: Boolean, update: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value, role = Role.Switch, onValueChange = update),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(value, onCheckedChange = null)
    }
}

@Composable
private fun TimeSetting(label: String, minute: Int, save: (Int) -> Unit) {
    var value by rememberSaveable(minute) { mutableStateOf(localTime(minute).toString()) }
    val parsed = runCatching { LocalTime.parse(value) }.getOrNull()?.takeIf { value.length == 5 }
    OutlinedTextField(value, { value=it.take(5) }, Modifier.fillMaxWidth(), label={Text(stringResource(R.string.reminder_time_field, label))}, singleLine=true)
    SecondaryButton(stringResource(R.string.qa_save_time), { parsed?.let { save(it.hour * 60 + it.minute) } },
        enabled = parsed != null && parsed != localTime(minute))
}

@Composable
private fun IntervalSetting(label: String, interval: Int, choices: List<Int>, save: (Int) -> Unit) {
    var value by rememberSaveable(interval) { mutableStateOf(interval.toString()) }
    SupportingText(label)
    SelectionPills(choices, interval, save) { stringResource(R.string.reminder_minutes, it) }
    OutlinedTextField(value, { value=it.filter(Char::isDigit).take(4) }, Modifier.fillMaxWidth(),
        label={Text(stringResource(R.string.ui_custom_minutes_1_1440))}, singleLine=true)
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
    Panel(compact = true) {
        SectionHeader(stringResource(R.string.qa_reminders))
        countdownMinutes?.let {
            val label = if (it < 1) stringResource(R.string.ui_starting_now)
                else stringResource(R.string.reminder_countdown, it / 60, it % 60)
            DetailRow(stringResource(R.string.home_next_lecture), label)
        }
        overview.next?.let { DetailRow(stringResource(R.string.ui_next_reminder), displayReminderTime(it)) }
        DetailRow(stringResource(R.string.ui_pending_confirmations), pending.size.toString())
        if (!permitted) InfoStrip(stringResource(R.string.ui_android_notifications_are_disabled))
        val first = pending.firstOrNull()?.lecture?.id
        SecondaryButton(if (first == null) stringResource(R.string.qa_notification_center) else stringResource(R.string.ui_respond_to_confirmation), {open(first)})
    }
}

@Composable
fun ChangeIntentionButton(ui: ReminderUi, id: String, open: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember(id) { mutableStateOf("") }
    SecondaryButton(stringResource(R.string.qa_update_attendance_intention), {
        scope.launch {
            try {
                if (ui.engine.changeIntention(id)) open()
                else message = context.getString(R.string.reminder_confirm_availability_first)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                message = context.getString(R.string.reminder_intention_failed)
            }
        }
    })
    if (message.isNotBlank()) SupportingText(message)
}

private enum class CenterTab(val label: Int) {
    Pending(R.string.stat_pending), Upcoming(R.string.reminder_upcoming), History(R.string.reminder_history)
}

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
    ScreenContent(compact = true) {
        CompactAction(stringResource(R.string.qa_notification_settings), R.drawable.ic_settings, onSettings, Modifier.fillMaxWidth())
        if (!ui.platform.allowed()) InfoStrip(stringResource(R.string.reminder_center_without_permission))
        SelectionPills(CenterTab.entries, tab, {tab=it}) { stringResource(it.label) }
        when (tab) {
            CenterTab.Pending, CenterTab.Upcoming -> {
                val rows = if (tab == CenterTab.Pending) pending else upcoming
                if (rows.isEmpty()) SupportingText(if (tab == CenterTab.Pending) stringResource(R.string.ui_no_pending_confirmations) else stringResource(R.string.ui_no_upcoming_reminders))
                rows.take(60).forEach { item ->
                    Panel(compact = true) {
                        SectionHeader(item.title)
                        SupportingText(if (item.combined) stringResource(item.confirmationLabel)
                            else item.question?.let { stringResource(it.label) } ?: item.body.lineSequence().first())
                        val metrics = listOfNotNull(
                            item.at?.let { stringResource(R.string.ui_next_reminder) to displayReminderTime(it) },
                            item.cadence.attempts.takeIf { it > 0 }?.let {
                                stringResource(R.string.ui_delivery_attempts) to it.toString()
                            },
                            item.cadence.last?.let { stringResource(R.string.ui_last_reminder_attempt) to displayReminderTime(it) },
                            if (item.cadence.snooze != null) stringResource(R.string.cal_status) to stringResource(R.string.ui_snoozed) else null,
                        )
                        if (metrics.isNotEmpty()) MetricStrip(*metrics.toTypedArray())
                        item.lecture?.let {
                            CompactAction(stringResource(R.string.qa_open_confirmation), R.drawable.ic_check,
                                { selected = it.id }, Modifier.fillMaxWidth())
                        }
                    }
                }
            }
            CenterTab.History -> {
                if (history.isEmpty()) SupportingText(stringResource(R.string.qa_delivery_attempts_and_completed_confirmations_will))
                history.forEach { item ->
                    Panel(compact = true) {
                        SectionHeader(item.title)
                        DetailRow(stringResource(R.string.cal_status), stringResource(when (item.status) {
                            "Pending" -> R.string.ui_pending
                            "Scheduled" -> R.string.cal_scheduled
                            "Completed" -> R.string.ui_completed
                            "Partial" -> R.string.reminder_partial
                            "Cancelled" -> R.string.cal_cancelled
                            "Superseded" -> R.string.reminder_superseded
                            stringResource(R.string.ui_snoozed) -> R.string.ui_snoozed
                            else -> R.string.reminder_obsolete
                        }))
                        DetailRow(stringResource(R.string.ui_attempts), item.attempts.toString())
                        item.lastAttempt?.let { DetailRow(stringResource(R.string.ui_last_attempt), displayReminderTime(it)) }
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
    fun sign(key: String, revision: String?, status: SignatureStatus) {
        busy = true
        scope.launch {
            try { failed = !ui.engine.respondSignature(key, status, revision) }
            catch (error: Exception) {
                if (error is CancellationException) throw error
                failed = true
            } finally { busy = false }
        }
    }
    ScreenContent(compact = true) {
        Panel(compact = true) {
            SectionHeader(item.title)
            SupportingText(item.body)
            val prompt = if (item.combined) when (question) {
                Question.PastAvailability -> R.string.signature_lecture_held
                Question.Cancellation -> R.string.lecture_cancel_question
                Question.Actual -> R.string.lecture_did_attend
                Question.ActualAbsence -> R.string.lecture_absence_after_question
                else -> null
            } else null
            (prompt ?: question?.label)?.let {
                Text(stringResource(it), style=MaterialTheme.typography.titleMedium)
            }
            if (yesNo) {
                val actual = question == Question.Actual
                ActionRow {
                    PrimaryButton(stringResource(if (actual) R.string.stat_attended else R.string.qa_yes),
                        { send(Reply.Yes) }, icon = R.drawable.ic_check, enabled = !busy)
                    SecondaryButton(stringResource(if (actual) R.string.stat_absent else R.string.qa_no),
                        { send(Reply.No) }, icon = R.drawable.ic_close, enabled = !busy)
                }
            } else if (question != null) {
                val reasons = Reason.entries.filter { it.cancellation == (question == Question.Cancellation) }
                SelectionPills<Reason?>(reasons, reason, { reason=it }) { it?.let { stringResource(it.labelRes) }.orEmpty() }
                OutlinedTextField(note, {note=it.take(1000)}, Modifier.fillMaxWidth(), label={Text(stringResource(R.string.qa_optional_note))})
                PrimaryButton(stringResource(R.string.qa_confirm_reason), {send(Reply.Reason)}, enabled=!busy && reason!=null)
                if (reason == Reason.Postponed) SecondaryButton(stringResource(R.string.qa_confirm_and_open_timetable_details),
                    { send(Reply.Reason, editSchedule = true) }, enabled = !busy)
            }
            if (item.signaturePending) {
                SectionDivider()
                SectionHeader(stringResource(R.string.signature_question))
                SignatureChoices(enabled = !busy) { status ->
                    sign(item.key, item.actionRevision, status)
                }
            }
            if (question != Question.Cancellation || !item.combined) SecondaryButton(stringResource(R.string.qa_remind_later),
                {showSnooze=!showSnooze}, icon = R.drawable.ic_clock, enabled=!busy)
            if(showSnooze && (question != Question.Cancellation || !item.combined)) {
                PrimaryButton(stringResource(R.string.qa_use_default_snooze), {send(Reply.Snooze)}, enabled=!busy)
                IntervalSetting(stringResource(R.string.ui_snooze_for), 0, listOf(5,15,30,60)) { if(!busy) send(Reply.Snooze,it) }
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
