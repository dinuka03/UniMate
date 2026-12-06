package com.unimate.app.feature.productivity

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.widget.RemoteViews
import com.unimate.app.MainActivity
import com.unimate.app.R
import com.unimate.app.UniMateApplication
import com.unimate.app.data.local.userPreferences
import com.unimate.app.feature.security.hideWidgetDetails
import com.unimate.app.feature.settings.appLanguage
import com.unimate.app.feature.settings.localized
import com.unimate.app.domain.ThemeMode
import com.unimate.app.domain.analytics.forecast
import com.unimate.app.domain.analytics.risk
import com.unimate.app.domain.analytics.summarize
import com.unimate.app.feature.reminder.OpenReport
import com.unimate.app.feature.reminder.OpenToday
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

enum class StudentWidget(val title: String, val receiver: Class<out AppWidgetProvider>, val action: String) {
    Next("Next Lecture", NextLectureWidget::class.java, OpenToday),
    Today("Today’s Timetable", TodayTimetableWidget::class.java, OpenToday),
    Attendance("Attendance Overview", AttendanceOverviewWidget::class.java, OpenReport),
}

data class WidgetText(val headline: String, val body: String = "")

fun widgetText(kind: StudentWidget, snapshot: StudentSnapshot, now: Long, maxLectures: Int): WidgetText {
    val term = snapshot.active ?: return WidgetText("No active semester", "Open UniMate to select or import a timetable.")
    val date = snapshot.localTime(now).toLocalDate()
    val rows = snapshot.rows(now)
    val counts = summarize(rows, now)
    return when (kind) {
        StudentWidget.Next -> {
            val next = snapshot.next(now) ?: return WidgetText("No upcoming lecture", term.name)
            val minutes = ((next.startsAt(snapshot.zone) - now + 59_999) / 60_000).coerceAtLeast(0)
            val remaining = when {
                minutes == 0L -> "Starts now"
                minutes < 60 -> "In $minutes min"
                minutes < 1440 -> "In ${minutes / 60} h ${minutes % 60} min"
                else -> "In ${minutes / 1440} d ${minutes % 1440 / 60} h"
            }
            WidgetText(listOf(next.rule.code, next.rule.title).filter(String::isNotBlank).distinct().joinToString(" · "),
                listOf("${next.day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))} · ${next.start}–${next.end}",
                    listOf(next.mode.name.takeUnless { it == "Unknown" }.orEmpty(), next.rule.room)
                        .filter(String::isNotBlank).joinToString(" · "), remaining).filter(String::isNotBlank).joinToString("\n"))
        }
        StudentWidget.Today -> {
            val today = snapshot.applicable(now).filter { it.day == date }
            val lectures = today.take(maxLectures).map { row ->
                "${row.start}–${row.end} · ${row.rule.title.ifBlank { row.rule.code }} · ${row.rule.kind.name} · ${row.mode.name}"
            }
            val hidden = (today.size - maxLectures).takeIf { it > 0 }?.let { "+$it more in Timetable" }
            val pending = summarize(rows.filter { it.day == date }, now).counts.pending
            WidgetText(date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)),
                (lectures.ifEmpty { listOf("No lectures today") } + listOfNotNull(hidden, "$pending pending confirmations")).joinToString("\n"))
        }
        StudentWidget.Attendance -> {
            val target = snapshot.settings.target(term.id)
            val forecast = forecast(counts.counts.attended, counts.counts.absent, counts.remaining, target)
            val format = NumberFormat.getPercentInstance().apply { maximumFractionDigits = 2 }
            val percentage = forecast.current?.let { format.format(it / 100) } ?: "Unavailable"
            val label = risk(forecast, snapshot.settings.warningMargin).name.replace(Regex("([a-z])([A-Z])"), "$1 $2")
            WidgetText("${term.name} · $percentage",
                "${counts.counts.attended} attended · ${counts.counts.absent} absent\n" +
                    "Target ${format.format(target / 10000.0)} · $label\n${counts.counts.pending} pending confirmations")
        }
    }
}

private val widgetPresence = MutableStateFlow(0)

private const val Refresh = "com.unimate.app.REFRESH_WIDGET"

abstract class StudentWidgetProvider(private val kind: StudentWidget) : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        widgetPresence.value++
        refresh(context, ids)
    }

    override fun onDisabled(context: Context) {
        widgetPresence.value++
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        refresh(context, intArrayOf(id))
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            Refresh -> {
                val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                if (id in widgetIds(context, kind)) refresh(context, intArrayOf(id))
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> refresh(context, widgetIds(context, kind))
        }
    }

    private fun refresh(context: Context, ids: IntArray) {
        if (ids.isEmpty()) return
        val app = context.applicationContext as UniMateApplication
        val result = goAsync() ?: return
        app.reminderScope.launch {
            try {
                withTimeoutOrNull(8_000) {
                    app.awaitRecovery()
                    val snapshot = app.studentSnapshots().first()
                    val theme = app.settingsRepository.settings.first().themeMode
                    val prefs = app.userPreferences.data.first()
                    updateWidgets(app.localized(prefs[appLanguage]), kind, ids, snapshot, theme, prefs[hideWidgetDetails] == true)
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                android.util.Log.w("UniMateWidgets", "Could not refresh widgets", error)
            } finally {
                result.finish()
            }
        }
    }
}

class NextLectureWidget : StudentWidgetProvider(StudentWidget.Next)
class TodayTimetableWidget : StudentWidgetProvider(StudentWidget.Today)
class AttendanceOverviewWidget : StudentWidgetProvider(StudentWidget.Attendance)

private fun widgetIds(context: Context, kind: StudentWidget) =
    AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, kind.receiver))

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
suspend fun UniMateApplication.observeStudentWidgets() {
    widgetPresence.flatMapLatest {
        if (StudentWidget.entries.none { widgetIds(this, it).isNotEmpty() }) emptyFlow()
        else combine(studentSnapshots(), settingsRepository.settings, userPreferences.data) { snapshot, preferences, privacy ->
            Triple(snapshot, preferences.themeMode, privacy)
        }.debounce(350)
    }.collect { (snapshot, theme, privacy) ->
        StudentWidget.entries.forEach { kind ->
            updateWidgets(localized(privacy[appLanguage]), kind, widgetIds(this, kind), snapshot, theme, privacy[hideWidgetDetails] == true)
        }
    }
}

internal fun lectureCapacity(height: Int): Int = ((height - 100) / 37).coerceIn(1, 8)

private fun updateWidgets(context: Context, kind: StudentWidget, ids: IntArray, snapshot: StudentSnapshot, theme: ThemeMode, hidden: Boolean) {
    val manager = AppWidgetManager.getInstance(context)
    val now = System.currentTimeMillis()
    val dark = when (theme) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    }
    for (id in ids) {
        val options = manager.getAppWidgetOptions(id)
        val text = if (hidden) WidgetText(context.getString(R.string.private_widget), context.getString(R.string.open_unimate))
            else widgetText(kind, snapshot, now, lectureCapacity(options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 180)))
        val view = RemoteViews(context.packageName, R.layout.student_widget)
        view.setInt(R.id.widget_root, "setBackgroundResource", if (dark) R.drawable.widget_dark else R.drawable.widget_light)
        val label = when (kind) {
            StudentWidget.Next -> R.string.widget_next
            StudentWidget.Today -> R.string.widget_today
            StudentWidget.Attendance -> R.string.widget_attendance
        }
        view.setTextViewText(R.id.widget_title, "UniMate · ${context.getString(label)}")
        view.setTextViewText(R.id.widget_headline, text.headline)
        view.setTextViewText(R.id.widget_body, text.body)
        view.setTextColor(R.id.widget_title, if (dark) 0xFF8DE3AD.toInt() else 0xFF087C45.toInt())
        view.setTextColor(R.id.widget_headline, if (dark) Color.WHITE else 0xFF14281E.toInt())
        view.setTextColor(R.id.widget_body, if (dark) 0xFFE0E9E2.toInt() else 0xFF263C31.toInt())
        val open = Intent(context, MainActivity::class.java).setAction(kind.action)
            .putExtra("widgetLecture", if (kind == StudentWidget.Next) snapshot.next(now)?.row?.occurrenceId else null)
            .setData(Uri.parse("unimate://widget/${kind.name}/$id"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val refresh = Intent(context, kind.receiver).setAction(Refresh)
            .setData(Uri.parse("unimate://widget/refresh/${kind.name}/$id"))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        view.setOnClickPendingIntent(R.id.widget_content, PendingIntent.getActivity(context, id, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        view.setOnClickPendingIntent(R.id.widget_refresh, PendingIntent.getBroadcast(context, id, refresh, PendingIntent.FLAG_IMMUTABLE))
        manager.updateAppWidget(id, view)
    }
}
