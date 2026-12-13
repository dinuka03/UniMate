package com.unimate.app.feature.transfer

import android.graphics.pdf.PdfRenderer
import android.database.sqlite.SQLiteConstraintException
import android.os.ParcelFileDescriptor
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.unimate.app.data.local.AttendanceRevision
import com.unimate.app.data.local.AttendanceSlot
import com.unimate.app.data.local.SemesterEntity
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.data.local.LectureResponse
import com.unimate.app.data.local.SignatureStatus
import com.unimate.app.data.local.userPreferences
import com.unimate.app.data.repository.AnalyticsPreferences
import com.unimate.app.data.repository.CalendarRepository
import com.unimate.app.data.repository.ScheduleRepository
import com.unimate.app.data.repository.SignatureRepository
import com.unimate.app.data.repository.SignatureTargetsPreference
import com.unimate.app.data.repository.attendanceSlot
import com.unimate.app.domain.analytics.ReportFilter
import com.unimate.app.domain.analytics.ReportRow
import com.unimate.app.domain.analytics.SubjectKey
import com.unimate.app.domain.attendance.AttendanceDecision
import com.unimate.app.domain.attendance.Disposition
import com.unimate.app.domain.calendar.AcademicTask
import com.unimate.app.domain.calendar.EventCategory
import com.unimate.app.domain.calendar.EventDetails
import com.unimate.app.domain.reminder.Answers
import com.unimate.app.domain.timetable.ScheduleDraft
import com.unimate.app.domain.timetable.SessionRule
import com.unimate.app.feature.reports.AnalyticsState
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class BackupAndroidTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val day = LocalDate.of(2027, 2, 1)
    private val signatureKey = stringPreferencesKey(SignatureTargetsPreference)
    private val ended = Instant.parse("2027-02-01T11:00:00Z").toEpochMilli()

    private suspend fun signatureFixture(db: UniMateDatabase, calendar: CalendarRepository): Pair<Long, String> {
        val clock = Clock.fixed(Instant.parse("2027-02-01T08:00:00Z"), ZoneOffset.UTC)
        val schedule = ScheduleRepository(db, calendar, clock)
        val term = schedule.activate(ScheduleDraft(name = "Archived fixture", start = day.toString(), end = day.toString(), zone = "UTC",
            rules = listOf(SessionRule(code = "FIX101", weekday = day.dayOfWeek.value, start = "09:00", end = "10:00"))))
        val slot = schedule.schedule(term).first().single()
        val id = slot.row.occurrenceId
        db.reminderDao().saveResponse(LectureResponse(id, slot.attendanceSlot(ZoneOffset.UTC).timing,
            Answers(availability = "on", actual = "no"), ended))
        val signatures = SignatureRepository(db, schedule)
        assertTrue(signatures.save(requireNotNull(signatures.record(term, id, ended)), SignatureStatus.SIGNED, ended))
        assertTrue(signatures.save(requireNotNull(signatures.record(term, id, ended)), SignatureStatus.NOT_APPLICABLE, ended + 1, "Synthetic note"))
        schedule.archive(term, true)
        return term to id
    }

    @Test fun failedRecoveryWriteAndFailedReplacementPreserveExistingRecords() = runBlocking {
        val existing = Room.inMemoryDatabaseBuilder(context, UniMateDatabase::class.java).build()
        val incoming = Room.inMemoryDatabaseBuilder(context, UniMateDatabase::class.java).build()
        val recoveryDirectory = File(context.cacheDir, "restore-acceptance-${System.nanoTime()}")
        val blockedLocation = File.createTempFile("recovery-location", ".tmp", context.cacheDir)
        try {
            val (_, occurrence) = signatureFixture(existing, CalendarRepository(existing))
            val repository = BackupRepository(context, existing, recoveryDirectory)
            val previous = readArchive(repository.backup(), null).second
            val replacementName = "Synthetic incoming semester"
            incoming.scheduleDao().insertSemester(SemesterEntity(name = replacementName))
            val replacement = repository.validate(BackupRepository(context, incoming).backup(), null)

            val blocked = BackupRepository(context, existing, blockedLocation)
            assertTrue(runCatching { blocked.restore(replacement) }.exceptionOrNull() is IllegalStateException)
            assertArrayEquals(previous, readArchive(repository.backup(), null).second)

            existing.openHelper.writableDatabase.execSQL(
                """CREATE TRIGGER fail_replacement BEFORE INSERT ON semesters
                    WHEN NEW.name = '$replacementName'
                    BEGIN SELECT RAISE(ABORT, 'synthetic replacement failure'); END""",
            )
            assertTrue(runCatching { repository.restore(replacement) }.exceptionOrNull() is SQLiteConstraintException)
            assertArrayEquals(previous, readArchive(repository.backup(), null).second)
            assertEquals("no", existing.reminderDao().response(occurrence)?.answers?.actual)
            assertFalse(File(recoveryDirectory, "restore-pending").exists())
            val recovery = recoveryDirectory.listFiles().orEmpty().single { it.name.endsWith(".unimatebackup") }
            assertArrayEquals(previous, readArchive(recovery.readBytes(), null).second)
        } finally {
            existing.close()
            incoming.close()
            recoveryDirectory.deleteRecursively()
            blockedLocation.delete()
        }
    }

    @Test fun encryptedRoundTripPreservesArchivedSemesterCalendarIdsAndCorrections() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, UniMateDatabase::class.java).build()
        val prefs = context.userPreferences
        val language = stringPreferencesKey("app_language")
        val previousLanguage = prefs.data.first()[language]
        val previousTargets = prefs.data.first()[signatureKey]
        val password = java.util.UUID.randomUUID().toString().toCharArray()
        try {
            prefs.edit { it.remove(signatureKey) }
            val repo = BackupRepository(context, db)
            val calendar = CalendarRepository(db)
            val (term, occurrence) = signatureFixture(db, calendar)
            val expectedHistory = db.signatureDao().history(occurrence).first()
            val module = db.scheduleDao().observeModules().first().single().moduleId
            val analyticsPreferences = AnalyticsPreferences(context)
            analyticsPreferences.saveSignatureTarget(term, SubjectKey(term, module), 9300)
            val expectedTargets = prefs.data.first()[signatureKey]
            val task = calendar.saveTask(EventDetails("Fixture exam", day, category = EventCategory.EXAMINATION,
                semesterId = term), AcademicTask())
            val date = day.toString()
            db.attendanceDao().append(AttendanceRevision(occurrenceId = "fixture",
                slot = AttendanceSlot(term, 1, "CS101", "Networks", date, date, "09:00", "10:00", "1/2",
                    "Lecture", "Physical", "Room", "Scheduled"), answers = Answers(actual = "no", actualReason = "Illness"),
                source = "Correction", recordedAt = 10))
            prefs.edit { it[language] = "si" }
            val bytes = repo.backup(password)
            assertTrue(runCatching { repo.validate(bytes, (password + 'x')) }.isFailure)
            val corrupted = bytes.copyOf().apply { this[lastIndex] = (this[lastIndex].toInt() xor 1).toByte() }
            assertTrue(runCatching { repo.validate(corrupted, password) }.isFailure)
            val validated = repo.validate(bytes, password)
            calendar.delete(task)
            db.openHelper.writableDatabase.execSQL("DELETE FROM signature_history")
            prefs.edit { it[language] = "en"; it.remove(signatureKey) }
            var recovery: File? = null
            try {
                recovery = repo.restore(validated)
                assertEquals(task, calendar.observeTasks().first().single().id)
                assertTrue(db.semesterDao().observeSemesters().first().single().archived)
                assertEquals("Illness", db.attendanceDao().last("fixture")?.answers?.actualReason)
                assertEquals("si", prefs.data.first()[language])
                assertEquals(expectedHistory, db.signatureDao().history(occurrence).first())
                assertEquals("no", db.reminderDao().response(occurrence)?.answers?.actual)
                assertEquals(expectedTargets, prefs.data.first()[signatureKey])
                assertEquals(9300, analyticsPreferences.signatureTargets.first().target(term, SubjectKey(term, module)))
                assertTrue(recovery.exists())
            } finally { recovery?.delete() }
        } finally {
            password.fill('\u0000')
            prefs.edit {
                if (previousLanguage == null) it.remove(language) else it[language] = previousLanguage
                if (previousTargets == null) it.remove(signatureKey) else it[signatureKey] = previousTargets
            }
            db.close()
        }
    }

    @Test fun oldBackupsAndRecoveryJournalsCreateNoSignaturesAndInvalidReferencesAreRejected() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, UniMateDatabase::class.java).build()
        val directory = kotlin.io.path.createTempDirectory(context.cacheDir.toPath()).toFile()
        val prefs = context.userPreferences
        val previousTargets = prefs.data.first()[signatureKey]
        try {
            prefs.edit { it.remove(signatureKey) }
            val repo = BackupRepository(context, db, directory)
            val (term, id) = signatureFixture(db, CalendarRepository(db))
            AnalyticsPreferences(context).saveSignatureTarget(term, null, 9000)
            val (manifest, bytes) = readArchive(repo.backup(), null)
            val doc = parseBackupObject(bytes)
            val records = doc.getJSONObject("records")
            val signature = records.getJSONArray(SignatureHistoryTable).getJSONObject(0)
            val correctVersion = signature.getLong("versionId")
            signature.put("versionId", Long.MAX_VALUE)
            val malformed = doc.toString().toByteArray()
            assertTrue(runCatching { repo.validate(writeArchive(manifest.put("sha256", checksum(malformed)), malformed, null), null) }.isFailure)
            signature.put("versionId", correctVersion)
            // A superseded lecture can lose its live row while its version, rule, and audit remain.
            db.openHelper.writableDatabase.execSQL("DELETE FROM lecture_occurrences")
            assertEquals(2, repo.validate(repo.backup(), null).counts[SignatureHistoryTable])

            manifest.put("schema", LegacyBackupSchema).getJSONObject("counts").remove(SignatureHistoryTable)
            records.remove(SignatureHistoryTable)
            doc.getJSONObject("preferences").remove(SignatureTargetsPreference)
            val oldData = doc.toString().toByteArray()
            val old = writeArchive(manifest.put("sha256", checksum(oldData)), oldData, null)
            val legacy = repo.validate(old, null)
            assertEquals(0, legacy.counts[SignatureHistoryTable])
            val rollback = repo.restore(legacy)
            assertTrue(db.signatureDao().history(id).first().isEmpty())
            assertEquals("no", db.reminderDao().response(id)?.answers?.actual)
            assertEquals(8000, AnalyticsPreferences(context).signatureTargets.first().target(term))
            assertEquals(2, repo.validate(rollback.readBytes(), null).counts[SignatureHistoryTable])
            repo.writePrivate(File(directory, "restore-pending"), rollback.readBytes())
            repo.recoverInterruptedRestore()
            assertEquals(2, db.signatureDao().history(id).first().size)
            assertEquals(9000, AnalyticsPreferences(context).signatureTargets.first().target(term))
            repo.writePrivate(File(directory, "restore-pending"), old)
            repo.recoverInterruptedRestore()
            assertTrue(db.signatureDao().history(id).first().isEmpty())
            assertEquals("no", db.reminderDao().response(id)?.answers?.actual)
        } finally {
            prefs.edit { if (previousTargets == null) it.remove(signatureKey) else it[signatureKey] = previousTargets }
            directory.listFiles().orEmpty().forEach(File::delete)
            directory.delete()
            db.close()
        }
    }

    @Test fun archiveRejectsUnexpectedEntriesAndUnsupportedVersion() = runBlocking {
        val malicious = ByteArrayOutputStream()
        ZipOutputStream(malicious).use { zip ->
            zip.putNextEntry(ZipEntry("../records.json"))
            zip.write("fixture".toByteArray())
            zip.closeEntry()
        }
        assertTrue(runCatching { readArchive(malicious.toByteArray(), null) }.isFailure)
        val db = Room.inMemoryDatabaseBuilder(context, UniMateDatabase::class.java).build()
        try {
            val repo = BackupRepository(context, db)
            val (manifest, data) = readArchive(repo.backup(), null)
            assertTrue(runCatching { repo.validate(writeArchive(manifest.put("schema", 99), data, null), null) }.isFailure)
            assertTrue(runCatching { repo.validate(writeArchive(manifest.put("schema", 6), data + 0.toByte(), null), null) }.isFailure)
        } finally { db.close() }
    }

    @Test fun interruptedRestoreJournalRecoversPreviousRecords() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, UniMateDatabase::class.java).build()
        val directory = kotlin.io.path.createTempDirectory(context.cacheDir.toPath()).toFile()
        try {
            val repo = BackupRepository(context, db, directory)
            val calendar = CalendarRepository(db)
            val id = calendar.save(EventDetails("Pre-restore fixture", day))
            repo.writePrivate(File(directory, "restore-pending"), repo.backup())
            calendar.delete(id)
            assertNull(calendar.observeEvent(id).first())
            repo.recoverInterruptedRestore()
            assertEquals("Pre-restore fixture", calendar.observeEvent(id).first()?.details?.title)
            assertFalse(File(directory, "restore-pending").exists())
        } finally {
            directory.listFiles().orEmpty().forEach(File::delete)
            directory.delete()
            db.close()
        }
    }

    @Test fun sanitizedPdfFixturePaginatesAndOpensInAndroidRenderer() {
        val rows = (1..112).map { index -> ReportRow("fixture-$index", SubjectKey(1, 2), "CS101",
            "A sanitized long module label for layout verification", day, 1, 2, "Lecture", "Physical",
            AttendanceDecision(Answers(availability = "on", actual = "yes"), Disposition.Scheduled, true)) }
        val state = AnalyticsState(rows, listOf(SemesterEntity(1, "Fixture term")), now = 3)
        val file = File(context.cacheDir, "phase08-fixture-report.pdf")
        try {
            file.writeBytes(reportPdf(state, ReportFilter(semester = 1), ReportSection.entries.toSet(), false))
            PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { renderer ->
                assertTrue(renderer.pageCount > 1)
                renderer.openPage(0).use { assertEquals(595, it.width) }
            }
        } finally { file.delete() }
    }
}
