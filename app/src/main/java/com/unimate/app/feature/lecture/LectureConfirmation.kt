package com.unimate.app.feature.lecture

enum class LectureStep {
    AVAILABILITY, INTENTION, CANCELLATION, INTENDED_ABSENCE, ACTUAL, ACTUAL_ABSENCE, PENDING, REMIND_LATER, COMPLETE;

    fun answer(yes: Boolean): LectureStep = when (this) {
        AVAILABILITY -> if (yes) INTENTION else CANCELLATION
        INTENTION -> if (yes) COMPLETE else INTENDED_ABSENCE
        ACTUAL -> if (yes) COMPLETE else ACTUAL_ABSENCE
        else -> error("This step has no yes/no question")
    }
}

enum class ConfirmationReason {
    PUBLIC_HOLIDAY, UNIVERSITY_HOLIDAY, CANCELLED_BY_LECTURER, RESCHEDULED, UNIVERSITY_CLOSED,
    ACADEMIC_ACTIVITIES_SUSPENDED, SICK, PERSONAL, TRANSPORT, OVERSLEPT, FAMILY, INTERNET, OTHER;

    fun canSubmit(detail: String): Boolean = this != OTHER || detail.isNotBlank()
}

val cancellationReasons = listOf(
    ConfirmationReason.PUBLIC_HOLIDAY, ConfirmationReason.UNIVERSITY_HOLIDAY,
    ConfirmationReason.CANCELLED_BY_LECTURER, ConfirmationReason.RESCHEDULED,
    ConfirmationReason.UNIVERSITY_CLOSED, ConfirmationReason.ACADEMIC_ACTIVITIES_SUSPENDED,
    ConfirmationReason.OTHER,
)

val absenceReasons = listOf(
    ConfirmationReason.SICK, ConfirmationReason.PERSONAL, ConfirmationReason.TRANSPORT,
    ConfirmationReason.OVERSLEPT, ConfirmationReason.FAMILY, ConfirmationReason.INTERNET,
    ConfirmationReason.OTHER,
)
