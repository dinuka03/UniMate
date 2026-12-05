package com.unimate.app.domain.attendance

import com.unimate.app.domain.AttendanceStatus
import com.unimate.app.domain.reminder.Answers
import com.unimate.app.domain.reminder.Question
import com.unimate.app.domain.reminder.Reason
import com.unimate.app.domain.reminder.Reply
import com.unimate.app.domain.reminder.answer
import com.unimate.app.domain.reminder.question
import java.time.LocalDate

enum class Availability { Unknown, Held, Cancelled }
enum class Intention { Undecided, Attend, Skip }
enum class Actual { Pending, Attended, Absent }
enum class Disposition { Scheduled, Cancelled, Holiday, Rescheduled }
enum class DecisionSource { Notification, InApp, Correction, Legacy }

data class AttendanceDecision(val answers: Answers, val disposition: Disposition, val ended: Boolean) {
    val availability get() = when (answers.availability) {
        "on" -> Availability.Held
        "cancelled" -> Availability.Cancelled
        else -> Availability.Unknown
    }
    val intention get() = when (answers.intention) {
        "yes" -> Intention.Attend
        "no" -> Intention.Skip
        else -> Intention.Undecided
    }
    val actual get() = when {
        !ended || availability != Availability.Held -> Actual.Pending
        answers.actual == "yes" -> Actual.Attended
        answers.actual == "no" -> Actual.Absent
        else -> Actual.Pending
    }
    val status: AttendanceStatus? get() = when {
        actual == Actual.Attended -> AttendanceStatus.ATTENDED
        actual == Actual.Absent -> AttendanceStatus.ABSENT
        availability == Availability.Cancelled || disposition == Disposition.Cancelled -> AttendanceStatus.CANCELLED
        disposition == Disposition.Holiday -> AttendanceStatus.HOLIDAY
        ended -> AttendanceStatus.PENDING
        disposition == Disposition.Rescheduled -> AttendanceStatus.RESCHEDULED
        else -> null
    }
    val question get() = answers.question(ended).takeUnless {
        disposition == Disposition.Cancelled || disposition == Disposition.Holiday
    }
}

fun AttendanceDecision.respond(expected: Question, reply: Reply, reason: Reason?, note: String): Answers? =
    question?.takeIf { it == expected }?.let { answers.answer(it, reply, reason, note.trim().take(1000)) }

enum class Correction { Attended, Absent, Cancel, Reopen, Intention, Notes }

fun correct(decision: AttendanceDecision, edit: Correction, reason: Reason?, note: String): Answers? {
    val previous = decision.answers
    val detail = note.trim().take(1000)
    return when (edit) {
        Correction.Attended, Correction.Absent -> {
            if (!decision.ended || decision.availability != Availability.Held ||
                (decision.actual == Actual.Pending && decision.disposition in setOf(Disposition.Cancelled, Disposition.Holiday))) return null
            if (edit == Correction.Absent && (reason == null || reason.cancellation)) return null
            previous.copy(actual = if (edit == Correction.Attended) "yes" else "no",
                actualReason = if (edit == Correction.Absent) requireNotNull(reason).name else "", actualNote = detail)
        }
        Correction.Cancel -> {
            if (reason?.cancellation != true) return null
            previous.copy(availability = "cancelled", cancellationReason = reason.name,
                cancellationNote = detail, actual = "", actualReason = "", actualNote = "")
        }
        Correction.Reopen -> previous.copy(availability = "", cancellationReason = "", cancellationNote = "",
            actual = "", actualReason = "", actualNote = "")
        Correction.Intention -> if (decision.ended || decision.availability != Availability.Held) null
            else previous.copy(intention = "", intentionReason = "", intentionNote = "")
        Correction.Notes -> when {
            decision.availability == Availability.Cancelled -> previous.copy(cancellationNote = detail)
            decision.actual != Actual.Pending -> previous.copy(actualNote = detail)
            decision.intention == Intention.Skip -> previous.copy(intentionNote = detail)
            else -> null
        }
    }
}

data class Totals(val attended: Int = 0, val absent: Int = 0, val pending: Int = 0, val cancelled: Int = 0,
    val held: Int = 0, val planningAttend: Int = 0, val planningSkip: Int = 0) {
    val percentage: Double? get() = (attended + absent).takeIf { it > 0 }?.let { attended * 100.0 / it }
}

fun totals(decisions: Iterable<AttendanceDecision>): Totals {
    var attended = 0
    var absent = 0
    var pending = 0
    var cancelled = 0
    var held = 0
    var planningAttend = 0
    var planningSkip = 0
    for (decision in decisions) {
        when (decision.status) {
            AttendanceStatus.ATTENDED -> attended++
            AttendanceStatus.ABSENT -> absent++
            AttendanceStatus.PENDING -> pending++
            AttendanceStatus.CANCELLED, AttendanceStatus.HOLIDAY -> cancelled++
            else -> Unit
        }
        if (decision.ended && decision.availability == Availability.Held &&
            decision.status in setOf(AttendanceStatus.ATTENDED, AttendanceStatus.ABSENT, AttendanceStatus.PENDING)) held++
        if (!decision.ended && decision.status !in setOf(AttendanceStatus.CANCELLED, AttendanceStatus.HOLIDAY)) {
            if (decision.intention == Intention.Attend) planningAttend++
            if (decision.intention == Intention.Skip) planningSkip++
        }
    }
    return Totals(attended, absent, pending, cancelled, held, planningAttend, planningSkip)
}

data class AttendanceFilter(
    val semester: Long? = null, val module: Long? = null, val from: LocalDate? = null, val through: LocalDate? = null,
    val status: AttendanceStatus? = null, val kind: String? = null, val mode: String? = null, val query: String = "",
) {
    fun matches(semesterId: Long, moduleId: Long, day: LocalDate, decision: AttendanceDecision,
        kind: String, mode: String, searchable: String): Boolean =
        (semester == null || semester == semesterId) && (module == null || module == moduleId) &&
            (from == null || !day.isBefore(from)) && (through == null || !day.isAfter(through)) &&
            (status == null || status == decision.status || status == AttendanceStatus.RESCHEDULED &&
                decision.disposition == Disposition.Rescheduled) &&
            (this.kind == null || this.kind == kind) && (this.mode == null || this.mode == mode) &&
            searchable.contains(query.trim(), ignoreCase = true)
}
