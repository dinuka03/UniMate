package com.unimate.app.data

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.unimate.app.data.local.MIGRATION_1_2
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.data.repository.CalendarRepository
import com.unimate.app.data.repository.CatalogResult
import com.unimate.app.domain.calendar.EventCategory
import com.unimate.app.domain.calendar.EventDetails
import com.unimate.app.domain.calendar.HolidayCatalogParser
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarDatabaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun versionOneSemestersSurviveUpgradeAndEventsSurviveReopening() {
        val name = "calendar-migration-${UUID.randomUUID()}.db"
        val day = LocalDate.of(2027, 3, 12)
        val fixture = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(
                object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE semesters (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL)")
                        db.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
                        db.execSQL("INSERT INTO room_master_table VALUES(42, '98ef7fdab76da099971e6b46a90734ea')")
                        db.execSQL("INSERT INTO semesters(id, name) VALUES(10, 'Existing semester')")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                },
            ).build(),
        )
        try {
            fixture.writableDatabase
        } finally {
            fixture.close()
        }

        try {
            runBlocking {
                val id = useDatabase(open(name)) { upgraded ->
                    val existing = upgraded.semesterDao().observeSemesters().first().single()
                    assertEquals(10L, existing.id)
                    assertEquals("Existing semester", existing.name)
                    val repository = CalendarRepository(upgraded)
                    val savedId = repository.save(
                        EventDetails(
                            "Lab event", day, category = EventCategory.LAB, allDay = false,
                            startTime = LocalTime.of(9, 0), endTime = LocalTime.of(10, 0),
                            semesterId = 10L, reminderMinutes = 15,
                        ),
                    )
                    val created = requireNotNull(repository.observeEvent(savedId).first())
                    repository.save(created.details.copy(title = "Edited lab"), savedId)
                    assertEquals(created.createdAt, repository.observeEvent(savedId).first()?.createdAt)
                    savedId
                }
                useDatabase(open(name)) { reopened ->
                    val repository = CalendarRepository(reopened)
                    val stored = repository.observeWindow(day, day).first().single()
                    assertEquals(id, stored.id)
                    assertEquals("Edited lab", stored.details.title)
                    assertEquals(15, stored.details.reminderMinutes)
                    assertEquals(10L, stored.details.semesterId)
                    assertTrue(repository.delete(id))
                    assertNull(repository.observeEvent(id).first())
                    assertEquals(1, reopened.semesterDao().observeSemesters().first().size)
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun importsAreIdempotentAndUpdatesTouchOnlyTheMatchingCatalog() = runBlocking {
        useDatabase(Room.inMemoryDatabaseBuilder(context, UniMateDatabase::class.java).build()) { database ->
            val repo = CalendarRepository(database)
            val current = context.assets.open("holidays/lk-2026.tsv").bufferedReader().use(HolidayCatalogParser::parse)
            val next = context.assets.open("holidays/lk-2027.tsv").bufferedReader().use(HolidayCatalogParser::parse)
            assertEquals(26, current.entries.size)
            assertEquals(25, next.entries.size)
            assertEquals(LocalDate.of(2026, 5, 31), current.entries.first { it.id == "vesakafter" }.details.startDate)
            assertEquals(CatalogResult.IMPORTED, repo.importCatalog(current, bundled = true))
            assertEquals(CatalogResult.ALREADY_CURRENT, repo.importCatalog(current))
            assertEquals(CatalogResult.IMPORTED, repo.importCatalog(next, bundled = true))
            val personal = repo.save(EventDetails("Own event", LocalDate.of(2026, 1, 1)))
            assertEquals(listOf(2026, 2027), repo.observeCatalogs().first().map { it.year })
            assertEquals(52, repo.observeSaved().first().size)
            val removed = current.entries.last()
            val updated = current.copy(verifiedOn = current.verifiedOn.plusDays(1), entries = current.entries.dropLast(1))
            assertEquals(CatalogResult.IMPORTED, repo.importCatalog(updated))
            assertEquals(CatalogResult.OLDER, repo.importCatalog(current))
            assertNull(repo.observeEvent(current.eventId(removed)).first())
            assertEquals("Own event", repo.observeEvent(personal).first()?.details?.title)
            assertFalse(repo.delete(next.eventId(next.entries.first())))
            assertEquals(51, repo.observeSaved().first().size)
        }
    }

    private fun open(name: String): UniMateDatabase =
        Room.databaseBuilder(context, UniMateDatabase::class.java, name)
            .addMigrations(MIGRATION_1_2)
            .build()

    private inline fun <T> useDatabase(database: UniMateDatabase, block: (UniMateDatabase) -> T): T =
        try {
            block(database)
        } finally {
            database.close()
        }
}
