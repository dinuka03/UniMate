package com.unimate.app.feature.transfer

import com.unimate.app.data.local.SemesterEntity
import com.unimate.app.domain.analytics.ReportFilter
import com.unimate.app.domain.analytics.ReportRow
import com.unimate.app.domain.analytics.SubjectKey
import com.unimate.app.domain.attendance.AttendanceDecision
import com.unimate.app.domain.attendance.Disposition
import com.unimate.app.domain.reminder.Answers
import com.unimate.app.feature.reports.AnalyticsState
import com.unimate.app.feature.security.isLockExpired
import java.io.File
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class TransferTest {
    @Test fun csvEscapesCommasQuotesNewlinesAndFormulaLikeText() {
        assertEquals("\"a,b\"", csvCell("a,b"))
        assertEquals("\"a\"\"b\"", csvCell("a\"b"))
        assertEquals("\"a\nb\"", csvCell("a\nb"))
        assertEquals("'  =SUM(A1)", csvCell("  =SUM(A1)"))
        assertEquals("'\tplain", csvCell("\tplain"))
        assertEquals("'＠formula", csvCell("＠formula"))
        assertEquals("-5", csvCell(-5))
        assertEquals("", csvCell(null))
    }

    @Test fun csvFixtureUsesDateAndSubjectFiltersAndExplicitPrivacy() {
        val day = LocalDate.of(2027, 2, 1)
        fun row(id: String, module: Long, date: LocalDate) = ReportRow(id, SubjectKey(1, module),
            "CS-$module", "Fixture, \"Networks\"", date, 1, 2, "Lecture", "Physical",
            AttendanceDecision(Answers(availability = "on", actual = "no", actualNote = "=private"), Disposition.Scheduled, true))
        val state = AnalyticsState(listOf(row("included", 2, day), row("different module", 3, day),
            row("different day", 2, day.plusDays(1))), listOf(SemesterEntity(1, "Fixture term")), now = 3)
        val filter = ReportFilter(1, SubjectKey(1, 2), day, day)
        val bytes = reportCsv(state, filter, CsvReport.History, false, emptyList(), 2)
        val text = bytes.toString(Charsets.UTF_8)
        assertEquals(2, text.trimEnd().lines().size)
        assertTrue(text.contains("CS-2,\"Fixture, \"\"Networks\"\"\""))
        assertFalse(text.contains("CS-3") || text.contains("private"))
        assertTrue(reportCsv(state, filter, CsvReport.History, false, emptyList(), 2, true)
            .toString(Charsets.UTF_8).contains("'=private"))
        val out = File("build/outputs/phase08-fixtures/attendance.csv")
        requireNotNull(out.parentFile).mkdirs()
        out.writeBytes(bytes)
    }

    @Test fun lockTimeoutSurvivesImmediateAndTimedBackgroundTransitions() {
        assertTrue(isLockExpired(null, 1, 5))
        assertTrue(isLockExpired(5, 5, 0))
        assertFalse(isLockExpired(5, 60_004, 1))
        assertTrue(isLockExpired(5, 60_005, 1))
        assertTrue(isLockExpired(20, 10, 15))
    }

    @Test fun SinhalaHasEveryDefaultStringAndPluralResourceKey() {
        fun keys(folder: String): Set<String> = File("src/main/res/$folder").listFiles().orEmpty()
            .filter { it.extension == "xml" }.flatMap { file ->
                val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
                listOf("string", "plurals").flatMap { tag ->
                    val nodes = doc.getElementsByTagName(tag)
                    (0 until nodes.length).mapNotNull { i ->
                        val attributes = nodes.item(i).attributes
                        val sharedDefault = folder == "values" &&
                            attributes.getNamedItem("translatable")?.nodeValue == "false"
                        if (sharedDefault) null else attributes.getNamedItem("name").nodeValue
                    }
                }
            }.toSet()
        val english = keys("values")
        assertTrue(english.isNotEmpty())
        assertEquals(english, keys("values-si"))
    }

    @Test fun boundedBackupReadsAndAutomaticRetentionSelectOnlyOwnedFiles() {
        assertArrayEquals(byteArrayOf(1, 2), byteArrayOf(1, 2).inputStream().readBounded(2))
        assertThrows(IllegalArgumentException::class.java) { byteArrayOf(1, 2).inputStream().readBounded(1) }
        val directory = kotlin.io.path.createTempDirectory().toFile()
        try {
            listOf("auto-100.unimatebackup", "auto-200.unimatebackup", "recovery-300.unimatebackup", "manual.unimatebackup")
                .forEach { File(directory, it).createNewFile() }
            assertEquals(listOf("auto-200.unimatebackup", "auto-100.unimatebackup"), automaticFiles(directory).map { it.name })
        } finally {
            directory.listFiles().orEmpty().forEach(File::delete)
            directory.delete()
        }
    }
}
