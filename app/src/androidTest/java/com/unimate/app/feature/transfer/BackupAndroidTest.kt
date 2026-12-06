package com.unimate.app.feature.transfer

import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.unimate.app.data.local.AttendanceRevision
import com.unimate.app.data.local.AttendanceSlot
import com.unimate.app.data.local.SemesterEntity
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.data.local.userPreferences
import com.unimate.app.data.repository.CalendarRepository
import com.unimate.app.domain.analytics.ReportFilter
import com.unimate.app.domain.analytics.ReportRow
import com.unimate.app.domain.analytics.SubjectKey
import com.unimate.app.domain.attendance.AttendanceDecision
import com.unimate.app.domain.attendance.Disposition
import com.unimate.app.domain.calendar.AcademicTask
import com.unimate.app.domain.calendar.EventCategory
import com.unimate.app.domain.calendar.EventDetails
import com.unimate.app.domain.reminder.Answers
import com.unimate.app.feature.reports.AnalyticsState
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class BackupAndroidTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val day = LocalDate.of(2027, 2, 1)

    @Test fun encryptedRoundTripPreservesArchivedSemesterCalendarIdsAndCorrections() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, UniMateDatabase::class.java).build()
        val prefs = context.userPreferences
        val language = stringPreferencesKey("app_language")
        val previousLanguage = prefs.data.first()[language]
        val password = java.util.UUID.randomUUID().toString().toCharArray()
        try {
            val repo = BackupRepository(context, db)
            val calendar = CalendarRepository(db)
            val term = db.scheduleDao().insertSemester(SemesterEntity(name = "Archived fixture", archived = true))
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
            val validated = repo.validate(bytes, password)
            calendar.delete(task)
            prefs.edit { it[language] = "en" }
            var recovery: File? = null
            try {
                recovery = repo.restore(validated)
                assertEquals(task, calendar.observeTasks().first().single().id)
                assertTrue(db.semesterDao().observeSemesters().first().single().archived)
                assertEquals("Illness", db.attendanceDao().last("fixture")?.answers?.actualReason)
                assertEquals("si", prefs.data.first()[language])
                assertTrue(recovery.exists())
            } finally { recovery?.delete() }
        } finally {
            password.fill('\u0000')
            prefs.edit { if (previousLanguage == null) it.remove(language) else it[language] = previousLanguage }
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
