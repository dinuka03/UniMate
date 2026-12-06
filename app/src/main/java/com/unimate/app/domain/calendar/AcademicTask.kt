package com.unimate.app.domain.calendar

import java.time.LocalDateTime

enum class TaskStatus { Pending, InProgress, Completed, Cancelled, Overdue }
enum class TaskPriority { Low, Normal, High, Urgent }

data class AcademicTask(
    val status: TaskStatus = TaskStatus.Pending,
    val priority: TaskPriority = TaskPriority.Normal,
    val moduleId: Long? = null,
    val notes: String = "",
    val completedAt: Long? = null,
    val reminderOffsets: List<Int> = emptyList(),
) {
    val open get() = status == TaskStatus.Pending || status == TaskStatus.InProgress
}

val academicTaskCategories = listOf(
    EventCategory.ASSIGNMENT, EventCategory.EXAMINATION, EventCategory.QUIZ,
    EventCategory.PRACTICAL_SUBMISSION, EventCategory.PROJECT_DEADLINE,
    EventCategory.PRESENTATION, EventCategory.OTHER,
)

val CalendarEvent.due: LocalDateTime
    get() = details.endDate.atTime(details.endTime ?: java.time.LocalTime.of(23, 59))

fun CalendarEvent.taskStatus(now: LocalDateTime): TaskStatus? = task?.let {
    if (it.open && now > due) TaskStatus.Overdue else it.status
}
