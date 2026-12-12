package com.unimate.app.feature.reminder

import android.content.Context
import com.unimate.app.R
import com.unimate.app.domain.reminder.AgendaText
import com.unimate.app.domain.reminder.Question
import com.unimate.app.domain.reminder.Reason
import com.unimate.app.feature.calendar.style
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal fun Context.agendaText(): AgendaText {
    val locale = resources.configuration.locales[0]
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
    return AgendaText(
        morning = getString(R.string.qa_morning_timetable),
        daily = getString(R.string.ui_daily_activity_summary),
        weekly = getString(R.string.reminder_weekly_summary),
        lectureCount = { getString(R.string.reminder_scheduled_lectures, it) },
        eventCount = { getString(R.string.reminder_academic_events, it) },
        confirmed = { attended, absent -> getString(R.string.reminder_confirmed_counts, attended, absent) },
        due = { getString(R.string.reminder_task_due, it) },
        category = { getString(it.style.label) },
        date = { it.format(date) },
        time = { it.format(time) },
    )
}

internal val Question.label: Int get() = when (this) {
    Question.Availability -> R.string.lecture_happening
    Question.PastAvailability -> R.string.signature_lecture_held
    Question.Intention -> R.string.lecture_will_attend
    Question.Actual -> R.string.lecture_did_attend
    Question.Cancellation -> R.string.lecture_cancel_question
    Question.IntendedAbsence -> R.string.lecture_absence_question
    Question.ActualAbsence -> R.string.lecture_absence_after_question
}

internal val Reason.labelRes: Int get() = when (this) {
    Reason.PublicHoliday -> R.string.reason_public_holiday
    Reason.Poya -> R.string.reason_poya_day
    Reason.UniversityHoliday -> R.string.reason_uni_holiday
    Reason.LecturerCancelled -> R.string.reason_cancelled_lecturer
    Reason.LecturerUnavailable -> R.string.reason_lecturer_unavailable
    Reason.Postponed -> R.string.reason_rescheduled
    Reason.UniversityClosed -> R.string.reason_uni_closed
    Reason.ActivitiesSuspended -> R.string.reason_suspended
    Reason.Sick -> R.string.reason_sick
    Reason.Personal -> R.string.reason_personal
    Reason.Transport -> R.string.reason_transport
    Reason.Overslept -> R.string.reason_overslept
    Reason.Family -> R.string.reason_family
    Reason.Internet -> R.string.reason_internet
    Reason.OtherCancellation, Reason.OtherAbsence -> R.string.reason_other
}
