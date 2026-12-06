package com.unimate.app.feature.timetable

import com.unimate.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.unimate.app.data.local.SemesterEntity
import com.unimate.app.data.local.VersionEntity
import com.unimate.app.data.repository.LectureOccurrence
import com.unimate.app.domain.SessionMode
import com.unimate.app.domain.timetable.*
import com.unimate.app.ui.components.*
import java.time.LocalDate
import java.time.ZoneId

internal fun LectureOccurrence.display() = LectureDisplay(
    listOf(rule.code,rule.title).filter(String::isNotBlank).joinToString(" · "),
    "$start–$end",rule.room.ifBlank { if(mode==Delivery.Online) "Online" else "Room unconfirmed" },
    listOf(if(cancelled) "Cancelled" else "",rule.kind.name,rule.groupName,rule.notes,message)
        .filter(String::isNotBlank).joinToString(" · "),
    when(mode) { Delivery.Online -> SessionMode.ONLINE; Delivery.Physical -> SessionMode.PHYSICAL; else -> null },
)

@Composable
fun SemesterManagementScreen(model: ScheduleViewModel,onImport: ()->Unit,openEdit: ()->Unit) {
    val semesters by model.semesters.collectAsStateWithLifecycle()
    var viewing by rememberSaveable { mutableStateOf<Long?>(null) }
    var archive by remember { mutableStateOf<SemesterEntity?>(null) }
    archive?.let { sem -> ConfirmationDialog("Archive ${sem.name}?","The saved schedule and its versions remain available.","Archive",
        {archive=null},{archive=null;model.run("Archiving…") {model.repository.archive(sem.id,true)}}) }
    val sem=semesters.find { it.id==viewing }
    if(sem!=null) {
        androidx.activity.compose.BackHandler { viewing=null }
        val lectures by remember(sem.id) { model.repository.schedule(sem.id) }.collectAsStateWithLifecycle(emptyList())
        var versions by remember(sem.id) { mutableStateOf(emptyList<VersionEntity>()) }
        LaunchedEffect(sem.id) { versions = model.repository.versions(sem.id) }
        var selected by rememberSaveable(sem.id) { mutableStateOf(sem.start ?: LocalDate.now().toString()) }
        ScreenContent {
            SectionHeader(sem.name)
            SupportingText("${sem.start.orEmpty()} – ${sem.end.orEmpty()} · ${sem.zone.orEmpty()}")
            DateField("View schedule on",date(selected),{selected=it.toString()})
            val day=lectures.filter { it.day.toString()==selected }
            if(day.isEmpty()) SupportingText(stringResource(R.string.qa_no_lectures_on_this_date))
            day.forEach { LectureCard(it.display()) }
            SectionHeader(stringResource(R.string.qa_version_history))
            versions.forEach { v -> Panel {
                SectionHeader(v.label.ifBlank { "Version ${v.id}" })
                SupportingText("Effective ${v.effective} · ${v.source.ifBlank { "Manual entry" }}")
                if(!sem.archived) SecondaryButton("Review this version for future scheduling",{model.edit(sem.id,v.id,openEdit)})
            } }
            ScheduleStatus(model)
            SecondaryButton(stringResource(R.string.qa_back_to_semesters),{viewing=null})
        }
    } else ScreenContent {
        PrimaryButton(stringResource(R.string.qa_create_or_import_a_semester),onImport)
        if(semesters.isEmpty()) SupportingText(stringResource(R.string.qa_your_semesters_will_appear_here))
        semesters.forEach { s -> Panel {
            SectionHeader(s.name)
            SupportingText(listOf(if(s.active) "Active" else if(s.archived) "Archived" else "Available",
                s.start,s.end).filterNotNull().joinToString(" · "))
            SecondaryButton(stringResource(R.string.qa_view_schedule_and_versions),{viewing=s.id})
            if(!s.archived) {
                if(!s.active) SecondaryButton(stringResource(R.string.qa_select_active_semester),{model.run("Switching…"){model.repository.select(s.id)}})
                SecondaryButton(stringResource(R.string.qa_edit_semester_or_import_revision),{model.edit(s.id,null,openEdit)})
                SecondaryButton(stringResource(R.string.release_ui_archive_semester),{archive=s})
            } else SecondaryButton(stringResource(R.string.release_ui_restore_semester),{model.run("Restoring…"){model.repository.archive(s.id,false)}})
        } }
        ScheduleStatus(model)
    }
}

@Composable
fun ScheduledDetails(model: ScheduleViewModel,id: String?,close: ()->Unit,
    confirmationActions: @Composable (String) -> Unit = {},
) {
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
        ConfirmationDialog(if(cancel) "Cancel this lecture?" else "Apply this lecture exception?",
            "${rule.code} · $day · $start–$end", "Confirm",{confirm=null},{
                confirm=null
                model.run("Saving occurrence…") {
                    model.repository.override(entry,LocalDate.parse(day),start,end,mode,cancel,note)
                    close()
                }
            })
    }
    ScreenContent {
        LectureCard(entry.display())
        DetailRow("Date",entry.day.toString())
        DetailRow("Recurrence",rule.cycle.name)
        if (!entry.cancelled) confirmationActions(entry.row.occurrenceId)
        if(rule.lecturer.isNotBlank()) DetailRow("Lecturers",rule.lecturer)
        if(rule.credits.isNotBlank()) DetailRow("Credits",rule.credits)
        if(LocalDate.parse(entry.row.originalDay)>=LocalDate.now(model.zone())) {
            if(!editing) SecondaryButton(stringResource(R.string.qa_change_reschedule_or_cancel),{editing=true})
            else Panel {
                DateField("Lecture date",date(day),{day=it.toString()})
                Field("Start (HH:mm)",start){start=it}
                Field("End (HH:mm)",end){end=it}
                SelectionPills(Delivery.entries,mode,{mode=it}) {it.name}
                Field("Reason or exception note",note){note=it}
                PrimaryButton(stringResource(R.string.qa_save_scheduled_exception),{confirm=false})
                SecondaryButton(stringResource(R.string.qa_cancel_this_occurrence),{confirm=true})
            }
        }
        ScheduleStatus(model)
    }
}
