package com.unimate.app.feature.reports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.unimate.app.data.local.SemesterEntity
import com.unimate.app.data.repository.AnalyticsPreferences
import com.unimate.app.data.repository.AttendanceRecord
import com.unimate.app.data.repository.AttendanceRepository
import com.unimate.app.data.repository.CalendarRepository
import com.unimate.app.data.repository.ScheduleRepository
import com.unimate.app.data.repository.SignatureRepository
import com.unimate.app.domain.analytics.*
import com.unimate.app.domain.calendar.CalendarEvent
import com.unimate.app.domain.calendar.EventStatus
import com.unimate.app.domain.calendar.LectureImpact
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn

data class AnalyticsState(
    val rows: List<ReportRow> = emptyList(),
    val semesters: List<SemesterEntity> = emptyList(),
    val closures: List<CalendarEvent> = emptyList(),
    val settings: AnalyticsSettings = AnalyticsSettings(),
    val now: Long = 0,
    val loading: Boolean = true,
    val failed: Boolean = false,
) {
    val activeSemester get() = semesters.firstOrNull { it.active }?.id
    fun today(semester: Long?) = java.time.Instant.ofEpochMilli(now)
        .atZone(semesters.firstOrNull { it.id == semester }?.zone?.let(ZoneId::of) ?: ZoneId.systemDefault()).toLocalDate()
}

data class SignatureAnalyticsState(
    val rows: List<SignatureReportRow> = emptyList(),
    val targets: SignatureTargets = SignatureTargets(),
    val loading: Boolean = true,
    val failed: Boolean = false,
)

fun AttendanceRecord.reportRow(now: Long) = ReportRow(id, SubjectKey(slot.semesterId, slot.moduleId), slot.code,
    slot.title, day, slot.timing.substringBefore('/').toLong(), endAt, slot.kind, slot.mode, decision(now),
    eligibleFuture = live && semester?.archived != true)

class AnalyticsViewModel(
    attendance: AttendanceRepository,
    schedule: ScheduleRepository,
    calendar: CalendarRepository,
    val preferences: AnalyticsPreferences,
    signatures: SignatureRepository? = null,
) : ViewModel() {
    private val clock = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(30_000)
        }
    }
    val state = combine(attendance.records, schedule.semesters, calendar.observeSaved(), preferences.values, clock) {
        records, semesters, events, settings, now ->
        AnalyticsState(records.map { it.reportRow(now) }, semesters, events.filter {
            it.details.status == EventStatus.SCHEDULED && it.details.lectureImpact == LectureImpact.NO_LECTURES
        }, settings, now, loading = false)
    }.flowOn(Dispatchers.Default).catch {
        if (it is CancellationException) throw it
        emit(AnalyticsState(loading=false, failed=true))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AnalyticsState())

    val signatures = if (signatures == null) flowOf(SignatureAnalyticsState(loading = false, failed = true)) else {
        combine(signatures.reportChanges, clock) { _, now -> signatures.reportRows(now) }
            .combine(preferences.signatureTargets) { rows, targets -> SignatureAnalyticsState(rows, targets, loading = false) }
            .flowOn(Dispatchers.Default).catch {
                if (it is CancellationException) throw it
                emit(SignatureAnalyticsState(loading = false, failed = true))
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SignatureAnalyticsState())
    }
}
