package com.unimate.app.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.data.repository.CalendarRepository
import com.unimate.app.data.repository.ScheduleRepository
import com.unimate.app.domain.timetable.ScheduleDraft
import com.unimate.app.domain.timetable.SessionRule
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class TimetableDatabaseTest {
    @Test fun schemaTwoUpgradeKeepsSemesterEventsAndCatalog() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val testContext = InstrumentationRegistry.getInstrumentation().context
        val name = "timetable-${java.util.UUID.randomUUID()}.db"
        try {
            val schema = testContext.assets.open("com.unimate.app.data.local.UniMateDatabase/2.json")
                .bufferedReader().use { org.json.JSONObject(it.readText()).getJSONObject("database") }
            context.openOrCreateDatabase(name, 0, null).use { db ->
                val entities = schema.getJSONArray("entities")
                fun execute(sql: String, table: String) = db.execSQL(sql.replace("\${TABLE_NAME}", table))
                repeat(entities.length()) { index ->
                    val entity = entities.getJSONObject(index)
                    val table = entity.getString("tableName")
                    execute(entity.getString("createSql"), table)
                    entity.optJSONArray("indices")?.let { indices ->
                        repeat(indices.length()) { execute(indices.getJSONObject(it).getString("createSql"), table) }
                    }
                }
                val queries = schema.getJSONArray("setupQueries")
                repeat(queries.length()) { db.execSQL(queries.getString(it)) }
                db.execSQL("INSERT INTO semesters (id,name) VALUES (51,'Legacy')")
                db.execSQL("INSERT INTO holiday_catalogs VALUES ('catalog',2027,'Source','',1,0)")
                db.execSQL(
                    "INSERT INTO calendar_events (id,title,category,description,startDay,endDay,lastDay,allDay,frequency,status,lectureImpact,lectureException,semesterId,catalogKey,createdAt,updatedAt) " +
                        "VALUES ('legacy','Old holiday','PUBLIC_HOLIDAY','',1,1,1,1,'NONE','SCHEDULED','UNSPECIFIED','',51,'catalog',1,1)",
                )
                db.version = 2
            }
            useDatabase(Room.databaseBuilder(context, UniMateDatabase::class.java, name).build()) { database ->
                runBlocking {
                    val events = CalendarRepository(database)
                    assertEquals(51L, database.semesterDao().observeSemesters().first().single().id)
                    assertEquals("Old holiday", events.observeEvent("legacy").first()?.details?.title)
                    assertEquals(2027, events.observeCatalogs().first().single().year)
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun revisionKeepsHistoryAndArchiveKeepsSchedules() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        useDatabase(Room.inMemoryDatabaseBuilder(context, UniMateDatabase::class.java).build()) { db ->
            val today = LocalDate.now()
            val zone = java.time.ZoneId.systemDefault()
            val clock = java.time.Clock.fixed(today.atTime(8, 0).atZone(zone).toInstant(), zone)
            val repository = ScheduleRepository(db, CalendarRepository(db), clock)
            val start = today.minusDays(14)
            val end = today.plusDays(21)
            val rule = SessionRule(code = "CS1234", weekday = today.dayOfWeek.value, start = "09:00", end = "10:00")
            val draft = ScheduleDraft(name = "Test semester", start = start.toString(), end = end.toString(), rules = listOf(rule))
            val id = repository.activate(draft)
            assertTrue(runCatching { repository.activate(draft) }.isFailure)
            val history = repository.schedule(id).first().filter { it.day < today }
            val revision = repository.draft(id)
            assertEquals(id, repository.activate(revision))
            assertEquals(1, repository.versions(id).size)
            repository.activate(revision.copy(rules = listOf(rule.copy(start = "09:30"))))
            val updated = repository.schedule(id).first()
            assertEquals(history, updated.filter { it.day < today })
            assertTrue(updated.filter { it.day >= today }.all { it.start == "09:30" })
            val other = repository.activate(draft.copy(name = "Other semester"))
            repository.select(id)
            assertEquals(id, repository.semesters.first().single { it.active }.id)
            repository.archive(id, true)
            assertEquals(updated, repository.schedule(id).first())
            assertTrue(repository.semesters.first().none { it.active })
            repository.archive(id, false)
            repository.select(other)
            assertEquals(other, repository.semesters.first().single { it.active }.id)
        }
    }

    private inline fun <T> useDatabase(database: UniMateDatabase, block: (UniMateDatabase) -> T): T =
        try {
            block(database)
        } finally {
            database.close()
        }
}
