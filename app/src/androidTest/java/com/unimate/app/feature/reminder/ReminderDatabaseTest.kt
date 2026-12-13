package com.unimate.app.feature.reminder

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.data.local.SignatureStatus
import com.unimate.app.domain.reminder.Reason
import com.unimate.app.data.repository.CalendarRepository
import com.unimate.app.data.repository.NoticePreferences
import com.unimate.app.data.repository.ScheduleRepository
import com.unimate.app.data.repository.AttendanceRepository
import com.unimate.app.data.repository.SignatureRepository
import com.unimate.app.data.local.LectureResponse
import com.unimate.app.domain.reminder.Answers
import com.unimate.app.domain.timetable.Cycle
import com.unimate.app.domain.reminder.Candidate
import com.unimate.app.domain.reminder.NoticeSettings
import com.unimate.app.domain.reminder.Question
import com.unimate.app.domain.reminder.Reply
import com.unimate.app.domain.timetable.ScheduleDraft
import com.unimate.app.domain.timetable.SessionRule
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ReminderDatabaseTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun revisionAndOverridesKeepRecordsReportsAndReminderTimesInSync() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, UniMateDatabase::class.java).build()
        try {
            val zone = ZoneId.of("UTC")
            val clock = Clock.fixed(Instant.parse("2030-01-21T08:00:00Z"), zone)
            val day = LocalDate.now(clock)
            val past = day.minusWeeks(2)
            val calendar = CalendarRepository(db)
            val schedule = ScheduleRepository(db, calendar, clock)
            val signatures = SignatureRepository(db, schedule)
            val records = AttendanceRepository(db, schedule)
            val platform = TestPlatform().apply { permitted = true }
            val engine = ReminderEngine(db, schedule, calendar, NoticePreferences(context), platform, clock,
                flowOf(NoticeSettings(before = false, morning = false, quiet = false)))
            val rule = SessionRule(code = "QA1234", weekday = day.dayOfWeek.value, start = "09:00", end = "10:00",
                cycle = Cycle.Fortnightly, anchor = past.toString())
            val semester = schedule.activate(ScheduleDraft(name = "QA revision", start = past.toString(),
                end = day.plusWeeks(2).toString(), zone = "UTC", rules = listOf(rule)))
            assertEquals(listOf(past, day, day.plusWeeks(2)), schedule.schedule(semester).first().map { it.day })
            val old = signatures.records(clock.millis(), semester).single()
            db.reminderDao().saveResponse(LectureResponse(old.occurrenceId, old.timing,
                Answers(availability = "on", actual = "yes"), clock.millis()))
            assertTrue(signatures.save(old, SignatureStatus.SIGNED, clock.millis()))
            val original = records.records.first().single { it.day == past }
            val history = signatures.history(old.occurrenceId).first()
            val report = signatures.reportRows(clock.millis()).single { it.day == past }
            engine.refresh()
            assertEquals(day.atTime(10, 0).atZone(zone).toInstant().toEpochMilli(), platform.next)
            schedule.activate(schedule.draft(semester).copy(rules = listOf(rule.copy(end = "11:00"))))
            engine.refresh()
            assertEquals(day.atTime(11, 0).atZone(zone).toInstant().toEpochMilli(), platform.next)
            val item = schedule.schedule(semester).first().single { it.day == day }
            val moved = day.plusDays(1)
            schedule.override(item, moved, "13:00", "14:00", item.mode, false, "QA moved")
            engine.refresh()
            assertEquals(moved.atStartOfDay(zone).toInstant().toEpochMilli(), platform.next)
            val nextDayEngine = ReminderEngine(db, schedule, calendar, NoticePreferences(context), platform,
                Clock.fixed(moved.atTime(8, 0).atZone(zone).toInstant(), zone),
                flowOf(NoticeSettings(before = false, morning = false, quiet = false)))
            nextDayEngine.refresh()
            assertEquals(moved.atTime(14, 0).atZone(zone).toInstant().toEpochMilli(), platform.next)
            val id = item.row.occurrenceId
            assertEquals(moved, records.records.first().single { it.id == id }.day)
            assertTrue(signatures.reportRows(clock.millis()).any { it.day == moved })
            schedule.override(item, moved, "13:00", "14:00", item.mode, true, "QA cancelled")
            nextDayEngine.refresh()
            assertEquals(moved.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), platform.next)
            assertFalse(nextDayEngine.overview.value.queue.any { it.lecture?.id == id })
            assertFalse(signatures.reportRows(clock.millis()).any { it.day == moved })
            assertEquals(original, records.records.first().single { it.day == past })
            assertEquals(history, signatures.history(old.occurrenceId).first())
            assertEquals(SignatureStatus.SIGNED, report.status)
            assertEquals(report, signatures.reportRows(clock.millis()).single { it.day == past })
        } finally { db.close() }
    }

    @Test fun combinedConfirmationRepeatsOnlyUnansweredAndRejectsStaleActions() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, UniMateDatabase::class.java).build()
        try {
            val date = LocalDate.of(2030, 1, 7)
            val zone = ZoneId.of("UTC")
            val calendar = CalendarRepository(db)
            val schedule = ScheduleRepository(db, calendar, Clock.fixed(Instant.parse("2030-01-07T08:00:00Z"), zone))
            val rule = SessionRule(code = "CS1001", weekday = date.dayOfWeek.value, start = "09:00", end = "10:00")
            val second = rule.copy(ruleId = "second", start = "10:00", end = "11:00")
            val semester = schedule.activate(ScheduleDraft(name = "Combined fixture", start = date.toString(),
                end = date.toString(), zone = "UTC", rules = listOf(rule, second)))
            val platform = TestPlatform().apply { permitted = true }
            val settings = NoticeSettings(before = false, morning = false, quiet = false)
            fun engine(time: String) = ReminderEngine(db, schedule, calendar, NoticePreferences(context), platform,
                Clock.fixed(Instant.parse("2030-01-07T$time:00Z"), zone), flowOf(settings))
            val end = Instant.parse("2030-01-07T10:00:00Z").toEpochMilli()
            engine("09:59").refresh(deliver = true)
            assertEquals(end, platform.next)
            assertTrue(platform.items.isEmpty())
            val current = engine("10:00")
            current.refresh(deliver = true)
            current.refresh(deliver = true)
            val first = platform.items.single()
            val id = requireNotNull(first.lecture).id
            fun revision(engine: ReminderEngine, key: String = first.key) =
                engine.overview.value.queue.firstOrNull { it.key == key }?.actionRevision
            assertTrue(first.combined)
            assertEquals(Question.PastAvailability, first.question)
            assertFalse(current.respondSignature(first.key, SignatureStatus.SIGNED, revision(current)))
            assertFalse(current.respond(first.key, Reply.Yes, stamp = end, expectedRevision = first.actionRevision))
            assertTrue(current.respond(first.key, Reply.Yes, expectedQuestion = Question.PastAvailability, expectedRevision = revision(current)))
            assertFalse(current.respond(first.key, Reply.Yes, expectedQuestion = Question.PastAvailability, expectedRevision = revision(current)))
            assertFalse(current.respond(first.key, Reply.Snooze, stamp = end, expectedRevision = first.actionRevision))
            assertTrue(current.respond(first.key, Reply.No, expectedQuestion = Question.Actual, expectedRevision = revision(current)))
            assertTrue(current.respond(first.key, Reply.Reason, reason = Reason.Sick, expectedQuestion = Question.ActualAbsence,
                expectedRevision = revision(current)))
            assertEquals("no", db.reminderDao().response(id)?.answers?.actual)
            assertEquals(1, platform.items.size)
            assertEquals(end + 30 * 60_000L, platform.next)
            val repeat = engine("10:30")
            repeat.refresh(deliver = true)
            val remaining = platform.items.last()
            assertEquals(first.key, remaining.key)
            assertNull(remaining.question)
            assertTrue(remaining.signaturePending)
            val nextStamp = end + 30 * 60_000L
            assertTrue(repeat.respond(remaining.key, Reply.Snooze, stamp = nextStamp, snoozeMinutes = 5, expectedRevision = remaining.actionRevision))
            assertFalse(repeat.respond(remaining.key, Reply.Snooze, stamp = nextStamp, expectedRevision = remaining.actionRevision))
            assertEquals(nextStamp + 5 * 60_000L, platform.next)
            assertTrue(repeat.respondSignature(first.key, SignatureStatus.NOT_APPLICABLE, revision(repeat)))
            assertFalse(repeat.respondSignature(first.key, SignatureStatus.SIGNED, remaining.actionRevision))
            assertEquals("no", db.reminderDao().response(id)?.answers?.actual)
            assertEquals("Completed", db.reminderDao().delivery(first.key)?.status)
            assertTrue(repeat.overview.value.queue.none { it.key == first.key })

            val afterSecond = engine("11:00")
            afterSecond.refresh(deliver = true)
            val cancellation = platform.items.last()
            assertTrue(afterSecond.respond(cancellation.key, Reply.No, expectedQuestion = Question.PastAvailability,
                expectedRevision = cancellation.actionRevision))
            assertFalse(afterSecond.respondSignature(cancellation.key, SignatureStatus.SIGNED, revision(afterSecond, cancellation.key)))
            assertNull(afterSecond.overview.value.queue.single { it.key == cancellation.key }.at)
            assertTrue(afterSecond.respond(cancellation.key, Reply.Reason, reason = Reason.LecturerCancelled,
                expectedQuestion = Question.Cancellation, expectedRevision = revision(afterSecond, cancellation.key)))
            assertTrue(afterSecond.overview.value.queue.none { it.key == cancellation.key })
            schedule.activate(schedule.draft(semester).copy(versionLabel = "Replacement timetable"))
            afterSecond.refresh(deliver = false)
            assertFalse(afterSecond.respondSignature(first.key, SignatureStatus.SIGNED, first.actionRevision))
            assertFalse(afterSecond.respond(first.key, Reply.Yes, expectedQuestion = Question.PastAvailability))
        } finally { db.close() }
    }

    @Test fun restartAndDuplicateActionsKeepWorkflowAndDeliveryIdempotent() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, UniMateDatabase::class.java).build()
        try {
            val calendar = CalendarRepository(db)
            val schedule = ScheduleRepository(db, calendar)
            val date = LocalDate.of(2030, 1, 7)
            val semester = schedule.activate(ScheduleDraft(name="Fixture", start=date.toString(), end=date.toString(),
                zone="UTC", rules=listOf(SessionRule(code="CS1001", weekday=date.dayOfWeek.value, start="09:00", end="10:00"))))
            val platform = TestPlatform()
            val clock = Clock.fixed(Instant.parse("2030-01-07T08:45:00Z"), ZoneId.of("UTC"))
            fun engine() = ReminderEngine(db, schedule, calendar, NoticePreferences(context), platform, clock, flowOf(NoticeSettings()))
            engine().refresh(deliver=true)
            assertTrue(platform.items.isEmpty())
            assertNull(platform.next)
            platform.permitted = true
            engine().refresh(deliver=true)
            val first = platform.items.single { it.question == Question.Availability }
            assertNotNull(platform.next)
            engine().refresh(deliver=true)
            assertEquals(1, platform.items.count { it.key == first.key })
            val resumed = engine()
            assertTrue(resumed.respond(first.key, Reply.Yes, clock.millis()))
            assertFalse(resumed.respond(first.key, Reply.No, clock.millis()))
            val intention = platform.items.single { it.question == Question.Intention }
            assertTrue(resumed.respond(intention.key, Reply.Yes, clock.millis()))
            val id = requireNotNull(first.lecture).id
            val response = requireNotNull(db.reminderDao().response(id))
            assertEquals("on", response.answers.availability)
            assertEquals("yes", response.answers.intention)
            assertEquals("", response.answers.actual)
            schedule.archive(semester,true)
            resumed.refresh(deliver=true)
            assertTrue(resumed.overview.value.queue.none { it.lecture?.id == id })
            assertEquals(response, db.reminderDao().response(id))
        } finally { db.close() }
    }

    @Test fun unansweredEveningLectureReappearsAfterOvernightQuietHours() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, UniMateDatabase::class.java).build()
        try {
            val calendar = CalendarRepository(db)
            val schedule = ScheduleRepository(db, calendar)
            val date = LocalDate.of(2030, 1, 7)
            schedule.activate(ScheduleDraft(name="Evening fixture", start=date.toString(), end=date.toString(),
                zone="UTC", rules=listOf(SessionRule(code="CS1002", weekday=date.dayOfWeek.value,
                    start="21:50", end="22:15"))))
            val platform = TestPlatform().apply { permitted = true }
            fun engine(instant: String) = ReminderEngine(db, schedule, calendar, NoticePreferences(context), platform,
                Clock.fixed(Instant.parse(instant), ZoneId.of("UTC")), flowOf(NoticeSettings(morning=false)))
            engine("2030-01-07T21:35:00Z").refresh(deliver=true)
            engine("2030-01-07T22:15:00Z").refresh(deliver=true)
            assertEquals(listOf(Question.Availability), platform.items.map { it.question })
            engine("2030-01-08T06:00:00Z").refresh(deliver=true)
            assertEquals(listOf(Question.Availability, Question.PastAvailability), platform.items.map { it.question })
        } finally { db.close() }
    }

    @Test fun upgradePreservesVersionThreeRows() {
        val name = "reminder-migration-${java.util.UUID.randomUUID()}.db"
        val schema = instrumentation.context.assets.open("com.unimate.app.data.local.UniMateDatabase/3.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        try {
            context.openOrCreateDatabase(name, 0, null).use { db ->
                val entities = schema.getJSONArray("entities")
                repeat(entities.length()) { index ->
                    val entity = entities.getJSONObject(index)
                    val table = entity.getString("tableName")
                    fun execute(sql: String) = db.execSQL(sql.replace("\${TABLE_NAME}", table))
                    execute(entity.getString("createSql"))
                    entity.optJSONArray("indices")?.let { indices ->
                        repeat(indices.length()) { execute(indices.getJSONObject(it).getString("createSql")) }
                    }
                }
                val setup = schema.getJSONArray("setupQueries")
                repeat(setup.length()) { db.execSQL(setup.getString(it)) }
                db.execSQL("INSERT INTO semesters (id,name) VALUES (17,'Legacy')")
                db.execSQL("INSERT INTO timetable_versions (id,semesterId,effective,source,label,createdAt,semesterStart,semesterEnd) VALUES(4,17,'2027-01-01','','V1',1,'2027-01-01','2027-02-01')")
                db.execSQL("INSERT INTO holiday_catalogs VALUES('fixture',2027,'Fixture','',1,1)")
                db.version = 3
            }
            val migrated = Room.databaseBuilder(context, UniMateDatabase::class.java, name).build()
            try {
                runBlocking {
                    assertEquals("Legacy", migrated.semesterDao().observeSemesters().first().single().name)
                    assertEquals("V1", migrated.scheduleDao().versions(17).single().label)
                    assertEquals("fixture", migrated.calendarDao().observeCatalogs().first().single().key)
                    assertTrue(migrated.reminderDao().responses().isEmpty())
                }
            } finally { migrated.close() }
        } finally { context.deleteDatabase(name) }
    }

    private class TestPlatform : ReminderPlatform {
        var permitted = false
        var next: Long? = null
        val items = mutableListOf<Candidate>()
        override fun allowed() = permitted
        override fun schedule(at: Long?) { next = at }
        override fun post(candidate: Candidate, attempt: Long, repeating: Boolean, silent: Boolean): Boolean {
            items.add(candidate)
            return true
        }
        override fun dismiss(key: String) = Unit
    }
}
