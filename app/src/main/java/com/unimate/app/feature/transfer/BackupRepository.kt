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
import com.unimate.app.data.local.SignatureStatus
import com.unimate.app.data.local.userPreferences
import com.unimate.app.data.repository.SignatureTargetsPreference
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

private val legacyTables = listOf("semesters", "holiday_catalogs", "timetable_versions", "modules", "calendar_events",
    "session_rules", "lecture_occurrences", "schedule_overrides", "lecture_responses", "attendance_history", "reminder_deliveries")
internal const val SignatureHistoryTable = "signature_history"
private val tables = legacyTables + SignatureHistoryTable
private val stringSettings = listOf("theme_mode", "notification_settings", "attendance_analytics", "app_language", "auto_backup",
    SignatureTargetsPreference)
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
        val backup = decode(bytes, password)
        val staged = Room.inMemoryDatabaseBuilder(context, UniMateDatabase::class.java).build()
        try { replace(staged, backup.document) } finally { staged.close() }
        backup
    }

    private fun decode(bytes: ByteArray, password: CharArray?): ValidatedBackup {
        val (manifest, data) = readArchive(bytes, password)
        val doc = parseBackupObject(data)
        val records = doc.getJSONObject("records")
        val prefs = doc.getJSONObject("preferences")
        val legacy = manifest.getInt("schema") == LegacyBackupSchema
        val sourceTables = if (legacy) legacyTables else tables
        require(records.keys().asSequence().toSet() == sourceTables.toSet())
        if (legacy) require(!prefs.has(SignatureTargetsPreference))
        validatePreferences(prefs)
        val expected = manifest.getJSONObject("counts")
        require(expected.keys().asSequence().toSet() == sourceTables.toSet())
        require(sourceTables.all { records.getJSONArray(it).length() == expected.getInt(it) })
        if (legacy) records.put(SignatureHistoryTable, JSONArray())
        return ValidatedBackup(doc, manifest.getLong("created"), tables.associateWith { records.getJSONArray(it).length() })
    }

    suspend fun recoverInterruptedRestore() = withContext(Dispatchers.IO) {
        mutex.withLock {
            val bytes = try { restoreJournal.openRead().use { it.readBounded() } }
            catch (failure: java.io.FileNotFoundException) {
                if (restoreJournal.baseFile.exists()) throw failure
                return@withLock
            }
            val previous = decode(bytes, null).document
            replace(database, previous)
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
                    replace(database, backup.document)
                    restorePreferences(backup.document.getJSONObject("preferences"))
                } catch (error: Exception) {
                    replace(database, previous)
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
        val manifest = JSONObject().put("format", 1).put("schema", BackupSchema).put("appVersion", BuildConfig.VERSION_NAME)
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
        listOf("notification_settings", "attendance_analytics", "auto_backup", SignatureTargetsPreference).filter(prefs::has).forEach {
            val value = prefs.getString(it)
            requireBoundedJson(value)
            JSONObject(value)
        }
    }

    private suspend fun replace(target: UniMateDatabase, document: JSONObject) = target.withTransaction {
        val db = target.openHelper.writableDatabase
        val records = document.getJSONObject("records")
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
        validateSignatures(db, document.getJSONObject("preferences"))
    }

    private fun validateSignatures(db: SupportSQLiteDatabase, prefs: JSONObject) {
        val versions = db.query("SELECT id, semesterId FROM timetable_versions").use { cursor ->
            buildMap { while (cursor.moveToNext()) put(cursor.getLong(0), cursor.getLong(1)) }
        }
        val rules = db.query("SELECT versionId, ruleId FROM session_rules").use { cursor ->
            buildSet { while (cursor.moveToNext()) add(cursor.getLong(0) to cursor.getString(1)) }
        }
        db.query("SELECT occurrenceId, versionId, timing, status, correction, note, recordedAt FROM signature_history").use { cursor ->
            while (cursor.moveToNext()) {
                // Superseded occurrences may be gone. Their original version and rule remain in the timetable history.
                val id = cursor.getString(0)
                val version = cursor.getLong(1)
                val day = LocalDate.parse(id.substringAfterLast(':'))
                val rule = id.substringAfter(':').substringBeforeLast(':')
                val semester = requireNotNull(versions[version])
                require(day.year in 1900..2100 && id == "$semester:$rule:$day" && (version to rule) in rules)
                val timing = cursor.getString(2)
                val start = timing.substringBefore('/').toLong()
                val end = timing.substringAfter('/').toLong()
                require(start < end && cursor.getLong(6) >= end && cursor.getLong(4) in 0L..1L && cursor.getString(5).length <= 1000)
                SignatureStatus.valueOf(cursor.getString(3))
            }
        }
        if (!prefs.has(SignatureTargetsPreference)) return
        val targets = JSONObject(prefs.getString(SignatureTargetsPreference))
        require(targets.keys().asSequence().toSet() == setOf("global", "semesters", "modules"))
        fun checkTarget(value: Any) { require(value is Int && value in 1..10_000) }
        checkTarget(targets.get("global"))
        val semesters = db.query("SELECT id FROM semesters").use { cursor ->
            buildSet { while (cursor.moveToNext()) add(cursor.getLong(0).toString()) }
        }
        val modules = db.query("SELECT semesterId, moduleId FROM modules").use { cursor ->
            buildSet { while (cursor.moveToNext()) add("${cursor.getLong(0)}/${cursor.getLong(1)}") }
        }
        for ((scope, keys) in listOf("semesters" to semesters, "modules" to modules)) {
            val configured = targets.getJSONObject(scope)
            configured.keys().forEach { key ->
                require(key in keys)
                checkTarget(configured.get(key))
            }
        }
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
