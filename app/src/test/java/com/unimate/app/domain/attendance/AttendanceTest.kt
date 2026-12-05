package com.unimate.app.domain.attendance

import com.unimate.app.domain.AttendanceStatus
import com.unimate.app.domain.reminder.Answers
import com.unimate.app.domain.reminder.Question
import com.unimate.app.domain.reminder.Reason
import com.unimate.app.domain.reminder.Reply
import com.unimate.app.domain.reminder.answer
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class AttendanceTest {
    private fun decision(answers: Answers = Answers(), ended: Boolean = true,
        disposition: Disposition = Disposition.Scheduled) = AttendanceDecision(answers, disposition, ended)

    @Test fun availabilityAndIntentionDoNotCreateFinalAttendance() {
        assertEquals(Question.Availability, decision(ended=false).question)
        assertEquals(Question.PastAvailability, decision().question)
        val available = requireNotNull(Answers().answer(Question.Availability, Reply.Yes))
        assertEquals(Question.Intention, decision(available, ended=false).question)
        val intended = requireNotNull(available.answer(Question.Intention, Reply.Yes))
        assertEquals(Actual.Pending, decision(intended).actual)
        assertEquals(Question.Actual, decision(intended).question)
        assertEquals(Actual.Attended, decision(requireNotNull(intended.answer(Question.Actual, Reply.Yes))).actual)
    }

    @Test fun anIntentionTapAfterLectureEndDoesNotBecomeActualAttendance() {
        val held = Answers(availability="on")
        assertEquals("yes", decision(held, ended=false).respond(Question.Intention, Reply.Yes, null, "")?.intention)
        assertNull(decision(held).respond(Question.Intention, Reply.Yes, null, ""))
        assertEquals("yes", decision(held).respond(Question.Actual, Reply.Yes, null, "")?.actual)
    }

    @Test fun futureAndUnknownCannotBeFinalizedByCorrection() {
        assertNull(correct(decision(Answers(availability="on"), ended=false), Correction.Attended, null, ""))
        assertNull(correct(decision(), Correction.Attended, null, ""))
        assertNull(decision(Answers(availability="on", actual="no"), ended=false).status)
        assertEquals(AttendanceStatus.PENDING, decision(Answers(actual="yes")).status)
    }

    @Test fun absenceReasonsStaySeparateFromIntentionAndCancellation() {
        val intended = Answers(availability="on", intention="no", intentionReason=Reason.Transport.name)
        val marked = correct(decision(intended), Correction.Absent, Reason.Internet, "Lost connection")!!
        val cancelled = correct(decision(marked), Correction.Cancel, Reason.Poya, "Closed")!!
        assertEquals(Reason.Transport.name, marked.intentionReason)
        assertEquals(Reason.Internet.name, marked.actualReason)
        assertEquals("Lost connection", marked.actualNote)
        assertEquals("", cancelled.actual)
        assertEquals(Reason.Poya.name, cancelled.cancellationReason)
        assertNull(correct(decision(intended), Correction.Absent, Reason.Poya, ""))
        assertNull(correct(decision(intended), Correction.Cancel, Reason.Internet, ""))
    }

    @Test fun reopeningClearsFinalAttendanceAndReturnsToAvailability() {
        val original = decision(Answers(availability="on", actual="yes", intention="yes"))
        val revised = correct(original, Correction.Reopen, null, "")!!
        assertEquals(Actual.Pending, decision(revised).actual)
        assertEquals(Question.PastAvailability, decision(revised).question)
        assertEquals(Intention.Attend, decision(revised).intention)
    }

    @Test fun intentionCanBeChangedBeforeSessionEnds() {
        val answer = Answers(availability="on", intention="no", intentionReason=Reason.Transport.name, intentionNote="Delayed")
        val edited = correct(decision(answer, ended=false), Correction.Intention, null, "")!!
        assertEquals(Intention.Undecided, decision(edited, ended=false).intention)
        assertEquals("", edited.intentionReason)
        assertEquals("", edited.intentionNote)
        assertNull(correct(decision(answer), Correction.Intention, null, ""))
    }

    @Test fun percentagesOnlyUseHeldMeetingsWithActualDecisions() {
        val held = Answers(availability="on")
        val rows = listOf(decision(held.copy(actual="yes")), decision(held.copy(actual="yes"), disposition=Disposition.Rescheduled),
            decision(held.copy(actual="no")), decision(held), decision(), decision(held, ended=false),
            decision(disposition=Disposition.Holiday), decision(Answers(availability="cancelled")))
        val total = totals(rows)
        assertEquals(2, total.attended)
        assertEquals(1, total.absent)
        assertEquals(2, total.pending)
        assertEquals(2, total.cancelled)
        assertEquals(4, total.held)
        assertEquals(200.0 / 3, requireNotNull(total.percentage), 1e-12)
        assertNull(totals(listOf(decision(), decision(disposition=Disposition.Holiday))).percentage)
    }

    @Test fun finalResultSurvivesLaterHolidayEffect() {
        val existing = decision(Answers(availability="on", actual="yes"), disposition=Disposition.Holiday)
        assertEquals(AttendanceStatus.ATTENDED, existing.status)
        assertNull(existing.question)
        assertEquals(AttendanceStatus.HOLIDAY, decision(disposition=Disposition.Holiday).status)
    }

    @Test fun stableIdsAndSessionTypeKeepFilterGroupsDistinct() {
        val monday = LocalDate.of(2027,1,4)
        val filter = AttendanceFilter(semester=3,module=9,from=monday,through=monday.plusDays(6),
            status=AttendanceStatus.RESCHEDULED,kind="Lab",mode="Online",query="NETWORK")
        val moved = decision(Answers(availability="on",actual="no"), disposition=Disposition.Rescheduled)
        assertTrue(filter.matches(3,9,monday,moved,"Lab","Online","Network design"))
        assertFalse(filter.matches(4,9,monday,moved,"Lab","Online","Network design"))
        assertFalse(filter.matches(3,10,monday,moved,"Lab","Online","Network design"))
        assertFalse(filter.matches(3,9,monday.minusDays(1),moved,"Lab","Online","Network design"))
        assertFalse(filter.matches(3,9,monday,moved,"Lecture","Online","Network design"))
    }
}
