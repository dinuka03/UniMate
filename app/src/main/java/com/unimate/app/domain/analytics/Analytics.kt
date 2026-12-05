package com.unimate.app.domain.analytics

import com.unimate.app.domain.AttendanceStatus
import com.unimate.app.domain.attendance.AttendanceDecision
import com.unimate.app.domain.attendance.Disposition
import com.unimate.app.domain.attendance.Totals
import com.unimate.app.domain.attendance.totals
import com.unimate.app.domain.reminder.Reason
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

data class SubjectKey(val semester: Long, val module: Long) {
    val preferenceKey get() = "$semester/$module"
}

data class AnalyticsSettings(
    val globalTarget: Int = 8000,
    val semesterTargets: Map<Long, Int> = emptyMap(),
    val subjectTargets: Map<String, Int> = emptyMap(),
    val warnings: Boolean = true,
    val warningMargin: Int = 500,
    val preferMonthlyTrend: Boolean = false,
) {
    fun target(semester: Long?, subject: SubjectKey? = null): Int =
        subject?.takeIf { it.module > 0 }?.let { subjectTargets[it.preferenceKey] }
            ?: semesterTargets[subject?.semester ?: semester] ?: globalTarget
}

data class ReportRow(
    val id: String, val subject: SubjectKey, val code: String, val title: String,
    val day: LocalDate, val starts: Long, val ends: Long, val kind: String, val mode: String,
    val decision: AttendanceDecision,
    val eligibleFuture: Boolean = true,
) {
    val status get() = decision.status
    val subjectLabel get() = listOf(code, title).filter(String::isNotBlank).joinToString(" · ").ifBlank { "Module unavailable" }
}

data class ReportFilter(
    val semester: Long? = null, val subject: SubjectKey? = null, val from: LocalDate? = null, val through: LocalDate? = null,
    val kind: String? = null, val mode: String? = null, val status: AttendanceStatus? = null,
) {
    val valid get() = from == null || through == null || from <= through
    fun within(day: LocalDate) = valid && (from == null || day >= from) && (through == null || day <= through)
    fun matches(row: ReportRow) =
        within(row.day) && (semester == null || row.subject.semester == semester) &&
            (subject == null || row.subject == subject) && (kind == null || row.kind == kind) &&
            (mode == null || row.mode == mode) && (status == null || row.status == status ||
                status == AttendanceStatus.RESCHEDULED && row.decision.disposition == Disposition.Rescheduled)
}

data class ReasonCount(val reason: Reason?, val count: Int, val share: Double)

data class ReportSummary(
    val counts: Totals,
    val remaining: Int,
    val rescheduled: Int,
    val cancelled: Int,
    val closed: Int,
    val closureDays: Int,
    val absenceReasons: List<ReasonCount>,
    val cancellationReasons: List<ReasonCount>,
)

fun summarize(input: List<ReportRow>, now: Long): ReportSummary {
    val rows = input.distinctBy { it.id }
    val absences = rows.filter { it.status == AttendanceStatus.ABSENT }
    val cancellations = rows.filter { it.status == AttendanceStatus.CANCELLED || it.status == AttendanceStatus.HOLIDAY }
    fun reasons(source: List<ReportRow>, cancellation: Boolean): List<ReasonCount> = source.groupingBy { row ->
        val answer = row.decision.answers
        val key = if (cancellation) answer.cancellationReason else answer.actualReason
        Reason.entries.firstOrNull { it.name == key && it.cancellation == cancellation }
    }.eachCount().entries.sortedByDescending { it.value }.map { (reason, count) ->
        ReasonCount(reason, count, count.toDouble() / source.size)
    }
    return ReportSummary(
        totals(rows.map { it.decision }),
        rows.count { it.eligibleFuture && it.starts > now &&
            it.status !in setOf(AttendanceStatus.CANCELLED, AttendanceStatus.HOLIDAY) },
        rows.count { it.decision.disposition == Disposition.Rescheduled },
        cancellations.count { it.status == AttendanceStatus.CANCELLED },
        cancellations.count { it.status == AttendanceStatus.HOLIDAY },
        cancellations.filter { it.status == AttendanceStatus.HOLIDAY }.distinctBy { it.day }.size,
        reasons(absences, false), reasons(cancellations, true),
    )
}

enum class Risk { Unavailable, OnTrack, NearTarget, BelowTarget, Unreachable }
data class SubjectReport(val key: SubjectKey, val label: String, val summary: ReportSummary,
    val target: Int, val forecast: Forecast, val risk: Risk)

fun subjectReports(rows: List<ReportRow>, now: Long, settings: AnalyticsSettings): List<SubjectReport> =
    rows.distinctBy { it.id }.filter { it.subject.module > 0 }.groupBy { it.subject }.map { (key, group) ->
        val summary = summarize(group, now)
        val target = settings.target(key.semester, key)
        val forecast = forecast(summary.counts.attended, summary.counts.absent, summary.remaining, target)
        SubjectReport(key, group.first().subjectLabel, summary, target, forecast, risk(forecast, settings.warningMargin))
    }.sortedBy { it.label }

data class TrendPoint(val start: LocalDate, val period: Double?, val cumulative: Double?)

fun trend(rows: List<ReportRow>, from: LocalDate, through: LocalDate, monthly: Boolean): List<TrendPoint> {
    if (through < from) return emptyList()
    fun period(day: LocalDate) = if (monthly) YearMonth.from(day).atDay(1)
        else day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val groups = rows.distinctBy { it.id }.filter { it.day in from..through }.groupBy { period(it.day) }
    var attended = 0
    var absent = 0
    return generateSequence(period(from)) { if (monthly) it.plusMonths(1) else it.plusWeeks(1) }
        .takeWhile { it <= through }.take(600).map { first ->
            val counts = totals(groups[first].orEmpty().map { it.decision })
            attended += counts.attended
            absent += counts.absent
            TrendPoint(first, counts.percentage, if (counts.percentage == null) null else ratio(attended.toLong(), attended.toLong() + absent))
        }.toList()
}

data class Forecast(val attended: Int, val absent: Int, val remaining: Int, val target: Int,
    val required: Long, val consecutive: Long?, val best: Double?, val worst: Double?) {
    val confirmed get() = attended.toLong() + absent
    val current get() = ratio(attended.toLong(), confirmed)
    val achievable get() = best != null && required <= remaining
    val canMiss get() = if (achievable) remaining.toLong() - required else null
    fun projection(plannedAttended: Int, plannedMissed: Int, unresolved: Int = 0, optimistic: Boolean = false): Double? {
        if (plannedAttended < 0 || plannedMissed < 0 || unresolved < 0 ||
            plannedAttended.toLong() + plannedMissed != remaining.toLong()) return null
        return ratio(attended.toLong() + plannedAttended + if (optimistic) unresolved else 0,
            confirmed + remaining + unresolved)
    }
}

fun forecast(attended: Int, absent: Int, remaining: Int, target: Int): Forecast {
    require(attended >= 0 && absent >= 0 && remaining >= 0 && target in 1..10_000)
    val confirmed = attended.toLong() + absent
    val final = confirmed + remaining
    fun ceilPositive(numerator: Long, denominator: Long) =
        if (numerator <= 0) 0 else (numerator + denominator - 1) / denominator
    val required = ceilPositive(target * final - attended * 10_000L, 10_000)
    val consecutive: Long? = when {
        target < 10_000 -> maxOf(if (confirmed == 0L) 1L else 0L,
            ceilPositive(target * confirmed - attended * 10_000L, 10_000L - target))
        absent > 0 -> null
        confirmed == 0L -> 1
        else -> 0
    }
    return Forecast(attended, absent, remaining, target, required, consecutive,
        ratio(attended.toLong() + remaining, final), ratio(attended.toLong(), final))
}

private fun ratio(attended: Long, total: Long) = total.takeIf { it > 0 }?.let { attended * 100.0 / it }

fun risk(forecast: Forecast, margin: Int): Risk = when {
    forecast.confirmed == 0L -> Risk.Unavailable
    !forecast.achievable -> Risk.Unreachable
    forecast.attended * 10_000L < forecast.target * forecast.confirmed -> Risk.BelowTarget
    forecast.attended * 10_000L <= (forecast.target + margin) * forecast.confirmed -> Risk.NearTarget
    else -> Risk.OnTrack
}

const val WARNING_COOLDOWN = 24 * 60 * 60 * 1000L
fun warningAt(current: Risk, previous: Risk?, last: Long?, now: Long): Long? = when {
    current == Risk.Unavailable || current == previous -> null
    current == Risk.OnTrack && (previous == null || previous == Risk.Unavailable) -> null
    else -> maxOf(now, last?.plus(WARNING_COOLDOWN) ?: now)
}
