package com.unimate.app.feature.timetable

import java.time.LocalDate

data class ImportDraft(
    val academicYear: String = "",
    val semesterName: String = "",
    val start: LocalDate? = null,
    val end: LocalDate? = null,
    val group: String = "",
    val fileName: String = "",
) {
    val hasValidDates: Boolean
        get() = start != null && end != null && !end.isBefore(start)

    val canReview: Boolean
        get() = academicYear.isNotBlank() && semesterName.isNotBlank() && hasValidDates && fileName.isNotBlank()
}
