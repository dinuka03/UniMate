package com.unimate.app.feature.productivity

import com.unimate.app.UniMateApplication
import com.unimate.app.data.local.SemesterEntity
import com.unimate.app.data.repository.AttendanceRecord
import com.unimate.app.data.repository.LectureOccurrence
import com.unimate.app.domain.AttendanceStatus
import com.unimate.app.domain.analytics.AnalyticsSettings
import com.unimate.app.domain.calendar.CalendarEvent
import com.unimate.app.feature.reports.reportRow
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.combine

data class StudentSnapshot(
    val semesters: List<SemesterEntity>,
    val lectures: List<LectureOccurrence>,
    val records: List<AttendanceRecord>,
    val events: List<CalendarEvent>,
    val settings: AnalyticsSettings,
) {
    val active = semesters.find { it.active }
    val zone: ZoneId = active?.zone?.let(ZoneId::of) ?: ZoneId.systemDefault()

    fun rows(now: Long) = records.filter { it.slot.semesterId == active?.id }.map { it.reportRow(now) }

    fun applicable(now: Long): List<LectureOccurrence> {
        val excluded = rows(now).filter { it.status in setOf(AttendanceStatus.CANCELLED, AttendanceStatus.HOLIDAY) }
            .mapTo(hashSetOf()) { it.id }
        return lectures.filter { it.row.semesterId == active?.id && !it.cancelled && it.row.occurrenceId !in excluded }
            .sortedWith(compareBy({ it.day }, { it.start }))
    }

    fun next(now: Long) = applicable(now).firstOrNull { it.startsAt(zone) >= now }
    fun localTime(now: Long) = Instant.ofEpochMilli(now).atZone(zone).toLocalDateTime()
}

fun LectureOccurrence.startsAt(zone: ZoneId): Long =
    day.atTime(java.time.LocalTime.parse(start)).atZone(zone).toInstant().toEpochMilli()

fun UniMateApplication.studentSnapshots() = combine(scheduleRepository.semesters, scheduleRepository.schedule(),
    attendanceRepository.records, calendarRepository.observeSaved(), analyticsPreferences.values, ::StudentSnapshot)
