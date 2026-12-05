package com.unimate.app.domain.reminder

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

enum class RepeatLimit { Three, Five, EndOfDay, UntilConfirmed }
enum class Question(val prompt: String) {
    Availability("Is this lecture happening today?"),
    PastAvailability("Did this lecture take place?"),
    Cancellation("Why was the lecture cancelled?"),
    Intention("Will you attend this lecture?"),
    IntendedAbsence("Why do you intend to miss it?"),
    Actual("Did you attend this lecture?"),
    ActualAbsence("Why did you miss this lecture?");
}
enum class Reply { Yes, No, Reason, Snooze, ChangeIntention }
enum class Reason(val label: String, val cancellation: Boolean) {
    PublicHoliday("Public Holiday", true), Poya("Poya Day", true), UniversityHoliday("University Holiday", true),
    LecturerCancelled("Lecturer Cancelled", true), LecturerUnavailable("Lecturer Unavailable", true),
    Postponed("Postponed or Rescheduled", true), UniversityClosed("University Closed", true),
    ActivitiesSuspended("Academic Activities Suspended", true), OtherCancellation("Other", true),
    Sick("Sick", false), Personal("Personal Reason", false), Transport("Transport Problem", false),
    Overslept("Overslept", false), Family("Family Reason", false), Internet("Internet Problem", false), OtherAbsence("Other", false),
}
enum class ReminderKind { Morning, Daily, Weekly, Event, Availability, Intention, Attendance, Pending, Risk }

data class NoticeSettings(
    val enabled: Boolean = true,
    val morning: Boolean = true,
    val morningMinute: Int = 450,
    val weekdays: Int = 127,
    val emptyMorning: Boolean = false,
    val holidayMorning: Boolean = true,
    val before: Boolean = true,
    val beforeMinutes: Int = 15,
    val after: Boolean = true,
    val repeat: Boolean = true,
    val repeatMinutes: Int = 30,
    val limit: RepeatLimit = RepeatLimit.UntilConfirmed,
    val snoozeMinutes: Int = 15,
    val quiet: Boolean = true,
    val quietStart: Int = 1320,
    val quietEnd: Int = 360,
    val daily: Boolean = false,
    val dailyMinute: Int = 1200,
    val weekly: Boolean = false,
    val weeklyMinute: Int = 1080,
    val events: Boolean = true,
)

data class Answers(
    val availability: String = "",
    val intention: String = "",
    val actual: String = "",
    val cancellationReason: String = "",
    val cancellationNote: String = "",
    val intentionReason: String = "",
    val intentionNote: String = "",
    val actualReason: String = "",
    val actualNote: String = "",
)

fun Answers.question(ended: Boolean): Question? = when {
    availability == "cancelled" -> null
    availability == "reason" -> Question.Cancellation
    availability != "on" -> if (ended) Question.PastAvailability else Question.Availability
    ended && actual == "reason" -> Question.ActualAbsence
    ended && actual.isEmpty() -> Question.Actual
    ended -> null
    intention == "reason" -> Question.IntendedAbsence
    intention.isEmpty() -> Question.Intention
    else -> null
}

fun Answers.answer(question: Question, reply: Reply, reason: Reason? = null, note: String = ""): Answers? {
    if (reply == Reply.Reason) {
        val value = reason ?: return null
        if ((question == Question.Cancellation) != value.cancellation) return null
        return when (question) {
            Question.Cancellation -> copy(availability = "cancelled", cancellationReason = value.name, cancellationNote = note)
            Question.IntendedAbsence -> copy(intention = "no", intentionReason = value.name, intentionNote = note)
            Question.ActualAbsence -> copy(actual = "no", actualReason = value.name, actualNote = note)
            else -> null
        }
    }
    if (reply != Reply.Yes && reply != Reply.No) return null
    val yes = reply == Reply.Yes
    return when (question) {
        Question.Availability, Question.PastAvailability -> copy(availability = if (yes) "on" else "reason")
        Question.Intention -> copy(intention = if (yes) "yes" else "reason", intentionReason = "", intentionNote = "")
        Question.Actual -> copy(actual = if (yes) "yes" else "reason")
        else -> null
    }
}

data class Cadence(val attempts: Int = 0, val last: Long? = null, val snooze: Long? = null)

data class AlarmTimes(val exact: Long?, val backup: Long?)
fun alarmTimes(at: Long?, exactAvailable: Boolean): AlarmTimes = when {
    at == null -> AlarmTimes(null, null)
    exactAvailable -> AlarmTimes(at, at + 60_000)
    else -> AlarmTimes(null, at)
}

fun localTime(minute: Int): LocalTime = LocalTime.ofSecondOfDay(minute.toLong() * 60)
fun millis(day: LocalDate, minute: Int, zone: ZoneId): Long =
    day.atTime(localTime(minute)).atZone(zone).toInstant().toEpochMilli()

fun deferQuiet(at: Long, zone: ZoneId, settings: NoticeSettings): Long {
    if (!settings.quiet || settings.quietStart == settings.quietEnd) return at
    val local = Instant.ofEpochMilli(at).atZone(zone)
    val minute = local.hour * 60 + local.minute
    val crossesMidnight = settings.quietStart > settings.quietEnd
    val quiet = if (crossesMidnight) minute >= settings.quietStart || minute < settings.quietEnd
        else minute in settings.quietStart until settings.quietEnd
    if (!quiet) return at
    val tomorrow = crossesMidnight && minute >= settings.quietStart
    return millis(local.toLocalDate().plusDays(if (tomorrow) 1 else 0), settings.quietEnd, zone)
}

fun nextPrompt(first: Long, now: Long, deadline: Long?, dayEnd: Long, zone: ZoneId,
    preferences: NoticeSettings, cadence: Cadence): Long? {
    val target = cadence.snooze ?: if (cadence.attempts == 0) first else {
        if (!preferences.repeat) return null
        if (preferences.limit == RepeatLimit.Three && cadence.attempts >= 3) return null
        if (preferences.limit == RepeatLimit.Five && cadence.attempts >= 5) return null
        requireNotNull(cadence.last) + preferences.repeatMinutes * 60_000L
    }
    val at = deferQuiet(maxOf(now, target), zone, preferences)
    if (deadline != null && at >= deadline) return null
    if (preferences.limit == RepeatLimit.EndOfDay && at >= dayEnd) return null
    return at
}
