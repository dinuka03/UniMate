package com.unimate.app.domain.calendar

import java.io.Serializable
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit

enum class EventCategory {
    PUBLIC_HOLIDAY, POYA_DAY, UNIVERSITY_HOLIDAY, SPECIAL_DAY, LECTURE, ONLINE_LECTURE,
    LAB, TUTORIAL, EXAMINATION, QUIZ, ASSIGNMENT, PROJECT_DEADLINE, SEMESTER_START,
    SEMESTER_END, PERSONAL_EVENT, OTHER, PRACTICAL_SUBMISSION, PRESENTATION;

    val isHolidayOrSpecialDay: Boolean
        get() = this in holidayCategories

    companion object {
        val holidayCategories = setOf(PUBLIC_HOLIDAY, POYA_DAY, UNIVERSITY_HOLIDAY, SPECIAL_DAY)
    }
}

enum class RepeatFrequency { NONE, DAILY, WEEKLY, MONTHLY, YEARLY }
enum class LectureImpact { UNSPECIFIED, NO_LECTURES, EXCEPTION }
enum class EventStatus { SCHEDULED, CANCELLED }

val calendarYears = 1900..2100

data class EventDetails(
    val title: String,
    val startDate: LocalDate,
    val endDate: LocalDate = startDate,
    val category: EventCategory = EventCategory.PERSONAL_EVENT,
    val description: String = "",
    val allDay: Boolean = true,
    val startTime: LocalTime? = null,
    val endTime: LocalTime? = null,
    val frequency: RepeatFrequency = RepeatFrequency.NONE,
    val repeatUntil: LocalDate? = null,
    val status: EventStatus = EventStatus.SCHEDULED,
    val lectureImpact: LectureImpact = LectureImpact.UNSPECIFIED,
    val lectureException: String = "",
    val reminderMinutes: Int? = null,
    val semesterId: Long? = null,
) : Serializable {
    val durationDays: Long get() = ChronoUnit.DAYS.between(startDate, endDate)

    val occupiedDaysAfterStart: Long
        get() = if (!allDay && endTime == LocalTime.MIDNIGHT && durationDays > 0) durationDays - 1 else durationDays

    val lastPossibleDay: LocalDate get() = (repeatUntil ?: startDate).plusDays(occupiedDaysAfterStart)

    fun validationError(): EventError? {
        if (title.isBlank()) return EventError.TITLE
        if (startDate.year !in calendarYears || endDate.year !in calendarYears || endDate < startDate) {
            return EventError.DATES
        }
        if (!allDay && (startTime == null || endTime == null || (startDate == endDate && endTime <= startTime))) {
            return EventError.TIMES
        }
        if (frequency != RepeatFrequency.NONE && (category != EventCategory.PERSONAL_EVENT ||
                repeatUntil == null || repeatUntil.year !in calendarYears ||
                repeatUntil < startDate || lastPossibleDay.year !in calendarYears)
        ) {
            return EventError.REPEAT
        }
        if (lectureImpact != LectureImpact.UNSPECIFIED && !category.isHolidayOrSpecialDay ||
            lectureImpact == LectureImpact.EXCEPTION && lectureException.isBlank()
        ) {
            return EventError.EXCEPTION
        }
        if (reminderMinutes != null && reminderMinutes < 0) return EventError.REMINDER
        return null
    }

    fun normalized(): EventDetails = copy(
        title = title.trim(),
        description = description.trim(),
        startTime = startTime?.takeUnless { allDay }?.withSecond(0)?.withNano(0),
        endTime = endTime?.takeUnless { allDay }?.withSecond(0)?.withNano(0),
        repeatUntil = repeatUntil.takeUnless { frequency == RepeatFrequency.NONE },
        lectureException = if (lectureImpact == LectureImpact.EXCEPTION) lectureException.trim() else "",
    )
}

enum class EventError { TITLE, DATES, TIMES, REPEAT, EXCEPTION, REMINDER }

data class CalendarEvent(
    val id: String,
    val details: EventDetails,
    val catalogKey: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val task: AcademicTask? = null,
)

data class EventOccurrence(val event: CalendarEvent, val date: LocalDate) {
    val endDate: LocalDate get() = if (event.task != null) date else date.plusDays(event.details.durationDays)
    val lastOccupiedDate: LocalDate get() = if (event.task != null) date else date.plusDays(event.details.occupiedDaysAfterStart)
}

fun CalendarEvent.occurrences(from: LocalDate, through: LocalDate): Sequence<EventOccurrence> = sequence {
    if (task != null) {
        if (details.endDate in from..through) yield(EventOccurrence(this@occurrences, details.endDate))
        return@sequence
    }
    val start = details.startDate
    val firstRelevant = maxOf(start, from.minusDays(details.occupiedDaysAfterStart))
    val lastStart = minOf(through, details.repeatUntil ?: start)
    if (firstRelevant > lastStart) return@sequence
    val frequency = details.frequency
    if (frequency == RepeatFrequency.NONE) {
        yield(EventOccurrence(this@occurrences, start))
        return@sequence
    }
    var offset = when (frequency) {
        RepeatFrequency.DAILY -> ChronoUnit.DAYS.between(start, firstRelevant)
        RepeatFrequency.WEEKLY -> ChronoUnit.WEEKS.between(start, firstRelevant)
        RepeatFrequency.MONTHLY -> ChronoUnit.MONTHS.between(YearMonth.from(start), YearMonth.from(firstRelevant))
        RepeatFrequency.YEARLY -> (firstRelevant.year - start.year).toLong()
        RepeatFrequency.NONE -> 0L
    }
    while (true) {
        val date = when (frequency) {
            RepeatFrequency.DAILY -> start.plusDays(offset)
            RepeatFrequency.WEEKLY -> start.plusWeeks(offset)
            RepeatFrequency.MONTHLY -> start.plusMonths(offset)
            RepeatFrequency.YEARLY -> start.plusYears(offset)
            RepeatFrequency.NONE -> start
        }
        if (date > lastStart) break
        if (date >= firstRelevant) yield(EventOccurrence(this@occurrences, date))
        offset++
    }
}
