package com.unimate.app.feature.productivity

import com.unimate.app.domain.analytics.*
import com.unimate.app.domain.calendar.*
import com.unimate.app.domain.timetable.Delivery
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.Locale

enum class AssistantLink { Timetable, Reports, Planner, Calendar }

data class AssistantAnswer(val text: String, val link: AssistantLink? = null)

private fun normalize(text: String) = text.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{M}\\p{N}% .]"), " ")
    .replace(Regex("\\s+"), " ").trim()

private fun percent(value: Double?) = value?.let { java.text.NumberFormat.getPercentInstance().apply {
    maximumFractionDigits = 2
}.format(it / 100) } ?: "Unavailable"

fun answerQuestion(question: String, data: StudentSnapshot, now: Long): AssistantAnswer {
    val input = when (val normalized = normalize(question)) {
        "ada lectures monawada", "අද දේශන" -> "lectures today"
        "heta lectures monawada", "හෙට දේශන" -> "lectures tomorrow"
        "eelanga lecture eka" -> "next lecture"
        else -> normalized
    }
    if (Regex("\\b(delete|cancel|create|edit|change|mark|add|reschedule|remove|complete)\\b").containsMatchIn(input)) {
        return AssistantAnswer("UniMate Assistant can look up local records. Use the Planner, Calendar or Records to make changes.")
    }
    val local = data.localTime(now)
    val today = local.toLocalDate()
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val period = when {
        "tomorrow" in input -> today.plusDays(1)..today.plusDays(1)
        "this week" in input -> monday..monday.plusDays(6)
        "saturday" in input -> today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY)).let { it..it }
        else -> today..today
    }
    val rows = data.rows(now)
    val subjects = subjectReports(rows, now, data.settings)
    val lectures = data.applicable(now)
    val next = data.next(now)
    val attendanceLink = AssistantLink.Reports
    val timetableLink = AssistantLink.Timetable
    val availableEvents = data.events.filter { it.details.status == EventStatus.SCHEDULED &&
        (it.details.semesterId == null || it.details.semesterId == data.active?.id) }
    val tasks = availableEvents.filter { it.task?.open == true }.sortedBy { it.due }

    if ("holiday" in input) {
        val categories = setOf(EventCategory.PUBLIC_HOLIDAY, EventCategory.POYA_DAY).let {
            if ("next" in input && "public" !in input) it + EventCategory.UNIVERSITY_HOLIDAY else it
        }
        val holidays = availableEvents.filter { it.details.category in categories }
        val holiday = if ("next" in input) holidays.flatMap { it.occurrences(today.plusDays(1), LocalDate.of(2100, 12, 31)).take(1) }
            .minByOrNull { it.date }
        else holidays.firstNotNullOfOrNull { it.occurrences(period.start, period.endInclusive).firstOrNull() }
        return AssistantAnswer(holiday?.let { "${it.date} · ${it.event.details.title}" }
            ?: if (holidays.none { it.details.startDate.year == today.year }) "Public holiday coverage for ${today.year} is unavailable locally."
            else "No matching public holiday is recorded in the local Calendar.", AssistantLink.Calendar)
    }
    if ("exam" in input && "overdue" !in input) {
        val exams = availableEvents.filter { event ->
            val details = event.details
            details.category == EventCategory.EXAMINATION && event.task?.open != false &&
                (details.startDate > today || details.startDate == today &&
                    (details.startTime == null || details.startTime >= local.toLocalTime()))
        }.sortedWith(compareBy({ it.details.startDate }, { it.details.startTime }))
        return AssistantAnswer(exams.take(if ("next" in input) 1 else 6).joinToString("\n") {
            val details = it.details
            "${details.startDate}${details.startTime?.let { time -> " $time" }.orEmpty()} · ${details.title}"
        }.ifBlank { "No upcoming examinations are recorded for the active semester or unassigned events." },
            AssistantLink.Planner)
    }
    if ("assignment" in input || "deadline" in input || "overdue" in input) {
        val matching = tasks.filter {
            when {
                "overdue" in input -> it.due < local
                "assignment" in input -> it.details.category == EventCategory.ASSIGNMENT &&
                    if ("week" in input || "today" in input || "tomorrow" in input) it.due.toLocalDate() in period else it.due >= local
                else -> it.due >= local
            }
        }
        return AssistantAnswer(matching.take(if ("next" in input) 1 else 6).joinToString("\n") {
            "${it.due.toLocalDate()} ${it.due.toLocalTime()} · ${it.details.title}"
        }.ifBlank { "No matching open academic tasks in the current semester or unassigned tasks." }, AssistantLink.Planner)
    }
    if ("event" in input && ("today" in input || "tomorrow" in input || "this week" in input)) {
        val entries = availableEvents.flatMap { event -> event.occurrences(period.start, period.endInclusive)
            .map { it.date to event.details.title }.toList() } +
            lectures.filter { it.day in period }.map { it.day to it.rule.title.ifBlank { it.rule.code } }
        return AssistantAnswer(entries.sortedBy { it.first }.take(8).joinToString("\n") { "${it.first} · ${it.second}" }
            .ifBlank { "No matching events in the local Calendar." }, AssistantLink.Calendar)
    }
    val projection = "can i miss" in input || "reach" in input || "can i still" in input ||
        "can i achieve" in input || ("miss" in input && ("remaining" in input || "more" in input))
    val attendance = projection || "attendance" in input || "missed" in input || "confirmation" in input
    if (attendance) {
        if (data.active == null) return AssistantAnswer("Select an active semester to view its attendance.", attendanceLink)
        if (rows.isEmpty()) return AssistantAnswer("Attendance records are unavailable for the active semester.", attendanceLink)
        val moduleMatches = subjects.filter { subject ->
            rows.filter { it.subject == subject.key }.any { row ->
                listOf(row.code, row.title).map(::normalize).any { name ->
                    name.isNotBlank() && Regex("(?<![\\p{L}\\p{N}])${Regex.escape(name)}(?![\\p{L}\\p{N}])").containsMatchIn(input)
                }
            }
        }
        fun choices() = AssistantAnswer("Which module? Include its code or full title.\n" +
            (moduleMatches.ifEmpty { subjects }).joinToString("\n") { it.label }, attendanceLink)
        if (moduleMatches.size > 1) return choices()
        val selected = moduleMatches.singleOrNull() ?: if ("next lecture" in input && projection) {
            val row = rows.find { it.id == next?.row?.occurrenceId }
                ?: return AssistantAnswer("No upcoming applicable lecture is recorded.", timetableLink)
            subjects.find { it.key == row.subject }
        } else null
        if (projection) {
            val subject = selected ?: return choices()
            val askedTarget = Regex("(\\d+(?:\\.\\d+)?)\\s*%").find(input)?.groupValues?.get(1)?.toDoubleOrNull()
            if (askedTarget != null && askedTarget !in 0.01..100.0) return AssistantAnswer("Choose a target between 0.01% and 100%.")
            val target = askedTarget?.let { kotlin.math.round(it * 100).toInt() } ?: subject.target
            val counts = subject.summary.counts
            val plan = forecast(counts.attended, counts.absent, subject.summary.remaining, target)
            if (plan.confirmed == 0L && plan.remaining == 0) return AssistantAnswer("${subject.label} has no usable attendance data.", attendanceLink)
            val missedText = Regex("miss (\\d+|one|two|three|four|five) more").find(input)?.groupValues?.get(1)
            val missed = missedText?.let { it.toIntOrNull() ?: listOf("one", "two", "three", "four", "five").indexOf(it) + 1 }
                ?: if ("next lecture" in input && "miss" in input) 1 else null
            val scenario = if (missed != null) {
                if (missed > plan.remaining) "Only ${plan.remaining} eligible lectures remain."
                else "Missing $missed and attending the rest gives ${percent(plan.projection(plan.remaining - missed, missed))}."
            } else if (!plan.achievable) "The target is beyond the current timetable forecast."
            else "Attend at least ${plan.required} of ${plan.remaining} remaining lectures. You can miss up to ${plan.canMiss}."
            val decision = if (missed == 1 && "next lecture" in input) {
                if ((plan.canMiss ?: -1) >= 1) "Yes, if you attend enough remaining lectures. "
                else "Missing the next lecture would leave the target out of reach on this timetable. "
            } else ""
            val reachNow = if ("reach" in input) plan.consecutive?.let { " Consecutive attendances needed to reach the target: $it." }
                ?: " The current confirmed absences prevent reaching this percentage." else ""
            return AssistantAnswer("${subject.label} · target ${percent(target / 100.0)}\n$decision$scenario$reachNow\n" +
                "Based on ${counts.attended} attended, ${counts.absent} absent and ${plan.remaining} eligible future lectures. " +
                "${counts.pending} pending confirmations are excluded. The forecast depends on the recorded timetable.", attendanceLink)
        }
        if ("lowest" in input || "below" in input) {
            val known = subjects.filter { it.forecast.current != null }
            val matches = if ("lowest" in input) known.sortedBy { it.forecast.current }.take(1)
                else known.filter { it.forecast.current!! < it.target / 100.0 }
            return AssistantAnswer(matches.joinToString("\n") { "${it.label} · ${percent(it.forecast.current)} (target ${percent(it.target / 100.0)})" }
                .ifBlank { if (known.isEmpty()) "Confirmed module attendance is unavailable." else "No confirmed module attendance is below its target." },
                attendanceLink)
        }
        val totals = selected?.summary?.counts ?: summarize(rows.filter { it.day in period ||
            listOf("today", "tomorrow", "this week").none(input::contains) }, now).counts
        if (selected == null && ("module" in input || "subject" in input || "for " in input)) return choices()
        return AssistantAnswer("${selected?.label ?: data.active.name}\nConfirmed attendance · ${percent(totals.percentage)}\n" +
            "${totals.attended} attended · ${totals.absent} absent · ${totals.pending} pending confirmations", attendanceLink)
    }
    if ("lecture" in input || "timetable" in input) {
        if (data.active == null) return AssistantAnswer("No active semester. Select or import a timetable first.", timetableLink)
        if (data.lectures.none { it.row.semesterId == data.active.id }) return AssistantAnswer("The active semester has no imported lectures.", timetableLink)
        val matching = if ("next" in input) listOfNotNull(next) else lectures.filter {
            it.day in period && ("online" !in input || it.mode == Delivery.Online)
        }
        return AssistantAnswer(matching.take(8).joinToString("\n") {
            "${it.day} · ${it.start}–${it.end} · ${it.rule.code} ${it.rule.title} · ${it.mode.name}" +
                it.rule.room.takeIf(String::isNotBlank)?.let { room -> " · $room" }.orEmpty()
        }.ifBlank { "No matching applicable lectures in the saved timetable." }, timetableLink)
    }
    return AssistantAnswer("I can answer questions from your saved timetable, attendance, academic tasks and Calendar. Try “What is my next lecture?” or “Which tasks are overdue?”")
}
