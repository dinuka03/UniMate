package com.unimate.app.data.repository

import androidx.room.withTransaction
import com.unimate.app.data.local.LectureResponse
import com.unimate.app.data.local.SignatureRevision
import com.unimate.app.data.local.SignatureStatus
import com.unimate.app.data.local.UniMateDatabase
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
