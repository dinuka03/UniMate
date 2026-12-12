package com.unimate.app.domain.reminder

import com.unimate.app.domain.calendar.CalendarEvent
import com.unimate.app.domain.calendar.EventCategory
import com.unimate.app.domain.calendar.EventDetails
import com.unimate.app.domain.calendar.RepeatFrequency
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class ReminderPlanTest {
    private val zone = ZoneId.of("Asia/Colombo")
    private val day = LocalDate.of(2027, 1, 4)
    private val base = NoticeSettings(quiet = false)
    private val start = at(540)
    private val end = at(600)
    private val slot = LectureSlot("course-a", day, start, end, "CS101 · Algorithms", "09:00–10:00 · Physical")
    private fun at(minute: Int) = millis(day, minute, zone)
    private fun candidate(now: Long, answers: Answers = Answers(), settings: NoticeSettings = base,
                          slot: LectureSlot = this.slot, cadence: Cadence = Cadence()) =
        lectureCandidate(slot, answers, zone, now, settings) { cadence }

    @Test fun combinedConfirmationUsesOneCadenceAndKeepsOnlyUnresolvedQuestions() {
        fun combined(answers: Answers, signature: Boolean, version: Long = 1, cadence: Cadence = Cadence()) =
            postLectureCandidate(slot, answers, signature, version, zone, end, base) { cadence }
        val unknown = requireNotNull(combined(Answers(), true))
        assertEquals(end, unknown.at)
        assertEquals(Question.PastAvailability, unknown.question)
        assertFalse(unknown.signaturePending)
        val held = Answers(availability = "on")
        val both = requireNotNull(combined(held, true))
        assertEquals(unknown.key, both.key)
        assertEquals(Question.Actual, both.question)
        assertTrue(both.signaturePending)
        val cadence = Cadence(attempts = 1, last = end)
        val signedOnly = requireNotNull(combined(held, false, cadence = cadence))
        assertEquals(Question.Actual, signedOnly.question)
        assertFalse(signedOnly.signaturePending)
        val attended = held.copy(actual = "yes")
        val attendedOnly = requireNotNull(combined(attended, true, cadence = cadence))
        assertNull(attendedOnly.question)
        assertTrue(attendedOnly.signaturePending)
        assertEquals(end + 30 * 60_000L, attendedOnly.at)
        assertNotEquals(attendedOnly.key, combined(attended, true, version = 2)?.key)
        assertNull(combined(attended, false))
        assertNull(combined(Answers(availability = "reason"), true)?.at)
        assertNull(combined(Answers(availability = "cancelled"), true))
    }

    @Test fun preLectureOffsetAndUniqueAdjacentAndOverlappingSessions() {
        val rows = listOf(slot, slot.copy(id="course-b", starts=end, ends=at(660)),
            slot.copy(id="course-c", starts=at(550), ends=at(650)))
        val plans = rows.map { candidate(at(420), slot=it)!! }
        assertEquals(listOf(at(525),at(585),at(535)), plans.map { it.at })
        assertEquals(3, plans.map { it.key }.distinct().size)
        assertEquals(at(510), candidate(at(420), settings=base.copy(beforeMinutes=30))?.at)
    }

    @Test fun answeredIntentionDoesNotRecordAttendanceAndPostTimeStartsAtEnd() {
        var answered = Answers().answer(Question.Availability, Reply.Yes)!!
        assertEquals(Question.Intention, answered.question(false))
        answered = answered.answer(Question.Intention, Reply.Yes)!!
        assertEquals("", answered.actual)
        assertNull(candidate(end-1, answered))
        assertEquals(Question.Actual, candidate(end, answered)?.question)
        assertEquals(end, candidate(end, answered)?.at)
    }

    @Test fun unansweredAvailabilityTransitionsAfterEnd() {
        assertEquals(Question.Availability, candidate(end-1)?.question)
        assertEquals(Question.PastAvailability, candidate(end)?.question)
        assertNotEquals(candidate(end-1)?.key, candidate(end)?.key)
        assertNull(candidate(end, settings=base.copy(after=false))?.at)
    }

    @Test fun reasonMustMatchCancellationAndAbsenceAndCancellationHaltsWorkflow() {
        val needsReason = Answers().answer(Question.Availability, Reply.No)!!
        assertEquals(Question.Cancellation, needsReason.question(true))
        assertNull(needsReason.answer(Question.Cancellation, Reply.Reason, Reason.Sick))
        val cancelled = needsReason.answer(Question.Cancellation, Reply.Reason, Reason.Poya, "Confirmed")!!
        assertEquals("Confirmed", cancelled.cancellationNote)
        assertNull(candidate(end, cancelled))
        assertNull(candidate(end, slot=slot.copy(cancelled=true)))
        val noIntent=Answers(availability="on").answer(Question.Intention, Reply.No)!!
        val reasoned=noIntent.answer(Question.IntendedAbsence, Reply.Reason, Reason.Transport)!!
        assertEquals("no", reasoned.intention)
        assertEquals("", reasoned.actual)
        assertEquals(Question.Actual, reasoned.question(true))
    }

    @Test fun ignoredRemindersUseIntervalAndStopAtConfiguredLimit() {
        val first = at(525)
        val last = at(530)
        val tested = nextPrompt(first, last, end, at(1200), zone, base.copy(repeatMinutes=10), Cadence(2,last))
        assertEquals(at(540), tested)
        assertNull(nextPrompt(first,last,end,at(1200),zone,base.copy(limit=RepeatLimit.Three),Cadence(3,last)))
        assertNull(nextPrompt(first,last,end,at(1200),zone,base.copy(limit=RepeatLimit.Five),Cadence(5,last)))
        assertEquals(at(560),nextPrompt(first,last,end,at(1200),zone,base,Cadence(99,last)))
        assertNull(nextPrompt(first,last,null,at(540),zone,base.copy(limit=RepeatLimit.EndOfDay),Cadence(1,last)))
    }

    @Test fun snoozeOverridesNormalRepeatAndQuietHoursCrossMidnight() {
        val latest = at(1310)
        val quiet = base.copy(quiet=true, repeat=false)
        val followingMorning = millis(day.plusDays(1),360,zone)
        assertEquals(followingMorning, deferQuiet(at(1390),zone,quiet))
        assertEquals(at(360),deferQuiet(at(120),zone,quiet))
        assertEquals(followingMorning, nextPrompt(at(1300),latest,null,at(1439),zone,quiet,Cadence(1,latest,at(1330))))
        assertNull(nextPrompt(at(1300),latest,null,at(1439),zone,quiet,Cadence(1,latest)))
        assertEquals(at(1319),deferQuiet(at(1319),zone,quiet))
    }

    @Test fun morningIsWeekdayFilteredAndShowsHolidaysAlongsideLectures() {
        val holiday = CalendarEvent("h",EventDetails("Public holiday",day,category=EventCategory.PUBLIC_HOLIDAY),createdAt=0,updatedAt=0)
        val settings=base.copy(weekdays=1)
        val result=agendaCandidates(at(420),zone,settings,listOf(slot),listOf(holiday)) { false }.single()
        assertEquals(at(450),result.at)
        assertTrue(result.body.contains("1 scheduled lectures"))
        assertTrue(result.body.contains("Public holiday"))
        assertTrue(agendaCandidates(at(420),zone,settings.copy(weekdays=2),listOf(slot),listOf(holiday)) { false }.isEmpty())
        assertTrue(agendaCandidates(at(420),zone,settings,listOf(slot),listOf(holiday)) { it==result.key }.isEmpty())
    }

    @Test fun recurringCalendarEntriesUseOccurrenceKeysAndAcademicOffsets() {
        val event = CalendarEvent("personal",EventDetails("Review",day,allDay=false,startTime=LocalTime.of(9,0),
            endTime=LocalTime.of(10,0),frequency=RepeatFrequency.DAILY,repeatUntil=day.plusDays(3),reminderMinutes=15),
            createdAt=0, updatedAt=0)
        val candidates=agendaCandidates(at(420),zone,base.copy(morning=false),emptyList(),listOf(event)) { false }
        assertEquals(at(525), candidates.first().at)
        assertEquals(candidates.size,candidates.map { it.key }.distinct().size)
        assertTrue(candidates.size>=2)
    }

    @Test fun deniedExactAccessKeepsInexactWakeAndCancellationClearsBoth() {
        assertEquals(AlarmTimes(null, start), alarmTimes(start, false))
        assertEquals(AlarmTimes(start, start + 60_000), alarmTimes(start, true))
        assertEquals(AlarmTimes(null, null), alarmTimes(null, true))
    }

    @Test fun rescheduleInvalidatesOldActionKeyAndDstUsesCalendarWallTime() {
        assertNotEquals(candidate(at(420))?.key,candidate(at(420),slot=slot.copy(starts=at(600),ends=at(660)))?.key)
        val newYork=ZoneId.of("America/New_York")
        val dst=LocalDate.of(2027,3,14)
        val wallTime=java.time.Instant.ofEpochMilli(millis(dst,150,newYork)).atZone(newYork)
        assertEquals(LocalTime.of(3,30),wallTime.toLocalTime())
    }
}
