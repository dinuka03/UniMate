package com.unimate.app.feature.reminder

import android.content.Context
import androidx.room.withTransaction
import com.unimate.app.data.local.LectureResponse
import com.unimate.app.data.local.ReminderDelivery
import com.unimate.app.data.local.SemesterEntity
import com.unimate.app.data.local.SignatureStatus
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.data.repository.CalendarRepository
import com.unimate.app.data.repository.AttendanceRepository
import com.unimate.app.data.repository.attendanceSlot
import com.unimate.app.domain.attendance.DecisionSource
import com.unimate.app.domain.attendance.AttendanceDecision
import com.unimate.app.domain.attendance.Disposition
import com.unimate.app.domain.analytics.*
import com.unimate.app.data.repository.LectureOccurrence
import com.unimate.app.data.repository.NoticePreferences
import com.unimate.app.data.repository.ScheduleRepository
import com.unimate.app.data.repository.SignatureRepository
import com.unimate.app.domain.calendar.CalendarEvent
import com.unimate.app.domain.reminder.*
import com.unimate.app.feature.timetable.label
import com.unimate.app.R
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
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
private data class Snapshot(val agenda: Agenda, val events: List<CalendarEvent>, val settings: NoticeSettings,
    val analytics: AnalyticsSettings?,
    val semesters: List<SemesterEntity>,
)
data class ReminderOverview(val queue: List<Candidate> = emptyList(), val next: Long? = null)

@OptIn(ExperimentalCoroutinesApi::class)
class ReminderEngine internal constructor(
    private val database: UniMateDatabase,
    private val schedule: ScheduleRepository,
    calendar: CalendarRepository,
    val preferences: NoticePreferences,
    private val platform: ReminderPlatform,
    private val clock: Clock = Clock.systemUTC(),
    settings: Flow<NoticeSettings> = preferences.settings,
    analytics: Flow<AnalyticsSettings?> = flowOf(null),
    private val localizedContext: () -> Context? = { null },
) {
    private val dao = database.reminderDao()
    private val attendance = AttendanceRepository(database, schedule)
    private val signatures = SignatureRepository(database, schedule)
    private val signatureDao = database.signatureDao()
    private val lock = Mutex()
    @Volatile private var restoreRevision = 0L
    private val overviewState = MutableStateFlow(ReminderOverview())
    val overview = overviewState.asStateFlow()
    val history = dao.history()
    private val agenda = schedule.semesters.mapActive().flatMapLatest { semester ->
        if (semester == null) flowOf(Agenda(null, emptyList()))
        else schedule.schedule(semester.id).mapAgenda(semester)
    }
    private val snapshots = combine(agenda, calendar.observeSaved(), settings, analytics, schedule.semesters, ::Snapshot)

    suspend fun observe() = combine(snapshots, dao.observeResponses(), signatureDao.observeRevisionCount()) { snapshot, _, _ -> snapshot }.collect { snapshot ->
        val revision = restoreRevision
        lock.withLock { if (revision == restoreRevision) reconcile(snapshot, deliver = false) }
    }

    suspend fun refresh(deliver: Boolean = false) = lock.withLock { reconcile(snapshots.first(), deliver) }

    suspend fun restoreData(replace: suspend () -> Unit, clearAndroidState: () -> Unit) = lock.withLock {
        replace()
        restoreRevision++
        clearAndroidState()
        reconcile(snapshots.first(), deliver = false)
    }

    suspend fun respond(key: String, reply: Reply, stamp: Long? = null, reason: Reason? = null,
        note: String = "", snoozeMinutes: Int? = null, expectedQuestion: Question? = null,
        expectedRevision: String? = null,
    ): Boolean = lock.withLock {
        val snapshot = snapshots.first()
        val now = clock.millis()
        val current = plan(snapshot, now)
        val candidate = current.firstOrNull { it.key == key } ?: return@withLock false
        val lecture = candidate.lecture ?: return@withLock false
        val question = candidate.question
        if (expectedQuestion != null && expectedQuestion != question) return@withLock false
        if (candidate.combined && ((stamp != null && reply != Reply.Snooze) || expectedRevision != candidate.actionRevision))
            return@withLock false
        val old = dao.delivery(key)
        if (stamp != null && (old?.lastAttempt != stamp || old.status != "Pending")) return@withLock false
        val saved = dao.response(lecture.id)
        val response = answersFor(lecture, saved)
        val occurrence = snapshot.agenda.lectures.firstOrNull { it.row.occurrenceId == lecture.id } ?: return@withLock false
        val slot = occurrence.attendanceSlot(zone(snapshot.agenda.semester))
        val revised = when (reply) {
            Reply.Snooze -> response
            Reply.ChangeIntention -> {
                if (now >= lecture.ends || response.availability != "on") return@withLock false
                response.copy(intention = "", intentionReason = "", intentionNote = "")
            }
            else -> response.answer(question ?: return@withLock false, reply, reason, note.trim().take(1000))
                ?: return@withLock false
        }
        val written = database.withTransaction {
            if (!currentOccurrence(occurrence, slot.timing)) return@withTransaction false
            if (candidate.combined && (dao.response(lecture.id) != saved ||
                    actionRevision(dao.response(lecture.id), signatureDao.latest(lecture.id), lecture.timing, occurrence.row.versionId) != expectedRevision))
                return@withTransaction false
            if (reply != Reply.Snooze && !attendance.save(lecture.id, slot, saved, revised,
                    if (stamp == null) DecisionSource.InApp else DecisionSource.Notification, now)) return@withTransaction false
            val row = old ?: candidate.delivery(now)
            if (reply == Reply.Snooze) {
                val minutes = (snoozeMinutes ?: snapshot.settings.snoozeMinutes).coerceIn(1, 1440)
                dao.save(row.copy(snoozedUntil = now + minutes * 60_000L, status = "Snoozed", updated = now))
            } else {
                val continues = candidate.combined && revised.availability != "cancelled" &&
                    (revised.question(ended = true) != null || signatures.record(slot.semesterId, lecture.id, now)?.status == SignatureStatus.PENDING)
                dao.save(row.copy(status = if (continues) "Partial" else "Completed", snoozedUntil = null, updated = now))
            }
            true
        }
        if (!written) return@withLock false
        platform.dismiss(key)
        reconcile(snapshots.first(), deliver = !candidate.combined && reply != Reply.Snooze)
        true
    }

    suspend fun respondSignature(key: String, status: SignatureStatus, expectedRevision: String?): Boolean = lock.withLock {
        if (status == SignatureStatus.PENDING) return@withLock false
        val snapshot = snapshots.first()
        val now = clock.millis()
        val candidate = plan(snapshot, now).firstOrNull { it.key == key && it.signaturePending } ?: return@withLock false
        if (candidate.actionRevision != expectedRevision) return@withLock false
        val lecture = requireNotNull(candidate.lecture)
        val occurrence = snapshot.agenda.lectures.single { it.row.occurrenceId == lecture.id }
        val written = database.withTransaction {
            if (!currentOccurrence(occurrence, lecture.timing)) return@withTransaction false
            if (actionRevision(dao.response(lecture.id), signatureDao.latest(lecture.id), lecture.timing, occurrence.row.versionId) != expectedRevision)
                return@withTransaction false
            val record = signatures.record(occurrence.row.semesterId, lecture.id, now) ?: return@withTransaction false
            if (record.status != SignatureStatus.PENDING || !signatures.save(record, status, now)) return@withTransaction false
            val remaining = answersFor(lecture, dao.response(lecture.id)).question(ended = true) != null
            val delivery = dao.delivery(key) ?: candidate.delivery(now)
            dao.save(delivery.copy(status = if (remaining) "Partial" else "Completed", snoozedUntil = null, updated = now))
            true
        }
        if (!written) return@withLock false
        platform.dismiss(key)
        reconcile(snapshots.first(), deliver = false)
        true
    }

    private suspend fun currentOccurrence(expected: LectureOccurrence, timing: String): Boolean {
        val semester = database.scheduleDao().semester(expected.row.semesterId) ?: return false
        if (!semester.active || semester.archived) return false
        val current = schedule.currentOccurrences(semester.id, expected.row.occurrenceId).singleOrNull() ?: return false
        return !current.cancelled && current.row.versionId == expected.row.versionId && current.attendanceSlot(zone(semester)).timing == timing
    }

    private fun actionRevision(response: LectureResponse?, signature: com.unimate.app.data.local.SignatureRevision?,
        timing: String, version: Long,
    ): String {
        val attendance = response?.takeIf { it.timing == timing }
        val signed = signature?.takeIf { it.timing == timing && it.versionId == version }
        return "${attendance?.updated}/${attendance?.answers?.availability}/${attendance?.answers?.actual}/${signed?.id}"
    }

    suspend fun changeIntention(id: String): Boolean = lock.withLock {
        val snapshot = snapshots.first()
        val now = clock.millis()
        val slot = slots(snapshot.agenda, zone(snapshot.agenda.semester)).firstOrNull {
            it.id == id && !it.cancelled && now < it.ends
        } ?: return@withLock false
        val saved = dao.response(id)
        val current = answersFor(slot, saved)
        if (current.availability != "on" || current.actual.isNotEmpty()) return@withLock false
        val context = snapshot.agenda.lectures.single { it.row.occurrenceId == id }
            .attendanceSlot(zone(snapshot.agenda.semester))
        val revised = current.copy(intention = "", intentionReason = "", intentionNote = "")
        if (revised != current && !attendance.save(id, context, saved, revised, DecisionSource.InApp, now))
            return@withLock false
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
            } else if (!allowed || next.question == Question.Cancellation || next.at == null && record.attempts == 0) {
                platform.dismiss(record.key)
            }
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
        val signatureRows = signatureDao.latest().associateBy { it.occurrenceId }
        val versions = snapshot.agenda.lectures.associate { it.row.occurrenceId to it.row.versionId }
        val slots = slots(snapshot.agenda, zone)
        val queued = deliveries.values.mapNotNull { it.occurrenceId }.toSet()
        val eligible = slots.filter { slot ->
            val known = slot.id in responses || slot.id in queued
            slot.date <= today.plusDays(2) && (slot.ends >= now - 3_600_000 || known)
        }
        val active = eligible.filterNot { answersFor(it, responses[it.id]).availability == "cancelled" }
        val cancelledIds = eligible.map { it.id }.toSet() - active.map { it.id }.toSet()
        val lecturePlan = active.mapNotNull { slot ->
            val saved = responses[slot.id]
            val response = answersFor(slot, saved)
            if (saved?.answers?.actual in setOf("yes", "no") && (now < slot.ends || saved?.timing != slot.timing)) return@mapNotNull null
            val cadence: (String) -> Cadence = { key ->
                val row = deliveries[key]
                Cadence(row?.attempts ?: 0, row?.lastAttempt, row?.snoozedUntil)
            }
            if (now < slot.ends) lectureCandidate(slot, response, zone, now, snapshot.settings, cadence)
            else {
                val version = versions.getValue(slot.id)
                val signature = signatureRows[slot.id]?.takeIf { it.versionId == version && it.timing == slot.timing }
                postLectureCandidate(slot, response, signature == null || signature.status == SignatureStatus.PENDING,
                    version, zone, now, snapshot.settings, cadence)?.copy(
                    actionRevision = actionRevision(saved, signature, slot.timing, version),
                )
            }
        }
        val events = snapshot.events.filter { it.task != null || it.details.semesterId == null || it.details.semesterId == snapshot.agenda.semester?.id }
        val summaries = agendaCandidates(now, zone, snapshot.settings,
            slots.mapNotNull { slot ->
                val answer = responses[slot.id]
                val actual = answer?.takeIf { it.timing == slot.timing }?.answers?.takeIf { it.availability == "on" && now >= slot.ends }?.actual
                    ?.takeIf { it in setOf("yes", "no") }
                if (slot.id in cancelledIds && !slot.cancelled) null
                else slot.copy(attendance = actual, cancelled = slot.cancelled && actual == null)
            }, events, snapshot.semesters.associate { it.id to zone(it) },
            localizedContext()?.agendaText() ?: AgendaText()) { key -> deliveries[key]?.attempts?.let { it > 0 } == true }
        val alerts = snapshot.analytics?.takeIf { it.warnings && snapshot.settings.enabled }?.let {
            riskCandidates(snapshot, slots, responses, deliveries.values, it, now, zone)
        }.orEmpty()
        return lecturePlan + summaries + alerts
    }

    private fun riskCandidates(snapshot: Snapshot, slots: List<LectureSlot>, responses: Map<String, LectureResponse>,
        previous: Collection<ReminderDelivery>, settings: AnalyticsSettings, now: Long, zone: ZoneId,
    ): List<Candidate> {
        val byId = slots.associateBy { it.id }
        val context = localizedContext()
        val rows = snapshot.agenda.lectures.mapNotNull { occurrence ->
            val slot = byId[occurrence.row.occurrenceId] ?: return@mapNotNull null
            val details = occurrence.attendanceSlot(zone)
            val saved = responses[slot.id]
            val answers = if (saved?.answers?.actual in setOf("yes", "no")) saved?.answers ?: Answers()
                else answersFor(slot, saved)
            ReportRow(slot.id, SubjectKey(details.semesterId, details.moduleId), details.code, details.title, slot.date,
                slot.starts, slot.ends, details.kind, details.mode,
                AttendanceDecision(answers, Disposition.valueOf(details.disposition), now >= slot.ends))
        }
        return subjectReports(rows, now, settings).mapNotNull { report ->
            val prefix = "risk/${report.key.preferenceKey}/"
            val last = previous.filter { it.key.startsWith(prefix) && it.status == "Completed" }.maxByOrNull { it.lastAttempt ?: 0 }
            val prior = last?.key?.removePrefix(prefix)?.substringBefore('/')?.let { name -> Risk.entries.find { it.name == name } }
            val due = warningAt(report.risk, prior, last?.lastAttempt, now) ?: return@mapNotNull null
            val recovery = prior in setOf(Risk.BelowTarget, Risk.Unreachable) && report.risk in setOf(Risk.OnTrack, Risk.NearTarget)
            val title = if (recovery || report.risk == Risk.OnTrack) context?.getString(R.string.reminder_attendance_recovered) ?: "Attendance recovered"
                else when (report.risk) {
                    Risk.NearTarget -> context?.getString(R.string.reminder_attendance_near) ?: "Attendance near target"
                    Risk.Unreachable -> context?.getString(R.string.reminder_attendance_unreachable) ?: "Attendance target unreachable"
                    else -> context?.getString(R.string.reminder_attendance_below) ?: "Attendance below target"
                }
            val locale = context?.resources?.configuration?.locales?.get(0) ?: java.util.Locale.getDefault()
            val number = java.text.NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 2 }
            val current = number.format(requireNotNull(report.forecast.current) / 100)
            val target = number.format(report.target / 10_000.0)
            val action = if (report.forecast.achievable) {
                if (report.forecast.remaining == 0) context?.getString(R.string.ui_no_remaining_sessions) ?: "No remaining sessions."
                else context?.getString(R.string.report_attend_minimum, report.forecast.required, report.forecast.remaining)
                    ?: "Attend at least ${report.forecast.required} of ${report.forecast.remaining} remaining sessions."
            } else context?.getString(R.string.reminder_attendance_action)
                ?: "Attend the remaining sessions and review any unresolved past confirmations."
            val pending = report.summary.counts.pending
            val counts = context?.getString(R.string.reminder_attendance_counts, current, target, pending)
                ?: "$current confirmed · $target goal · $pending pending"
            Candidate(prefix + "${report.risk.name}/${last?.lastAttempt ?: "first"}", ReminderKind.Risk, title,
                "${report.label}\n$counts\n$action",
                deferQuiet(due, zone, snapshot.settings), reportSubject = report.key)
        }
    }

    private fun Candidate.delivery(now: Long) = ReminderDelivery(key, lecture?.id, title, kind.name, at ?: now, updated = now)

    private fun answersFor(slot: LectureSlot, response: LectureResponse?) =
        response?.answers?.takeIf { response.timing == slot.timing } ?: Answers()

    private fun zone(semester: SemesterEntity?) = semester?.zone?.let(ZoneId::of) ?: ZoneId.systemDefault()

    private fun slots(agenda: Agenda, zone: ZoneId): List<LectureSlot> {
        val context = localizedContext()
        return agenda.lectures.map { occurrence ->
        val rule = occurrence.rule
        val timing = occurrence.attendanceSlot(zone).timing
        val start = timing.substringBefore('/').toLong()
        val end = timing.substringAfter('/').toLong()
        LectureSlot(occurrence.row.occurrenceId, occurrence.day, start, end,
            listOf(rule.code, rule.title).filter(String::isNotBlank).joinToString(" · "),
            listOfNotNull("${occurrence.start}–${occurrence.end}",
                rule.kind.takeUnless { it == com.unimate.app.domain.timetable.Kind.Unknown }?.let { context?.getString(it.label) ?: it.name },
                occurrence.mode.takeUnless { it == com.unimate.app.domain.timetable.Delivery.Unknown }?.let { context?.getString(it.label) ?: it.name },
                rule.room.takeIf { it.isNotBlank() }).joinToString(" · "),
            occurrence.cancelled)
        }
    }

    private companion object {
        const val RETENTION = 35 * 24 * 60 * 60 * 1000L
        val outstanding = setOf("Pending", "Snoozed", "Partial")
    }
}

private fun kotlinx.coroutines.flow.Flow<List<SemesterEntity>>.mapActive() =
    map { rows -> rows.firstOrNull { it.active && !it.archived } }.distinctUntilChanged()

private fun kotlinx.coroutines.flow.Flow<List<LectureOccurrence>>.mapAgenda(semester: SemesterEntity) =
    map { Agenda(semester, it) }
