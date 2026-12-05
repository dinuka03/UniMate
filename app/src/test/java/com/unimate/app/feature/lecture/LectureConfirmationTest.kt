package com.unimate.app.feature.lecture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LectureConfirmationTest {
    @Test
    fun availabilitySeparatesLectureCancellationFromAttendanceIntention() {
        assertEquals(LectureStep.INTENTION, LectureStep.AVAILABILITY.answer(true))
        assertEquals(LectureStep.CANCELLATION, LectureStep.AVAILABILITY.answer(false))
    }

    @Test
    fun intentionAndActualAttendanceHaveSeparateAbsenceSteps() {
        assertEquals(LectureStep.INTENDED_ABSENCE, LectureStep.INTENTION.answer(false))
        assertEquals(LectureStep.ACTUAL_ABSENCE, LectureStep.ACTUAL.answer(false))
        assertEquals(LectureStep.COMPLETE, LectureStep.INTENTION.answer(true))
        assertEquals(LectureStep.COMPLETE, LectureStep.ACTUAL.answer(true))
    }

    @Test
    fun cancellationAndAbsenceListsShareOnlyOther() {
        assertEquals(setOf(ConfirmationReason.OTHER), cancellationReasons.intersect(absenceReasons.toSet()))
        assertTrue(ConfirmationReason.UNIVERSITY_HOLIDAY in cancellationReasons)
        assertTrue(ConfirmationReason.SICK in absenceReasons)
    }

    @Test
    fun otherRequiresAnExplanation() {
        assertFalse(ConfirmationReason.OTHER.canSubmit("  "))
        assertTrue(ConfirmationReason.OTHER.canSubmit("Provided a reason"))
        assertTrue(ConfirmationReason.FAMILY.canSubmit(""))
    }
}
