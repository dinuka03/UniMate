package com.unimate.app.data

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.unimate.app.data.local.MIGRATION_1_2
import com.unimate.app.data.local.UniMateDatabase
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AllLegacySchemasTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun populatedVersionsOneThroughSixUpgradeWithoutInferredSignatures() {
        for (version in 1..6) verifyUpgrade(version)
    }

    private fun verifyUpgrade(version: Int) {
        val name = "legacy-$version-${UUID.randomUUID()}.db"
        val asset = "com.unimate.app.data.local.UniMateDatabase/$version.json"
        val schema = JSONObject(instrumentation.context.assets.open(asset).bufferedReader().use { it.readText() })
            .getJSONObject("database")
        val path = "${'$'}{TABLE_NAME}"
        val config = SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
            .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                override fun onConfigure(db: SupportSQLiteDatabase) {
                    db.setForeignKeyConstraintsEnabled(true)
                }
                override fun onCreate(db: SupportSQLiteDatabase) {
                    val entities = schema.getJSONArray("entities")
                    for (index in 0 until entities.length()) {
                        val entity = entities.getJSONObject(index)
                        val table = entity.getString("tableName")
                        db.execSQL(entity.getString("createSql").replace(path, table))
                        entity.optJSONArray("indices")?.let { indices ->
                            for (i in 0 until indices.length()) {
                                db.execSQL(indices.getJSONObject(i).getString("createSql").replace(path, table))
                            }
                        }
                    }
                    val setup = schema.getJSONArray("setupQueries")
                    for (index in 0 until setup.length()) db.execSQL(setup.getString(index))
                    populate(db, version)
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
                    error("Fixture must be upgraded by Room")
            }).build()
        try {
            FrameworkSQLiteOpenHelperFactory().create(config).use { it.writableDatabase }
            val room = Room.databaseBuilder(context, UniMateDatabase::class.java, name).addMigrations(MIGRATION_1_2).build()
            try {
                val upgraded = room.openHelper.writableDatabase
                assertEquals("version from $version", 7, upgraded.version)
                assertEquals("signatures from $version", "0", scalar(upgraded, "SELECT count(*) FROM signature_history"))
                upgraded.query("PRAGMA foreign_key_check").use { assertFalse("foreign keys from $version", it.moveToFirst()) }
                assertEquals("Current fixture", scalar(upgraded, "SELECT name FROM semesters WHERE id=10"))
                assertEquals("Archived fixture", scalar(upgraded, "SELECT name FROM semesters WHERE id=11"))
                if (version >= 2) {
                    assertEquals("Fixture event", scalar(upgraded, "SELECT title FROM calendar_events WHERE id='fixture-event'"))
                    assertEquals("fixture", scalar(upgraded, "SELECT catalogKey FROM calendar_events WHERE id='fixture-event'"))
                }
                if (version >= 3) {
                    assertEquals("fixture-slot", scalar(upgraded, "SELECT occurrenceId FROM lecture_occurrences"))
                    assertEquals("2", scalar(upgraded, "SELECT count(*) FROM timetable_versions"))
                    assertEquals("1", scalar(upgraded, "SELECT archived FROM semesters WHERE id=11"))
                }
                if (version >= 4) {
                    assertEquals("yes", scalar(upgraded, "SELECT actual FROM lecture_responses WHERE occurrenceId='fixture-slot'"))
                    assertEquals("2", scalar(upgraded, "SELECT attempts FROM reminder_deliveries"))
                }
                if (version >= 5) assertEquals("fixture reason", scalar(upgraded, "SELECT actualNote FROM attendance_history"))
            } finally { room.close() }
        } finally { context.deleteDatabase(name) }
    }

    private fun scalar(db: SupportSQLiteDatabase, query: String): String =
        db.query(query).use { cursor ->
            check(cursor.moveToFirst())
            cursor.getString(0).also { assertFalse("unexpected duplicate rows", cursor.moveToNext()) }
        }

    private fun populate(db: SupportSQLiteDatabase, version: Int) {
        db.execSQL("INSERT INTO semesters(id,name) VALUES(10,'Current fixture'), (11,'Archived fixture')")
        if (version >= 2) {
            db.execSQL("INSERT INTO holiday_catalogs VALUES('fixture',2027,'Local fixture','',20820,0)")
            db.execSQL("INSERT INTO calendar_events(id,title,category,description,startDay,endDay,lastDay,allDay,frequency,status,lectureImpact,lectureException,semesterId,catalogKey,createdAt,updatedAt) VALUES('fixture-event','Fixture event','PUBLIC_HOLIDAY','',20820,20820,20820,1,'NONE','SCHEDULED','UNSPECIFIED','',10,'fixture',1,2)")
        }
        if (version >= 3) {
            db.execSQL("UPDATE semesters SET active=1 WHERE id=10")
            db.execSQL("UPDATE semesters SET archived=1 WHERE id=11")
            db.execSQL("INSERT INTO timetable_versions VALUES(20,10,'2027-01-01','Manual','v1',1,'2027-01-01','2027-07-01'), (21,10,'2027-02-01','Manual','v2',2,'2027-01-01','2027-07-01')")
            db.execSQL("INSERT INTO modules VALUES(30,10,'CS100')")
            db.execSQL("INSERT INTO session_rules VALUES(20,30,'fixture-rule','CS100','Fixture module','','',1,'08:00','09:00','','Lecture','Online','G1','Weekly','','',1)")
            db.execSQL("INSERT INTO lecture_occurrences VALUES('fixture-slot',20,'fixture-rule','2027-01-04')")
        }
        if (version >= 4) {
            db.execSQL("INSERT INTO lecture_responses VALUES('fixture-slot','1000/2000',2,'on','yes','yes','','','','','','')")
            db.execSQL("INSERT INTO reminder_deliveries VALUES('fixture-delivery','fixture-slot','Fixture notice','Attendance',1,2,2,NULL,'Completed',2)")
        }
        if (version >= 5) {
            db.execSQL("INSERT INTO attendance_history VALUES(40,'fixture-slot','Correction',3,10,30,'CS100','Fixture module','2027-01-04','2027-01-04','08:00','09:00','1000/2000','Lecture','Online','','Scheduled','on','yes','yes','','','','','','fixture reason')")
        }
    }
}
