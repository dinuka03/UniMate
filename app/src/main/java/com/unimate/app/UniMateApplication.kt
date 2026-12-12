package com.unimate.app

import android.app.Application
import androidx.room.Room
import com.unimate.app.data.local.MIGRATION_1_2
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.data.repository.CalendarRepository
import com.unimate.app.data.repository.SettingsRepository
import com.unimate.app.data.repository.SemesterRepository
import com.unimate.app.data.repository.SignatureRepository
import com.unimate.app.data.repository.NoticePreferences
import com.unimate.app.feature.reminder.AndroidReminders
import com.unimate.app.feature.reminder.ReminderEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import com.unimate.app.feature.settings.appLanguage
import com.unimate.app.feature.settings.localized
import com.unimate.app.data.local.userPreferences
import com.unimate.app.feature.security.hideNotificationDetails
import com.unimate.app.feature.productivity.observeStudentWidgets

class UniMateApplication : Application() {
    private val database by lazy {
        Room.databaseBuilder(this, UniMateDatabase::class.java, "unimate.db")
            .addMigrations(MIGRATION_1_2)
            .build()
    }

    val recoveryReady = MutableStateFlow<Boolean?>(null)
    @Volatile var languageOverride: String? = null
        private set
    suspend fun awaitRecovery() { check(recoveryReady.first { it != null } == true) }
    val appLock by lazy { com.unimate.app.feature.security.AppLock(this) }
    val backupScheduleFailed = MutableStateFlow(false)
    @Volatile var privateNotificationText = true
        private set
    val backups by lazy { com.unimate.app.feature.transfer.BackupRepository(this, database) }
    val scheduleRepository by lazy { com.unimate.app.data.repository.ScheduleRepository(database,calendarRepository) }
    val analyticsPreferences by lazy { com.unimate.app.data.repository.AnalyticsPreferences(this) }
    val attendanceRepository by lazy { com.unimate.app.data.repository.AttendanceRepository(database, scheduleRepository) }
    val signatureRepository by lazy { SignatureRepository(database, scheduleRepository) }
    val semesterRepository by lazy { SemesterRepository(database.semesterDao()) }
    val settingsRepository by lazy { SettingsRepository(this) }
    val calendarRepository by lazy { CalendarRepository(database) }
    val reminderScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val androidReminders by lazy { AndroidReminders(this) }
    val reminderEngine by lazy {
        ReminderEngine(database, scheduleRepository, calendarRepository, NoticePreferences(this), androidReminders,
            analytics = analyticsPreferences.values, localizedContext = { localized(languageOverride) })
    }

    override fun onCreate() {
        super.onCreate()
        androidReminders.makeChannels()
        reminderScope.launch {
            try { backups.recoverInterruptedRestore(); recoveryReady.value = true }
            catch (error: Exception) {
                if (error is CancellationException) throw error
                recoveryReady.value = false
            }
        }
        reminderScope.launch { userPreferences.data.collect {
            privateNotificationText = it[hideNotificationDetails] == true
            languageOverride = it[appLanguage]
        } }
        reminderScope.launch { com.unimate.app.feature.transfer.observeBackupSchedule(this@UniMateApplication) }
        reminderScope.launch {
            try {
                awaitRecovery()
                observeStudentWidgets()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                android.util.Log.w("UniMateWidgets", "Widget observation failed", error)
            }
        }
        reminderScope.launch {
            try {
                awaitRecovery()
                attendanceRepository.reconcileLegacy()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                android.util.Log.w("UniMateAttendance", "Could not reconcile legacy responses", error)
            }
        }
        reminderScope.launch {
            try {
                awaitRecovery()
                reminderEngine.observe()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                android.util.Log.w("UniMateReminders", "Reminder observation failed", error)
            }
        }
    }
}
