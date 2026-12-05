package com.unimate.app.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS holiday_catalogs (
                `key` TEXT NOT NULL PRIMARY KEY, year INTEGER NOT NULL, sourceName TEXT NOT NULL,
                sourceUrl TEXT NOT NULL, verifiedDay INTEGER NOT NULL, bundled INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_holiday_catalogs_year ON holiday_catalogs (year)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS calendar_events (
                id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, category TEXT NOT NULL,
                description TEXT NOT NULL, startDay INTEGER NOT NULL, endDay INTEGER NOT NULL,
                lastDay INTEGER NOT NULL, allDay INTEGER NOT NULL, startMinute INTEGER, endMinute INTEGER,
                frequency TEXT NOT NULL, repeatUntilDay INTEGER, status TEXT NOT NULL,
                lectureImpact TEXT NOT NULL, lectureException TEXT NOT NULL, reminderMinutes INTEGER,
                semesterId INTEGER, catalogKey TEXT, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL,
                FOREIGN KEY (semesterId) REFERENCES semesters (id) ON UPDATE NO ACTION ON DELETE SET NULL,
                FOREIGN KEY (catalogKey) REFERENCES holiday_catalogs (`key`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_calendar_events_semesterId ON calendar_events (semesterId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_calendar_events_catalogKey ON calendar_events (catalogKey)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_calendar_events_startDay_lastDay ON calendar_events (startDay, lastDay)")
    }
}
