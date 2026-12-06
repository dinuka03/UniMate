package com.unimate.app.feature.transfer

import android.content.Context
import android.database.Cursor
import android.content.ContentValues
import androidx.datastore.preferences.core.*
import androidx.room.Room
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.unimate.app.BuildConfig
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.data.local.userPreferences
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private val tables = listOf("semesters", "holiday_catalogs", "timetable_versions", "modules", "calendar_events",
    "session_rules", "lecture_occurrences", "schedule_overrides", "lecture_responses", "attendance_history", "reminder_deliveries")
private val stringSettings = listOf("theme_mode", "notification_settings", "attendance_analytics", "app_language", "auto_backup")
private val boolSettings = listOf("onboarding_complete", "hide_notification_details", "hide_widget_details")

class ValidatedBackup internal constructor(internal val document: JSONObject, val created: Long, val counts: Map<String, Int>)

class BackupRepository(private val context: Context, private val database: UniMateDatabase,
    val directory: File = File(context.noBackupFilesDir, "unimate-backups"),
) {
    private val mutex = Mutex()
    private val settings = context.userPreferences
    private val restoreJournal get() = android.util.AtomicFile(File(directory, "restore-pending"))
    val lastSuccess = longPreferencesKey("last_backup_success")

    suspend fun backup(password: CharArray? = null): ByteArray = withContext(Dispatchers.IO) {
        mutex.withLock { encode(snapshot(), password) }
    }

    suspend fun markSuccess() = settings.edit { it[lastSuccess] = System.currentTimeMillis() }

    suspend fun currentCounts(): Map<String, Int> = withContext(Dispatchers.IO) {
        database.withTransaction {
            tables.associateWith { table ->
                database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM `$table`").use { cursor ->
                    check(cursor.moveToFirst())
                    cursor.getInt(0)
                }
            }
        }
    }

    suspend fun validate(bytes: ByteArray, password: CharArray?): ValidatedBackup = withContext(Dispatchers.IO) {
        val (manifest, data) = readArchive(bytes, password)
        val doc = parseBackupObject(data)
        val records = doc.getJSONObject("records")
        val prefs = doc.getJSONObject("preferences")
        require(records.keys().asSequence().toSet() == tables.toSet())
        validatePreferences(prefs)
        val counts = tables.associateWith { records.getJSONArray(it).length() }
        val expected = manifest.getJSONObject("counts")
        require(counts.all { (table, size) -> size == expected.getInt(table) })
        val staged = Room.inMemoryDatabaseBuilder(context, UniMateDatabase::class.java).build()
        try { replace(staged, records) } finally { staged.close() }
        ValidatedBackup(doc, manifest.getLong("created"), counts)
    }

    suspend fun recoverInterruptedRestore() = withContext(Dispatchers.IO) {
        mutex.withLock {
            val bytes = try { restoreJournal.openRead().use { it.readBounded() } }
            catch (failure: java.io.FileNotFoundException) {
                if (restoreJournal.baseFile.exists()) throw failure
                return@withLock
            }
            val previous = parseBackupObject(readArchive(bytes, null).second)
            replace(database, previous.getJSONObject("records"))
            restorePreferences(previous.getJSONObject("preferences"))
            restoreJournal.delete()
        }
    }

    suspend fun restore(backup: ValidatedBackup): File = withContext(Dispatchers.IO) {
        mutex.withLock {
            val previous = snapshot()
            val recovery = File(directory, "recovery-${System.currentTimeMillis()}.unimatebackup")
            val previousBytes = encode(previous, null)
            writePrivate(recovery, previousBytes)
            check(recovery.inputStream().use { checksum(it.readBounded()) } == checksum(previousBytes))
            withContext(NonCancellable) {
                writePrivate(restoreJournal.baseFile, previousBytes)
                check(restoreJournal.openRead().use { checksum(it.readBounded()) } == checksum(previousBytes))
                try {
                    replace(database, backup.document.getJSONObject("records"))
                    restorePreferences(backup.document.getJSONObject("preferences"))
                } catch (error: Exception) {
                    replace(database, previous.getJSONObject("records"))
                    restorePreferences(previous.getJSONObject("preferences"))
                    restoreJournal.delete()
                    throw error
                }
                restoreJournal.delete()
            }
            recovery
        }
    }

    internal fun writePrivate(target: File, bytes: ByteArray) {
        check(directory.isDirectory || directory.mkdirs())
        val atomic = android.util.AtomicFile(target)
        val stream = atomic.startWrite()
        try {
            stream.write(bytes)
            atomic.finishWrite(stream)
        } catch (failure: Exception) {
            atomic.failWrite(stream)
            throw failure
        }
    }

    private suspend fun snapshot(): JSONObject = database.withTransaction {
        val db = database.openHelper.readableDatabase
        val rows = JSONObject()
        for (table in tables) {
            val array = JSONArray()
            db.query("SELECT * FROM `$table`").use { cursor ->
                while (cursor.moveToNext()) {
                    val row = JSONObject()
                    cursor.columnNames.forEachIndexed { index, column ->
                        val value = when (cursor.getType(index)) {
                            Cursor.FIELD_TYPE_NULL -> JSONObject.NULL
                            Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(index)
                            Cursor.FIELD_TYPE_STRING -> cursor.getString(index)
                            else -> error("Unsupported backup field")
                        }
                        row.put(column, value)
                    }
                    array.put(row)
                }
            }
            rows.put(table, array)
        }
        val prefs = settings.data.first()
        JSONObject().put("records", rows).put("preferences", JSONObject().apply {
            stringSettings.forEach { key -> prefs[stringPreferencesKey(key)]?.let { put(key, it) } }
            boolSettings.forEach { key -> prefs[booleanPreferencesKey(key)]?.let { put(key, it) } }
        })
    }

    private fun encode(snapshot: JSONObject, password: CharArray?): ByteArray {
        val data = snapshot.toString().toByteArray()
        val manifest = JSONObject().put("format", 1).put("schema", 6).put("appVersion", BuildConfig.VERSION_NAME)
            .put("created", System.currentTimeMillis()).put("sha256", checksum(data))
            .put("encryption", if (password == null) "none" else "AES-256-GCM/PBKDF2-SHA256")
            .put("counts", JSONObject().apply {
                tables.forEach { put(it, snapshot.getJSONObject("records").getJSONArray(it).length()) }
            })
        return writeArchive(manifest, data, password)
    }

    private suspend fun restorePreferences(prefs: JSONObject) {
        settings.edit { current ->
            stringSettings.forEach { name ->
                val key = stringPreferencesKey(name)
                if (prefs.has(name)) current[key] = prefs.getString(name) else current.remove(key)
            }
            boolSettings.forEach { name ->
                val key = booleanPreferencesKey(name)
                if (prefs.has(name)) current[key] = prefs.getBoolean(name) else current.remove(key)
            }
        }
    }

    private fun validatePreferences(prefs: JSONObject) {
        require(prefs.keys().asSequence().all { it in stringSettings || it in boolSettings })
        stringSettings.filter(prefs::has).forEach { require(prefs.get(it) is String) }
        boolSettings.filter(prefs::has).forEach { require(prefs.get(it) is Boolean) }
        listOf("notification_settings", "attendance_analytics", "auto_backup").filter(prefs::has).forEach {
            val value = prefs.getString(it)
            requireBoundedJson(value)
            JSONObject(value)
        }
    }

    private suspend fun replace(target: UniMateDatabase, records: JSONObject) = target.withTransaction {
        val db = target.openHelper.writableDatabase
        for (table in tables.asReversed()) db.execSQL("DELETE FROM `$table`")
        for (table in tables) {
            val schema = db.query("PRAGMA table_info(`$table`)").use { cursor ->
                buildMap {
                    while (cursor.moveToNext()) put(cursor.getString(1), cursor.getString(2))
                }
            }
            val rows = records.getJSONArray(table)
            require(rows.length() <= 100_000)
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                require(row.keys().asSequence().toSet() == schema.keys)
                val values = ContentValues(schema.size)
                for ((column, type) in schema) {
                    val value = row.get(column)
                    when {
                        value == JSONObject.NULL -> values.putNull(column)
                        type == "INTEGER" && (value is Int || value is Long) -> {
                            val integer = (value as Number).toLong()
                            if (column in setOf("id", "semesterId", "moduleId", "versionId") && table != "attendance_history") require(integer > 0)
                            if (column in setOf("startDay", "endDay", "lastDay", "repeatUntilDay", "verifiedDay")) {
                                require(LocalDate.ofEpochDay(integer).year in 1900..2100)
                            }
                            values.put(column, integer)
                        }
                        type == "TEXT" && value is String -> {
                            require(value.length <= 100_000 && '\u0000' !in value)
                            validateText(table, column, value)
                            values.put(column, value)
                        }
                        else -> error("Invalid backup field")
                    }
                }
                db.insert(table, android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT, values)
            }
        }
        db.query("PRAGMA foreign_key_check").use { check(!it.moveToFirst()) { "Broken backup references." } }
        db.query("SELECT COUNT(*) FROM semesters WHERE active = 1").use { check(it.moveToFirst() && it.getInt(0) <= 1) }
        db.query("SELECT COUNT(*) FROM calendar_events e JOIN modules m ON m.moduleId = e.taskModuleId " +
            "WHERE e.semesterId IS NULL OR e.semesterId != m.semesterId")
            .use { check(it.moveToFirst() && it.getInt(0) == 0) }
        db.query("SELECT COUNT(*) FROM calendar_events WHERE endDay < startDay OR " +
            "(allDay = 0 AND (startMinute IS NULL OR endMinute IS NULL OR startMinute NOT BETWEEN 0 AND 1439 OR endMinute NOT BETWEEN 0 AND 1439 OR (startDay = endDay AND startMinute >= endMinute))) OR " +
            "(taskStatus IS NOT NULL AND (taskPriority IS NULL OR frequency != 'NONE'))")
            .use { check(it.moveToFirst() && it.getInt(0) == 0) }
    }

    private fun validateText(table: String, column: String, value: String) {
        when {
            column in setOf("occurrenceId", "id", "ruleId", "key", "catalogKey") -> require(value.isNotBlank() && value.length <= 512)
            column == "zone" -> ZoneId.of(value)
            column in setOf("originalDay", "day", "semesterStart", "semesterEnd", "effective") ||
                table == "semesters" && column in setOf("start", "end") ->
                require(LocalDate.parse(value).year in 1900..2100)
            column in setOf("newStart", "newEnd") || table != "semesters" && column in setOf("start", "end") ->
                LocalTime.parse(value)
            table == "calendar_events" && column == "category" -> com.unimate.app.domain.calendar.EventCategory.valueOf(value)
            table == "calendar_events" && column == "status" -> com.unimate.app.domain.calendar.EventStatus.valueOf(value)
            table == "calendar_events" && column == "taskStatus" -> com.unimate.app.domain.calendar.TaskStatus.valueOf(value)
            table == "calendar_events" && column == "taskPriority" -> com.unimate.app.domain.calendar.TaskPriority.valueOf(value)
            table == "calendar_events" && column == "frequency" -> com.unimate.app.domain.calendar.RepeatFrequency.valueOf(value)
            table == "calendar_events" && column == "lectureImpact" -> com.unimate.app.domain.calendar.LectureImpact.valueOf(value)
            column == "disposition" -> com.unimate.app.domain.attendance.Disposition.valueOf(value)
            column == "timing" -> require(value.split('/').let { it.size == 2 && it.all { part -> part.toLongOrNull() != null } })
            table == "calendar_events" && column == "taskOffsets" && value.isNotEmpty() ->
                require(value.split(',').let { it.size <= 10 && it.all { part -> part.toIntOrNull()?.let { offset -> offset in 0..525_600 } == true } })
        }
    }
}
