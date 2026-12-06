package com.unimate.app.feature.timetable

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.unimate.app.R
import com.unimate.app.domain.timetable.*
import com.unimate.app.ui.components.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

@Composable
internal fun Field(label: String,value: String,change: (String)->Unit) {
    OutlinedTextField(value,change,Modifier.fillMaxWidth(),singleLine=true,label={ Text(label) })
}

@Composable
internal fun ScheduleStatus(model: ScheduleViewModel) {
    if(model.error.isNotEmpty()) ErrorState(model.error)
    if(model.progress.isNotEmpty()) {
        SupportingText(model.progress)
        LinearProgressIndicator(Modifier.fillMaxWidth())
        SecondaryButton(stringResource(R.string.release_ui_cancel),{model.cancel()})
    }
}

@Composable
fun ImportTimetableScreen(model: ScheduleViewModel,onReview: ()->Unit) {
    val resolver=LocalContext.current.contentResolver
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if(uri!=null) model.import(resolver,uri) }
    val draft=model.draft
    val semesters by model.semesters.collectAsStateWithLifecycle()
    DisposableEffect(model) { onDispose { model.cancel() } }
    ScreenContent {
        SectionHeader(stringResource(R.string.import_heading))
        Panel {
            SupportingText(if(draft.semesterId==null) "Create a semester" else "Updating ${draft.name}")
            if(draft.semesterId!=null) SecondaryButton(stringResource(R.string.qa_create_a_new_semester),{model.fresh()})
            semesters.filter { !it.archived && it.id!=draft.semesterId }.forEach {
                SecondaryButton("Update ${it.name}",{model.edit(it.id,null) {}})
            }
        }
        Panel {
            SupportingText("Choose a timetable PDF with selectable text. JPG, PNG and scanned documents use manual entry.")
            SecondaryButton(stringResource(R.string.import_choose_file),{
                picker.launch(arrayOf("application/pdf","image/jpeg","image/png"))
            },icon=R.drawable.ic_upload,enabled=model.progress.isEmpty())
            if(draft.source.isNotBlank()) SupportingText("${draft.source} · ${draft.rules.size} sessions")
            if(model.error.isNotEmpty()) SupportingText(stringResource(R.string.qa_you_can_still_create_or_correct))
        }
        ScheduleStatus(model)
        Panel {
            Field("Semester name",draft.name) { model.draft=draft.copy(name=it) }
            DateField("Semester starts",date(draft.start),{model.draft=draft.copy(start=it.toString())})
            DateField("Semester ends",date(draft.end),{model.draft=draft.copy(end=it.toString())})
            Field("Academic year",draft.year) { model.draft=draft.copy(year=it) }
            Field("Faculty",draft.faculty) { model.draft=draft.copy(faculty=it) }
            Field("Institution",draft.institution) { model.draft=draft.copy(institution=it) }
            Field("Batch",draft.batch) { model.draft=draft.copy(batch=it) }
            Field("Academic time zone",draft.zone) { model.draft=draft.copy(zone=it) }
            Field("Timetable version",draft.versionLabel) { model.draft=draft.copy(versionLabel=it) }
        }
        PrimaryButton(if(draft.rules.isEmpty()) "Continue to manual entry" else "Review extracted sessions",onReview,
            enabled=model.progress.isEmpty())
    }
}

@Composable
fun ImportPreviewScreen(model: ScheduleViewModel,onMetadata: ()->Unit,done: ()->Unit) {
    val draft=model.draft
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var grouping by rememberSaveable { mutableStateOf("Day") }
    val row=draft.rules.firstOrNull { it.ruleId==editing }
    val changeRules: (List<SessionRule>)->Unit={model.draft=draft.copy(rules=it)}
    if(row!=null) {
        RuleEditor(row,{ edited -> changeRules(draft.rules.map { if(it.ruleId==edited.ruleId) edited else it }); editing=null },
            {changeRules(draft.rules-row);editing=null},{editing=null})
        return
    }
    val today=LocalDate.now(runCatching { ZoneId.of(draft.zone) }.getOrDefault(ZoneId.systemDefault()))
    val problem=draft.problem(today)
    val overlaps=remember(draft) { conflicts(draft) }
    val changes=remember(draft.rules,model.original) { compareRules(model.original,draft.rules) }
    if(confirm) ConfirmationDialog("Activate this timetable?",
        "Confirm the semester dates, selected subjects, groups, session times and recurrence. ${draft.rules.count { it.included }} rules selected. ${overlaps.size} overlap warnings.",
        "Confirm and activate",{confirm=false},{confirm=false;model.save(done)})
    ScreenContent {
        SectionHeader(draft.name.ifBlank { "Timetable review" })
        SupportingText("${draft.start} – ${draft.end} · ${draft.zone}")
        SecondaryButton(stringResource(R.string.qa_edit_semester_details),onMetadata)
        draft.warnings.forEach { InfoStrip(it) }
        if(draft.baseVersion!=null) {
            DateField("Changes effective from",date(draft.effective),{model.draft=draft.copy(effective=it.toString())})
            Panel {
                SectionHeader(stringResource(R.string.qa_version_comparison))
                listOf("Added" to changes.added,"Removed" to changes.removed,"Modified" to changes.modified).forEach { (label,rows) ->
                    DetailRow(label,rows.size.toString())
                    rows.forEach { SupportingText("${it.code} · ${DayOfWeek.of(it.weekday)} ${it.start} · ${it.groupName}") }
                }
            }
        }
        if(draft.rules.isNotEmpty()) Panel {
            SectionHeader(stringResource(R.string.qa_subjects_and_groups))
            SupportingText("Choose subjects, then the groups you attend. Each session can also be selected individually.")
            draft.rules.groupBy { it.code }.forEach { (code,rows) ->
                val selected=rows.any { it.included }
                Toggle(code.ifBlank { "Unnamed module" },selected) { checked ->
                    changeRules(draft.rules.map { if(it.code==code) it.copy(included=checked) else it })
                }
                rows.map { it.groupName }.distinct().filter(String::isNotBlank).forEach { group ->
                    Toggle("$code · $group",rows.any { it.groupName==group && it.included }) { checked ->
                        changeRules(draft.rules.map { if(it.code==code && it.groupName==group) it.copy(included=checked) else it })
                    }
                }
            }
        }
        SelectionPills(listOf("Day","Subject"),grouping,{grouping=it}) { it }
        val sorted=draft.rules.sortedWith(compareBy({it.weekday},{it.start},{it.code}))
        sorted.groupBy { if(grouping=="Day") DayOfWeek.of(it.weekday).name else it.code }.forEach { (label,rows) ->
            SectionHeader(label)
            rows.forEach { r -> Panel {
                Toggle("${r.code} · ${r.title}",r.included) { checked ->
                    changeRules(draft.rules.map { if(it==r) it.copy(included=checked) else it })
                }
                SupportingText("${DayOfWeek.of(r.weekday)} ${r.start}–${r.end} · ${r.kind} · ${r.mode} · ${r.cycle} ${r.groupName}")
                if(r.included) r.problem()?.let { ErrorState(it) }
                SecondaryButton(stringResource(R.string.qa_edit_session),{editing=r.ruleId})
            } }
        }
        SecondaryButton(stringResource(R.string.release_ui_add_session),{
            val new=SessionRule()
            changeRules(draft.rules+new)
            editing=new.ruleId
        },enabled=draft.rules.size<300)
        overlaps.forEach { InfoStrip(it) }
        if(problem!=null) ErrorState(problem)
        ScheduleStatus(model)
        PrimaryButton(stringResource(R.string.qa_review_and_activate),{confirm=true},enabled=problem==null && model.progress.isEmpty())
    }
}

@Composable
private fun Toggle(label: String,checked: Boolean,change: (Boolean)->Unit) {
    Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) { Checkbox(checked,change); Text(label) }
}

@Composable
private fun RuleEditor(initial: SessionRule,save: (SessionRule)->Unit,remove: ()->Unit,close: ()->Unit) {
    var r by remember(initial.ruleId) { mutableStateOf(initial) }
    var removing by rememberSaveable { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(onBack=close)
    if(removing) ConfirmationDialog("Remove draft session?",initial.code,"Remove",{removing=false},remove)
    ScreenContent {
        SectionHeader(stringResource(R.string.qa_edit_session))
        Panel {
            Field("Module code",r.code){r=r.copy(code=it.trim().uppercase())}
            Field("Module title",r.title){r=r.copy(title=it)}
            Field("Credits",r.credits){r=r.copy(credits=it)}
            Field("Lecturers",r.lecturer){r=r.copy(lecturer=it)}
            SelectionPills(DayOfWeek.entries.toList(),DayOfWeek.of(r.weekday),{r=r.copy(weekday=it.value)}) { it.name.take(3) }
            Field("Start (HH:mm)",r.start){r=r.copy(start=it)}
            Field("End (HH:mm)",r.end){r=r.copy(end=it)}
            Field("Room",r.room){r=r.copy(room=it)}
            SelectionPills(Kind.entries,r.kind,{r=r.copy(kind=it)}) {it.name}
            SelectionPills(Delivery.entries,r.mode,{r=r.copy(mode=it)}) {it.name}
            Field("Group (blank for all)",r.groupName){r=r.copy(groupName=it)}
            SelectionPills(Cycle.entries,r.cycle,{r=r.copy(cycle=it)}) {it.name}
            if(r.cycle!=Cycle.Weekly) DateField("Confirmed occurrence date",date(r.anchor),{r=r.copy(anchor=it.toString())})
            Field("Notes",r.notes){r=r.copy(notes=it)}
        }
        r.problem()?.let { ErrorState(it) }
        PrimaryButton(stringResource(R.string.qa_save_draft_session),{save(r)})
        SecondaryButton(stringResource(R.string.qa_remove_session),{removing=true})
        SecondaryButton(stringResource(R.string.qa_back_to_review),close)
    }
}
