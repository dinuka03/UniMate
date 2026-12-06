package com.unimate.app.feature.transfer

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import com.unimate.app.data.local.SemesterEntity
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
