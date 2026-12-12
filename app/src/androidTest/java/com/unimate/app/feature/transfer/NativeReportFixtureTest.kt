package com.unimate.app.feature.transfer

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import com.unimate.app.data.local.SemesterEntity
import com.unimate.app.data.local.SignatureStatus
import com.unimate.app.domain.analytics.SignatureReportRow
import com.unimate.app.feature.settings.localized
import com.unimate.app.domain.analytics.ReportFilter
import com.unimate.app.domain.analytics.ReportRow
import com.unimate.app.domain.analytics.SubjectKey
import com.unimate.app.domain.attendance.AttendanceDecision
import com.unimate.app.domain.attendance.Disposition
import com.unimate.app.domain.reminder.Answers
import com.unimate.app.feature.reports.AnalyticsState
import java.io.File
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class NativeReportFixtureTest {
    @Test fun signatureExportsKeepFiltersCountsUnicodeAndOptionalNotes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext.localized("en")
        val day = LocalDate.of(2027, 2, 1)
        val subject = SubjectKey(7, 8)
        val filter = ReportFilter(7, subject, day, day)
        val label = "=පරීක්ෂණ විෂය"
        val privateNote = "=fixture-secret-note"
        val rows = SignatureStatus.entries.map { SignatureReportRow(subject, label, day, it,
            if (it == SignatureStatus.SIGNED) privateNote else "") } + listOf(
            SignatureReportRow(subject, label, day, null),
            SignatureReportRow(subject, "Outside date", day.plusDays(1), SignatureStatus.SIGNED),
            SignatureReportRow(SubjectKey(7, 9), "Outside module", day, SignatureStatus.SIGNED),
            SignatureReportRow(SubjectKey(6, 8), "Outside semester", day, SignatureStatus.SIGNED),
        )
        val export = SignatureExport(rows, context::getString)
        val state = AnalyticsState(semesters = listOf(SemesterEntity(7, "Fixture term")), now = 1)
        fun csv(type: CsvReport, notes: Boolean = false) =
            reportCsv(state, filter, type, true, emptyList(), null, notes, export).toString(Charsets.UTF_8)
        val totals = csv(CsvReport.SignatureSummary)
        assertTrue(totals.contains("Total,1,1,1,1,50.0"))
        assertTrue(totals.contains("'$label,1,1,1,1,50.0"))
        val history = csv(CsvReport.SignatureRecords)
        assertEquals(5, history.lineSequence().count { it.isNotBlank() })
        for (status in SignatureStatus.entries) assertTrue(history.contains("'$label,${export.status(status)}"))
        assertFalse(history.contains(privateNote))
        assertTrue(csv(CsvReport.SignatureRecords, notes = true).contains("'$privateNote"))
        assertFalse(history.contains("Outside"))
        val sinhala = context.localized("si")
        val translated = reportCsv(state, filter, CsvReport.SignatureRecords, false, emptyList(), null,
            signatures = SignatureExport(rows, sinhala::getString)).toString(Charsets.UTF_8)
        assertTrue(translated.contains("අත්සනේ තත්ත්වය"))
        assertTrue(translated.contains(label))

        val file = File.createTempFile("signature-report-", ".pdf", context.cacheDir)
        try {
            val readablePdfRows = rows.map { if (it.label == label) it.copy(label = "Fixture module") else it }
            val readablePdf = SignatureExport(readablePdfRows, context::getString)
            file.writeBytes(reportPdf(state, filter, setOf(ReportSection.Signatures), false, signatures = readablePdf))
            PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { renderer ->
                assertTrue(renderer.pageCount > 0)
                if (android.os.Build.VERSION.SDK_INT >= 35) {
                    val text = (0 until renderer.pageCount).joinToString(" ") { index ->
                        renderer.openPage(index).use { page -> page.textContents.joinToString(" ") { it.text } }
                    }.replace(Regex("\\s+"), " ")
                    assertTrue(text, text.contains("Personal signature report"))
                    assertTrue(text, text.contains("Signature statistics and statuses"))
                    assertTrue(text, text.contains("50.00%"))
                    assertTrue(text, text.contains("Not Applicable"))
                    assertFalse(text, text.contains(privateNote))
                    assertFalse(text, text.contains("Outside"))
                }
            }
            // PdfRenderer's text extraction truncates this Sinhala fixture. Verify its rendering independently.
            val localizedPdf = SignatureExport(rows, sinhala::getString)
            file.writeBytes(reportPdf(state, filter, setOf(ReportSection.Signatures), false, signatures = localizedPdf))
            PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { renderer ->
                renderer.openPage(0).use { page ->
                    val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                    try {
                        bitmap.eraseColor(android.graphics.Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        assertTrue((64..80).any { y -> (38..400).any { x -> bitmap.getPixel(x, y) != android.graphics.Color.WHITE } })
                    } finally { bitmap.recycle() }
                }
            }
        } finally { file.delete() }
    }

    @Test fun exportsNativeSingleAndMultiPageReportsWithSyntheticUnicodeData() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = requireNotNull(context.getExternalFilesDir("release-qa"))
        val day = LocalDate.of(2027, 2, 1)
        val now = Instant.parse("2027-02-02T12:00:00Z").toEpochMilli()
        val term = SemesterEntity(7, "Archived fixture — පරීක්ෂණ වාරය", archived = true)
        val rows = (1..125).map { index ->
            ReportRow("sample-$index", SubjectKey(7, 8), "CS100",
                "Synthetic long module title with printable Sinhala පරීක්ෂණ විෂය", day,
                now - 10_000 + index, now - 5_000 + index, "Lecture", "Physical",
                AttendanceDecision(Answers(availability = "on", actual = if (index % 5 == 0) "no" else "yes",
                    actualNote = if (index == 5) "Synthetic long personal note. ".repeat(25) else ""),
                    Disposition.Scheduled, true))
        }
        val state = AnalyticsState(rows, listOf(term), now = now, loading = false)
        val scope = ReportFilter(semester = term.id, subject = SubjectKey(term.id, 8), from = day, through = day)
        val pdf = File(folder, "native-attendance.pdf")
        pdf.writeBytes(reportPdf(state, scope, ReportSection.entries.toSet(), true, true))
        val csv = reportCsv(state, scope, CsvReport.Semester, false, emptyList(), null).toString(Charsets.UTF_8)
        File(folder, "native-attendance.csv").writeText(csv, Charsets.UTF_8)
        assertTrue(csv.contains("පරීක්ෂණ වාරය"))
        assertTrue(csv.endsWith("100,25,0,80.0\r\n"))
        PdfRenderer(ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY)).use { renderer ->
            assertTrue(renderer.pageCount > 1)
            for (index in 0 until renderer.pageCount) renderer.openPage(index).use { page ->
                val image = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
                try {
                    image.eraseColor(android.graphics.Color.WHITE)
                    page.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    File(folder, "native-page-${index + 1}.png").outputStream().use {
                        assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it))
                    }
                } finally { image.recycle() }
            }
        }
        val empty = File(folder, "native-empty.pdf")
        empty.writeBytes(reportPdf(state.copy(rows = emptyList()), scope, setOf(ReportSection.Summary), false))
        PdfRenderer(ParcelFileDescriptor.open(empty, ParcelFileDescriptor.MODE_READ_ONLY)).use {
            assertEquals(1, it.pageCount)
        }
    }
}
