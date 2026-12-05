package com.unimate.app.domain.calendar

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HolidayCatalogTest {
    private val header = "unimate-holidays-v1\tcampus\t2028\tCampus calendar\thttps://example.org/gazette\t2027-12-05"
    private val first = "leap\t2028-02-29\t2028-03-02\tUNIVERSITY_HOLIDAY\tCampus closure"

    @Test
    fun readsUtf8BomMetadataAndMultiDayHoliday() {
        val result = parse("\uFEFF$header\r\n$first\r\n")
        assertEquals("campus:2028", result.key)
        assertEquals(LocalDate.of(2027, 12, 5), result.verifiedOn)
        val event = result.entries.single().details
        assertTrue(event.allDay)
        assertEquals(LocalDate.of(2028, 3, 2), event.endDate)
        assertEquals(LectureImpact.UNSPECIFIED, event.lectureImpact)
        assertNull(event.reminderMinutes)
    }

    @Test
    fun rejectsBadDateAndCrossYearRangesAndNonHolidayCategories() {
        listOf(
            first.replace("2028-02-29", "2028-02-30"),
            first.replace("2028-03-02", "2029-01-01"),
            first.replace("2028-03-02", "2028-02-28"),
            first.replace("UNIVERSITY_HOLIDAY", "LECTURE"),
        ).forEach { row ->
            assertEquals(2, assertThrows(HolidayFormatException::class.java) { parse("$header\n$row") }.line)
        }
    }

    @Test
    fun rejectsDuplicateIdsAndDuplicateHolidayRows() {
        assertEquals(3, assertThrows(HolidayFormatException::class.java) { parse("$header\n$first\n$first") }.line)
        val repeated = first.replaceFirst("leap", "second")
        assertEquals(3, assertThrows(HolidayFormatException::class.java) { parse("$header\n$first\n$repeated") }.line)
    }

    @Test
    fun allowsDistinctHolidaysOnTheSameDateAndCreatesStableIds() {
        val second = first.replace("leap", "celebration").replace("Campus closure", "Special observance")
        val result = parse("$header\n$first\n$second")
        assertEquals(listOf("holiday:campus:2028:leap", "holiday:campus:2028:celebration"), result.entries.map(result::eventId))
    }

    @Test
    fun rejectsMissingSourceUnsafeUrlAndOversizedFiles() {
        listOf(
            header.replace("https://", "http://"), header.replace("Campus calendar", ""),
            header.replace("https://example.org", "https://user@example.org"),
        ).forEach { metadata ->
            assertEquals(1, assertThrows(HolidayFormatException::class.java) { parse("$metadata\n$first") }.line)
        }
        assertEquals(0, assertThrows(HolidayFormatException::class.java) { parse("x".repeat(131_073)) }.line)
    }

    private fun parse(value: String) = value.reader().use(HolidayCatalogParser::parse)
}
