package com.unimate.app.domain.analytics

import com.unimate.app.data.local.SignatureStatus
import java.time.LocalDate

data class SignatureTargets(
    val global: Int = 8000,
    val semesters: Map<Long, Int> = emptyMap(),
    val modules: Map<String, Int> = emptyMap(),
) {
    fun configured(semester: Long?, module: SubjectKey? = null): Int? = when {
        module != null -> modules[module.preferenceKey]
        semester != null -> semesters[semester]
        else -> global
    }

    fun target(semester: Long?, module: SubjectKey? = null): Int =
        module?.let { modules[it.preferenceKey] } ?: semesters[module?.semester ?: semester] ?: global

    fun updated(semester: Long?, module: SubjectKey?, value: Int?): SignatureTargets = when {
        module != null -> copy(modules = if (value == null) modules - module.preferenceKey else modules + (module.preferenceKey to value))
        semester != null -> copy(semesters = if (value == null) semesters - semester else semesters + (semester to value))
        else -> copy(global = requireNotNull(value))
    }
}

/** A null status represents a future session, used only for what-if projections. */
data class SignatureReportRow(
    val subject: SubjectKey,
    val label: String,
    val day: LocalDate,
    val status: SignatureStatus?,
    val note: String = "",
)

data class SignatureSummary(
    val signed: Int,
    val notSigned: Int,
    val pending: Int,
    val notApplicable: Int,
    val future: Int,
) {
    val rate get() = (signed.toLong() + notSigned).takeIf { it > 0 }?.let { signed * 100.0 / it }
    fun forecast(target: Int, remaining: Int = future): Forecast = forecast(signed, notSigned, remaining, target)
}

fun signatureSelection(rows: List<SignatureReportRow>, filter: ReportFilter): List<SignatureReportRow> = rows.filter {
    filter.within(it.day) && (filter.semester == null || it.subject.semester == filter.semester) &&
        (filter.subject == null || it.subject == filter.subject)
}

fun summarizeSignatures(rows: List<SignatureReportRow>): SignatureSummary {
    val byStatus = rows.groupingBy { it.status }.eachCount()
    return SignatureSummary(byStatus[SignatureStatus.SIGNED] ?: 0, byStatus[SignatureStatus.NOT_SIGNED] ?: 0,
        byStatus[SignatureStatus.PENDING] ?: 0, byStatus[SignatureStatus.NOT_APPLICABLE] ?: 0, byStatus[null] ?: 0)
}
