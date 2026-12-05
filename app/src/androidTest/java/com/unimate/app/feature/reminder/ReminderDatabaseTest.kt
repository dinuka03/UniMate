package com.unimate.app.feature.reminder

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.data.repository.CalendarRepository
import com.unimate.app.data.repository.NoticePreferences
import com.unimate.app.data.repository.ScheduleRepository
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
