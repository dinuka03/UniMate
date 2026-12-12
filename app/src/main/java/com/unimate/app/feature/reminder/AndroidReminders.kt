package com.unimate.app.feature.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.unimate.app.MainActivity
import com.unimate.app.R
import com.unimate.app.UniMateApplication
import com.unimate.app.feature.settings.localized
import com.unimate.app.domain.reminder.Candidate
import com.unimate.app.domain.reminder.Question
import com.unimate.app.domain.reminder.ReminderKind
import com.unimate.app.domain.reminder.Reply
import com.unimate.app.domain.reminder.alarmTimes
import kotlinx.coroutines.launch

internal const val OpenReminders = "com.unimate.app.OPEN_REMINDERS"
internal const val OpenToday = "com.unimate.app.OPEN_TODAY"
internal const val OpenReport = "com.unimate.app.OPEN_REPORT"
internal const val ReportModule = "report_module"
internal const val ReportSemester = "report_semester"
internal const val ReminderKey = "reminder_key"
private const val AlarmAction = "com.unimate.app.REMINDER_WAKE"
private const val ReplyAction = "com.unimate.app.REMINDER_REPLY"
private const val Group = "academic-reminders"
private const val GroupId = 2

class AndroidReminders internal constructor(private val context: Context) : ReminderPlatform {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private var scheduled: Pair<Long, Boolean>? = null

    override fun allowed(): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context,
            Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun exactAvailable(): Boolean = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    override fun schedule(at: Long?) {
        val exact = exactAvailable()
        if (at != null && scheduled == (at to exact)) return
        val precise = alarm("exact")
        val fallback = alarm("inexact")
        alarms.cancel(precise)
        alarms.cancel(fallback)
        scheduled = at?.let { it to exact }
        if (at == null) return
        // The separate inexact alarm survives exact access revocation. An on-time exact
        // delivery reconciles and replaces both identities before the backup can fire.
        val times = alarmTimes(at, exact)
        times.backup?.let { alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, it, fallback) }
        if (times.exact != null) try {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, times.exact, precise)
        } catch (_: SecurityException) {
            scheduled = at to false
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fallback)
        }
    }

    fun invalidate() { scheduled = null }

    fun clearAfterRestore() {
        schedule(null)
        notifications.cancelAll()
    }

    private fun alarm(identity: String): PendingIntent = PendingIntent.getBroadcast(context, 0,
        Intent(context, ReminderReceiver::class.java).setAction(AlarmAction).setData(uri(identity)),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun open(candidate: Candidate?): PendingIntent {
        val action = when {
            candidate?.reportSubject != null -> OpenReport
            candidate != null && candidate.kind in summaryKinds -> OpenToday
            else -> OpenReminders
        }
        val intent = Intent(context, MainActivity::class.java).setAction(action)
            .setData(uri("open", candidate?.key.orEmpty()))
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (candidate?.lecture != null) intent.putExtra(ReminderKey, candidate.lecture.id)
        candidate?.reportSubject?.let {
            intent.putExtra(ReportModule, it.module)
            intent.putExtra(ReportSemester, it.semester)
        }
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun reply(candidate: Candidate, reply: Reply, stamp: Long): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).setAction(ReplyAction)
            .setData(uri("response", candidate.key, reply.name, stamp.toString(), candidate.actionRevision.orEmpty()))
            .putExtra(ReminderKey, candidate.key)
            .putExtra("reply", reply.name)
            .putExtra("stamp", stamp)
            .putExtra("revision", candidate.actionRevision)
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    override fun post(candidate: Candidate, attempt: Long, repeating: Boolean, silent: Boolean): Boolean {
        if (!allowed()) return false
        val channel = when {
            repeating || candidate.kind == ReminderKind.Pending -> "pending"
            candidate.kind in summaryKinds -> "summaries"
            candidate.kind == ReminderKind.Risk -> "attendance-risk"
            candidate.kind == ReminderKind.Event -> "events"
            candidate.kind == ReminderKind.Attendance -> "attendance"
            else -> "lectures"
        }
        val app = context.applicationContext as? UniMateApplication
        val locked = app?.appLock?.enabled == true
        val privateText = locked || app?.privateNotificationText == true
        val language = context.localized(app?.languageOverride)
        makeChannels(language)
        val generic = language.getString(R.string.private_reminder)
        val questionTitle = if (candidate.combined) candidate.confirmationLabel else when (candidate.question) {
            Question.Availability, Question.PastAvailability -> R.string.lecture_happening
            Question.Intention -> R.string.lecture_will_attend
            Question.Actual -> R.string.lecture_did_attend
            Question.Cancellation -> R.string.lecture_cancel_question
            Question.IntendedAbsence -> R.string.lecture_absence_question
            Question.ActualAbsence -> R.string.lecture_absence_after_question
            null -> null
        }
        val grouped = candidate.lecture != null
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (privateText) generic else questionTitle?.let(language::getString) ?: candidate.title)
            .setContentText(if (privateText) language.getString(R.string.open_unimate) else if (candidate.question == null) candidate.body.lineSequence().first() else candidate.title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(if (privateText) generic else "${candidate.title}\n${candidate.body}"))
            .setContentIntent(open(candidate)).setAutoCancel(true).setSilent(silent)
            .setCategory(NotificationCompat.CATEGORY_REMINDER).setVisibility(if (privateText) NotificationCompat.VISIBILITY_SECRET else NotificationCompat.VISIBILITY_PRIVATE)
        if (grouped) {
            builder.setGroup(Group).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            val labels = if (candidate.combined) null else when (candidate.question) {
                Question.Availability -> R.string.lecture_yes_on to R.string.lecture_no_off
                Question.PastAvailability -> R.string.notification_yes_happened to R.string.notification_no_happened
                Question.Intention -> R.string.lecture_yes_intent to R.string.lecture_no_intent
                Question.Actual -> R.string.lecture_yes_attended to R.string.lecture_no_attended
                else -> null
            }
            if (privateText || labels == null) builder.addAction(0, language.getString(R.string.notification_open_confirmation), open(candidate))
            else {
                builder.addAction(0, language.getString(labels.first), reply(candidate, Reply.Yes, attempt))
                builder.addAction(0, language.getString(labels.second), reply(candidate, Reply.No, attempt))
            }
            if (!privateText) builder.addAction(0, language.getString(R.string.lecture_remind_later), reply(candidate, Reply.Snooze, attempt))
        } else if (candidate.reportSubject != null) {
            builder.addAction(0, language.getString(R.string.notification_open_report), open(candidate))
        } else if (candidate.kind in summaryKinds) {
            builder.addAction(0, language.getString(R.string.notification_open_today), open(candidate))
        }
        return try {
            notifications.notify(candidate.key, 1, builder.build())
            if (grouped) {
                val summary = NotificationCompat.Builder(context, "pending").setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(language.getString(R.string.lecture_workflow)).setContentIntent(open(null))
                    .setGroup(Group).setGroupSummary(true).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
                    .setSilent(true).build()
                notifications.notify(GroupId, summary)
            }
            true
        } catch (_: SecurityException) { false }
    }

    override fun dismiss(key: String) {
        notifications.cancel(key, 1)
        if (notifications.activeNotifications.none { it.id == 1 && it.notification.group == Group })
            notifications.cancel(GroupId)
    }

    fun test(): Boolean {
        val language = context.localized((context.applicationContext as? UniMateApplication)?.languageOverride)
        return post(Candidate("test", ReminderKind.Event, language.getString(R.string.reminder_test_title),
            language.getString(R.string.reminder_test_body), null), 0, false, false)
    }

    fun makeChannels(language: Context = context) {
        notifications.createNotificationChannels(listOf(
            NotificationChannel("summaries", language.getString(R.string.settings_daily_summary), NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel("lectures", language.getString(R.string.lecture_reminder), NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel("attendance", language.getString(R.string.lecture_workflow), NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel("events", language.getString(R.string.cal_tab_events), NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel("pending", language.getString(R.string.stat_pending), NotificationManager.IMPORTANCE_LOW),
            NotificationChannel("attendance-risk", language.getString(R.string.settings_warnings), NotificationManager.IMPORTANCE_LOW),
        ))
    }

    private fun uri(vararg path: String): Uri = Uri.Builder().scheme("unimate-reminder")
        .authority(context.packageName).apply { path.forEach { appendPath(it) } }.build()

    private companion object {
        val summaryKinds = setOf(ReminderKind.Morning, ReminderKind.Daily, ReminderKind.Weekly)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as UniMateApplication
        val pending = goAsync()
        app.reminderScope.launch {
            try {
                app.awaitRecovery()
                when (intent.action) {
                    ReplyAction -> {
                        if (app.appLock.enabled || app.privateNotificationText) return@launch
                        val key = intent.getStringExtra(ReminderKey) ?: return@launch
                        val reply = Reply.entries.firstOrNull { it.name == intent.getStringExtra("reply") }
                        if (reply in setOf(Reply.Yes, Reply.No, Reply.Snooze)) {
                            app.reminderEngine.respond(key, requireNotNull(reply), intent.getLongExtra("stamp", -1),
                                expectedRevision = intent.getStringExtra("revision"))
                        }
                    }
                    AlarmAction, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
                    Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
                    AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                        app.androidReminders.invalidate()
                        app.reminderEngine.refresh(deliver = true)
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.w("UniMateReminders", "Could not reconcile reminders", e)
            } finally {
                pending.finish()
            }
        }
    }
}
