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

private fun normalize(text: String) = text.lowercase(Locale.ROOT).replace("\u200D", "")
    .replace(Regex("[^\\p{L}\\p{M}\\p{N}% .-]"), " ")
    .replace(Regex("\\s+"), " ").trim()

private fun percent(value: Double?) = value?.let { java.text.NumberFormat.getPercentInstance().apply {
    maximumFractionDigits = 2
}.format(it / 100) } ?: "Unavailable"

fun answerQuestion(question: String, data: StudentSnapshot, now: Long, sinhala: Boolean = false): AssistantAnswer {
    fun text(english: String, si: String) = if (sinhala) si else english
    val input = when (val normalized = normalize(question)) {
        "ada lectures monawada", "අද දේශන" -> "lectures today"
        "heta lectures monawada", "හෙට දේශන" -> "lectures tomorrow"
        "eelanga lecture eka", "ඊළඟ දේශනය", "මගේ ඊළඟ දේශනය කවදාද" -> "next lecture"
        "mage attendance eka", "මගේ පැමිණීම", "මගේ පැමිණීම කොපමණද" -> "overall attendance"
        "eelanga wibhagaya", "ඊළඟ විභාගය", "මගේ ඊළඟ විභාගය කවදාද" -> "next exam"
        "ada niwadu da", "අද නිවාඩුද" -> "public holiday today"
        "pamada wada", normalize("ප්‍රමාද වූ කාර්ය") -> "overdue tasks"
        "ada online deshana", "අද මාර්ගගත දේශන" -> "online lectures today"
        "pending confirmations keeyada", "තහවුරු කිරීමට කීයක් තිබේද" -> "pending confirmations"
        "heta siduweem", "හෙට සිදුවීම්" -> "events tomorrow"
        else -> normalized
    }
    if (Regex("\\b(delete|cancel|create|edit|change|mark|add|reschedule|remove|complete)\\b").containsMatchIn(input)) {
        return AssistantAnswer(text("UniMate Assistant can look up local records. Use the Planner, Calendar or Records to make changes.",
            "UniMate සහායකයා දේශීය වාර්තා කියවයි. වෙනස්කම් සඳහා සැලසුම්කරු, දින දර්ශනය හෝ වාර්තා විවෘත කරන්න."))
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
            ?: if (holidays.none { it.details.startDate.year == today.year }) text("Public holiday coverage for ${today.year} is unavailable locally.", "${today.year} සඳහා දේශීය රජයේ නිවාඩු දත්ත නැත.")
            else text("No matching public holiday is recorded in the local Calendar.", "දින දර්ශනයේ ගැළපෙන රජයේ නිවාඩුවක් සටහන් කර නැත."), AssistantLink.Calendar)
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
        }.ifBlank { text("No upcoming examinations are recorded for the active semester or unassigned events.", "ඉදිරියේ පැවැත්වෙන විභාග කිසිවක් සටහන් කර නැත.") },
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
        }.ifBlank { text("No matching open academic tasks in the current semester or unassigned tasks.", "ගැළපෙන විවෘත අධ්‍යයන කාර්ය නැත.") }, AssistantLink.Planner)
    }
    if ("event" in input && ("today" in input || "tomorrow" in input || "this week" in input)) {
        val entries = availableEvents.flatMap { event -> event.occurrences(period.start, period.endInclusive)
            .map { it.date to event.details.title }.toList() } +
            lectures.filter { it.day in period }.map { it.day to it.rule.title.ifBlank { it.rule.code } }
        return AssistantAnswer(entries.sortedBy { it.first }.take(8).joinToString("\n") { "${it.first} · ${it.second}" }
            .ifBlank { text("No matching events in the local Calendar.", "දින දර්ශනයේ ගැළපෙන සිදුවීම් නැත.") }, AssistantLink.Calendar)
    }
    val projection = "can i miss" in input || "reach" in input || "can i still" in input ||
        "can i achieve" in input || ("miss" in input && ("remaining" in input || "more" in input))
    val attendance = projection || "attendance" in input || "missed" in input || "confirmation" in input
    if (attendance) {
        if (data.active == null) return AssistantAnswer(text("Select an active semester to view its attendance.", "පැමිණීම බැලීමට සක්‍රිය අධ්‍යයන වාරයක් තෝරන්න."), attendanceLink)
        if (rows.isEmpty()) return AssistantAnswer(text("Attendance records are unavailable for the active semester.", "සක්‍රිය වාරයට පැමිණීමේ වාර්තා නැත."), attendanceLink)
        val moduleMatches = subjects.filter { subject ->
            rows.filter { it.subject == subject.key }.any { row ->
                listOf(row.code, row.title).map(::normalize).any { name ->
                    name.isNotBlank() && Regex("(?<![\\p{L}\\p{N}])${Regex.escape(name)}(?![\\p{L}\\p{N}])").containsMatchIn(input)
                }
            }
        }
        fun choices() = AssistantAnswer(text("Which module? Include its code or full title.\n", "කුමන විෂයද? විෂය කේතය හෝ සම්පූර්ණ නම ඇතුළත් කරන්න.\n") +
            (moduleMatches.ifEmpty { subjects }).joinToString("\n") { it.label }, attendanceLink)
        if (moduleMatches.size > 1) return choices()
        val selected = moduleMatches.singleOrNull() ?: if ("next lecture" in input && projection) {
            val row = rows.find { it.id == next?.row?.occurrenceId }
                ?: return AssistantAnswer(text("No upcoming applicable lecture is recorded.", "ගැළපෙන ඉදිරි දේශනයක් සටහන් කර නැත."), timetableLink)
            subjects.find { it.key == row.subject }
        } else null
        if (projection) {
            val subject = selected ?: return choices()
            val askedTarget = Regex("(-?\\d+(?:\\.\\d+)?)\\s*%").find(input)?.groupValues?.get(1)?.toDoubleOrNull()
            if (askedTarget != null && askedTarget !in 0.01..100.0) return AssistantAnswer(text("Choose a target between 0.01% and 100%.", "0.01% සහ 100% අතර ඉලක්කයක් තෝරන්න."))
            val target = askedTarget?.let { kotlin.math.round(it * 100).toInt() } ?: subject.target
            val counts = subject.summary.counts
            val plan = forecast(counts.attended, counts.absent, subject.summary.remaining, target)
            if (plan.confirmed == 0L && plan.remaining == 0) return AssistantAnswer(text("${subject.label} has no usable attendance data.", "${subject.label} සඳහා භාවිත කළ හැකි පැමිණීමේ දත්ත නැත."), attendanceLink)
            val missedText = Regex("miss (\\d+|one|two|three|four|five) more").find(input)?.groupValues?.get(1)
            val missed = missedText?.let { it.toIntOrNull() ?: (listOf("one", "two", "three", "four", "five").indexOf(it) + 1).takeIf { count -> count > 0 } ?: Int.MAX_VALUE }
                ?: if ("next lecture" in input && "miss" in input) 1 else null
            val scenario = if (missed != null) {
                if (missed > plan.remaining) text("Only ${plan.remaining} eligible lectures remain.", "සුදුසු දේශන ${plan.remaining}ක් පමණක් ඉතිරිව ඇත.")
                else text("Missing $missed and attending the rest gives ${percent(plan.projection(plan.remaining - missed, missed))}.",
                    "දේශන ${missed}ක් මඟහැර ඉතිරියට සහභාගි වුවහොත් ${percent(plan.projection(plan.remaining - missed, missed))} ලැබේ.")
            } else if (!plan.achievable) text("The target is beyond the current timetable forecast.", "වත්මන් කාලසටහන අනුව ඉලක්කය ළඟා කර ගත නොහැක.")
            else text("Attend at least ${plan.required} of ${plan.remaining} remaining lectures. You can miss up to ${plan.canMiss}.",
                "ඉතිරි දේශන ${plan.remaining}න් අවම වශයෙන් ${plan.required}කට සහභාගි වන්න. මඟහැරිය හැක්කේ ${plan.canMiss}ක් දක්වායි.")
            val decision = if (missed == 1 && "next lecture" in input) {
                if ((plan.canMiss ?: -1) >= 1) text("Yes, if you attend enough remaining lectures. ", "ඔව්, ඉතිරි දේශන ප්‍රමාණවත් ගණනකට සහභාගි වුවහොත්. ")
                else text("Missing the next lecture would leave the target out of reach on this timetable. ", "ඊළඟ දේශනය මඟහැරියහොත් මෙම කාලසටහන අනුව ඉලක්කය ළඟා කර ගත නොහැක. ")
            } else ""
            val reachNow = if ("reach" in input) plan.consecutive?.let { text(" Consecutive attendances needed to reach the target: $it.", " ඉලක්කයට අඛණ්ඩව සහභාගි විය යුතු දේශන ගණන $it.") }
                ?: text(" The current confirmed absences prevent reaching this percentage.", " තහවුරු කළ නොපැමිණීම් නිසා මෙම ප්‍රතිශතයට ළඟා විය නොහැක.") else ""
            val assumption = text("Based on ${counts.attended} attended, ${counts.absent} absent and ${plan.remaining} eligible future lectures. " +
                "${counts.pending} pending confirmations are excluded. The forecast depends on the recorded timetable.",
                "පැමිණි ${counts.attended}, නොපැමිණි ${counts.absent} සහ සුදුසු ඉදිරි දේශන ${plan.remaining}ක් මත පදනම් වේ. " +
                "තහවුරු නොකළ ${counts.pending}ක් ඇතුළත් නොවේ. ඇස්තමේන්තුව සුරැකි කාලසටහන අනුවයි.")
            return AssistantAnswer("${subject.label} · ${text("target", "ඉලක්කය")} ${percent(target / 100.0)}\n$decision$scenario$reachNow\n$assumption", attendanceLink)
        }
        if ("lowest" in input || "below" in input) {
            val known = subjects.filter { it.forecast.current != null }
            val matches = if ("lowest" in input) known.sortedBy { it.forecast.current }.take(1)
                else known.filter { it.forecast.current!! < it.target / 100.0 }
            return AssistantAnswer(matches.joinToString("\n") {
                "${it.label} · ${percent(it.forecast.current)} (${text("target", "ඉලක්කය")} ${percent(it.target / 100.0)})"
            }
                .ifBlank { if (known.isEmpty()) text("Confirmed module attendance is unavailable.", "විෂය අනුව තහවුරු කළ පැමිණීම ලබා ගත නොහැක.") else text("No confirmed module attendance is below its target.", "තහවුරු කළ කිසිදු විෂයක පැමිණීම ඉලක්කයට පහළින් නැත.") },
                attendanceLink)
        }
        val totals = selected?.summary?.counts ?: summarize(rows.filter { it.day in period ||
            listOf("today", "tomorrow", "this week").none(input::contains) }, now).counts
        if (selected == null && ("module" in input || "subject" in input || "for " in input)) return choices()
        val rate = totals.percentage?.let { percent(it) } ?: text("Unavailable", "ලබා ගත නොහැක")
        val heading = text("Confirmed attendance", "තහවුරු කළ පැමිණීම")
        val counts = text("${totals.attended} attended · ${totals.absent} absent · ${totals.pending} pending confirmations",
            "පැමිණි ${totals.attended} · නොපැමිණි ${totals.absent} · තහවුරු කිරීමට ${totals.pending}")
        return AssistantAnswer("${selected?.label ?: data.active.name}\n$heading · $rate\n$counts", attendanceLink)
    }
    if ("lecture" in input || "timetable" in input) {
        if (data.active == null) return AssistantAnswer(text("No active semester. Select or import a timetable first.", "සක්‍රිය අධ්‍යයන වාරයක් නැත. පළමුව කාලසටහනක් තෝරන්න හෝ ආනයනය කරන්න."), timetableLink)
        if (data.lectures.none { it.row.semesterId == data.active.id }) return AssistantAnswer(text("The active semester has no imported lectures.", "සක්‍රිය වාරයට ආනයනය කළ දේශන නැත."), timetableLink)
        val matching = if ("next" in input) listOfNotNull(next) else lectures.filter {
            it.day in period && ("online" !in input || it.mode == Delivery.Online)
        }
        return AssistantAnswer(matching.take(8).joinToString("\n") {
            val mode = when (it.mode) {
                Delivery.Online -> text(it.mode.name, "මාර්ගගත")
                Delivery.Physical -> text(it.mode.name, "භෞතික")
                Delivery.Unknown -> text(it.mode.name, "නොදන්නා")
            }
            "${it.day} · ${it.start}–${it.end} · ${it.rule.code} ${it.rule.title} · $mode" +
                it.rule.room.takeIf(String::isNotBlank)?.let { room -> " · $room" }.orEmpty()
        }.ifBlank { text("No matching applicable lectures in the saved timetable.", "සුරැකි කාලසටහනේ ගැළපෙන දේශන නැත.") }, timetableLink)
    }
    return AssistantAnswer(text("I can answer questions from your saved timetable, attendance, academic tasks and Calendar. Try “What is my next lecture?” or “Which tasks are overdue?”",
        "සුරැකි කාලසටහන, පැමිණීම, අධ්‍යයන කාර්ය සහ දින දර්ශනය ගැන අසන්න. උදාහරණයක් ලෙස “ඊළඟ දේශනය” හෝ “ප්‍රමාද වූ කාර්ය” යොදන්න."))
}
