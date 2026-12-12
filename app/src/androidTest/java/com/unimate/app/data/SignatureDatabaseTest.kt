package com.unimate.app.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.unimate.app.data.local.LectureResponse
import com.unimate.app.data.local.SignatureStatus
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.data.repository.AttendanceRepository
import com.unimate.app.data.repository.CalendarRepository
import com.unimate.app.data.repository.ScheduleRepository
import com.unimate.app.data.repository.SignatureRepository
import com.unimate.app.domain.attendance.DecisionSource
import com.unimate.app.domain.calendar.EventCategory
import com.unimate.app.domain.calendar.EventDetails
import com.unimate.app.domain.calendar.LectureImpact
import com.unimate.app.domain.reminder.Answers
import com.unimate.app.domain.timetable.ScheduleDraft
import com.unimate.app.domain.timetable.SessionRule
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignatureDatabaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val day = LocalDate.of(2030, 1, 7)
    private val clock = Clock.fixed(Instant.parse("2030-01-07T08:00:00Z"), ZoneOffset.UTC)

    private fun draft(weeks: Long) = ScheduleDraft(
        name = "Signature fixture", start = day.toString(), end = day.plusWeeks(weeks).toString(), zone = "UTC",
        rules = listOf(SessionRule(code = "CS1001", weekday = day.dayOfWeek.value, start = "09:00", end = "10:00")),
    )

    private inline fun <T> withDatabase(db: UniMateDatabase, block: (UniMateDatabase) -> T): T =
        try { block(db) } finally { db.close() }

    @Test fun partialConfirmationsAndCorrectionsSurviveReopening() = runBlocking {
        val name = "signature-${UUID.randomUUID()}.db"
        val now = Instant.parse("2030-01-14T11:00:00Z").toEpochMilli()
        fun open() = Room.databaseBuilder(context, UniMateDatabase::class.java, name).build()
        try {
            val signedId = withDatabase(open()) { db ->
                val schedule = ScheduleRepository(db, CalendarRepository(db), clock)
                val signatures = SignatureRepository(db, schedule)
                val attendance = AttendanceRepository(db, schedule)
                schedule.activate(draft(1))
                val first = attendance.records.first().single { it.day == day }
                val second = attendance.records.first().single { it.day == day.plusWeeks(1) }
                val answers = Answers(availability = "on", actual = "yes")
                assertTrue(attendance.save(second.id, second.slot, null, answers, DecisionSource.InApp, now))
                val eligible = signatures.records(now).associateBy { it.occurrenceId }
                assertEquals(SignatureStatus.PENDING, eligible.getValue(second.id).status)
                assertEquals(listOf(SignatureStatus.PENDING), signatures.reportRows(now).map { it.status })
                assertTrue(signatures.history(second.id).first().isEmpty())

                val pending = eligible.getValue(first.id)
                assertEquals(SignatureStatus.PENDING, pending.status)
                assertFalse(signatures.save(pending, SignatureStatus.SIGNED, now))
                val held = Answers(availability = "on")
                assertTrue(attendance.save(first.id, first.slot, null, held, DecisionSource.InApp, now))
                assertTrue(signatures.save(pending, SignatureStatus.SIGNED, now))
                assertEquals(held, db.reminderDao().response(first.id)?.answers)
                val signed = signatures.records(now).single { it.occurrenceId == first.id }
                assertTrue(attendance.save(first.id, first.slot, db.reminderDao().response(first.id), answers, DecisionSource.InApp, now + 1))
                assertEquals(signed, signatures.records(now).single { it.occurrenceId == first.id })
                assertFalse(signatures.save(pending, SignatureStatus.NOT_APPLICABLE, now + 2))
                assertFalse(signatures.save(signed, SignatureStatus.SIGNED, now + 2))
                assertTrue(signatures.save(signed, SignatureStatus.NOT_SIGNED, now + 3, "Correction fixture"))
                assertEquals(listOf(SignatureStatus.NOT_SIGNED, SignatureStatus.PENDING),
                    signatures.reportRows(now).sortedBy { it.day }.map { it.status })
                assertEquals(answers, db.reminderDao().response(first.id)?.answers)
                assertEquals(2, attendance.history(first.id).first().size)
                first.id
            }
            withDatabase(open()) { db ->
                val signatures = SignatureRepository(db, ScheduleRepository(db, CalendarRepository(db), clock))
                val history = signatures.history(signedId).first()
                assertEquals(listOf(SignatureStatus.NOT_SIGNED, SignatureStatus.SIGNED), history.map { it.status })
                assertEquals(listOf(true, false), history.map { it.correction })
                assertEquals(listOf(now + 3, now), history.map { it.recordedAt })
                assertEquals("Correction fixture", history.first().note)
                val corrected = signatures.records(now).single { it.occurrenceId == signedId }
                assertEquals(SignatureStatus.NOT_SIGNED, corrected.status)
                assertTrue(signatures.save(corrected, SignatureStatus.PENDING, now + 4))
                assertEquals(SignatureStatus.PENDING, signatures.history(signedId).first().first().status)
                assertEquals("yes", db.reminderDao().response(signedId)?.answers?.actual)
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test fun statisticsExcludeFutureCancelledAndSupersededSignatures() = runBlocking {
        withDatabase(Room.inMemoryDatabaseBuilder(context, UniMateDatabase::class.java).build()) { db ->
            val calendar = CalendarRepository(db)
            val schedule = ScheduleRepository(db, calendar, clock)
            val signatures = SignatureRepository(db, schedule)
            val semester = schedule.activate(draft(5))
            val now = Instant.parse("2030-01-28T09:30:00Z").toEpochMilli()
            val slots = schedule.schedule(semester).first()
            calendar.save(EventDetails("Closure fixture", day.plusWeeks(2), category = EventCategory.UNIVERSITY_HOLIDAY,
                lectureImpact = LectureImpact.NO_LECTURES))
            val cancelled = slots.last()
            schedule.override(cancelled, cancelled.day, cancelled.start, cancelled.end, cancelled.mode, true, "Cancellation fixture")
            val afterCancellation = Instant.parse("2030-02-12T11:00:00Z").toEpochMilli()
            assertFalse(signatures.records(afterCancellation, semester).any { it.occurrenceId == cancelled.row.occurrenceId })
            val firstId = slots.single { it.day == day }.row.occurrenceId
            val secondId = slots.single { it.day == day.plusWeeks(1) }.row.occurrenceId
            val eligible = signatures.records(now, semester).associateBy { it.occurrenceId }
            assertEquals(setOf(firstId, secondId), eligible.keys)
            val first = eligible.getValue(firstId)
            val second = eligible.getValue(secondId)
            db.reminderDao().saveResponse(LectureResponse(firstId, first.timing, Answers(availability = "on"), now))
            db.reminderDao().saveResponse(LectureResponse(secondId, second.timing, Answers(availability = "on"), now))
            val later = Instant.parse("2030-02-05T11:00:00Z").toEpochMilli()
            val futureId = slots.single { it.day == day.plusWeeks(4) }.row.occurrenceId
            val future = signatures.records(later, semester).single { it.occurrenceId == futureId }
            assertFalse(signatures.save(future, SignatureStatus.SIGNED, now))
            assertTrue(signatures.save(first, SignatureStatus.SIGNED, now))
            assertTrue(signatures.save(eligible.getValue(secondId), SignatureStatus.NOT_APPLICABLE, now))
            assertEquals(mapOf(SignatureStatus.SIGNED to 1, SignatureStatus.NOT_SIGNED to 0,
                SignatureStatus.PENDING to 0, SignatureStatus.NOT_APPLICABLE to 1), signatures.statistics(now, semester))
            assertEquals(listOf(SignatureStatus.SIGNED, SignatureStatus.NOT_APPLICABLE),
                signatures.reportRows(now).sortedBy { it.day }.mapNotNull { it.status })
            val signed = signatures.records(now, semester).single { it.occurrenceId == firstId }
            val cancellation = LectureResponse(firstId, first.timing, Answers(availability = "cancelled"), now)
            db.reminderDao().saveResponse(cancellation)
            assertFalse(signatures.records(now, semester).any { it.occurrenceId == firstId })
            assertFalse(signatures.save(signed, SignatureStatus.NOT_SIGNED, now))
            db.reminderDao().saveResponse(cancellation.copy(answers = Answers(availability = "on")))

            // Rebuild the timetable for the same occurrence IDs and times using an earlier schedule revision clock.
            schedule.activate(schedule.draft(semester).copy(versionLabel = "Replacement fixture"))
            val replacement = signatures.records(now, semester).single { it.occurrenceId == firstId }
            assertEquals(first.timing, replacement.timing)
            assertTrue(first.versionId != replacement.versionId)
            assertFalse(signatures.save(first, SignatureStatus.NOT_SIGNED, now))
            assertEquals(SignatureStatus.SIGNED, signatures.history(firstId).first().single().status)
            assertEquals(mapOf(SignatureStatus.SIGNED to 0, SignatureStatus.NOT_SIGNED to 0,
                SignatureStatus.PENDING to 2, SignatureStatus.NOT_APPLICABLE to 0), signatures.statistics(now, semester))
            assertEquals(listOf(SignatureStatus.PENDING, SignatureStatus.PENDING), signatures.reportRows(now).mapNotNull { it.status })
        }
    }
}
