package com.unimate.app.data.repository

import androidx.room.withTransaction
import com.unimate.app.data.local.AttendanceRevision
import com.unimate.app.data.local.AttendanceSlot
import com.unimate.app.data.local.LectureResponse
import com.unimate.app.data.local.SemesterEntity
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.domain.attendance.*
import com.unimate.app.domain.reminder.Answers
import com.unimate.app.domain.reminder.Reason
import com.unimate.app.domain.reminder.Question
import com.unimate.app.domain.reminder.Reply
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn

data class AttendanceRecord(
    val id: String,
    val slot: AttendanceSlot,
    val semester: SemesterEntity?,
    val response: LectureResponse?,
    val live: Boolean,
) {
    val day get() = LocalDate.parse(slot.day)
    val endAt get() = slot.timing.substringAfter('/').toLong()
    val disposition get() = Disposition.valueOf(slot.disposition)
    fun decision(now: Long) = AttendanceDecision(response?.answers ?: Answers(), disposition, now >= endAt)
}

fun LectureOccurrence.attendanceSlot(zone: ZoneId): AttendanceSlot {
    val startTime = LocalTime.parse(start)
    val endTime = LocalTime.parse(end)
    val starts = day.atTime(startTime).atZone(zone).toInstant().toEpochMilli()
    val resolvedEnd = day.atTime(endTime).atZone(zone).toInstant().toEpochMilli()
    val ends = if (resolvedEnd > starts) resolvedEnd else starts + Duration.between(startTime, endTime).toMillis()
    val disposition = when {
        row.cancelled == true -> Disposition.Cancelled
        holidayClosure -> Disposition.Holiday
        row.changedDay != null && (row.changedDay != row.originalDay || start != rule.start || end != rule.end) -> Disposition.Rescheduled
        else -> Disposition.Scheduled
    }
    return AttendanceSlot(row.semesterId, row.moduleId, rule.code, rule.title, day.toString(), row.originalDay,
        start, end, "$starts/$ends", rule.kind.name, mode.name, rule.room, disposition.name)
}

class AttendanceRepository(private val db: UniMateDatabase, schedule: ScheduleRepository) {
    private val dao = db.attendanceDao()
    private val responses = db.reminderDao()
    val records = combine(schedule.semesters, schedule.schedule(), responses.observeResponses(), dao.latest()) {
        semesters, scheduleRows, answers, revisions ->
        val terms = semesters.associateBy { it.id }
        val saved = answers.associateBy { it.occurrenceId }
        val audits = revisions.associateBy { it.occurrenceId }
        val live = scheduleRows.associate { occurrence ->
            val id = occurrence.row.occurrenceId
            val semester = terms[occurrence.row.semesterId]
            val zone = semester?.zone?.let(ZoneId::of) ?: ZoneId.systemDefault()
            val slot = occurrence.attendanceSlot(zone)
            val savedAnswer = saved[id]
            val finalized = savedAnswer != null && savedAnswer.answers.availability == "on" &&
                savedAnswer.answers.actual in setOf("yes", "no")
            val historical = if (finalized) audits[id]?.slot?.takeIf { it.timing == savedAnswer?.timing }
                ?: savedAnswer?.takeIf { it.timing != slot.timing }?.let { legacy ->
                    legacySlot(legacy, terms)?.let {
                        slot.copy(day = it.day, start = it.start, end = it.end, timing = it.timing)
                    }
                } else null
            val answer = savedAnswer?.takeIf { it.timing == slot.timing || historical != null }
            id to AttendanceRecord(id, historical ?: slot, semester, answer, true)
        }
        val detached = answers.mapNotNull { answer ->
            if (live[answer.occurrenceId]?.response != null) return@mapNotNull null
            val audit = audits[answer.occurrenceId]?.slot?.takeIf { it.timing == answer.timing }
            val current = live[answer.occurrenceId]
            // A moved meeting is represented once. Earlier decisions remain in its revision history.
            if (current != null) return@mapNotNull null
            val slot = audit ?: legacySlot(answer, terms) ?: return@mapNotNull null
            AttendanceRecord(answer.occurrenceId, slot, terms[slot.semesterId], answer, false)
        }
        (live.values + detached).sortedWith(compareByDescending<AttendanceRecord> { it.day }.thenByDescending { it.slot.start })
    }.flowOn(Dispatchers.Default)

    fun history(id: String) = dao.history(id)

    suspend fun reconcileLegacy() {
        val legacy = responses.unauditedResponses()
        if (legacy.isEmpty()) return
        val known = records.first().associateBy { it.id }
        val terms = known.values.mapNotNull { it.semester }.associateBy { it.id }
        db.withTransaction {
            for (response in legacy) {
                val current = known[response.occurrenceId]?.slot
                val slot = current?.takeIf { it.timing == response.timing } ?: legacySlot(response, terms) ?: continue
                if (responses.response(response.occurrenceId) != response || dao.last(response.occurrenceId) != null) continue
                dao.append(AttendanceRevision(occurrenceId = response.occurrenceId, slot = slot, answers = response.answers,
                    source = DecisionSource.Legacy.name, recordedAt = response.updated))
            }
        }
    }

    suspend fun save(id: String, slot: AttendanceSlot, expected: LectureResponse?, answers: Answers, source: DecisionSource,
        now: Long): Boolean = db.withTransaction {
        val current = responses.response(id)
        if (current != expected) return@withTransaction false
        if (current?.timing == slot.timing && current.answers == answers) return@withTransaction false
        if (current != null && dao.last(id) == null) {
            val oldSlot = if (slot.timing == current.timing) slot else legacySlot(current, emptyMap()) ?: slot
            dao.append(AttendanceRevision(occurrenceId = id, slot = oldSlot, answers = current.answers,
                source = DecisionSource.Legacy.name, recordedAt = current.updated))
        }
        responses.saveResponse(LectureResponse(id, slot.timing, answers, now))
        dao.append(AttendanceRevision(occurrenceId = id, slot = slot, answers = answers, source = source.name, recordedAt = now))
        true
    }

    suspend fun amend(record: AttendanceRecord, edit: Correction, reason: Reason?, note: String, now: Long): Boolean {
        val current = records.first().find { it.id == record.id } ?: return false
        if (current != record) return false
        val revised = correct(current.decision(now), edit, reason, note) ?: return false
        val expected = responses.response(current.id)
        if (expected?.takeIf { it.timing == current.slot.timing } != current.response) return false
        return db.withTransaction {
            if (!save(current.id, current.slot, expected, revised, DecisionSource.Correction, now)) return@withTransaction false
            if (edit == Correction.Reopen || edit == Correction.Intention) {
                current.copy(response = LectureResponse(current.id, current.slot.timing, revised, now))
                    .decision(now).question?.let { question ->
                        val key = "lecture/${current.id}/${current.slot.timing}/${question.name}"
                        responses.delivery(key)?.let { responses.save(it.copy(attempts=0, lastAttempt=null,
                            snoozedUntil=null, status="Pending", updated=now)) }
                    }
            }
            true
        }
    }

    suspend fun answer(record: AttendanceRecord, expectedQuestion: Question, reply: Reply, reason: Reason?,
        note: String, now: Long,
    ): Boolean {
        val current = records.first().find { it.id == record.id } ?: return false
        if (current != record) return false
        val decision = current.decision(now)
        val revised = decision.respond(expectedQuestion, reply, reason, note) ?: return false
        val expected = responses.response(current.id)
        if (expected?.takeIf { it.timing == current.slot.timing } != current.response) return false
        return db.withTransaction {
            if (!save(current.id, current.slot, expected, revised, DecisionSource.InApp, now)) return@withTransaction false
            val key = "lecture/${current.id}/${current.slot.timing}/${expectedQuestion.name}"
            responses.delivery(key)?.let { responses.save(it.copy(status="Completed", snoozedUntil=null, updated=now)) }
            true
        }
    }

    private fun legacySlot(answer: LectureResponse, terms: Map<Long, SemesterEntity>): AttendanceSlot? {
        val start = answer.timing.substringBefore('/').toLongOrNull() ?: return null
        val end = answer.timing.substringAfter('/').toLongOrNull() ?: return null
        val semesterId = answer.occurrenceId.substringBefore(':').toLongOrNull() ?: return null
        val zone = terms[semesterId]?.zone?.let(ZoneId::of) ?: ZoneId.systemDefault()
        val actualStart = Instant.ofEpochMilli(start).atZone(zone)
        val actualEnd = Instant.ofEpochMilli(end).atZone(zone)
        val day = actualStart.toLocalDate().toString()
        return AttendanceSlot(semesterId, 0, "", "Lecture details unavailable", day, day,
            actualStart.toLocalTime().toString(), actualEnd.toLocalTime().toString(), answer.timing, "Unknown", "Unknown", "",
            Disposition.Scheduled.name)
    }
}
