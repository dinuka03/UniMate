package com.unimate.app.feature.timetable

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimetableUiStateTest {
    private val date = LocalDate.of(2027, 1, 4)

    @Test
    fun reviewRequiresValidMetadataAndAFile() {
        val draft = ImportDraft("2027", "Semester", date, date.plusMonths(3), fileName = "timetable.pdf")
        assertTrue(draft.canReview)
        assertFalse(draft.copy(academicYear = " ").canReview)
        assertFalse(draft.copy(semesterName = "").canReview)
        assertFalse(draft.copy(start = null).canReview)
        assertFalse(draft.copy(end = date.minusDays(1)).canReview)
        assertFalse(draft.copy(fileName = "").canReview)
    }

    @Test
    fun reviewAcceptsSameDayRangeAndOptionalGroup() {
        assertTrue(ImportDraft("2027", "Semester", date, date, fileName = "schedule.png").canReview)
    }

    @Test
    fun calendarPadsWholeWeeksAndIncludesLeapDay() {
        val month = YearMonth.of(2028, 2)
        val days = monthDays(month, DayOfWeek.MONDAY)
        assertEquals(0, days.size % 7)
        assertEquals(1, days.indexOf(month.atDay(1)))
        assertEquals((1..29).map(month::atDay), days.filterNotNull())
        assertEquals(2, monthDays(month, DayOfWeek.SUNDAY).indexOf(month.atDay(1)))
    }
}
