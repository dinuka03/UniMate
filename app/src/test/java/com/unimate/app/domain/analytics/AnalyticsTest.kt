package com.unimate.app.domain.analytics

import com.unimate.app.data.local.SemesterEntity
import com.unimate.app.domain.AttendanceStatus
import com.unimate.app.domain.attendance.AttendanceDecision
import com.unimate.app.domain.attendance.Disposition
import com.unimate.app.domain.reminder.Answers
import com.unimate.app.domain.reminder.NoticeSettings
import com.unimate.app.domain.reminder.Reason
import com.unimate.app.domain.reminder.deferQuiet
import com.unimate.app.feature.reports.AnalyticsState
import com.unimate.app.feature.reports.ReportReason
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class AnalyticsTest {
    private val day = LocalDate.of(2027,1,4)
    private val now = 1_000L
    private val a = SubjectKey(1,10)
    private val b = SubjectKey(2,20)
    private fun row(id: String, subject: SubjectKey = a, actual: String = "", date: LocalDate = day,
        future: Boolean = false, disposition: Disposition = Disposition.Scheduled,
        actualReason: String = "", cancellationReason: String = "", kind: String = "Lecture", mode: String = "Physical",
    ) = ReportRow(id,subject,"IT101","Networks",date,if(future) 2000 else 0, if(future) 3000 else 500,kind,mode,
        AttendanceDecision(Answers(availability=if(cancellationReason.isNotEmpty()) "cancelled" else "on",
            actual=actual,intentionReason=Reason.Transport.name, actualReason=actualReason,cancellationReason=cancellationReason),disposition,!future))

    @Test fun overallRateAggregatesSessionsInsteadOfAveragingModules() {
        val rows = (1..9).map { row("a$it",actual="yes") } + row("x",b,"no")
        assertEquals(90.0, summarize(rows,now).counts.percentage!!, .0001)
        assertEquals(listOf(100.0,0.0),subjectReports(rows,now,AnalyticsSettings()).map {it.summary.counts.percentage})
    }

    @Test fun pendingCancelledFutureAndSupersededRowsDoNotEnterDenominator() {
        val postponed = row("move",actual="yes",disposition=Disposition.Rescheduled)
        val rows = listOf(postponed,postponed,row("pending"),row("future",future=true),
            row("closed",disposition=Disposition.Holiday),row("cancel",cancellationReason=Reason.Poya.name),
            row("future closed",future=true,disposition=Disposition.Holiday))
        val result = summarize(rows,now)
        assertEquals(1,result.counts.attended)
        assertEquals(1,result.counts.pending)
        assertEquals(0,result.counts.absent)
        assertEquals(1,result.remaining)
        assertEquals(1,result.rescheduled)
        assertEquals(1,result.cancelled)
        assertEquals(2,result.closed)
        assertEquals(1,result.closureDays)
        assertNull(summarize(rows.drop(2),now).counts.percentage)
    }

    @Test fun archivedAndActiveSubjectsAndFiltersStaySeparate() {
        val hosted = row("active",actual="yes",kind="Lab",mode="Online")
        val archived = row("archive",b,"no",day.minusDays(5))
        val filter = ReportFilter(semester=1,subject=a,from=day,through=day,kind="Lab",mode="Online",
            status=AttendanceStatus.ATTENDED)
        assertEquals(listOf(hosted),listOf(hosted,archived).filter(filter::matches))
        assertTrue(ReportFilter(semester=2).matches(archived))
        val archivedFuture = row("archived future",b,future=true).copy(eligibleFuture=false)
        assertEquals(0,summarize(listOf(archivedFuture),now).remaining)
        assertFalse(ReportFilter(from=day,through=day.minusDays(1)).matches(hosted))
        assertFalse(filter.copy(kind="Tutorial").matches(hosted))
    }

    @Test fun academicDateUsesSelectedSemesterZone() {
        val instant = Instant.parse("2027-01-03T19:00:00Z").toEpochMilli()
        val state = AnalyticsState(semesters=listOf(SemesterEntity(id=1,name="Term",zone="Asia/Colombo"),
            SemesterEntity(id=2,name="Term",zone="UTC")),now=instant)
        assertEquals(day,state.today(1))
        assertEquals(day.minusDays(1),state.today(2))
    }

    @Test fun trendPreservesEmptyWeeksAndUsesConfirmedCumulativeTotals() {
        val points = trend(listOf(row("a",actual="yes"),row("c",actual="no",date=day.plusWeeks(2))),
            day,day.plusWeeks(2),false)
        assertEquals(listOf(100.0,null,0.0),points.map {it.period})
        assertEquals(listOf(100.0,null,50.0),points.map {it.cumulative})
        val january = day.withDayOfMonth(1)
        val monthly = trend(listOf(row("a",actual="yes"),row("c",actual="no",date=january.plusMonths(2))),
            january,january.plusMonths(2),true)
        assertEquals(listOf(january,january.plusMonths(1),january.plusMonths(2)),monthly.map { it.start })
        assertNull(monthly[1].period)
    }

    @Test fun absenceAndCancellationReasonsUseSeparateValidatedOutcomes() {
        val result = summarize(listOf(row("sick",actual="no",actualReason=Reason.Sick.name),row("unknown",actual="no"),
            row("poya",cancellationReason=Reason.Poya.name),row("closure",disposition=Disposition.Holiday)),now)
        assertEquals(setOf(Reason.Sick,null),result.absenceReasons.map {it.reason}.toSet())
        assertEquals(setOf(Reason.Poya,null),result.cancellationReasons.map {it.reason}.toSet())
        assertTrue(result.absenceReasons.all { it.count == 1 && it.share == .5 })
        assertTrue(ReportReason(false,null).matches(AttendanceStatus.ABSENT,"",""))
        assertFalse(ReportReason(false,null).matches(AttendanceStatus.PENDING,"",""))
    }

    @Test fun subjectOverridesSemesterThenGlobal() {
        val targets = AnalyticsSettings(globalTarget=8000,semesterTargets=mapOf(1L to 8500),
            subjectTargets=mapOf(a.preferenceKey to 9000))
        assertEquals(9000,targets.target(1,a))
        assertEquals(8500,targets.target(1))
        assertEquals(8500,targets.target(1,SubjectKey(1,11)))
        assertEquals(8000,targets.target(2,b))
        assertEquals(8000,targets.target(null))
    }

    @Test fun fixedScheduleAndConsecutiveRecoveryUseDifferentDenominators() {
        val fixed = forecast(8,2,5,8000)
        assertEquals(4L,fixed.required)
        assertEquals(1L,fixed.canMiss)
        assertEquals(0L,fixed.consecutive)
        assertEquals(86.6666666667,fixed.best!!,.000001)
        assertEquals(53.3333333333,fixed.worst!!,.000001)
        assertEquals(80.0,fixed.projection(4,1)!!,.00001)
        val impossible = forecast(3,2,4,8000)
        assertEquals(5L,impossible.required)
        assertEquals(5L,impossible.consecutive)
        assertFalse(impossible.achievable)
        assertNull(impossible.canMiss)
    }

    @Test fun exactArithmeticHandlesBoundaryTargetsAndZeroDenominators() {
        assertEquals(2L,forecast(4,2,2,7500).required)
        assertEquals(3L,forecast(4,2,2,7501).required)
        assertNull(forecast(5,1,20,10_000).consecutive)
        assertFalse(forecast(5,1,20,10_000).achievable)
        assertTrue(forecast(2,0,0,10_000).achievable)
        assertNull(forecast(0,0,0,8000).current)
        assertNull(forecast(0,0,0,8000).best)
        assertEquals(1L,forecast(0,0,0,8000).consecutive)
    }

    @Test fun whatIfBoundsKeepPastUnresolvedAndRealRecordsSeparate() {
        val rows = listOf(row("a",actual="yes"),row("b",actual="no"),row("unknown"),row("future",future=true))
        val s = summarize(rows,now)
        val plan = forecast(s.counts.attended,s.counts.absent,s.remaining,8000)
        assertEquals(66.6666666667,plan.projection(1,0)!!,.000001)
        assertEquals(75.0,plan.projection(1,0,1,true)!!,.000001)
        assertEquals(50.0,plan.projection(1,0,1,false)!!,.000001)
        assertNull(plan.projection(1,1))
        assertEquals(50.0,summarize(rows,now).counts.percentage!!,.000001)
    }

    @Test fun warningTransitionsApplyCooldownAndQuietHours() {
        assertEquals(Risk.Unavailable,risk(forecast(0,0,10,8000),500))
        assertEquals(Risk.NearTarget,risk(forecast(8,2,5,8000),500))
        assertEquals(Risk.BelowTarget,risk(forecast(7,3,10,8000),500))
        assertEquals(Risk.Unreachable,risk(forecast(3,2,4,8000),500))
        assertNull(warningAt(Risk.BelowTarget,Risk.BelowTarget,500,now))
        assertNull(warningAt(Risk.OnTrack,null,null,now))
        assertEquals(500+WARNING_COOLDOWN, warningAt(Risk.OnTrack,Risk.BelowTarget,500,now))
        val zone=ZoneId.of("UTC")
        val quiet=Instant.parse("2027-01-04T23:00:00Z").toEpochMilli()
        assertEquals(Instant.parse("2027-01-05T06:00:00Z").toEpochMilli(),
            deferQuiet(warningAt(Risk.Unreachable,null,null,quiet)!!,zone,NoticeSettings()))
    }
}
