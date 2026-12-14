package com.unimate.app.domain.timetable

import com.unimate.app.data.local.ScheduledRow
import com.unimate.app.data.repository.resolveOccurrence
import com.unimate.app.domain.calendar.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ScheduleTest {
    private val monday=LocalDate.of(2027,3,1)
    private val rule=SessionRule(code="CS1001",start="19:00",end="21:00")
    private val draft=ScheduleDraft(name="Spring",start=monday.toString(),end=monday.plusWeeks(4).toString(),rules=listOf(rule))
    @Test fun weeklyDatesRespectBothBoundaries() {
        assertEquals(listOf(monday.plusWeeks(1),monday.plusWeeks(2)),rule.dates(monday.plusDays(1),monday.plusWeeks(2)).toList())
    }
    @Test fun alternateWeeksRequireExplicitPhase() {
        val alternate=rule.copy(cycle=Cycle.Fortnightly)
        assertTrue(alternate.dates(monday,monday.plusWeeks(3)).none())
        assertNotNull(alternate.copy(anchor=monday.plusDays(1).toString()).problem())
        assertEquals(listOf(monday.plusWeeks(1),monday.plusWeeks(3)),alternate.copy(anchor=monday.plusWeeks(1).toString())
            .dates(monday,monday.plusWeeks(4)).toList())
    }
    @Test fun onceAndExcludedSessions() {
        assertEquals(listOf(monday),rule.copy(cycle=Cycle.Once,anchor=monday.toString()).dates(monday,monday.plusYears(1)).toList())
        assertTrue(rule.copy(included=false).dates(monday,monday.plusWeeks(1)).none())
    }
    @Test fun applicableOverlapsIncludeBothOptionalSubjects() {
        val other=rule.copy(ruleId="second",code="XX2000",groupName="G2")
        assertEquals(1,conflicts(draft.copy(rules=listOf(rule,other))).size)
        assertTrue(conflicts(draft.copy(rules=listOf(rule,other.copy(included=false)))).isEmpty())
    }
    @Test fun oppositeLabPhasesDoNotConflict() {
        val a=rule.copy(cycle=Cycle.Fortnightly,anchor=monday.toString())
        val b=a.copy(code="XX2001",ruleId="other",anchor=monday.plusWeeks(1).toString())
        assertTrue(conflicts(draft.copy(rules=listOf(a,b))).isEmpty())
    }
    @Test fun incompleteFieldsAndHistoricalUpdatesFailValidation() {
        assertNull(draft.problem(monday))
        assertNotNull(draft.copy(baseVersion=1,effective=monday.minusDays(1).toString()).problem(monday))
        assertNotNull(draft.copy(zone="invalid").problem(monday))
        assertNotNull(rule.copy(end="18:00").problem())
        assertNotNull(rule.copy(start="25:00").problem())
    }
    @Test fun duplicateReviewMatchesActivationValidation() {
        val duplicate = rule.copy(ruleId = "second", code = " cs1001 ")
        val excluded = rule.copy(ruleId = "excluded", included = false)
        val separateGroup = rule.copy(ruleId = "group", groupName = "G2")
        val conflicting = draft.copy(rules = listOf(rule, duplicate, excluded, separateGroup))
        assertEquals(listOf(rule, duplicate), conflicting.duplicateRules())
        assertEquals("Remove or exclude duplicate sessions before activating.", conflicting.problem(monday))

        val resolved = conflicting.copy(rules = listOf(rule, duplicate.copy(included = false), excluded, separateGroup))
        assertTrue(resolved.duplicateRules().isEmpty())
        assertNull(resolved.problem(monday))
    }
    @Test fun reimportRetainsGroupSelectionsAndReportsModifications() {
        val old=listOf(rule.copy(groupName="North",included=false),rule.copy(ruleId="two",groupName="South"))
        val imported=old.map { it.copy(ruleId="fresh"+it.ruleId,included=true,start="18:00") }
        val revision=reconcile(old,imported)
        assertEquals(old.map { it.ruleId },revision.map { it.ruleId })
        assertFalse(revision.first().included)
        assertEquals(2,compareRules(old,revision).modified.size)
        assertTrue(compareRules(old,reconcile(old,old)).added.isEmpty())
    }
    @Test fun comparisonListsAddedAndRemovedRules() {
        val next=rule.copy(ruleId="new")
        val change=compareRules(listOf(rule),listOf(next))
        assertEquals(listOf(next),change.added)
        assertEquals(listOf(rule),change.removed)
    }
    private val row=ScheduledRow("1:a:2027-03-01",1,monday.toString(),rule,null,null,null,null,null,null)
    private val holiday=CalendarEvent("h",EventDetails("Holiday",monday,category=EventCategory.UNIVERSITY_HOLIDAY),createdAt=0,updatedAt=0)
    @Test fun publicHolidayNeedsExplicitEffectAndSemesterMatch() {
        assertFalse(resolveOccurrence(row,listOf(holiday)).cancelled)
        val closed=holiday.copy(details=holiday.details.copy(lectureImpact=LectureImpact.NO_LECTURES))
        assertTrue(resolveOccurrence(row,listOf(closed)).cancelled)
        assertFalse(resolveOccurrence(row,listOf(closed.copy(details=closed.details.copy(semesterId=2)))).cancelled)
    }
    @Test fun scheduledExceptionOnHolidayAndCalendarIdentity() {
        val closed=holiday.copy(details=holiday.details.copy(lectureImpact=LectureImpact.NO_LECTURES))
        val moved=resolveOccurrence(row.copy(changedDay=monday.toString(),delivery="Online",note="Replacement"),listOf(closed))
        assertFalse(moved.cancelled)
        assertEquals("schedule/"+row.occurrenceId,moved.calendarEntry().event.id)
        assertEquals(EventCategory.ONLINE_LECTURE,moved.calendarEntry().event.details.category)
        val cancelled=resolveOccurrence(row.copy(cancelled=true),emptyList())
        assertEquals(EventStatus.CANCELLED,cancelled.calendarEntry().event.details.status)
    }
}
