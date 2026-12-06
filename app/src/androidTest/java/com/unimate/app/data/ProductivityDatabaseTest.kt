package com.unimate.app.data

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.unimate.app.data.local.ModuleEntity
import com.unimate.app.data.local.SemesterEntity
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.data.repository.CalendarRepository
import com.unimate.app.domain.calendar.*
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ProductivityDatabaseTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val day = LocalDate.of(2027, 2, 1)

    @Test fun populatedVersionFiveMigratesWithForeignKeysAndExistingReminder() = runBlocking {
        val name = "productivity-${UUID.randomUUID()}.db"
        val schema = instrumentation.context.assets.open("com.unimate.app.data.local.UniMateDatabase/5.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        val fixture = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(
                object : SupportSQLiteOpenHelper.Callback(5) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        val tables = schema.getJSONArray("entities")
                        for (i in 0 until tables.length()) {
                            val table = tables.getJSONObject(i)
                            val name = table.getString("tableName")
                            db.execSQL(table.getString("createSql").replace("\${TABLE_NAME}", name))
                            table.optJSONArray("indices")?.let { indexes ->
                                for (j in 0 until indexes.length()) {
                                    db.execSQL(indexes.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", name))
                                }
                            }
                        }
                        val setup = schema.getJSONArray("setupQueries")
                        for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
                        db.execSQL("INSERT INTO semesters(id,name,active) VALUES(1,'Existing term',1)")
                        db.execSQL("INSERT INTO modules(moduleId,semesterId,code) VALUES(2,1,'CS100')")
                        db.execSQL("INSERT INTO calendar_events(id,title,category,description,startDay,endDay,lastDay,allDay," +
                            "frequency,status,lectureImpact,lectureException,reminderMinutes,semesterId,createdAt,updatedAt) " +
                            "VALUES('legacy','Existing assignment','ASSIGNMENT','',20000,20000,20000,1,'NONE','SCHEDULED'," +
                            "'UNSPECIFIED','',30,1,12,34)")
                        db.execSQL("INSERT INTO lecture_responses VALUES('old-lecture','10/20',30,'on','','yes','','','','','','')")
                        db.execSQL("INSERT INTO reminder_deliveries VALUES('old-reminder',NULL,'Reminder','Event',40,0,NULL,NULL,'Pending',30)")
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                },
            ).build(),
        )
        try {
            fixture.use { it.writableDatabase }
            useDatabase(Room.databaseBuilder(context, UniMateDatabase::class.java, name).build()) { db ->
                val repo = CalendarRepository(db)
                val legacy = requireNotNull(repo.observeEvent("legacy").first())
                assertEquals("Existing assignment", legacy.details.title)
                assertEquals(30, legacy.details.reminderMinutes)
                assertNull(legacy.task)
                assertEquals("yes", db.reminderDao().response("old-lecture")?.answers?.actual)
                assertNotNull(db.reminderDao().delivery("old-reminder"))
                assertEquals("CS100", repo.taskModules.first().single().code)
                db.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    private inline fun <T> useDatabase(db: UniMateDatabase, block: (UniMateDatabase) -> T): T =
        try { block(db) } finally { db.close() }

    @Test fun editsKeepOneCalendarEntryAndCompletionCanBeReopened() = runBlocking {
        useDatabase(Room.inMemoryDatabaseBuilder(context, UniMateDatabase::class.java).build()) { db ->
            val repo = CalendarRepository(db)
            val term = db.scheduleDao().insertSemester(SemesterEntity(name = "Current term", active = true))
            val module = db.scheduleDao().insertModule(ModuleEntity(semesterId = term, code = "CS100"))
            val details = EventDetails("Exam", day, category = EventCategory.EXAMINATION, allDay = false,
                startTime = LocalTime.of(10, 0), endTime = LocalTime.NOON, semesterId = term)
            val task = AcademicTask(priority = TaskPriority.High, moduleId = module, notes = "Bring calculator",
                reminderOffsets = listOf(15, 15, 60))
            val id = repo.saveTask(details, task)
            repo.saveTask(details.copy(title = "Final exam"), task.copy(status = TaskStatus.Completed), id)
            val saved = repo.observeWindow(day, day).first().single()
            assertEquals(id, saved.id)
            assertEquals("Final exam", saved.details.title)
            assertEquals(listOf(15, 60), saved.task?.reminderOffsets)
            assertEquals(module, saved.task?.moduleId)
            assertEquals(TaskPriority.High, saved.task?.priority)
            assertNotNull(saved.task?.completedAt)
            repo.saveTask(saved.details, requireNotNull(saved.task).copy(status = TaskStatus.Pending), id)
            db.scheduleDao().updateSemester(requireNotNull(db.scheduleDao().semester(term)).copy(active = false, archived = true))
            val reopened = repo.observeTasks().first().single()
            assertEquals(TaskStatus.Pending, reopened.task?.status)
            assertNull(reopened.task?.completedAt)
            assertEquals(term, reopened.details.semesterId)
            assertTrue(repo.delete(id))
            assertTrue(repo.observeWindow(day, day).first().isEmpty())
        }
    }
}
