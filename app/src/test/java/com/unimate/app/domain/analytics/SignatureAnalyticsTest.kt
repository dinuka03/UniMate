package com.unimate.app.domain.analytics

import com.unimate.app.data.local.SignatureStatus
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class SignatureAnalyticsTest {
    private val day = LocalDate.of(2030, 1, 7)
    private val module = SubjectKey(1, 4)
    private fun row(status: SignatureStatus?, subject: SubjectKey = module, date: LocalDate = day) =
        SignatureReportRow(subject, "Fixture module", date, status)

    @Test fun rateUsesOnlyConfirmedApplicableSignaturesWithinSharedFilters() {
        val rows = listOf(row(SignatureStatus.SIGNED), row(SignatureStatus.NOT_SIGNED), row(SignatureStatus.PENDING),
            row(SignatureStatus.NOT_APPLICABLE), row(null), row(SignatureStatus.SIGNED, SubjectKey(1, 5)),
            row(SignatureStatus.SIGNED, SubjectKey(2, 4)), row(SignatureStatus.SIGNED, date = day.minusDays(1)))
        val scoped = signatureSelection(rows, ReportFilter(1, module, day, day))
        val totals = summarizeSignatures(scoped)
        assertEquals(SignatureSummary(1, 1, 1, 1, 1), totals)
        assertEquals(50.0, totals.rate)
        assertEquals(1, totals.forecast(8000).remaining)
        assertEquals(4, signatureSelection(rows, ReportFilter(1, module)).count { it.status in setOf(
            SignatureStatus.SIGNED, SignatureStatus.NOT_SIGNED, SignatureStatus.PENDING,
        ) })
        assertTrue(signatureSelection(rows, ReportFilter(from = day.plusDays(1), through = day)).isEmpty())
    }

    @Test fun emptyAndPendingOnlySelectionsHaveNoRateOrUnassumedProjection() {
        for (rows in listOf(emptyList(), listOf(row(SignatureStatus.PENDING), row(SignatureStatus.NOT_APPLICABLE)))) {
            val totals = summarizeSignatures(rows)
            assertNull(totals.rate)
            assertNull(totals.forecast(8000).best)
            assertNull(totals.forecast(8000).canMiss)
        }
        val forecast = summarizeSignatures(listOf(row(null), row(null))).forecast(8000)
        assertTrue(forecast.achievable)
        assertEquals(2L, forecast.required)
        assertEquals(0L, forecast.canMiss)
        assertEquals(100.0, forecast.best)
        assertEquals(0.0, forecast.worst)
    }

    @Test fun fullTargetAndUnreachableTargetsUseTheExistingForecastMath() {
        val totals = SignatureSummary(signed = 3, notSigned = 1, pending = 12, notApplicable = 8, future = 2)
        val fullTarget = totals.forecast(10_000)
        assertFalse(fullTarget.achievable)
        assertEquals(3L, fullTarget.required)
        assertNull(fullTarget.canMiss)
        assertEquals(5 / 6.0 * 100, requireNotNull(fullTarget.best), 0.001)
        assertEquals(50.0, fullTarget.worst)
        val reachable = totals.forecast(7500, remaining = 4)
        assertEquals(3L, reachable.required)
        assertEquals(1L, reachable.canMiss)
        assertEquals(2L, SignatureSummary(3, 0, 1, 1, 2).forecast(10_000).required)
    }

    @Test fun targetOverridesInheritIndependentlyOfAttendance() {
        val attendance = AnalyticsSettings(globalTarget = 9500, semesterTargets = mapOf(1L to 9800))
        val targets = SignatureTargets().updated(1, null, 8500).updated(1, module, 10_000)
        assertEquals(8000, targets.target(null))
        assertEquals(8500, targets.target(1, SubjectKey(1, 8)))
        assertEquals(10_000, targets.target(1, module))
        assertEquals(8500, targets.updated(1, module, null).target(1, module))
        assertEquals(9800, attendance.target(1, module))
    }
}
