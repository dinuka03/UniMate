package com.unimate.app

import android.app.Application
import androidx.room.Room
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.data.repository.SettingsRepository
import com.unimate.app.data.repository.SemesterRepository

class UniMateApplication : Application() {
    private val database by lazy {
        Room.databaseBuilder(this, UniMateDatabase::class.java, "unimate.db").build()
    }

    val semesterRepository by lazy { SemesterRepository(database.semesterDao()) }
    val settingsRepository by lazy { SettingsRepository(this) }
}
