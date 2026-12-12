package com.unimate.app.domain.reminder

import com.unimate.app.domain.calendar.CalendarEvent
import com.unimate.app.domain.calendar.EventCategory
import com.unimate.app.domain.calendar.EventStatus
import com.unimate.app.domain.calendar.occurrences
import com.unimate.app.domain.calendar.due
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private const val MINUTE = 60_000L
private const val DAY = 24 * 60 * MINUTE

data class LectureSlot(
    val id: String,
    val date: LocalDate,
    val starts: Long,
    val ends: Long,
    val title: String,
    val details: String,
    val cancelled: Boolean = false,
    val attendance: String? = null,
) {
    val timing get() = "$starts/$ends"
}

data class Candidate(
    val key: String,
    val kind: ReminderKind,
    val title: String,
    val body: String,
    val at: Long?,
    val lecture: LectureSlot? = null,
    val question: Question? = null,
    val cadence: Cadence = Cadence(),
    val availableAt: Long? = at,
    val reportSubject: com.unimate.app.domain.analytics.SubjectKey? = null,
    val combined: Boolean = false,
    val signaturePending: Boolean = false,
    val actionRevision: String? = null,
)

internal fun postLectureCandidate(
    slot: LectureSlot, answers: Answers, signatureUnanswered: Boolean, versionId: Long, zone: ZoneId,
    now: Long, settings: NoticeSettings, cadenceFor: (String) -> Cadence,
): Candidate? {
    if (now < slot.ends || slot.cancelled || answers.availability == "cancelled") return null
    val question = answers.question(ended = true)
    if (question == null && !signatureUnanswered) return null
    val key = "lecture/${slot.id}/${slot.timing}/combined/$versionId"
    val cadence = cadenceFor(key)
    val at = if (settings.enabled && settings.after && question != Question.Cancellation) {
        nextPrompt(slot.ends, now, null, millis(slot.date.plusDays(1), 0, zone), zone, settings, cadence)
    } else null
    return Candidate(key, ReminderKind.Attendance, slot.title, slot.details, at, slot, question, cadence,
        availableAt = slot.ends, combined = true, signaturePending = signatureUnanswered && answers.availability == "on")
}

fun lectureCandidate(
    slot: LectureSlot,
    answers: Answers,
    zone: ZoneId,
    now: Long,
    settings: NoticeSettings,
    cadenceFor: (String) -> Cadence,
): Candidate? {
    if (slot.cancelled) return null
    val ended = now >= slot.ends
    val question = answers.question(ended) ?: return null
    val key = "lecture/${slot.id}/${slot.timing}/${question.name}"
    val cadence = cadenceFor(key)
    val first = if (ended) slot.ends else slot.starts - settings.beforeMinutes * MINUTE
    val kind = when (question) {
        Question.Availability, Question.PastAvailability -> ReminderKind.Availability
        Question.Intention -> ReminderKind.Intention
        Question.Actual -> ReminderKind.Attendance
        else -> ReminderKind.Pending
    }
    val enabled = if (ended) settings.after else settings.before
    val at = if (settings.enabled && enabled) nextPrompt(first, now, slot.ends.takeUnless { ended },
        millis(slot.date.plusDays(1), 0, zone), zone, settings, cadence) else null
    return Candidate(key, kind, slot.title, slot.details, at, slot, question, cadence, first)
}

fun agendaCandidates(
    now: Long,
    zone: ZoneId,
    settings: NoticeSettings,
    lectures: List<LectureSlot>,
    events: List<CalendarEvent>,
    taskZones: Map<Long, ZoneId> = emptyMap(),
    sent: (String) -> Boolean,
): List<Candidate> = agendaCandidates(now, zone, settings, lectures, events, taskZones, AgendaText(), sent)

internal class AgendaText(
    val morning: String = "Morning timetable",
    val daily: String = "Daily activity summary",
    val weekly: String = "Weekly activity summary",
    val lectureCount: (Int) -> String = { "$it scheduled lectures" },
    val eventCount: (Int) -> String = { "$it academic events" },
    val confirmed: (Int, Int) -> String = { attended, absent -> "Confirmed: $attended attended · $absent absent" },
    val due: (String) -> String = { "Academic task due $it" },
    val category: (EventCategory) -> String = { it.name.replace('_', ' ').lowercase() },
    val date: (LocalDate) -> String = LocalDate::toString,
    val time: (java.time.LocalTime) -> String = java.time.LocalTime::toString,
)

internal fun agendaCandidates(
    now: Long,
    zone: ZoneId,
    settings: NoticeSettings,
    lectures: List<LectureSlot>,
    events: List<CalendarEvent>,
    taskZones: Map<Long, ZoneId>,
    text: AgendaText,
    sent: (String) -> Boolean,
): List<Candidate> = buildList {
    if (!settings.enabled) return@buildList
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val visibleEvents = events.filter { it.details.status == EventStatus.SCHEDULED }
    fun addOnce(key: String, kind: ReminderKind, title: String, body: String, at: Long, expires: Long, eventZone: ZoneId = zone) {
        if (sent(key) || now >= expires) return
        val due = deferQuiet(maxOf(at, now), eventZone, settings)
        if (due < expires) add(Candidate(key, kind, title, body, due))
    }
    for (day in listOf(today, today.plusDays(1))) {
        val rows = lectures.filter { it.date == day && !it.cancelled }
        val holidays = visibleEvents.filter {
            it.details.category.isHolidayOrSpecialDay && it.occurrences(day, day).any()
        }
        val academic = visibleEvents.filter { it.details.category in academicCategories }
            .flatMap { it.occurrences(day, day.plusDays(2)).toList() }
        val roster = rows.take(20).joinToString("\n") { "${it.title} · ${it.details}" }
        val summary = listOf(text.date(day), text.lectureCount(rows.size), roster,
            holidays.joinToString("\n") { it.details.title },
            academic.take(6).joinToString("\n") { "${text.date(it.date)} · ${it.event.details.title}" })
            .filter(String::isNotBlank).joinToString("\n")
        val morningAt = millis(day, settings.morningMinute, zone)
        if (settings.morning && settings.weekdays and (1 shl (day.dayOfWeek.value - 1)) != 0 &&
            (rows.isNotEmpty() || settings.emptyMorning || settings.holidayMorning && holidays.isNotEmpty())) {
            addOnce("morning/$day", ReminderKind.Morning, text.morning, summary, morningAt,
                minOf(millis(day.plusDays(1), 0, zone), morningAt + 3 * 60 * MINUTE))
        }
        val dayEnd = millis(day.plusDays(1), 0, zone)
        if (settings.daily && (rows.isNotEmpty() || academic.any { it.date == day })) {
            addOnce("daily/$day", ReminderKind.Daily, text.daily,
                summary + "\n" + text.confirmed(rows.count { it.attendance == "yes" }, rows.count { it.attendance == "no" }),
                millis(day, settings.dailyMinute, zone), dayEnd)
        }
        if (settings.weekly && day.dayOfWeek.value == 7) {
            val from = day.minusDays(6)
            val week = lectures.filter { !it.cancelled && it.date in from..day }
            val count = week.size
            val entries = visibleEvents.filter { it.details.category in academicCategories }
                .sumOf { it.occurrences(from, day).count() }
            addOnce("weekly/$day", ReminderKind.Weekly, text.weekly,
                "${text.date(from)} – ${text.date(day)}\n${text.lectureCount(count)} · ${text.eventCount(entries)}\n" +
                    text.confirmed(week.count { it.attendance == "yes" }, week.count { it.attendance == "no" }),
                millis(day, settings.weeklyMinute, zone), dayEnd)
        }
    }
    if (!settings.events) return@buildList
    for (event in visibleEvents) {
        val d = event.details
        val task = event.task
        if (task != null) {
            if (!task.open) continue
            val eventZone = taskZones[d.semesterId] ?: zone
            val due = event.due.atZone(eventZone).toInstant().toEpochMilli()
            for (minutes in task.reminderOffsets.distinct()) {
                val trigger = due - minutes * MINUTE
                if (trigger < event.createdAt || trigger > now + 2 * DAY) continue
                addOnce("event/${event.id}/${event.due.toLocalDate()}/$trigger", ReminderKind.Event,
                    d.title, text.due("${text.date(event.due.toLocalDate())} ${text.time(event.due.toLocalTime())}"),
                    trigger, if (minutes == 0) due + 60 * MINUTE else due, eventZone)
            }
            continue
        }
        val offset = d.reminderMinutes?.times(MINUTE) ?: continue
        val start = Instant.ofEpochMilli(now + offset - DAY).atZone(zone).toLocalDate()
        val end = Instant.ofEpochMilli(now + offset + 2 * DAY).atZone(zone).toLocalDate()
        for (entry in event.occurrences(start, end).filter { it.date >= start }) {
            val begins = entry.date.atTime(d.startTime ?: localTime(540)).atZone(zone).toInstant().toEpochMilli()
            val trigger = begins - offset
            if (trigger > now + 2 * DAY) continue
            addOnce("event/${event.id}/${entry.date}/$trigger", ReminderKind.Event, d.title,
                "${text.category(d.category)} · ${text.date(entry.date)}${d.startTime?.let { " ${text.time(it)}" }.orEmpty()}",
                trigger, maxOf(trigger + 2 * 60 * MINUTE, if (offset == 0L) begins + 60 * MINUTE else begins))
        }
    }
}

private val academicCategories = setOf(EventCategory.EXAMINATION, EventCategory.QUIZ, EventCategory.ASSIGNMENT,
    EventCategory.PROJECT_DEADLINE, EventCategory.UNIVERSITY_HOLIDAY, EventCategory.SEMESTER_START, EventCategory.SEMESTER_END)
