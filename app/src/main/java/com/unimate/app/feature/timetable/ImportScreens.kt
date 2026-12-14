package com.unimate.app.feature.timetable

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.unimate.app.R
import com.unimate.app.domain.timetable.*
import com.unimate.app.ui.components.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.format.FormatStyle
import java.time.temporal.TemporalAdjusters

@Composable
internal fun Field(label: String,value: String,change: (String)->Unit) {
    OutlinedTextField(value,change,Modifier.fillMaxWidth(),singleLine=true,label={ Text(label) })
}

@Composable
internal fun ScheduleStatus(model: ScheduleViewModel) {
    if(model.error.isNotEmpty()) ErrorState(scheduleProblem(model.error))
    if(model.progress.isNotEmpty()) {
        SupportingText(model.progress)
        LinearProgressIndicator(Modifier.fillMaxWidth())
        SecondaryButton(stringResource(R.string.release_ui_cancel),{model.cancel()})
    }
}

@Composable
private fun scheduleProblem(message: String): String {
    val label = when (message) {
        "Enter a module code." -> R.string.timetable_error_module_code
        "Choose a weekday." -> R.string.timetable_error_weekday
        "Enter a start and later end time in HH:mm." -> R.string.timetable_error_times
        "Select an occurrence date on the chosen weekday." -> R.string.timetable_error_occurrence
        "Enter a semester name." -> R.string.timetable_error_semester_name
        "Choose semester dates within a two-year period." -> R.string.timetable_error_semester_dates
        "Enter a valid academic time zone." -> R.string.timetable_error_timezone
        "Choose an effective date from today through semester end." -> R.string.timetable_error_effective
        "Choose one-time lecture dates within the semester." -> R.string.timetable_error_single_date
        "Remove or exclude duplicate sessions before activating." -> R.string.timetable_error_duplicate
        "The operation could not finish." -> R.string.timetable_operation_failed
        else -> return message
    }
    return stringResource(label)
}

@Composable
fun ImportTimetableScreen(model: ScheduleViewModel,onReview: ()->Unit) {
    val context = LocalContext.current
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.import(context.resources, context.contentResolver, uri)
    }
    val draft=model.draft
    val semesters by model.semesters.collectAsStateWithLifecycle()
    DisposableEffect(model) { onDispose { model.cancel() } }
    ScreenContent(compact = true) {
        SupportingText(stringResource(R.string.import_step_details))
        SectionHeader(stringResource(R.string.import_heading))
        Panel(compact = true) {
            SectionHeader(if(draft.semesterId==null) stringResource(R.string.ui_create_a_semester)
                else stringResource(R.string.timetable_updating, draft.name))
            if(draft.semesterId!=null) SecondaryButton(stringResource(R.string.qa_create_a_new_semester),{model.fresh()})
            semesters.filter { !it.archived && it.id!=draft.semesterId }.forEach {
                SecondaryButton(stringResource(R.string.timetable_update, it.name),{model.edit(context.resources,it.id,null) {}})
            }
        }
        Panel(compact = true) {
            SupportingText(stringResource(R.string.timetable_import_file_guidance))
            SecondaryButton(stringResource(R.string.import_choose_file),{
                picker.launch(arrayOf("application/pdf","image/jpeg","image/png"))
            },icon=R.drawable.ic_upload,enabled=model.progress.isEmpty())
            if(draft.source.isNotBlank()) SupportingText(stringResource(R.string.timetable_source_sessions, draft.source, draft.rules.size))
            if(model.error.isNotEmpty()) SupportingText(stringResource(R.string.qa_you_can_still_create_or_correct))
        }
        ScheduleStatus(model)
        Panel(compact = true) {
            Field(stringResource(R.string.semester_name),draft.name) { model.draft=draft.copy(name=it) }
            DateField(stringResource(R.string.ui_semester_starts),date(draft.start),{model.draft=draft.copy(start=it.toString())})
            DateField(stringResource(R.string.ui_semester_ends),date(draft.end),{model.draft=draft.copy(end=it.toString())})
            Field(stringResource(R.string.ui_academic_year),draft.year) { model.draft=draft.copy(year=it) }
            Field(stringResource(R.string.ui_faculty),draft.faculty) { model.draft=draft.copy(faculty=it) }
            Field(stringResource(R.string.ui_institution),draft.institution) { model.draft=draft.copy(institution=it) }
            Field(stringResource(R.string.ui_batch),draft.batch) { model.draft=draft.copy(batch=it) }
            Field(stringResource(R.string.ui_academic_time_zone),draft.zone) { model.draft=draft.copy(zone=it) }
            Field(stringResource(R.string.ui_timetable_version),draft.versionLabel) { model.draft=draft.copy(versionLabel=it) }
        }
        PrimaryButton(if(draft.rules.isEmpty()) stringResource(R.string.ui_continue_to_manual_entry) else stringResource(R.string.ui_review_extracted_sessions),onReview,
            enabled=model.progress.isEmpty())
    }
}

@Composable
fun ImportPreviewScreen(model: ScheduleViewModel,onMetadata: ()->Unit,done: ()->Unit) {
    val resources = LocalContext.current.resources
    val draft=model.draft
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var byDay by rememberSaveable { mutableStateOf(true) }
    val locale = LocalConfiguration.current.locales[0]
    val row=draft.rules.firstOrNull { it.ruleId==editing }
    val changeRules: (List<SessionRule>)->Unit={model.draft=draft.copy(rules=it)}
    if(row!=null) {
        RuleEditor(row, date(draft.start), date(draft.end),{ edited -> changeRules(draft.rules.map { if(it.ruleId==edited.ruleId) edited else it }); editing=null },
            {changeRules(draft.rules-row);editing=null},{editing=null})
        return
    }
    val today=LocalDate.now(runCatching { ZoneId.of(draft.zone) }.getOrDefault(ZoneId.systemDefault()))
    val problem=draft.problem(today)
    val start = date(draft.start)
    val end = date(draft.end)
    val invalid = remember(draft) {
        val duplicates = draft.duplicateRules().mapTo(hashSetOf()) { it.ruleId }
        draft.rules.filter { it.included }.mapNotNull { rule ->
            val issue = rule.problem() ?: when {
                rule.ruleId in duplicates -> "Remove or exclude duplicate sessions before activating."
                rule.cycle == Cycle.Once && start != null && end != null &&
                    date(rule.anchor)?.let { it !in start..end } == true -> "Choose one-time lecture dates within the semester."
                else -> null
            }
            issue?.let { rule to it }
        }
    }
    val overlaps=remember(draft) { conflicts(draft) }
    val changes=remember(draft.rules,model.original) { compareRules(model.original,draft.rules) }
    if(confirm) ConfirmationDialog(stringResource(R.string.ui_activate_this_timetable),
        stringResource(R.string.timetable_activate_details, draft.rules.count { it.included }, overlaps.size),
        stringResource(R.string.ui_confirm_and_activate),{confirm=false},{confirm=false;model.save(resources, done)})
    ScreenContent(compact = true) {
        SupportingText(stringResource(R.string.import_step_review))
        SectionHeader(draft.name.ifBlank { stringResource(R.string.ui_timetable_review) })
        SupportingText("${draft.start} – ${draft.end} · ${draft.zone}")
        Panel(compact = true) {
            SectionHeader(stringResource(R.string.import_validation_title))
            if (problem == null) SupportingText(stringResource(R.string.import_ready))
            else if (invalid.none { (rule, issue) -> problem == "${rule.code}: $issue" || problem == issue })
                ErrorState(scheduleProblem(problem))
            invalid.forEach { (rule, issue) ->
                val name = listOf(rule.code, rule.groupName, rule.start).filter(String::isNotBlank)
                    .joinToString(" · ").ifBlank { stringResource(R.string.ui_unnamed_module) }
                SettingsRow(stringResource(R.string.import_fix_session, name), scheduleProblem(issue), R.drawable.ic_lecture) {
                    editing = rule.ruleId
                }
            }
            overlaps.forEach { InfoStrip(it) }
        }
        SecondaryButton(stringResource(R.string.qa_edit_semester_details),onMetadata)
        draft.warnings.forEach { InfoStrip(it) }
        if(draft.baseVersion!=null) {
            DateField(stringResource(R.string.ui_changes_effective_from),date(draft.effective),{model.draft=draft.copy(effective=it.toString())})
            Panel(compact = true) {
                SectionHeader(stringResource(R.string.qa_version_comparison))
                listOf(stringResource(R.string.ui_added) to changes.added,stringResource(R.string.ui_removed) to changes.removed,stringResource(R.string.ui_modified) to changes.modified).forEach { (label,rows) ->
                    DetailRow(label,rows.size.toString())
                    rows.forEach {
                        val day = DayOfWeek.entries.getOrNull(it.weekday - 1)?.getDisplayName(TextStyle.FULL, locale)
                            ?: stringResource(R.string.timetable_error_weekday)
                        SupportingText("${it.code} · $day ${it.start} · ${it.groupName}")
                    }
                }
            }
        }
        if(draft.rules.isNotEmpty()) Panel(compact = true) {
            SectionHeader(stringResource(R.string.qa_subjects_and_groups))
            SupportingText(stringResource(R.string.timetable_group_selection_guidance))
            draft.rules.groupBy { it.code }.forEach { (code,rows) ->
                GroupToggle(code.ifBlank { stringResource(R.string.ui_unnamed_module) }, rows) { checked ->
                    changeRules(draft.rules.map { if(it.code==code) it.copy(included=checked) else it })
                }
                rows.map { it.groupName }.distinct().filter(String::isNotBlank).forEach { group ->
                    GroupToggle("$code · $group", rows.filter { it.groupName == group }, Modifier.padding(start = 12.dp)) { checked ->
                        changeRules(draft.rules.map { if(it.code==code && it.groupName==group) it.copy(included=checked) else it })
                    }
                }
            }
        }
        SelectionPills(listOf(true, false), byDay, { byDay = it }) {
            stringResource(if (it) R.string.timetable_group_day else R.string.timetable_group_subject)
        }
        val sorted=draft.rules.sortedWith(compareBy({it.weekday},{it.start},{it.code}))
        val unspecifiedDay = stringResource(R.string.timetable_error_weekday)
        sorted.groupBy {
            if (byDay) DayOfWeek.entries.getOrNull(it.weekday - 1)?.getDisplayName(TextStyle.FULL, locale) ?: unspecifiedDay else it.code
        }.forEach { (label,rows) ->
            SectionHeader(label)
            rows.forEach { r -> Panel(compact = true) {
                Toggle("${r.code} · ${r.title}",r.included) { checked ->
                    changeRules(draft.rules.map { if(it==r) it.copy(included=checked) else it })
                }
                val day = DayOfWeek.entries.getOrNull(r.weekday - 1)?.getDisplayName(TextStyle.FULL, locale) ?: unspecifiedDay
                SupportingText("$day ${r.start}–${r.end} · ${stringResource(r.kind.label)} · ${stringResource(r.mode.label)} · ${stringResource(r.cycle.label)} ${r.groupName}")
                if (r.included && r.cycle == Cycle.Fortnightly) AlternatingPreview(r, start, end)
                SecondaryButton(stringResource(R.string.qa_edit_session),{editing=r.ruleId})
            } }
        }
        SecondaryButton(stringResource(R.string.release_ui_add_session),{
            val new=SessionRule()
            changeRules(draft.rules+new)
            editing=new.ruleId
        },enabled=draft.rules.size<300)
        ScheduleStatus(model)
        PrimaryButton(stringResource(R.string.qa_review_and_activate),{confirm=true},enabled=problem==null && model.progress.isEmpty())
    }
}

@Composable
private fun Toggle(label: String,checked: Boolean,change: (Boolean)->Unit) {
    LabeledCheckbox(label, checked, change)
}

@Composable
private fun GroupToggle(label: String, rows: List<SessionRule>, modifier: Modifier = Modifier, change: (Boolean) -> Unit) {
    val state = when {
        rows.all { it.included } -> ToggleableState.On
        rows.none { it.included } -> ToggleableState.Off
        else -> ToggleableState.Indeterminate
    }
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp)
            .triStateToggleable(state = state, role = Role.Checkbox, onClick = { change(state != ToggleableState.On) })
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TriStateCheckbox(state, onClick = null)
        Text(label)
    }
}

@Composable
private fun RuleEditor(initial: SessionRule, start: LocalDate?, end: LocalDate?,
    save: (SessionRule)->Unit,remove: ()->Unit,close: ()->Unit,
) {
    var r by remember(initial.ruleId) { mutableStateOf(initial) }
    var removing by rememberSaveable { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(onBack=close)
    if(removing) ConfirmationDialog(stringResource(R.string.ui_remove_draft_session),initial.code,stringResource(R.string.ui_remove),{removing=false},remove)
    ScreenContent(compact = true) {
        SectionHeader(stringResource(R.string.qa_edit_session))
        Panel(compact = true) {
            Field(stringResource(R.string.ui_module_code),r.code){r=r.copy(code=it.trim().uppercase())}
            Field(stringResource(R.string.ui_module_title),r.title){r=r.copy(title=it)}
            Field(stringResource(R.string.ui_credits),r.credits){r=r.copy(credits=it)}
            Field(stringResource(R.string.ui_lecturers),r.lecturer){r=r.copy(lecturer=it)}
            val locale = LocalConfiguration.current.locales[0]
            val weekday = DayOfWeek.entries.getOrNull(r.weekday - 1)
            SelectionPills(DayOfWeek.entries, weekday, { if (it != null) r = r.copy(weekday = it.value) }) {
                it?.getDisplayName(TextStyle.SHORT, locale).orEmpty()
            }
            Field(stringResource(R.string.ui_start_hh_mm),r.start){r=r.copy(start=it)}
            Field(stringResource(R.string.ui_end_hh_mm),r.end){r=r.copy(end=it)}
            Field(stringResource(R.string.ui_room),r.room){r=r.copy(room=it)}
            SelectionPills(Kind.entries,r.kind,{r=r.copy(kind=it)}) {stringResource(it.label)}
            SelectionPills(Delivery.entries,r.mode,{r=r.copy(mode=it)}) {stringResource(it.label)}
            Field(stringResource(R.string.ui_group_blank_for_all),r.groupName){r=r.copy(groupName=it)}
            SelectionPills(Cycle.entries,r.cycle,{r=r.copy(cycle=it)}) {stringResource(it.label)}
            if(r.cycle!=Cycle.Weekly) {
                DateField(stringResource(R.string.ui_confirmed_occurrence_date),date(r.anchor),{r=r.copy(anchor=it.toString())})
                if (r.cycle == Cycle.Fortnightly) {
                    if (start != null && end != null && start <= end && weekday != null) {
                        val first = start.with(TemporalAdjusters.nextOrSame(weekday))
                        val options = listOf(first, first.plusWeeks(1)).filter { it <= end }
                        SelectionPills(options, date(r.anchor), { r = r.copy(anchor = it.toString()) }) {
                            friendlyDate(requireNotNull(it), FormatStyle.MEDIUM)
                        }
                    }
                    AlternatingPreview(r, start, end)
                }
            }
            Field(stringResource(R.string.release_ui_notes),r.notes){r=r.copy(notes=it)}
        }
        r.problem()?.let { ErrorState(scheduleProblem(it)) }
        PrimaryButton(stringResource(R.string.qa_save_draft_session),{save(r)})
        SecondaryButton(stringResource(R.string.qa_remove_session),{removing=true})
        SecondaryButton(stringResource(R.string.qa_back_to_review),close)
    }
}

@Composable
private fun AlternatingPreview(rule: SessionRule, start: LocalDate?, end: LocalDate?) {
    val anchor = date(rule.anchor)
    if (anchor == null || anchor.dayOfWeek.value != rule.weekday) {
        SupportingText(stringResource(R.string.import_cycle_needs_date))
    } else if (start != null && end != null && start <= end && rule.problem() == null) {
        val dates = rule.copy(included = true).dates(start, end).take(3).toList().map { friendlyDate(it, FormatStyle.MEDIUM) }
        SupportingText(if (dates.isEmpty()) stringResource(R.string.import_cycle_no_dates)
            else stringResource(R.string.import_cycle_preview, dates.joinToString(" · ")))
    }
}
