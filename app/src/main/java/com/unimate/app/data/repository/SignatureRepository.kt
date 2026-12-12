package com.unimate.app.data.repository

import androidx.room.withTransaction
import com.unimate.app.data.local.LectureResponse
import com.unimate.app.data.local.SignatureRevision
import com.unimate.app.data.local.SignatureStatus
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.domain.analytics.SignatureReportRow
import com.unimate.app.domain.analytics.SubjectKey
import java.time.ZoneId
import kotlinx.coroutines.flow.first

data class SignatureRecord(
    val occurrenceId: String,
    val semesterId: Long,
    val versionId: Long,
    val timing: String,
    val status: SignatureStatus,
    val revisionId: Long?,
)

class SignatureRepository(private val db: UniMateDatabase, private val schedule: ScheduleRepository) {
    private val dao = db.signatureDao()
    private val attendance = db.reminderDao()

    fun history(occurrenceId: String) = dao.history(occurrenceId)

    internal val reportChanges = db.invalidationTracker.createFlow(
        "semesters", "timetable_versions", "lecture_occurrences", "session_rules", "schedule_overrides",
        "calendar_events", "lecture_responses", "signature_history",
    )

    internal suspend fun reportRows(now: Long, includeNotes: Boolean = false): List<SignatureReportRow> = db.withTransaction {
        val semesters = schedule.semesters.first().associateBy { it.id }
        val responses = attendance.responses().associateBy { it.occurrenceId }
        val signatures = dao.latest().associateBy { it.occurrenceId }
        schedule.currentOccurrences(null).mapNotNull { occurrence ->
            val row = occurrence.row
            val semester = semesters[row.semesterId] ?: return@mapNotNull null
            if (occurrence.cancelled) return@mapNotNull null
            val slot = occurrence.attendanceSlot(semester.zone?.let(ZoneId::of) ?: ZoneId.systemDefault())
            val response = responses[row.occurrenceId]?.takeIf { it.timing == slot.timing }
            val availability = response?.answers?.availability
            if (availability == "cancelled" || availability == "reason") return@mapNotNull null
            val ended = now >= slot.timing.substringAfter('/').toLong()
            val revision = if (!ended) {
                if (semester.archived) return@mapNotNull null
                null
            } else {
                if (availability != "on") return@mapNotNull null
                signatures[row.occurrenceId]?.takeIf { it.versionId == row.versionId && it.timing == slot.timing }
            }
            val status = if (ended) revision?.status ?: SignatureStatus.PENDING else null
            val label = listOf(slot.code, slot.title).filter(String::isNotBlank).distinct().joinToString(" · ")
            SignatureReportRow(SubjectKey(row.semesterId, row.moduleId), label, occurrence.day, status,
                if (includeNotes) revision?.note.orEmpty() else "")
        }
    }

    suspend fun record(semesterId: Long, occurrenceId: String, now: Long): SignatureRecord? = db.withTransaction {
        val occurrence = schedule.currentOccurrences(semesterId, occurrenceId).singleOrNull()
            ?: return@withTransaction null
        val zone = db.scheduleDao().semester(semesterId)?.zone
        occurrence.signatureRecord(zone, dao.latest(occurrenceId), attendance.response(occurrenceId), now)
    }

    suspend fun records(now: Long, semesterId: Long? = null): List<SignatureRecord> = db.withTransaction {
        val semesters = schedule.semesters.first().associateBy { it.id }
        val latest = dao.latest().associateBy { it.occurrenceId }
        val cancellations = attendance.cancelledResponses().associateBy { it.occurrenceId }
        schedule.currentOccurrences(semesterId).mapNotNull { occurrence ->
            val id = occurrence.row.occurrenceId
            occurrence.signatureRecord(semesters[occurrence.row.semesterId]?.zone, latest[id], cancellations[id], now)
        }
    }

    suspend fun statistics(now: Long, semesterId: Long? = null): Map<SignatureStatus, Int> {
        val counts = records(now, semesterId).groupingBy { it.status }.eachCount()
        return SignatureStatus.entries.associateWith { counts[it] ?: 0 }
    }

    suspend fun save(expected: SignatureRecord, status: SignatureStatus, now: Long, note: String = ""): Boolean =
        db.withTransaction {
            val current = record(expected.semesterId, expected.occurrenceId, now)
                ?: return@withTransaction false
            val response = attendance.response(expected.occurrenceId)
            if (response?.timing != current.timing || response.answers.availability != "on") return@withTransaction false
            if (current != expected || current.status == status) return@withTransaction false
            dao.append(SignatureRevision(
                occurrenceId = current.occurrenceId,
                versionId = current.versionId,
                timing = current.timing,
                status = status,
                correction = current.revisionId != null,
                note = note.trim().take(1000),
                recordedAt = now,
            ))
            true
        }

    private fun LectureOccurrence.signatureRecord(
        zone: String?, latest: SignatureRevision?, response: LectureResponse?, now: Long,
    ): SignatureRecord? {
        if (cancelled) return null
        val timing = attendanceSlot(zone?.let(ZoneId::of) ?: ZoneId.systemDefault()).timing
        if (response?.timing == timing && response.answers.availability == "cancelled") return null
        if (now < timing.substringAfter('/').toLong()) return null
        val revision = latest?.takeIf { it.versionId == row.versionId && it.timing == timing }
        return SignatureRecord(row.occurrenceId, row.semesterId, row.versionId, timing,
            revision?.status ?: SignatureStatus.PENDING, revision?.id)
    }
}
