package com.unimate.app.feature.calendar

import com.unimate.app.domain.calendar.CalendarEvent
import com.unimate.app.domain.calendar.EventCategory
import com.unimate.app.domain.calendar.EventDetails
import com.unimate.app.domain.calendar.EventError
import com.unimate.app.domain.calendar.LectureImpact
import com.unimate.app.domain.calendar.RepeatFrequency
import com.unimate.app.domain.calendar.occurrences
import com.unimate.app.feature.timetable.monthDays
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarEventTest {
    private val january = LocalDate.of(2028, 1, 31)
    private val details = EventDetails("Study group", january)

    @Test
    fun monthNavigationClampsSelectedDayAndCrossesYear() {
        val december = CalendarSelection(LocalDate.of(2027, 12, 31))
        assertEquals(january, december.moveMonth(1).day)
        assertEquals(LocalDate.of(2028, 2, 29), CalendarSelection(january).moveMonth(1).day)
        assertEquals(december.day, CalendarSelection(january).moveMonth(-1).day)
    }

    @Test
    fun calendarGridStartsMondayAndPadsLeapFebruary() {
        val month = YearMonth.of(2028, 2)
        val days = monthDays(month, DayOfWeek.MONDAY)
        assertNull(days.first())
        assertEquals(month.atDay(1), days[1])
        assertEquals(month.atEndOfMonth(), days.filterNotNull().last())
        assertEquals(0, days.size % 7)
    }

    @Test
    fun validatesTitleDatesAndSameDayTimedRange() {
        assertEquals(EventError.TITLE, details.copy(title = " ").validationError())
        assertEquals(EventError.DATES, details.copy(endDate = january.minusDays(1)).validationError())
        val timed = details.copy(allDay = false, startTime = LocalTime.NOON, endTime = LocalTime.NOON)
        assertEquals(EventError.TIMES, timed.validationError())
        assertNull(timed.copy(endDate = january.plusDays(1)).validationError())
        assertNull(timed.copy(endTime = LocalTime.of(13, 0)).validationError())
    }

    @Test
    fun validatesRecurringBoundariesAndRestrictsRecurrenceToPersonalEvents() {
        val recurring = details.copy(frequency = RepeatFrequency.WEEKLY)
        assertEquals(EventError.REPEAT, recurring.validationError())
        assertEquals(EventError.REPEAT, recurring.copy(repeatUntil = january.minusDays(1)).validationError())
        assertNull(recurring.copy(repeatUntil = january).validationError())
        assertEquals(
            EventError.REPEAT,
            recurring.copy(category = EventCategory.LAB, repeatUntil = january.plusWeeks(1)).validationError(),
        )
    }

    @Test
    fun multiDayAllDayEventsIncludeBothEndpointsAndMidnightDoesNotOccupyNextDay() {
        val last = january.plusDays(2)
        val allDay = event(details.copy(endDate = last))
        val occurrence = allDay.occurrences(last, last).single()
        assertEquals(january, occurrence.date)
        assertEquals(last, occurrence.endDate)
        assertTrue(allDay.occurrences(last.plusDays(1), last.plusDays(1)).none())
        val timed = event(details.copy(allDay = false, startTime = LocalTime.NOON, endTime = LocalTime.MIDNIGHT, endDate = january.plusDays(1)))
        assertTrue(timed.occurrences(january.plusDays(1), january.plusDays(1)).none())
    }

    @Test
    fun monthlyAndYearlyRecurrenceRemainAnchored() {
        val last = LocalDate.of(2028, 4, 30)
        val monthly = event(details.copy(frequency = RepeatFrequency.MONTHLY, repeatUntil = last))
        assertEquals(
            listOf(january, LocalDate.of(2028, 2, 29), LocalDate.of(2028, 3, 31), last),
            monthly.occurrences(january, last.plusDays(10)).map { it.date }.toList(),
        )
        val leapDay = LocalDate.of(2028, 2, 29)
        val until = LocalDate.of(2032, 2, 29)
        val yearly = event(EventDetails("Leap event", leapDay, frequency = RepeatFrequency.YEARLY, repeatUntil = until))
        assertEquals(
            listOf(LocalDate.of(2029, 2, 28), LocalDate.of(2030, 2, 28), LocalDate.of(2031, 2, 28), until),
            yearly.occurrences(leapDay.plusDays(1), until).map { it.date }.toList(),
        )
    }

    @Test
    fun dailyAndWeeklyReturnsOnlyOverlapsInTheRequestedWindow() {
        val through = january.plusDays(20)
        val weekly = event(details.copy(frequency = RepeatFrequency.WEEKLY, repeatUntil = through))
        assertEquals(
            listOf(january.plusDays(7), january.plusDays(14)),
            weekly.occurrences(january.plusDays(1), through).map { it.date }.toList(),
        )
        val daily = event(details.copy(endDate = january.plusDays(1), frequency = RepeatFrequency.DAILY, repeatUntil = january.plusDays(2)))
        assertEquals(
            listOf(january.plusDays(1), january.plusDays(2)),
            daily.occurrences(january.plusDays(2), january.plusDays(2)).map { it.date }.toList(),
        )
    }

    @Test
    fun searchFiltersCategoryAndDescriptionWithoutCaseSensitivity() {
        val lecture = event(details.copy(title = "Seminar", description = "Applied GEOMETRY", category = EventCategory.LECTURE))
        val other = event(details.copy(title = "Geometry", category = EventCategory.ASSIGNMENT))
        assertEquals(listOf(lecture), filterEvents(listOf(lecture, other), " geometry ", EventCategory.LECTURE))
        assertEquals(18, EventCategory.entries.size)
        assertEquals(EventCategory.entries.size, EventCategory.entries.map { it.style.icon }.distinct().size)
        assertEquals(
            setOf(EventCategory.PUBLIC_HOLIDAY, EventCategory.POYA_DAY, EventCategory.UNIVERSITY_HOLIDAY, EventCategory.SPECIAL_DAY),
            EventCategory.holidayCategories,
        )
    }

    @Test
    fun publicHolidaysDoNotAssumeLectureCancellationAndExceptionsRequireDetails() {
        val holiday = details.copy(category = EventCategory.PUBLIC_HOLIDAY)
        assertEquals(LectureImpact.UNSPECIFIED, holiday.lectureImpact)
        assertEquals(EventError.EXCEPTION, holiday.copy(lectureImpact = LectureImpact.EXCEPTION).validationError())
        assertNull(holiday.copy(lectureImpact = LectureImpact.EXCEPTION, lectureException = "Replacement online").validationError())
    }

    private fun event(details: EventDetails) = CalendarEvent("test", details, createdAt = 10, updatedAt = 10)
}
