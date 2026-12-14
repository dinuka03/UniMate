package com.unimate.app.domain.timetable

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.UUID

enum class Cycle { Weekly, Fortnightly, Once }
enum class Kind { Lecture, Lab, Tutorial, Unknown }
enum class Delivery { Online, Physical, Unknown }

data class SessionRule(
    val ruleId: String = UUID.randomUUID().toString(),
    val code: String = "",
    val title: String = "",
    val credits: String = "",
    val lecturer: String = "",
    val weekday: Int = 1,
    val start: String = "",
    val end: String = "",
    val room: String = "",
    val kind: Kind = Kind.Unknown,
    val mode: Delivery = Delivery.Unknown,
    val groupName: String = "",
    val cycle: Cycle = Cycle.Weekly,
    val anchor: String = "",
    val notes: String = "",
    val included: Boolean = true,
) {
    fun problem(): String? {
        if (code.isBlank()) return "Enter a module code."
        if (weekday !in 1..7) return "Choose a weekday."
        val from = time(start)
        val until = time(end)
        if (from == null || until == null || until <= from) return "Enter a start and later end time in HH:mm."
        if (cycle != Cycle.Weekly && date(anchor)?.dayOfWeek?.value != weekday)
            return "Select an occurrence date on the chosen weekday."
        return null
    }

    fun dates(from: LocalDate, through: LocalDate): Sequence<LocalDate> {
        if (!included || problem() != null) return emptySequence()
        val first = from.with(TemporalAdjusters.nextOrSame(DayOfWeek.of(weekday)))
        val reference = date(anchor)
        return generateSequence(first) { it.plusWeeks(1) }.takeWhile { it <= through }.filter {
            when (cycle) {
                Cycle.Weekly -> true
                Cycle.Once -> it == reference
                Cycle.Fortnightly -> (it.toEpochDay() - requireNotNull(reference).toEpochDay()) % 14 == 0L
            }
        }
    }
}

fun date(value: String): LocalDate? = runCatching { LocalDate.parse(value) }.getOrNull()
fun time(value: String): LocalTime? = runCatching { LocalTime.parse(value) }.getOrNull()?.takeIf { value.length == 5 }

data class ScheduleDraft(
    val semesterId: Long? = null,
    val baseVersion: Long? = null,
    val name: String = "",
    val institution: String = "",
    val faculty: String = "",
    val batch: String = "",
    val year: String = "",
    val start: String = "",
    val end: String = "",
    val zone: String = ZoneId.systemDefault().id,
    val effective: String = "",
    val source: String = "",
    val versionLabel: String = "",
    val rules: List<SessionRule> = emptyList(),
    val warnings: List<String> = emptyList(),
) {
    fun problem(today: LocalDate): String? {
        if (name.isBlank()) return "Enter a semester name."
        val first = date(start)
        val last = date(end)
        if (first == null || last == null || last < first || last > first.plusYears(2))
            return "Choose semester dates within a two-year period."
        if (runCatching { ZoneId.of(zone) }.isFailure) return "Enter a valid academic time zone."
        if (baseVersion != null && (date(effective) == null || date(effective)!! < today || date(effective)!! > last))
            return "Choose an effective date from today through semester end."
        if (rules.size > 300) return "A timetable can contain up to 300 session rules."
        val selected = rules.filter { it.included }
        if (selected.any { it.cycle == Cycle.Once && date(it.anchor)?.let { day -> day !in first..last } == true })
            return "Choose one-time lecture dates within the semester."
        if (duplicateRules().isNotEmpty())
            return "Remove or exclude duplicate sessions before activating."
        return rules.firstNotNullOfOrNull { r -> if (r.included) r.problem()?.let { "${r.code}: $it" } else null }
    }

    internal fun duplicateRules(): List<SessionRule> = rules.filter { it.included }
        .groupBy { it.copy(ruleId = "", code = it.code.trim().uppercase()) }
        .values.filter { it.size > 1 }.flatten()
}

data class Changes(val added: List<SessionRule>, val removed: List<SessionRule>, val modified: List<SessionRule>)

fun compareRules(old: List<SessionRule>, new: List<SessionRule>): Changes {
    val before = old.associateBy { it.ruleId }
    val after = new.associateBy { it.ruleId }
    return Changes(new.filter { it.ruleId !in before }, old.filter { it.ruleId !in after },
        new.filter { it.ruleId in before && it != before[it.ruleId] })
}

// Match unambiguous rows only. Preserve distinct simultaneous group or optional sessions.
fun reconcile(old: List<SessionRule>, imported: List<SessionRule>): List<SessionRule> {
    val remaining = old.toMutableList()
    fun key(r: SessionRule) = listOf(r.code.uppercase(), r.kind.name, r.groupName.uppercase())
    return imported.map { row ->
        val candidates = remaining.filter { key(it) == key(row) }
        val match = candidates.singleOrNull { it.weekday == row.weekday && it.start == row.start }
            ?: candidates.singleOrNull()?.takeIf { imported.count { key(it) == key(row) } == 1 }
        if (match == null) row else {
            remaining.remove(match)
            row.copy(ruleId = match.ruleId, included = match.included,
                anchor = match.anchor.takeIf { row.cycle == match.cycle && row.weekday == match.weekday }.orEmpty())
        }
    }
}

fun conflicts(draft: ScheduleDraft): List<String> {
    val from = date(draft.start) ?: return emptyList()
    val through = date(draft.end)?.coerceAtMost(from.plusYears(2)) ?: return emptyList()
    val days = mutableMapOf<LocalDate, MutableList<SessionRule>>()
    val warnings = linkedSetOf<String>()
    for (rule in draft.rules) for (day in rule.dates(from, through)) {
        val others = days.getOrPut(day) { mutableListOf() }
        for (other in others) if (rule.start < other.end && other.start < rule.end)
            warnings.add("${day.dayOfWeek}: ${other.code} ${other.start} overlaps ${rule.code} ${rule.start}")
        others.add(rule)
    }
    return warnings.toList()
}
