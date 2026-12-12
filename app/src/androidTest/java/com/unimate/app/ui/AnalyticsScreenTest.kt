package com.unimate.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.unimate.app.data.local.SemesterEntity
import com.unimate.app.data.local.SignatureStatus
import com.unimate.app.domain.AttendanceStatus
import com.unimate.app.domain.analytics.ReportRow
import com.unimate.app.domain.analytics.SubjectKey
import com.unimate.app.domain.analytics.ReportFilter
import com.unimate.app.domain.analytics.SignatureReportRow
import com.unimate.app.domain.attendance.AttendanceDecision
import com.unimate.app.domain.attendance.Disposition
import com.unimate.app.domain.reminder.Answers
import com.unimate.app.feature.reports.AnalyticsScreen
import com.unimate.app.feature.reports.AnalyticsState
import com.unimate.app.feature.reports.ReportLink
import com.unimate.app.feature.reports.SmartCalculator
import com.unimate.app.feature.reports.SignatureAnalyticsState
import com.unimate.app.feature.reports.signatureAnalyticsItems
import androidx.compose.ui.platform.testTag
import com.unimate.app.ui.theme.UniMateTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class AnalyticsScreenTest {
    @get:Rule val compose = createComposeRule()
    private val day=LocalDate.of(2027,1,4)
    private val now=Instant.parse("2027-01-04T10:00:00Z").toEpochMilli()
    private val subject=SubjectKey(1,7)
    private fun row(id: String, answer: String, online: Boolean=false, future: Boolean=false) =
        ReportRow(id,subject,"CS1001","Networks",if(future) day.plusDays(1) else day,
            if(future) now+60000 else now-120000,if(future) now+120000 else now-60000,
            "Lecture",if(online) "Online" else "Physical",
            AttendanceDecision(Answers(availability="on",actual=answer),Disposition.Scheduled,!future))
    private val term=SemesterEntity(id=1,name="Test semester",start=day.toString(),end=day.plusDays(30).toString(),zone="UTC",active=true)
    private fun state() = AnalyticsState(listOf(row("a","yes",true),row("b","no"),row("c","",future=true),
        row("d","",future=true)),listOf(term),now=now,loading=false)

    @Test fun compactChartLegendDrillsIntoConfirmedRecords() {
        var result: ReportLink?=null
        val fixture = state()
        compose.setContent { UniMateTheme(true) {
            Box(Modifier.width(300.dp)) {
                AnalyticsScreen(fixture,null,{result=it},{_,_->},{_,_->},{})
            }
        } }
        val page=compose.onNodeWithTag("reports:content")
        page.performScrollToIndex(1)
        awaitAttendance("50%")
        page.performScrollToNode(hasText("Attendance composition"))
        page.performScrollToNode(hasText("Attended",substring=false))
        compose.onNodeWithText("Attended",substring=false).performClick()
        compose.runOnIdle {
            assertEquals(AttendanceStatus.ATTENDED,result?.filter?.status)
            assertEquals(1L,result?.filter?.semester)
        }
    }

    @Test fun calculatorUpdatesForecastAfterChangingGoal() {
        compose.setContent { UniMateTheme(false) { SmartCalculator(state(),1,subject) } }
        compose.onNodeWithText("80%").performScrollTo().assertExists()
        compose.onNodeWithText("Target achievable").performScrollTo().assertExists()
        compose.onNode(hasText("75%", substring = false) and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithText("Yes").performScrollTo().assertExists()
        compose.onNodeWithText("Maximum sessions you can miss").performScrollTo().assertExists()
    }

    @Test fun signatureReportAndCalculatorKeepSeparateResults() {
        val fixture = SignatureAnalyticsState(listOf(
            SignatureReportRow(subject, "CS1001", day, SignatureStatus.SIGNED),
            SignatureReportRow(subject, "CS1001", day, SignatureStatus.NOT_SIGNED),
            SignatureReportRow(subject, "CS1001", day, SignatureStatus.PENDING),
            SignatureReportRow(subject, "CS1001", day, SignatureStatus.NOT_APPLICABLE),
            SignatureReportRow(subject, "CS1001", day, null),
        ), loading = false)
        var saved: Triple<Long?, SubjectKey?, Int?>? = null
        compose.setContent { UniMateTheme(false) {
            LazyColumn(Modifier.testTag("signature-fixture")) {
                signatureAnalyticsItems(fixture, ReportFilter(1, subject)) { semester, module, target ->
                    saved = Triple(semester, module, target)
                }
            }
        } }
        val page = compose.onNodeWithTag("signature-fixture")
        page.performScrollToNode(hasText("Signature status breakdown"))
        page.performScrollToNode(hasText("Signature rates by module"))
        page.performScrollToNode(hasText("Signature target calculator"))
        compose.onNodeWithText("Unreachable with the assumed future lectures").performScrollTo().assertExists()
        compose.onNode(hasText("Target percentage", substring = true) and hasSetTextAction()).performScrollTo().performTextReplacement("100")
        compose.onNodeWithText("Save signature target").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(Triple(1L, subject, 10_000), saved) }
        compose.onNodeWithText("Maximum future unsigned lectures").performScrollTo().assertExists()
        compose.onNodeWithText("Attendance composition").assertDoesNotExist()
    }

    @Test fun renderUpdatesWhenAttendanceIsCorrected() {
        val fixture=mutableStateOf(state())
        compose.setContent { UniMateTheme(false) { AnalyticsScreen(fixture.value,null,{},{_,_->},{_,_->},{}) } }
        val page=compose.onNodeWithTag("reports:content")
        page.performScrollToIndex(1)
        awaitAttendance("50%")
        compose.runOnIdle {
            fixture.value=state().copy(rows=listOf(row("a","yes",true),row("b","yes")))
        }
        awaitAttendance("100%")
        compose.onNodeWithText("100%",substring=false).assertExists()
    }

    private fun awaitAttendance(percentage: String) {
        try {
            compose.waitUntil(15_000) {
                compose.onAllNodesWithText(percentage, substring = false).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (error: ComposeTimeoutException) {
            throw AssertionError(compose.onRoot(useUnmergedTree = true).printToString(), error)
        }
    }
}
