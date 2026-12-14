package com.unimate.app.feature.timetable

import android.content.res.Resources
import com.unimate.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.unimate.app.data.local.SemesterEntity
import com.unimate.app.data.local.VersionEntity
import com.unimate.app.data.repository.LectureOccurrence
import com.unimate.app.domain.AttendanceStatus
import com.unimate.app.domain.SessionMode
import com.unimate.app.domain.timetable.*
import com.unimate.app.ui.components.*
import java.time.LocalDate
import java.time.ZoneId

internal fun LectureOccurrence.display(resources: Resources, attendance: AttendanceStatus? = null) = LectureDisplay(
    listOf(rule.code,rule.title).filter(String::isNotBlank).joinToString(" · "),
    "$start–$end", rule.room.ifBlank { resources.getString(if (mode == Delivery.Online) mode.label else R.string.ui_room_unconfirmed) },
    listOf(resources.getString(rule.kind.label),rule.groupName,rule.notes,message)
        .filter(String::isNotBlank).joinToString(" · "),
    when(mode) { Delivery.Online -> SessionMode.ONLINE; Delivery.Physical -> SessionMode.PHYSICAL; else -> null },
    when {
        holidayClosure -> AttendanceStatus.HOLIDAY
        cancelled -> AttendanceStatus.CANCELLED
        attendance != null -> attendance
        row.changedDay != null && (row.changedDay != row.originalDay || start != rule.start || end != rule.end) ->
            AttendanceStatus.RESCHEDULED
        else -> null
    },
)

@Composable
fun SemesterManagementScreen(model: ScheduleViewModel,onImport: ()->Unit,openEdit: ()->Unit) {
    val context = LocalContext.current
    val semesters by model.semesters.collectAsStateWithLifecycle()
    var viewing by rememberSaveable { mutableStateOf<Long?>(null) }
    var archive by remember { mutableStateOf<SemesterEntity?>(null) }
    archive?.let { sem -> ConfirmationDialog(stringResource(R.string.timetable_archive_named, sem.name),
        stringResource(R.string.semester_archive_guidance),stringResource(R.string.timetable_archive),
        {archive=null},{archive=null;model.run(context.getString(R.string.timetable_archiving)) {model.repository.archive(sem.id,true)}}) }
    val sem=semesters.find { it.id==viewing }
    if(sem!=null) {
        androidx.activity.compose.BackHandler { viewing=null }
        val lectures by remember(sem.id) { model.repository.schedule(sem.id) }.collectAsStateWithLifecycle(emptyList())
        var versions by remember(sem.id) { mutableStateOf(emptyList<VersionEntity>()) }
        LaunchedEffect(sem.id) { versions = model.repository.versions(sem.id) }
        var selected by rememberSaveable(sem.id) { mutableStateOf(sem.start ?: LocalDate.now().toString()) }
        ScreenContent(compact = true) {
            SectionHeader(sem.name)
            SupportingText("${sem.start.orEmpty()} – ${sem.end.orEmpty()} · ${sem.zone.orEmpty()}")
            DateField(stringResource(R.string.ui_view_schedule_on),date(selected),{selected=it.toString()})
            val day=lectures.filter { it.day.toString()==selected }
            if(day.isEmpty()) SupportingText(stringResource(R.string.qa_no_lectures_on_this_date))
            day.forEach { LectureCard(it.display(context.resources)) }
            SectionHeader(stringResource(R.string.qa_version_history))
            versions.forEach { v -> Panel(compact = true) {
                SectionHeader(v.label.ifBlank { stringResource(R.string.timetable_version_number, v.id) })
                SupportingText(stringResource(R.string.timetable_version_effective, v.effective,
                    v.source.ifBlank { stringResource(R.string.ui_manual_entry) }))
                if(!sem.archived) SecondaryButton(stringResource(R.string.ui_review_this_version_for_future_scheduling),{model.edit(context.resources,sem.id,v.id,openEdit)})
            } }
            ScheduleStatus(model)
            SecondaryButton(stringResource(R.string.qa_back_to_semesters),{viewing=null})
        }
    } else ScreenContent(compact = true) {
        PrimaryButton(stringResource(R.string.qa_create_or_import_a_semester),onImport)
        if(semesters.isEmpty()) SupportingText(stringResource(R.string.qa_your_semesters_will_appear_here))
        semesters.sortedByDescending { it.active }.forEach { s -> Panel(compact = true) {
            SectionHeader(s.name)
            SupportingText(listOf(if(s.active) stringResource(R.string.ui_active) else if(s.archived) stringResource(R.string.signature_archived) else stringResource(R.string.ui_available),
                s.start,s.end).filterNotNull().joinToString(" · "))
            if(!s.archived) {
                if(!s.active) PrimaryButton(stringResource(R.string.qa_select_active_semester),{model.run(context.getString(R.string.timetable_switching)){model.repository.select(s.id)}})
            }
            SecondaryButton(stringResource(R.string.qa_view_schedule_and_versions),{viewing=s.id})
            if(!s.archived) {
                SecondaryButton(stringResource(R.string.qa_edit_semester_or_import_revision),{model.edit(context.resources,s.id,null,openEdit)})
                SecondaryButton(stringResource(R.string.release_ui_archive_semester),{archive=s})
            } else SecondaryButton(stringResource(R.string.release_ui_restore_semester),{model.run(context.getString(R.string.timetable_restoring)){model.repository.archive(s.id,false)}})
        } }
        ScheduleStatus(model)
    }
}

@Composable
fun ScheduledDetails(model: ScheduleViewModel,id: String?,close: ()->Unit,
    confirmationActions: @Composable (String) -> Unit = {},
) {
    val context = LocalContext.current
    val lectures by model.lectures.collectAsStateWithLifecycle()
    val entry=lectures.find { it.row.occurrenceId==id }
    if(entry==null) { LectureDetailsScreen(); return }
    val rule=entry.rule
    var editing by rememberSaveable(id) { mutableStateOf(false) }
    var day by rememberSaveable(id) { mutableStateOf(entry.day.toString()) }
    var start by rememberSaveable(id) { mutableStateOf(entry.start) }
    var end by rememberSaveable(id) { mutableStateOf(entry.end) }
    var mode by rememberSaveable(id) { mutableStateOf(entry.mode) }
    var note by rememberSaveable(id) { mutableStateOf(entry.row.note.orEmpty()) }
    var confirm by rememberSaveable(id) { mutableStateOf<Boolean?>(null) }
    confirm?.let { cancel ->
        ConfirmationDialog(if(cancel) stringResource(R.string.ui_cancel_this_lecture) else stringResource(R.string.ui_apply_this_lecture_exception),
            "${rule.code} · $day · $start–$end", stringResource(R.string.ui_confirm),{confirm=null},{
                confirm=null
                model.run(context.getString(R.string.timetable_saving_occurrence)) {
                    model.repository.override(entry,LocalDate.parse(day),start,end,mode,cancel,note)
                    close()
                }
            })
    }
    ScreenContent(compact = true) {
        LectureCard(entry.display(context.resources))
        DetailRow(stringResource(R.string.record_date),friendlyDate(entry.day))
        DetailRow(stringResource(R.string.ui_recurrence),stringResource(rule.cycle.label))
        if (!entry.cancelled) confirmationActions(entry.row.occurrenceId)
        if(rule.lecturer.isNotBlank()) DetailRow(stringResource(R.string.ui_lecturers),rule.lecturer)
        if(rule.credits.isNotBlank()) DetailRow(stringResource(R.string.ui_credits),rule.credits)
        if(LocalDate.parse(entry.row.originalDay)>=LocalDate.now(model.zone())) {
            if(!editing) SecondaryButton(stringResource(R.string.qa_change_reschedule_or_cancel),{editing=true})
            else Panel(compact = true) {
                DateField(stringResource(R.string.ui_lecture_date),date(day),{day=it.toString()})
                Field(stringResource(R.string.ui_start_hh_mm),start){start=it}
                Field(stringResource(R.string.ui_end_hh_mm),end){end=it}
                SelectionPills(Delivery.entries,mode,{mode=it}) {stringResource(it.label)}
                Field(stringResource(R.string.ui_reason_or_exception_note),note){note=it}
                PrimaryButton(stringResource(R.string.qa_save_scheduled_exception),{confirm=false})
                SecondaryButton(stringResource(R.string.qa_cancel_this_occurrence),{confirm=true})
            }
        }
        ScheduleStatus(model)
    }
}
