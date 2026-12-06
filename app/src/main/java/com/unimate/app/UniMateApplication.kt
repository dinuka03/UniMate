package com.unimate.app

import android.app.Application
import androidx.room.Room
import com.unimate.app.data.local.MIGRATION_1_2
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.data.repository.CalendarRepository
import com.unimate.app.data.repository.SettingsRepository
import com.unimate.app.data.repository.SemesterRepository
import com.unimate.app.data.repository.NoticePreferences
import com.unimate.app.feature.reminder.AndroidReminders
import com.unimate.app.feature.reminder.ReminderEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.unimate.app.feature.productivity.observeStudentWidgets

class UniMateApplication : Application() {
    private val database by lazy {
        Room.databaseBuilder(this, UniMateDatabase::class.java, "unimate.db")
            .addMigrations(MIGRATION_1_2)
            .build()
    }

    val scheduleRepository by lazy { com.unimate.app.data.repository.ScheduleRepository(database,calendarRepository) }
    val analyticsPreferences by lazy { com.unimate.app.data.repository.AnalyticsPreferences(this) }
    val attendanceRepository by lazy { com.unimate.app.data.repository.AttendanceRepository(database, scheduleRepository) }
    val semesterRepository by lazy { SemesterRepository(database.semesterDao()) }
    val settingsRepository by lazy { SettingsRepository(this) }
    val calendarRepository by lazy { CalendarRepository(database) }
    val reminderScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val androidReminders by lazy { AndroidReminders(this) }
    val reminderEngine by lazy {
        ReminderEngine(database, scheduleRepository, calendarRepository, NoticePreferences(this), androidReminders,
            analytics = analyticsPreferences.values)
    }

    override fun onCreate() {
        super.onCreate()
        androidReminders.makeChannels()
        reminderScope.launch {
            try {
                observeStudentWidgets()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                android.util.Log.w("UniMateWidgets", "Widget observation failed", error)
            }
        }
        reminderScope.launch {
            try {
                attendanceRepository.reconcileLegacy()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                android.util.Log.w("UniMateAttendance", "Could not reconcile legacy responses", error)
            }
        }
        reminderScope.launch {
            try {
                reminderEngine.observe()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                android.util.Log.w("UniMateReminders", "Reminder observation failed", error)
            }
        }
    }
}
