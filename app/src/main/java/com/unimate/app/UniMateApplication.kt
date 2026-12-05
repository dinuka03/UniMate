package com.unimate.app

import android.app.Application
import androidx.room.Room
import com.unimate.app.data.local.MIGRATION_1_2
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.data.repository.CalendarRepository
import com.unimate.app.data.repository.SettingsRepository
import com.unimate.app.data.repository.SemesterRepository

class UniMateApplication : Application() {
    private val database by lazy {
        Room.databaseBuilder(this, UniMateDatabase::class.java, "unimate.db")
            .addMigrations(MIGRATION_1_2)
            .build()
    }

    val scheduleRepository by lazy { com.unimate.app.data.repository.ScheduleRepository(database,calendarRepository) }
    val semesterRepository by lazy { SemesterRepository(database.semesterDao()) }
    val settingsRepository by lazy { SettingsRepository(this) }
    val calendarRepository by lazy { CalendarRepository(database) }
}
