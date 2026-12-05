package com.unimate.app.feature.reminder

import androidx.room.withTransaction
import com.unimate.app.data.local.LectureResponse
import com.unimate.app.data.local.ReminderDelivery
import com.unimate.app.data.local.SemesterEntity
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.data.repository.CalendarRepository
import com.unimate.app.data.repository.LectureOccurrence
import com.unimate.app.data.repository.NoticePreferences
import com.unimate.app.data.repository.ScheduleRepository
import com.unimate.app.domain.calendar.CalendarEvent
import com.unimate.app.domain.reminder.*
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal interface ReminderPlatform {
    fun allowed(): Boolean
    fun schedule(at: Long?)
    fun post(candidate: Candidate, attempt: Long, repeating: Boolean, silent: Boolean = false): Boolean
    fun dismiss(key: String)
}

private data class Agenda(val semester: SemesterEntity?, val lectures: List<LectureOccurrence>)
private data class Snapshot(val agenda: Agenda, val events: List<CalendarEvent>, val settings: NoticeSettings)
data class ReminderOverview(val queue: List<Candidate> = emptyList(), val next: Long? = null)

@OptIn(ExperimentalCoroutinesApi::class)
class ReminderEngine internal constructor(
    private val database: UniMateDatabase,
    schedule: ScheduleRepository,
    calendar: CalendarRepository,
    val preferences: NoticePreferences,
    private val platform: ReminderPlatform,
    private val clock: Clock = Clock.systemUTC(),
    settings: Flow<NoticeSettings> = preferences.settings,
) {
    private val dao = database.reminderDao()
    private val lock = Mutex()
    private val overviewState = MutableStateFlow(ReminderOverview())
    val overview = overviewState.asStateFlow()
    val history = dao.history()
    private val agenda = schedule.semesters.mapActive().flatMapLatest { semester ->
        if (semester == null) flowOf(Agenda(null, emptyList()))
        else schedule.schedule(semester.id).mapAgenda(semester)
    }
    private val snapshots = combine(agenda, calendar.observeSaved(), settings, ::Snapshot)

    suspend fun observe() = snapshots.collect { snapshot ->
        lock.withLock { reconcile(snapshot, deliver = false) }
    }

    suspend fun refresh(deliver: Boolean = false) = lock.withLock { reconcile(snapshots.first(), deliver) }

    suspend fun respond(key: String, reply: Reply, stamp: Long? = null, reason: Reason? = null,
        note: String = "", snoozeMinutes: Int? = null): Boolean = lock.withLock {
        val snapshot = snapshots.first()
        val now = clock.millis()
        val current = plan(snapshot, now)
        val candidate = current.firstOrNull { it.key == key } ?: return@withLock false
        val lecture = candidate.lecture ?: return@withLock false
        val question = candidate.question ?: return@withLock false
        val old = dao.delivery(key)
        if (stamp != null && (old?.lastAttempt != stamp || old.status == "Snoozed")) return@withLock false
        val response = answersFor(lecture, dao.response(lecture.id))
        val revised = when (reply) {
            Reply.Snooze -> response
            Reply.ChangeIntention -> {
                if (now >= lecture.ends || response.availability != "on") return@withLock false
                response.copy(intention = "", intentionReason = "", intentionNote = "")
            }
            else -> response.answer(question, reply, reason, note.trim().take(1000)) ?: return@withLock false
        }
        database.withTransaction {
            dao.saveResponse(LectureResponse(lecture.id, lecture.timing, revised, now))
            val row = old ?: candidate.delivery(now)
            if (reply == Reply.Snooze) {
                val minutes = (snoozeMinutes ?: snapshot.settings.snoozeMinutes).coerceIn(1, 1440)
                dao.save(row.copy(snoozedUntil = now + minutes * 60_000L, status = "Snoozed", updated = now))
            } else {
                dao.save(row.copy(status = "Completed", snoozedUntil = null, updated = now))
            }
        }
        platform.dismiss(key)
        reconcile(snapshot, deliver = reply != Reply.Snooze)
        true
    }

    suspend fun changeIntention(id: String): Boolean = lock.withLock {
        val snapshot = snapshots.first()
        val now = clock.millis()
        val slot = slots(snapshot.agenda, zone(snapshot.agenda.semester)).firstOrNull {
            it.id == id && !it.cancelled && now < it.ends
        } ?: return@withLock false
        val current = answersFor(slot, dao.response(id))
        if (current.availability != "on" || current.actual.isNotEmpty()) return@withLock false
        dao.saveResponse(LectureResponse(id, slot.timing,
            current.copy(intention = "", intentionReason = "", intentionNote = ""), now))
        val key = "lecture/${slot.id}/${slot.timing}/${Question.Intention.name}"
        dao.delivery(key)?.let { dao.save(it.copy(attempts = 0, lastAttempt = null, snoozedUntil = null, status = "Pending", updated = now)) }
        reconcile(snapshot, deliver = false)
        true
    }

    private suspend fun reconcile(snapshot: Snapshot, deliver: Boolean) {
        val now = clock.millis()
        val plan = plan(snapshot, now)
        val byKey = plan.associateBy { it.key }
        val records = dao.deliveries(now - RETENTION)
        val allowed = platform.allowed() && snapshot.settings.enabled
        for (record in records) {
            if (record.status !in outstanding) continue
            val next = byKey[record.key]
            if (next == null) {
                val stillScheduled = record.occurrenceId?.let { id ->
                    snapshot.agenda.lectures.any { it.row.occurrenceId == id && !it.cancelled }
                } == true
                dao.save(record.copy(status = if (stillScheduled) "Superseded" else "Cancelled", updated = now))
                platform.dismiss(record.key)
            } else if (!allowed || next.at == null && record.attempts == 0) platform.dismiss(record.key)
        }
        if (allowed) {
            val existing = records.associateBy { it.key }
            for (entry in plan.filter { it.at != null }.sortedBy { it.at }.take(120)) {
                if (entry.key !in existing) dao.save(entry.delivery(now))
            }
        }
        if (allowed && deliver) {
            var lectureAlerted = false
            for (candidate in plan.filter { it.at != null && it.at <= now }.take(12)) {
                val row = dao.delivery(candidate.key) ?: candidate.delivery(now)
                // Record the attempt before dispatch so duplicate broadcasts cannot repeat it.
                dao.save(row.copy(scheduled = candidate.at ?: now, attempts = row.attempts + 1,
                    lastAttempt = now, snoozedUntil = null,
                    status = if (candidate.lecture == null) "Completed" else "Pending", updated = now))
                if (!platform.post(candidate, now, row.attempts > 0, silent = candidate.lecture != null && lectureAlerted)) dao.save(row)
                if (candidate.lecture != null) lectureAlerted = true
            }
        }
        val refreshed = if (allowed && deliver) plan(snapshot, now) else plan
        val next = refreshed.mapNotNull { it.at }.minOrNull()
        overviewState.value = ReminderOverview(refreshed, next.takeIf { allowed })
        if (!allowed) {
            platform.schedule(null)
            return
        }
        val zone = zone(snapshot.agenda.semester)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val rollover = millis(today.plusDays(1), 0, zone)
        val transition = if (snapshot.settings.after) slots(snapshot.agenda, zone)
            .filter { !it.cancelled && it.ends > now }.minOfOrNull { it.ends } else null
        val wake = listOfNotNull(next, transition, rollover).min().coerceAtLeast(now + 1_000)
        platform.schedule(wake)
    }

    private suspend fun plan(snapshot: Snapshot, now: Long): List<Candidate> {
        val zone = zone(snapshot.agenda.semester)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val responses = dao.responses().associateBy { it.occurrenceId }
        val deliveries = dao.deliveries(now - RETENTION).associateBy { it.key }
        val slots = slots(snapshot.agenda, zone)
        val queued = deliveries.values.mapNotNull { it.occurrenceId }.toSet()
        val eligible = slots.filter { slot ->
            val known = slot.id in responses || slot.id in queued
            slot.date <= today.plusDays(2) && (slot.ends >= now - 3_600_000 || known)
        }
        val active = eligible.filterNot { answersFor(it, responses[it.id]).availability == "cancelled" }
        val cancelledIds = eligible.map { it.id }.toSet() - active.map { it.id }.toSet()
        val lecturePlan = active.mapNotNull { slot ->
            lectureCandidate(slot, answersFor(slot, responses[slot.id]), zone, now, snapshot.settings) { key ->
                val row = deliveries[key]
                Cadence(row?.attempts ?: 0, row?.lastAttempt, row?.snoozedUntil)
            }
        }
        val events = snapshot.events.filter { it.details.semesterId == null || it.details.semesterId == snapshot.agenda.semester?.id }
        return lecturePlan + agendaCandidates(now, zone, snapshot.settings,
            slots.filterNot { it.id in cancelledIds }, events) { key -> deliveries[key]?.attempts?.let { it > 0 } == true }
    }

    private fun Candidate.delivery(now: Long) = ReminderDelivery(key, lecture?.id, title, kind.name, at ?: now, updated = now)

    private fun answersFor(slot: LectureSlot, response: LectureResponse?) =
        response?.answers?.takeIf { response.timing == slot.timing } ?: Answers()

    private fun zone(semester: SemesterEntity?) = semester?.zone?.let(ZoneId::of) ?: ZoneId.systemDefault()

    private fun slots(agenda: Agenda, zone: ZoneId) = agenda.lectures.map { occurrence ->
        val rule = occurrence.rule
        val start = occurrence.day.atTime(LocalTime.parse(occurrence.start)).atZone(zone).toInstant().toEpochMilli()
        val endTime = LocalTime.parse(occurrence.end)
        val resolvedEnd = occurrence.day.atTime(endTime).atZone(zone).toInstant().toEpochMilli()
        val end = if (resolvedEnd > start) resolvedEnd else start +
            java.time.Duration.between(LocalTime.parse(occurrence.start), endTime).toMillis()
        LectureSlot(occurrence.row.occurrenceId, occurrence.day, start, end,
            listOf(rule.code, rule.title).filter(String::isNotBlank).joinToString(" · "),
            listOf("${occurrence.start}–${occurrence.end}", rule.kind.name.takeUnless { it == "Unknown" }.orEmpty(),
                occurrence.mode.name.takeUnless { it == "Unknown" }.orEmpty(), rule.room)
                .filter(String::isNotBlank).joinToString(" · "),
            occurrence.cancelled)
    }

    private companion object {
        const val RETENTION = 35 * 24 * 60 * 60 * 1000L
        val outstanding = setOf("Pending", "Snoozed")
    }
}

private fun kotlinx.coroutines.flow.Flow<List<SemesterEntity>>.mapActive() =
    map { rows -> rows.firstOrNull { it.active && !it.archived } }.distinctUntilChanged()

private fun kotlinx.coroutines.flow.Flow<List<LectureOccurrence>>.mapAgenda(semester: SemesterEntity) =
    map { Agenda(semester, it) }
