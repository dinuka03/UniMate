package com.unimate.app.feature.transfer

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import androidx.core.content.FileProvider
import androidx.datastore.preferences.core.stringPreferencesKey
import com.unimate.app.UniMateApplication
import com.unimate.app.data.local.userPreferences
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONObject

class ExportProvider : FileProvider()

internal val automaticChoice = stringPreferencesKey("auto_backup")
private const val AutomaticJob = 8026
private const val Day = 86_400_000L

internal data class AutomaticBackup(val days: Int = 0, val retain: Int = 5) {
    fun encode() = JSONObject().put("days", days).put("retain", retain).toString()
    companion object {
        fun parse(value: String?): AutomaticBackup = runCatching {
            val json = JSONObject(value ?: "{}")
            AutomaticBackup(json.optInt("days").takeIf { it in listOf(0, 1, 7, 30) } ?: 0,
                json.optInt("retain", 5).coerceIn(1, 20))
        }.getOrDefault(AutomaticBackup())
    }
}

internal suspend fun observeBackupSchedule(app: UniMateApplication) {
    val scheduler = app.getSystemService(JobScheduler::class.java)
    app.userPreferences.data.map { AutomaticBackup.parse(it[automaticChoice]) }.distinctUntilChanged().collect { choice ->
        if (choice.days == 0) {
            scheduler.cancel(AutomaticJob)
            app.backupScheduleFailed.value = false
        } else if (scheduler.getPendingJob(AutomaticJob)?.intervalMillis != choice.days * Day) {
            val info = JobInfo.Builder(AutomaticJob, ComponentName(app, BackupJob::class.java))
                .setPeriodic(choice.days * Day).setPersisted(true).setRequiresStorageNotLow(true)
            info.setRequiresBatteryNotLow(true)
            app.backupScheduleFailed.value = runCatching {
                scheduler.schedule(info.build()) != JobScheduler.RESULT_SUCCESS
            }.getOrDefault(true)
        }
    }
}

class BackupJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val app = application as UniMateApplication
        work = app.reminderScope.launch {
            try {
                app.awaitRecovery()
                val choice = AutomaticBackup.parse(app.userPreferences.data.first()[automaticChoice])
                if (choice.days > 0) {
                    val repo = app.backups
                    val bytes = repo.backup()
                    readArchive(bytes, null)
                    repo.writePrivate(File(repo.directory, "auto-${System.currentTimeMillis()}.unimatebackup"), bytes)
                    automaticFiles(repo.directory).drop(choice.retain).forEach(File::delete)
                    repo.markSuccess()
                }
                jobFinished(params, false)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                jobFinished(params, true)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true
    }
}

internal fun automaticFiles(directory: File): List<File> =
    directory.listFiles().orEmpty().filter { it.isFile && it.name.matches(Regex("auto-\\d+\\.unimatebackup")) }
        .sortedByDescending { it.name }
