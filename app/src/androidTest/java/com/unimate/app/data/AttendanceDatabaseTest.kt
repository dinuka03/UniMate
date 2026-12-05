package com.unimate.app.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.unimate.app.data.local.LectureResponse
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.data.repository.AttendanceRepository
import com.unimate.app.data.repository.CalendarRepository
import com.unimate.app.data.repository.ScheduleRepository
import com.unimate.app.domain.attendance.Actual
import com.unimate.app.domain.attendance.Correction
import com.unimate.app.domain.calendar.EventCategory
import com.unimate.app.domain.calendar.EventDetails
import com.unimate.app.domain.calendar.LectureImpact
import com.unimate.app.domain.reminder.Answers
import com.unimate.app.domain.reminder.Reason
import com.unimate.app.domain.reminder.Reply
import com.unimate.app.domain.reminder.Question
import com.unimate.app.domain.timetable.ScheduleDraft
import com.unimate.app.domain.timetable.SessionRule
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AttendanceDatabaseTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun legacyExplicitResponseCorrectionAndRevisionPreserveOriginalMeeting() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, UniMateDatabase::class.java).build()
        try {
            val clock = Clock.fixed(Instant.parse("2030-01-07T11:00:00Z"), ZoneOffset.UTC)
            val calendar = CalendarRepository(db)
            val schedule = ScheduleRepository(db, calendar, clock)
            val attendance = AttendanceRepository(db, schedule)
            val day = LocalDate.of(2030, 1, 7)
            val rule = SessionRule(code="CS1001", title="Networks", weekday=day.dayOfWeek.value, start="09:00", end="10:00")
            val semester = schedule.activate(ScheduleDraft(name="History", start=day.toString(), end=day.plusWeeks(2).toString(),
                zone="UTC", rules=listOf(rule)))
            val first = attendance.records.first().single { it.day == day }
            assertEquals(Actual.Pending, first.decision(clock.millis()).actual)
            db.reminderDao().saveResponse(LectureResponse(first.id, first.slot.timing,
                Answers(availability="on", intention="no", actual="yes", intentionReason=Reason.Transport.name), clock.millis()))
            val legacy = attendance.records.first().single { it.id == first.id }
            assertEquals(Actual.Attended, legacy.decision(clock.millis()).actual)
            assertTrue(attendance.amend(legacy, Correction.Absent, Reason.Sick, "Verified", clock.millis() + 1))
            assertFalse(attendance.amend(legacy, Correction.Cancel, Reason.Poya, "", clock.millis() + 2))
            val revised = attendance.records.first().single { it.id == first.id }
            assertEquals(Actual.Absent, revised.decision(clock.millis()).actual)
            assertEquals(Reason.Transport.name, revised.response?.answers?.intentionReason)
            val history = attendance.history(first.id).first()
            assertEquals(listOf("Correction", "Legacy"), history.map { it.source })
            assertEquals(listOf("no", "yes"), history.map { it.answers.actual })
            calendar.save(EventDetails("Closure",day,category=EventCategory.UNIVERSITY_HOLIDAY,lectureImpact=LectureImpact.NO_LECTURES))
            schedule.activate(schedule.draft(semester).copy(rules=listOf(rule.copy(start="09:30"))))
            schedule.archive(semester,true)
            val records = attendance.records.first()
            val historical = records.single { it.id == first.id }
            assertEquals("09:00", historical.slot.start)
            assertEquals(Actual.Absent, historical.decision(clock.millis()).actual)
            assertTrue(historical.semester?.archived == true)
            assertTrue(records.filter { it.day > day }.all { it.slot.start == "09:30" })
            assertEquals(history, attendance.history(first.id).first())
        } finally { db.close() }
    }

    @Test fun staleManualActionCannotReuseAnEarlierQuestion() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, UniMateDatabase::class.java).build()
        try {
            val calendar = CalendarRepository(db)
            val schedule = ScheduleRepository(db, calendar)
            val attendance = AttendanceRepository(db, schedule)
            val day = LocalDate.of(2030,1,7)
            schedule.activate(ScheduleDraft(name="Test", start=day.toString(), end=day.toString(),zone="UTC",
                rules=listOf(SessionRule(code="CS1001", weekday=day.dayOfWeek.value, start="09:00",end="10:00"))))
            val row = attendance.records.first().single()
            val now = Instant.parse("2030-01-07T10:30:00Z").toEpochMilli()
            assertFalse(attendance.answer(row, Question.Availability, Reply.Yes, null, "", now))
            assertTrue(attendance.answer(row, Question.PastAvailability, Reply.Yes, null, "", now))
            assertFalse(attendance.answer(row, Question.PastAvailability, Reply.Yes, null, "", now))
            val confirmed = attendance.records.first().single()
            assertEquals(Actual.Pending, confirmed.decision(now).actual)
            assertFalse(attendance.answer(confirmed, Question.Intention, Reply.Yes, null, "", now))
            assertTrue(attendance.answer(confirmed, Question.Actual, Reply.Yes, null, "", now))
            assertEquals(Actual.Attended, attendance.records.first().single().decision(now).actual)
            assertEquals(2, attendance.history(row.id).first().size)
        } finally { db.close() }
    }

    @Test fun schemaFourUpgradeKeepsExplicitAnswersAndReminderAttempts() {
        val name = "attendance-migration-${java.util.UUID.randomUUID()}.db"
        val schema = instrumentation.context.assets.open("com.unimate.app.data.local.UniMateDatabase/4.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        try {
            context.openOrCreateDatabase(name, 0, null).use { db ->
                val entities = schema.getJSONArray("entities")
                repeat(entities.length()) { index ->
                    val entity = entities.getJSONObject(index)
                    val table = entity.getString("tableName")
                    fun exec(sql: String) = db.execSQL(sql.replace("\${TABLE_NAME}", table))
                    exec(entity.getString("createSql"))
                    entity.optJSONArray("indices")?.let { indices ->
                        repeat(indices.length()) { exec(indices.getJSONObject(it).getString("createSql")) }
                    }
                }
                val setup = schema.getJSONArray("setupQueries")
                repeat(setup.length()) { db.execSQL(setup.getString(it)) }
                db.execSQL("INSERT INTO semesters(id,name) VALUES(17,'Legacy')")
                db.execSQL("INSERT INTO lecture_responses (occurrenceId,timing,updated,availability,intention,actual,cancellationReason,cancellationNote,intentionReason,intentionNote,actualReason,actualNote) VALUES('17:fixture:2027-01-01','100/200',201,'on','no','no','','','Transport','Delayed','Sick','Confirmed')")
                db.execSQL("INSERT INTO reminder_deliveries VALUES('confirm','17:fixture:2027-01-01','Fixture','Attendance',200,1,200,NULL,'Completed',201)")
                db.version = 4
            }
            val migrated = Room.databaseBuilder(context, UniMateDatabase::class.java, name).build()
            try {
                runBlocking {
                    val answer = migrated.reminderDao().responses().single()
                    assertEquals("Confirmed", answer.answers.actualNote)
                    assertEquals("Delayed", answer.answers.intentionNote)
                    assertEquals(1, migrated.reminderDao().delivery("confirm")?.attempts)
                    assertEquals("Legacy", migrated.semesterDao().observeSemesters().first().single().name)
                    assertTrue(migrated.attendanceDao().history(answer.occurrenceId).first().isEmpty())
                }
            } finally { migrated.close() }
        } finally { context.deleteDatabase(name) }
    }
}
