package com.unimate.app.data.repository

import androidx.room.withTransaction
import com.unimate.app.data.local.*
import com.unimate.app.domain.calendar.CalendarEvent
import com.unimate.app.domain.calendar.EventCategory
import com.unimate.app.domain.calendar.EventDetails
import com.unimate.app.domain.calendar.EventOccurrence
import com.unimate.app.domain.calendar.EventStatus
import com.unimate.app.domain.calendar.LectureImpact
import com.unimate.app.domain.calendar.occurrences
import com.unimate.app.domain.timetable.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn

data class LectureOccurrence(val row: ScheduledRow,val day: LocalDate,val start: String,val end: String,
    val mode: Delivery,val cancelled: Boolean,val message: String,val holidayClosure: Boolean = false) {
    val rule get() = row.rule
    fun calendarEntry(): EventOccurrence {
        val category = when {
            rule.kind == Kind.Lab -> EventCategory.LAB
            rule.kind == Kind.Tutorial -> EventCategory.TUTORIAL
            mode == Delivery.Online -> EventCategory.ONLINE_LECTURE
            else -> EventCategory.LECTURE
        }
        val details = EventDetails(listOf(rule.code,rule.title).filter(String::isNotBlank).joinToString(" · "),
            day, category=category,description=message,allDay=false,startTime=time(start),endTime=time(end),
            status=if (cancelled) EventStatus.CANCELLED else EventStatus.SCHEDULED,semesterId=row.semesterId)
        return EventOccurrence(CalendarEvent("schedule/"+row.occurrenceId,details,createdAt=0,updatedAt=0),day)
    }
}

fun resolveOccurrence(row: ScheduledRow, holidays: List<CalendarEvent>): LectureOccurrence {
    val day = LocalDate.parse(row.changedDay ?: row.originalDay)
    val impacts = holidays.filter { event ->
        val d = event.details
        d.status == EventStatus.SCHEDULED && d.lectureImpact != LectureImpact.UNSPECIFIED &&
            (d.semesterId == null || d.semesterId == row.semesterId) && event.occurrences(day,day).any()
    }
    val suppressed = row.changedDay == null && impacts.any { it.details.lectureImpact == LectureImpact.NO_LECTURES }
    val reason = listOfNotNull(row.note, if (suppressed) "No lectures on this day" else null,
        *impacts.filter { it.details.lectureImpact == LectureImpact.EXCEPTION }.map { it.details.lectureException }.toTypedArray())
        .filter(String::isNotBlank).joinToString(" · ")
    return LectureOccurrence(row,day,row.newStart ?: row.rule.start,row.newEnd ?: row.rule.end,
        row.delivery?.let(Delivery::valueOf) ?: row.rule.mode,row.cancelled == true || suppressed,reason, suppressed)
}

class ScheduleRepository(private val db: UniMateDatabase, private val calendar: CalendarRepository,
    private val clock: java.time.Clock = java.time.Clock.systemUTC(),
) {
    private val dao = db.scheduleDao()
    val semesters = db.semesterDao().observeSemesters()
    fun schedule(id: Long? = null) = combine(dao.schedule(id),calendar.observeSaved()) { rows, events ->
        val impacts = events.filter { it.details.lectureImpact != LectureImpact.UNSPECIFIED }
        rows.map { resolveOccurrence(it,impacts) }
    }.flowOn(Dispatchers.Default)
    internal suspend fun currentOccurrences(semesterId: Long?, occurrenceId: String? = null): List<LectureOccurrence> {
        val rows = dao.currentRows(semesterId, occurrenceId)
        if (rows.isEmpty()) return emptyList()
        val impacts = calendar.observeSaved().first().filter { it.details.lectureImpact != LectureImpact.UNSPECIFIED }
        return rows.map { resolveOccurrence(it, impacts) }
    }
    suspend fun versions(id: Long) = dao.versions(id)
    suspend fun draft(id: Long, version: Long? = null): ScheduleDraft = db.withTransaction {
        val sem = requireNotNull(dao.semester(id))
        val versions = dao.versions(id)
        val selected = version?.let { v -> versions.single { it.id == v } } ?: versions.firstOrNull()
        val today = LocalDate.now(clock.withZone(ZoneId.of(sem.zone ?: ZoneId.systemDefault().id))).toString()
        ScheduleDraft(id,versions.firstOrNull()?.id,sem.name,sem.institution.orEmpty(),sem.faculty.orEmpty(),
            sem.batch.orEmpty(),sem.year.orEmpty(),selected?.semesterStart ?: sem.start.orEmpty(),
            selected?.semesterEnd ?: sem.end.orEmpty(),sem.zone ?: ZoneId.systemDefault().id,
            maxOf(today,versions.firstOrNull()?.effective.orEmpty()),selected?.source.orEmpty(),selected?.label.orEmpty(),
            selected?.let { dao.rules(it.id).map(RuleEntity::rule) }.orEmpty())
    }

    suspend fun activate(draft: ScheduleDraft): Long = db.withTransaction {
        val currentTime = java.time.LocalDateTime.now(clock.withZone(ZoneId.of(draft.zone)))
        val today = currentTime.toLocalDate()
        draft.problem(today)?.let { error(it) }
        val existing = draft.semesterId?.let { requireNotNull(dao.semester(it)) }
        check(existing?.archived != true) { "Restore this semester before editing it." }
        if (existing == null) require(dao.matchingSemester(draft.name.trim(),draft.start,draft.end) == null) {
            "This semester already exists. Choose Update to import a revision."
        }
        val latest = existing?.let { dao.versions(it.id).firstOrNull() }
        check(latest?.id == draft.baseVersion) { "This timetable changed. Reopen the latest version." }
        val from = if (latest == null) draft.start else draft.effective
        check(latest == null || from >= latest.effective) { "Choose an effective date on or after the latest version." }
        val start = LocalDate.parse(draft.start)
        val end = LocalDate.parse(draft.end)
        val meta = SemesterEntity(existing?.id ?: 0,draft.name.trim(),draft.start,draft.end,draft.zone,
            draft.institution,draft.faculty,draft.batch,draft.year,active=true)
        if (latest != null) {
            val old = dao.rules(latest.id).map { it.rule }.toSet()
            if (existing == meta && old == draft.rules.toSet() && latest.label == draft.versionLabel &&
                latest.source == draft.source) return@withTransaction latest.semesterId
        }
        dao.deactivate()
        val id = if (existing == null) dao.insertSemester(meta) else {
            dao.updateSemester(meta)
            existing.id
        }
        val version = dao.insertVersion(VersionEntity(semesterId=id,effective=from,source=draft.source,label=draft.versionLabel,
            createdAt=System.currentTimeMillis(),semesterStart=draft.start,semesterEnd=draft.end))
        val rules = draft.rules.map { rule ->
            val code = rule.code.trim().uppercase()
            dao.insertModule(ModuleEntity(semesterId=id,code=code))
            RuleEntity(version,dao.module(id,code),rule.copy(code=code))
        }
        dao.rules(rules)
        if (latest != null) dao.clearFuture(id, from, currentTime.toString())
        for (row in rules) {
            val dates = row.rule.dates(maxOf(start,LocalDate.parse(from)),end)
            dao.occurrences(dates.filter { latest == null || it.atTime(LocalTime.parse(row.rule.start)) > currentTime }.map { day -> OccurrenceEntity("$id:${row.rule.ruleId}:$day",version,row.rule.ruleId,day.toString()) }.toList())
        }
        id
    }

    suspend fun select(id: Long) = db.withTransaction {
        val row = requireNotNull(dao.semester(id))
        check(!row.archived)
        dao.deactivate()
        dao.updateSemester(row.copy(active=true))
    }
    suspend fun archive(id: Long, archived: Boolean) = db.withTransaction {
        val row = requireNotNull(dao.semester(id))
        dao.updateSemester(row.copy(archived=archived,active=if (archived) false else row.active))
    }
    suspend fun override(item: LectureOccurrence, day: LocalDate, start: String, end: String, mode: Delivery,
        cancelled: Boolean, note: String) = db.withTransaction {
        val sem = requireNotNull(dao.semester(item.row.semesterId))
        val today = LocalDate.now(clock.withZone(ZoneId.of(sem.zone)))
        require(!sem.archived && item.day >= today && LocalDate.parse(item.row.originalDay) >= today && day >= today) { "Historical sessions are read-only." }
        val response = db.reminderDao().response(item.row.occurrenceId)
        require(response?.answers?.actual !in setOf("yes", "no")) { "Correct the finalized attendance from Records." }
        require(day in LocalDate.parse(sem.start)..LocalDate.parse(sem.end)) { "Choose a date within the semester." }
        require(time(start)!=null && time(end)!=null && start<end) { "Enter a valid time range." }
        dao.saveOverride(OverrideEntity(item.row.occurrenceId,sem.id,day.toString(),start,end,mode.name,cancelled,note))
    }
}
