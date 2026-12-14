package com.unimate.app.feature.transfer

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.unimate.app.R
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.unimate.app.UniMateApplication
import com.unimate.app.data.local.userPreferences
import com.unimate.app.ui.components.Panel
import com.unimate.app.ui.components.ActionRow
import com.unimate.app.ui.components.PrimaryButton
import com.unimate.app.ui.components.SecondaryButton
import com.unimate.app.ui.components.SectionHeader
import com.unimate.app.ui.components.ScreenContent
import java.io.File
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal suspend fun saveDocument(context: Context, uri: Uri, bytes: ByteArray) = withContext(Dispatchers.IO) {
    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
}

internal suspend fun shareDocument(context: Context, name: String, type: String, bytes: ByteArray) {
    val uri = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports")
        check(dir.isDirectory || dir.mkdirs())
        dir.listFiles().orEmpty().filter { it.isFile && it.lastModified() < System.currentTimeMillis() - 86_400_000 }
            .forEach(File::delete)
        val file = File(dir, "${System.currentTimeMillis()}-$name")
        file.writeBytes(bytes)
        FileProvider.getUriForFile(context, "${context.packageName}.exports", file)
    }
    val share = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    share.clipData = ClipData.newUri(context.contentResolver, name, uri)
    context.startActivity(Intent.createChooser(share, name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackupScreen(app: UniMateApplication) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val dateTime = DateFormat.getDateTimeInstance(DateFormat.DEFAULT, DateFormat.DEFAULT, locale)
    val scope = rememberCoroutineScope()
    val repo = app.backups
    val prefs by app.userPreferences.data.collectAsStateWithLifecycle(null)
    val scheduleFailed by app.backupScheduleFailed.collectAsStateWithLifecycle()
    val automatic = AutomaticBackup.parse(prefs?.get(automaticChoice))
    var password by remember { mutableStateOf("") }
    var restoredPassword by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Uri?>(null) }
    var validated by remember { mutableStateOf<ValidatedBackup?>(null) }
    var current by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var payload by remember { mutableStateOf<ByteArray?>(null) }
    var exportName by remember { mutableStateOf("UniMate-${LocalDate.now()}.unimatebackup") }
    var confirmed by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    fun operate(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = ""
        scope.launch {
            try { block() }
            catch (error: Exception) {
                if (error is CancellationException) throw error
                message = context.getString(R.string.release_ui_operation_failed_check_the_file_password_or_available_s)
            } finally { busy = false }
        }
    }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) payload?.let { bytes ->
            operate {
                saveDocument(context, uri, bytes)
                val digest = withContext(Dispatchers.IO) {
                    runCatching { context.contentResolver.openInputStream(uri)?.use { checksum(it.readBounded()) } }.getOrNull()
                }
                check(digest == null || digest == checksum(bytes))
                repo.markSuccess()
                message = context.getString(R.string.release_ui_backup_saved)
            }
        }
        payload = null
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        selected = it
        validated = null
    }
    suspend fun createBytes(): ByteArray {
        val secret = password.takeIf(String::isNotEmpty)?.toCharArray()
        return try {
            require(secret == null || secret.size >= 8)
            repo.backup(secret).also { withContext(Dispatchers.IO) { readArchive(it, secret) } }
        } finally { secret?.fill('\u0000'); password = "" }
    }
    ScreenContent(compact = true) {
        Panel(compact = true) {
            SectionHeader(stringResource(R.string.create_backup))
            Text(stringResource(R.string.signature_backup_content))
            val lastBackup = prefs?.get(repo.lastSuccess)?.let { dateTime.format(Date(it)) } ?: stringResource(R.string.ui_none)
            Text(stringResource(R.string.backup_last_success, lastBackup))
            Text(stringResource(R.string.backup_encryption_guidance))
            OutlinedTextField(password, { password = it.take(128) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.backup_password)) },
                singleLine = true, visualTransformation = PasswordVisualTransformation())
            ActionRow {
                PrimaryButton(stringResource(R.string.save_backup), { operate { payload = createBytes(); create.launch(exportName) } },
                    icon = R.drawable.ic_file, enabled = !busy)
                SecondaryButton(stringResource(R.string.share_backup), { operate {
                    shareDocument(context, exportName, "application/octet-stream", createBytes())
                } }, enabled = !busy)
            }
        }
        Panel(compact = true) {
            SectionHeader(stringResource(R.string.restore_backup))
            PrimaryButton(stringResource(R.string.choose_backup), { open.launch(arrayOf("*/*")) },
                icon = R.drawable.ic_upload, enabled = !busy)
            OutlinedButton(enabled = !busy, onClick = { operate {
                val recovery = withContext(Dispatchers.IO) {
                    repo.directory.listFiles().orEmpty().filter { it.name.matches(Regex("recovery-\\d+\\.unimatebackup")) }
                        .maxByOrNull { it.name }?.readBytes()
                }
                if (recovery == null) message = context.getString(R.string.release_ui_no_recovery_backup_is_available)
                else { payload = recovery; create.launch("UniMate-recovery-${LocalDate.now()}.unimatebackup") }
            } }) { Text(stringResource(R.string.export_recovery)) }
            selected?.let { source ->
                OutlinedTextField(restoredPassword, { restoredPassword = it.take(128) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.restore_password)) },
                    singleLine = true, visualTransformation = PasswordVisualTransformation())
                OutlinedButton(enabled = !busy, onClick = { operate {
                    validated = null
                    val secret = restoredPassword.takeIf(String::isNotEmpty)?.toCharArray()
                    try {
                        val bytes = withContext(Dispatchers.IO) {
                            requireNotNull(context.contentResolver.openInputStream(source)).use { it.readBounded() }
                        }
                        validated = repo.validate(bytes, secret)
                        current = repo.currentCounts()
                    } finally { secret?.fill('\u0000'); restoredPassword = "" }
                } }) { Text(stringResource(R.string.validate_backup)) }
            }
            validated?.let { result ->
                val created = dateTime.format(Date(result.created))
                Text(stringResource(R.string.backup_created, created))
                result.counts.forEach { (name, count) ->
                    Text(if (name == SignatureHistoryTable) stringResource(R.string.signature_backup_counts, current[name] ?: 0, count)
                        else stringResource(R.string.backup_compare_count, stringResource(backupTableLabel(name)), current[name] ?: 0, count))
                }
                Button(enabled = !busy, onClick = { confirmed = true }) { Text(stringResource(R.string.replace_current)) }
            }
        }
        Panel(compact = true) {
            SectionHeader(stringResource(R.string.automatic_backups))
            if (scheduleFailed) Text(stringResource(R.string.backup_automatic_schedule_failed))
            Text(stringResource(R.string.backup_automatic_storage))
            FlowRow {
                listOf(0 to R.string.backup_interval_off, 1 to R.string.cal_repeat_daily,
                    7 to R.string.cal_repeat_weekly, 30 to R.string.cal_repeat_monthly).forEach { (days, label) ->
                    TextButton(enabled = !busy && automatic.days != days, onClick = { operate {
                        app.userPreferences.edit { it[automaticChoice] = automatic.copy(days = days).encode() }
                    } }) { Text(stringResource(label)) }
                }
            }
            val interval = if (automatic.days == 0) stringResource(R.string.backup_interval_off)
                else stringResource(R.string.backup_interval_days, automatic.days)
            Text(stringResource(R.string.backup_interval_value, interval))
            val decrease = stringResource(R.string.backup_decrease_retention)
            val increase = stringResource(R.string.backup_increase_retention)
            Row {
                TextButton(enabled = !busy && automatic.retain > 1, onClick = { operate {
                    app.userPreferences.edit { it[automaticChoice] = automatic.copy(retain = automatic.retain - 1).encode() }
                } }) { Text("−", Modifier.clearAndSetSemantics { contentDescription = decrease }) }
                Text(stringResource(R.string.backup_keep, automatic.retain), Modifier.padding(vertical = 12.dp))
                TextButton(enabled = !busy && automatic.retain < 20, onClick = { operate {
                    app.userPreferences.edit { it[automaticChoice] = automatic.copy(retain = automatic.retain + 1).encode() }
                } }) { Text("+", Modifier.clearAndSetSemantics { contentDescription = increase }) }
            }
            OutlinedButton(enabled = !busy, onClick = { operate {
                val latest = withContext(Dispatchers.IO) { automaticFiles(repo.directory).firstOrNull()?.readBytes() }
                if (latest == null) message = context.getString(R.string.release_ui_no_automatic_backup_is_available)
                else { payload = latest; create.launch(exportName) }
            } }) { Text(stringResource(R.string.export_latest_backup)) }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message)
    }
    if (confirmed) AlertDialog(onDismissRequest = { confirmed = false }, title = { Text(stringResource(R.string.release_ui_replace_current_data)) },
        text = { Text(stringResource(R.string.backup_replace_guidance)) },
        confirmButton = { TextButton(onClick = {
            confirmed = false
            val restore = validated ?: return@TextButton
            operate {
                app.reminderEngine.restoreData({ repo.restore(restore) }, app.androidReminders::clearAfterRestore)
                validated = null
                selected = null
                message = context.getString(R.string.release_ui_restore_complete_a_recovery_backup_is_stored_on_this_de)
            }
        }) { Text(stringResource(R.string.restore_action)) } }, dismissButton = { TextButton(onClick = { confirmed = false }) { Text(stringResource(R.string.transfer_cancel)) } })
}

private fun backupTableLabel(name: String): Int = when (name) {
    "semesters" -> R.string.signature_all_semesters
    "holiday_catalogs" -> R.string.backup_holiday_catalogues
    "timetable_versions" -> R.string.backup_timetable_versions
    "modules" -> R.string.ui_all_modules
    "calendar_events" -> R.string.cal_tab_events
    "session_rules" -> R.string.backup_session_rules
    "lecture_occurrences" -> R.string.backup_lecture_occurrences
    "schedule_overrides" -> R.string.backup_schedule_overrides
    "lecture_responses" -> R.string.backup_lecture_responses
    "attendance_history" -> R.string.export_attendance_history
    "reminder_deliveries" -> R.string.backup_reminder_deliveries
    else -> R.string.ui_unknown
}
