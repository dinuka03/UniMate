package com.unimate.app.feature.transfer

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.unimate.app.R
import com.unimate.app.data.local.SignatureStatus
import com.unimate.app.domain.analytics.*
import com.unimate.app.domain.calendar.CalendarEvent
import com.unimate.app.domain.calendar.due
import com.unimate.app.feature.reports.AnalyticsState
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

enum class ReportSection(val title: String) {
    Summary("Attendance summary"), Subjects("Subject summaries"), Composition("Attendance composition"),
    Bars("Subject comparison"), Weekly("Weekly trends"), Monthly("Monthly trends"), History("Attendance history"),
    Absence("Absence reasons"), Cancellation("Cancellation reasons"), Forecasts("Targets and forecasts"), Pending("Pending confirmations"),
    Signatures("Signature statistics and statuses")
}

enum class CsvReport(val title: String) {
    History("Attendance records"), Subjects("Subject summaries"), Semester("Semester summary"), Planner("Planner tasks"),
    SignatureSummary("Signature statistics"), SignatureRecords("Signature records");

    internal val signatureLabel: Int? get() = when (this) {
        SignatureSummary -> R.string.signature_export_summary
        SignatureRecords -> R.string.signature_export_records
        else -> null
    }
}

internal class SignatureExport(val rows: List<SignatureReportRow>, val text: (Int) -> String) {
    val countHeaders get() = listOf(R.string.signature_signed, R.string.signature_not_signed, R.string.signature_pending,
        R.string.signature_not_applicable, R.string.signature_rate).map(text)

    fun status(status: SignatureStatus): String = text(when (status) {
        SignatureStatus.SIGNED -> R.string.signature_signed
        SignatureStatus.NOT_SIGNED -> R.string.signature_not_signed
        SignatureStatus.PENDING -> R.string.signature_pending
        SignatureStatus.NOT_APPLICABLE -> R.string.signature_not_applicable
    })

    fun records(filter: ReportFilter) = signatureSelection(rows, filter).filter { it.status != null }
}

private fun SignatureSummary.exportCounts(na: String): List<Any> = listOf(signed, notSigned, pending, notApplicable, rate ?: na)

internal fun csvCell(value: Any?): String {
    if (value == null) return ""
    if (value is Number) return value.toString()
    var text = value.toString()
    val first = text.trimStart { it.isWhitespace() || it.isISOControl() || it == '\uFEFF' }.firstOrNull()
    if (first in listOf('=', '+', '-', '@', '＝', '＋', '－', '＠') || text.firstOrNull() in listOf('\t', '\r', '\n')) text = "'$text"
    return if (text.any { it in ",\"\r\n" }) "\"" + text.replace("\"", "\"\"") + "\"" else text
}

private fun csv(rows: List<List<Any?>>) = rows.joinToString("\r\n", postfix = "\r\n") { row -> row.joinToString(",") { csvCell(it) } }
    .toByteArray(Charsets.UTF_8)

internal fun reportPercent(value: Double?) = value?.let { String.format(Locale.ROOT, "%.2f%%", it) } ?: "Unavailable"

internal fun reportCsv(state: AnalyticsState, filter: ReportFilter, type: CsvReport, reasons: Boolean,
    tasks: List<CalendarEvent>, moduleId: Long?, notes: Boolean = false, signatures: SignatureExport? = null,
): ByteArray {
    if (type.signatureLabel != null) return signatureCsv(requireNotNull(signatures), filter, type, notes)
    val rows = state.rows.filter(filter::matches)
    val totals = summarize(rows, state.now).counts
    return when (type) {
        CsvReport.History -> csv(listOf(listOf("Date", "Module code", "Module title", "Type", "Mode", "Status", "Disposition") +
            (if (reasons) listOf("Absence reason", "Cancellation reason") else emptyList()) +
            (if (notes) listOf("Absence note", "Cancellation note") else emptyList())) + rows.map {
            listOf(it.day, it.code, it.title, it.kind, it.mode, it.status?.name ?: "UNAVAILABLE", it.decision.disposition.name) +
                (if (reasons) listOf(it.decision.answers.actualReason, it.decision.answers.cancellationReason) else emptyList()) +
                (if (notes) listOf(it.decision.answers.actualNote, it.decision.answers.cancellationNote) else emptyList())
        })
        CsvReport.Subjects -> csv(listOf(listOf("Subject", "Attended", "Absent", "Pending", "Attendance percent", "Target percent")) +
            subjectReports(rows, state.now, state.settings).map {
                val c = it.summary.counts
                listOf(it.label, c.attended, c.absent, c.pending, c.percentage, it.target / 100.0)
            })
        CsvReport.Semester -> csv(listOf(listOf("Semester", "From", "Through", "Attended", "Absent", "Pending", "Attendance percent"),
            listOf(state.semesters.find { it.id == filter.semester }?.name, filter.from, filter.through,
                totals.attended, totals.absent, totals.pending, totals.percentage)))
        CsvReport.Planner -> csv(listOf(listOf("Title", "Category", "Due date", "Due time", "Status", "Priority", "Semester ID", "Module ID") +
            if (notes) listOf("Notes") else emptyList()) +
            tasks.filter { (filter.semester == null || it.details.semesterId == filter.semester) &&
                (moduleId == null || it.task?.moduleId == moduleId) && filter.within(it.due.toLocalDate()) }.map {
                listOf(it.details.title, it.details.category.name, it.due.toLocalDate(), it.due.toLocalTime(),
                    it.task?.status?.name, it.task?.priority?.name, it.details.semesterId, it.task?.moduleId) +
                    (if (notes) listOf(it.task?.notes) else emptyList())
            })
        CsvReport.SignatureSummary, CsvReport.SignatureRecords -> error("Signature export requires signature records")
    }
}

private fun signatureCsv(export: SignatureExport, filter: ReportFilter, type: CsvReport, notes: Boolean): ByteArray {
    val rows = export.records(filter)
    val module = export.text(R.string.signature_export_module)
    return if (type == CsvReport.SignatureSummary) {
        val na = export.text(R.string.signature_rate_na)
        csv(listOf(listOf(module) + export.countHeaders,
            listOf(export.text(R.string.signature_export_total)) + summarizeSignatures(rows).exportCounts(na)) +
            rows.groupBy { it.subject }.values.map { group ->
                listOf(group.first().label) + summarizeSignatures(group).exportCounts(na)
            })
    } else {
        val header = listOf(export.text(R.string.record_date), module, export.text(R.string.signature_status)) +
            if (notes) listOf(export.text(R.string.signature_export_note)) else emptyList()
        csv(listOf(header) + rows.sortedBy { it.day }.map { row ->
            listOf(row.day, row.label, export.status(requireNotNull(row.status))) + if (notes) listOf(row.note) else emptyList()
        })
    }
}

internal fun reportPdf(state: AnalyticsState, filter: ReportFilter, sections: Set<ReportSection>, reasons: Boolean,
    notes: Boolean = false, signatures: SignatureExport? = null,
): ByteArray {
    val rows = state.rows.filter(filter::matches)
    val summary = summarize(rows, state.now)
    val counts = summary.counts
    val subjects = subjectReports(rows, state.now, state.settings)
    val term = state.semesters.find { it.id == filter.semester }
    val zone = term?.zone?.let(ZoneId::of) ?: ZoneId.systemDefault()
    val generated = Instant.ofEpochMilli(state.now).atZone(zone).toLocalDateTime().withNano(0)
    val document = PdfDocument()
    try {
        val signatureOnly = signatures?.takeIf { sections == setOf(ReportSection.Signatures) }
        val paper = ReportPages(document, signatureOnly?.text?.invoke(R.string.signature_export_page) ?: "Page")
        paper.line(signatureOnly?.text?.invoke(R.string.signature_export_title) ?: "Attendance report", 23f, true)
        paper.line(term?.name ?: signatureOnly?.text?.invoke(R.string.signature_all_semesters) ?: "All semesters", 15f, true)
        if (signatureOnly != null) {
            val start = filter.from?.toString() ?: signatureOnly.text(R.string.signature_export_period_start)
            val end = filter.through?.toString() ?: signatureOnly.text(R.string.signature_export_period_end)
            paper.line("${signatureOnly.text(R.string.release_ui_dates)} · $start – $end")
            filter.subject?.let { subject ->
                val label = signatureOnly.rows.firstOrNull { it.subject == subject }?.label
                    ?: rows.firstOrNull { it.subject == subject }?.subjectLabel
                    ?: signatureOnly.text(R.string.signature_chart_empty)
                paper.line("${signatureOnly.text(R.string.signature_export_module)} · $label")
            }
            paper.line("${signatureOnly.text(R.string.signature_export_generated)} · $generated ($zone)")
        } else {
            paper.line("Period: ${filter.from ?: "Start"} to ${filter.through ?: "End"}")
            filter.subject?.let { subject ->
                val label = rows.firstOrNull { it.subject == subject }?.subjectLabel ?: "No matching records"
                paper.line("Subject: $label")
            }
            paper.line("Generated $generated ($zone)")
            paper.line("Personal attendance records. UniMate reports are not official university-certified records.")
        }
        fun section(section: ReportSection, render: () -> Unit) {
            if (section in sections) {
                paper.section(section.title)
                render()
            }
        }
        section(ReportSection.Summary) {
            paper.line("${reportPercent(counts.percentage)} confirmed attendance")
            paper.line("${counts.attended} attended · ${counts.absent} absent · ${counts.pending} pending")
        }
        section(ReportSection.Subjects) {
            paper.table("Subject | Attended | Absent | Pending | Attendance", subjects.map { r ->
                val c = r.summary.counts
                "${r.label} | ${c.attended} | ${c.absent} | ${c.pending} | ${reportPercent(c.percentage)}"
            })
        }
        section(ReportSection.Composition) { paper.composition(counts.attended, counts.absent) }
        section(ReportSection.Bars) {
            if (subjects.isEmpty()) paper.line("No matching records.")
            subjects.forEach { paper.bar(it.label, it.forecast.current) }
        }
        for (kind in listOf(ReportSection.Weekly, ReportSection.Monthly)) section(kind) {
            val start = filter.from ?: rows.minOfOrNull { it.day }
            val end = filter.through ?: rows.maxOfOrNull { it.day }
            if (start == null || end == null) paper.line("No matching records.")
            else trend(rows, start, end, kind == ReportSection.Monthly).forEach { paper.bar(it.start.toString(), it.period) }
        }
        section(ReportSection.History) {
            paper.table("Date | Module | Session | Status", rows.sortedBy { it.starts }.map {
                val base = "${it.day} | ${it.subjectLabel} | ${it.kind} | ${it.status?.name ?: "UNAVAILABLE"} · ${it.decision.disposition}"
                val personal = (if (reasons) listOf(it.decision.answers.actualReason, it.decision.answers.cancellationReason) else emptyList()) +
                    (if (notes) listOf(it.decision.answers.actualNote, it.decision.answers.cancellationNote) else emptyList())
                (listOf(base) + personal.filter(String::isNotBlank)).joinToString(" | ")
            })
        }
        if (reasons) {
            section(ReportSection.Absence) { paper.table("Reason | Count", summary.absenceReasons.map { "${it.reason ?: "Unspecified"} | ${it.count}" }) }
            section(ReportSection.Cancellation) { paper.table("Reason | Count", summary.cancellationReasons.map { "${it.reason ?: "Unspecified"} | ${it.count}" }) }
        }
        section(ReportSection.Forecasts) {
            paper.line("Forecasts use confirmed attendance and scheduled eligible sessions inside the selected scope. Pending sessions are excluded.")
            for (subject in subjects) {
                val f = subject.forecast
                paper.line("${subject.label} · target ${reportPercent(subject.target / 100.0)} · ${f.remaining} remaining · ${f.required} required · ${if (f.achievable) "Achievable" else "Out of reach"}")
            }
        }
        section(ReportSection.Pending) { paper.line("${counts.pending} confirmations pending.") }
        if (ReportSection.Signatures in sections && signatures != null) paper.signatures(signatures, filter, notes)
        paper.finish()
        return ByteArrayOutputStream().also(document::writeTo).toByteArray()
    } finally { document.close() }
}

private fun ReportPages.signatures(export: SignatureExport, filter: ReportFilter, notes: Boolean) {
    val rows = export.records(filter)
    val module = export.text(R.string.signature_export_module)
    val na = export.text(R.string.signature_rate_na)
    fun summaryLine(label: String, items: List<SignatureReportRow>): String {
        val totals = summarizeSignatures(items)
        val counts = totals.exportCounts(na).dropLast(1)
        val rate = totals.rate?.let(::reportPercent) ?: na
        return (listOf(label) + counts + rate).joinToString(" | ")
    }
    section(export.text(R.string.signature_export_section))
    line(export.text(R.string.signature_personal_records))
    val groups = rows.groupBy { it.subject }.values
    table((listOf(module) + export.countHeaders).joinToString(" | "),
        listOf(summaryLine(export.text(R.string.signature_export_total), rows)) + groups.map { summaryLine(it.first().label, it) })
    val header = listOf(export.text(R.string.record_date), module, export.text(R.string.signature_status)) +
        if (notes) listOf(export.text(R.string.signature_export_note)) else emptyList()
    table(header.joinToString(" | "), rows.sortedBy { it.day }.map { row ->
        val fields = listOf(row.day.toString(), row.label, export.status(requireNotNull(row.status)))
        (fields + if (notes) listOf(row.note) else emptyList()).joinToString(" | ")
    }, emptyText = export.text(R.string.signature_chart_empty))
}

private class ReportPages(private val doc: PdfDocument, private val pageLabel: String) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var number = 0
    private var page = next()
    private var y = 76f
    private val green = Color.rgb(8, 124, 69)

    private fun next(): PdfDocument.Page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, ++number).create())

    init { brand() }

    private fun brand() {
        val canvas = page.canvas
        paint.color = green
        canvas.drawRect(0f, 0f, 595f, 54f, paint)
        paint.color = Color.WHITE
        paint.textSize = 20f
        paint.typeface = Typeface.DEFAULT_BOLD
        canvas.drawPath(Path().apply {
            moveTo(38f, 24f)
            lineTo(54f, 17f)
            lineTo(70f, 24f)
            lineTo(54f, 31f)
            close()
        }, paint)
        canvas.drawPath(Path().apply {
            moveTo(44f, 28f)
            lineTo(54f, 33f)
            lineTo(64f, 28f)
            lineTo(64f, 34f)
            quadTo(54f, 41f, 44f, 34f)
            close()
        }, paint)
        canvas.drawText("UniMate", 79f, 35f, paint)
    }

    fun finish() {
        paint.color = Color.DKGRAY
        paint.textSize = 10f
        paint.typeface = Typeface.DEFAULT
        page.canvas.drawText("$pageLabel $number", 507f, 815f, paint)
        doc.finishPage(page)
    }

    private fun pageBreak() {
        finish()
        page = next()
        brand()
        y = 76f
    }

    private fun ensure(height: Float) { if (y + height > 780f) pageBreak() }

    private fun wrap(text: String, size: Float, bold: Boolean): List<String> {
        paint.textSize = size
        paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        return text.lineSequence().flatMap { paragraph ->
            sequence {
                var index = 0
                if (paragraph.isEmpty()) yield("")
                while (index < paragraph.length) {
                    val max = paint.breakText(paragraph, index, paragraph.length, true, 515f, null).coerceAtLeast(1)
                    val end = index + max
                    val split = if (end < paragraph.length) paragraph.lastIndexOf(' ', end - 1).takeIf { it > index } ?: end else end
                    yield(paragraph.substring(index, split))
                    index = split
                    while (index < paragraph.length && paragraph[index] == ' ') index++
                }
            }
        }.toList()
    }

    fun line(text: String, size: Float = 11f, bold: Boolean = false) {
        for (part in wrap(text, size, bold)) {
            ensure(size + 5)
            draw(part, size, bold)
        }
    }

    private fun draw(text: String, size: Float, bold: Boolean) {
        paint.color = if (bold) green else Color.rgb(32, 45, 36)
        paint.textSize = size
        paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        page.canvas.drawText(text, 38f, y, paint)
        y += size + 5
    }

    fun section(title: String) {
        ensure(52f)
        y += 8
        line(title, 15f, true)
    }

    fun table(header: String, rows: List<String>, emptyText: String = "No matching records.") {
        ensure(37f)
        line(header, 11f, true)
        if (rows.isEmpty()) line(emptyText)
        for (row in rows) for (part in wrap(row, 10f, false)) {
            if (y + 15 > 780) {
                pageBreak()
                line(header, 11f, true)
            }
            draw(part, 10f, false)
        }
    }

    fun bar(label: String, percentage: Double?) {
        ensure(42f)
        line("$label · ${reportPercent(percentage)}")
        percentage?.let {
            paint.color = green
            page.canvas.drawRect(38f, y - 4, 38f + 510f * (it / 100.0).toFloat(), y + 2, paint)
            y += 12f
        }
    }

    fun composition(attended: Int, absent: Int) {
        if (attended + absent == 0) {
            line("Confirmed attendance unavailable.")
            return
        }
        ensure(120f)
        val greenAngle = 360f * attended / (attended + absent)
        paint.color = green
        page.canvas.drawArc(38f, y, 126f, y + 88, -90f, greenAngle, true, paint)
        paint.color = Color.rgb(155, 52, 59)
        page.canvas.drawArc(38f, y, 126f, y + 88, -90f + greenAngle, 360f - greenAngle, true, paint)
        paint.color = Color.DKGRAY
        paint.textSize = 11f
        page.canvas.drawText("Green: $attended attended     Red: $absent absent", 151f, y + 46, paint)
        y += 105f
    }
}
