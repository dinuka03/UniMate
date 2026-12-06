package com.unimate.app.feature.productivity

import com.unimate.app.data.local.LectureResponse
import com.unimate.app.data.local.ScheduledRow
import com.unimate.app.data.local.SemesterEntity
import com.unimate.app.data.repository.AttendanceRecord
import com.unimate.app.data.repository.LectureOccurrence
import com.unimate.app.data.repository.attendanceSlot
import com.unimate.app.domain.analytics.AnalyticsSettings
import com.unimate.app.domain.calendar.*
import com.unimate.app.domain.reminder.Answers
import com.unimate.app.domain.reminder.NoticeSettings
import com.unimate.app.domain.reminder.ReminderKind
import com.unimate.app.domain.reminder.agendaCandidates
import com.unimate.app.domain.timetable.Delivery
import com.unimate.app.domain.timetable.Kind
import com.unimate.app.domain.timetable.SessionRule
import java.time.*
import org.junit.Assert.*
import org.junit.Test

class ProductivityTest {
    private val zone = ZoneId.of("Asia/Colombo")
    private val day = LocalDate.of(2027, 1, 8)
    private val now = day.atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
    private val term = SemesterEntity(id = 1, name = "Semester 4", zone = zone.id, active = true)

    private fun lecture(id: String, date: LocalDate = day, code: String = "CS101", title: String = "Networks",
        cancelled: Boolean = false, mode: Delivery = Delivery.Physical, module: Long = 2,
    ): LectureOccurrence {
        val row = ScheduledRow(id, 1, date.toString(), SessionRule(code = code, title = title, kind = Kind.Lecture,
            room = "A2"), null, null, null, null, null, null, module)
        return LectureOccurrence(row, date, "09:00", "10:00", mode, cancelled, "")
    }

    private fun task(status: TaskStatus = TaskStatus.Pending, offsets: List<Int> = emptyList()) =
        CalendarEvent("task", EventDetails("Database assignment", day.minusDays(2), day,
            EventCategory.ASSIGNMENT, allDay = false, startTime = LocalTime.of(9, 0), endTime = LocalTime.of(10, 0)),
            createdAt = 0, updatedAt = 0, task = AcademicTask(status, TaskPriority.Urgent, reminderOffsets = offsets))

    private fun record(lecture: LectureOccurrence, actual: String): AttendanceRecord {
        val slot = lecture.attendanceSlot(zone)
        val answers = Answers(availability = "on", actual = actual)
        return AttendanceRecord(lecture.row.occurrenceId, slot, term,
            LectureResponse(lecture.row.occurrenceId, slot.timing, answers, now), true)
    }

    private fun data(lectures: List<LectureOccurrence> = emptyList(), records: List<AttendanceRecord> = emptyList(),
        events: List<CalendarEvent> = emptyList(),
    ) = StudentSnapshot(listOf(term), lectures, records, events, AnalyticsSettings())

    @Test fun timetableUsesAcademicDateAndActualDeliveryMode() {
        val data = data(listOf(lecture("today"), lecture("tomorrow", day.plusDays(1), "IT201", "Algorithms", mode = Delivery.Online)))
        assertTrue(answerQuestion("Do I have lectures this Saturday?", data, now).text.contains("Algorithms"))
        assertTrue(answerQuestion("Which lectures are online today?", data, now).text.contains("No matching"))
        assertTrue(answerQuestion("What lectures do I have tomorrow?", data, now).text.contains("IT201"))
        assertTrue(answerQuestion("ada lectures monawada", data, now).text.contains("Networks"))
        assertTrue(answerQuestion("හෙට දේශන", data, now).text.contains("Algorithms"))
    }

    @Test fun assistantMatchesCodesAndNamesAndRequestsClarification() {
        val first = lecture("first", day.minusDays(1))
        val other = lecture("other", day.minusDays(1), "CS201", "Networks", module = 3)
        val upcoming = lecture("future")
        val data = data(listOf(upcoming), listOf(record(first, "yes"), record(other, "no"), record(upcoming, "")))
        assertTrue(answerQuestion("What is my attendance for Networks?", data, now).text.contains("Which module?"))
        assertTrue(answerQuestion("What is my attendance for CS201?", data, now).text.contains("0%"))
        assertTrue(answerQuestion("Can I miss my next lecture?", data, now).text.contains("Missing 1"))
        assertTrue(answerQuestion("How many lectures must I attend to reach 80%?", data, now).text.contains("Which module?"))
        assertTrue(answerQuestion("How many lectures must I attend to reach 80% in CS101?", data, now).text.contains("1 of 1"))
    }

    @Test fun assistantHandlesMissingDataAndIsReadOnly() {
        val snapshot = data(events = listOf(task()))
        assertTrue(answerQuestion("What is my overall attendance?", snapshot, now).text.contains("unavailable"))
        assertNull(answerQuestion("What is the weather?", snapshot, now).link)
        assertNull(answerQuestion("Delete my assignments", snapshot, now).link)
        assertTrue(answerQuestion("Is today a public holiday?", snapshot, now).text.contains("unavailable"))
        assertEquals(TaskStatus.Pending, snapshot.events.single().task?.status)
    }

    @Test fun overdueIsDerivedAndCalendarKeepsCompletedDeadline() {
        val late = day.atTime(10, 1)
        assertTrue(taskMatches(task(), TaskView.Overdue, late))
        assertFalse(taskMatches(task(TaskStatus.Completed), TaskView.Overdue, late))
        assertTrue(taskMatches(task(TaskStatus.Completed), TaskView.Completed, late))
        assertEquals(TaskPriority.Urgent, task().task?.priority)
        assertTrue(task().occurrences(day.minusDays(2), day.minusDays(1)).none())
        assertEquals(day, task(TaskStatus.Completed).occurrences(day, day).single().date)
    }

    @Test fun taskRemindersDeduplicateAndStopAfterCompletion() {
        val settings = NoticeSettings(enabled = true, events = true)
        fun candidates(task: CalendarEvent, sent: (String) -> Boolean = { false }) =
            agendaCandidates(now, ZoneOffset.UTC, settings, emptyList(), listOf(task), mapOf(1L to zone), sent)
                .filter { it.kind == ReminderKind.Event }
        val pending = task(offsets = listOf(15, 15, 0)).let { it.copy(details = it.details.copy(semesterId = 1)) }
        val scheduled = candidates(pending).sortedBy { it.at }
        assertEquals(2, scheduled.size)
        assertEquals(day.atTime(9, 45).atZone(zone).toInstant().toEpochMilli(), scheduled.first().at)
        assertEquals(1, candidates(pending) { it == scheduled.first().key }.size)
        assertTrue(candidates(pending.copy(task = pending.task?.copy(status = TaskStatus.Completed))).isEmpty())
        assertTrue(candidates(pending.copy(task = pending.task?.copy(status = TaskStatus.Cancelled))).isEmpty())
    }

    @Test fun widgetUsesConfirmedRecordsAndSkipsCancelledLectures() {
        val lesson = lecture("available")
        val snapshot = data(listOf(lecture("cancelled", cancelled = true), lesson))
        assertTrue(widgetText(StudentWidget.Next, snapshot, now, 1).body.contains("1 h"))
        assertTrue(widgetText(StudentWidget.Attendance, snapshot, now, 1).headline.contains("Unavailable"))
        assertTrue(widgetText(StudentWidget.Today, data(), now, 2).body.contains("No lectures today"))
        assertTrue(widgetText(StudentWidget.Next, data().copy(semesters = emptyList()), now, 2).headline.contains("No active"))
    }

    @Test fun widgetFitsEachInstanceAndUsesExpectedRoutes() {
        val snapshot = data((1..5).map { lecture(it.toString()) })
        val compact = widgetText(StudentWidget.Today, snapshot, now, lectureCapacity(130))
        val expanded = widgetText(StudentWidget.Today, snapshot, now, lectureCapacity(400))
        assertTrue(compact.body.contains("+4 more"))
        assertFalse(expanded.body.contains("more"))
        assertEquals("com.unimate.app.OPEN_TODAY", StudentWidget.Today.action)
        assertEquals("com.unimate.app.OPEN_REPORT", StudentWidget.Attendance.action)
        assertEquals(3, StudentWidget.entries.map { it.receiver }.distinct().size)
    }
}
