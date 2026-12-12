package com.unimate.app.feature.reports

import com.unimate.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.unimate.app.domain.analytics.*
import com.unimate.app.feature.calendar.CalendarChoice
import com.unimate.app.ui.components.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun basisPoints(value: String): Int? =
    if (!Regex("""\d{1,3}(?:\.\d{1,2})?""").matches(value)) null
    else value.toBigDecimal().movePointRight(2).toInt().takeIf { it in 1..10_000 }

internal fun targetInput(target: Int) = java.math.BigDecimal.valueOf(target.toLong(),2).stripTrailingZeros().toPlainString()

@Composable
fun SmartCalculator(state: AnalyticsState, initialTerm: Long?, initialSubject: SubjectKey?) {
    var term by rememberSaveable(initialTerm) { mutableStateOf(initialTerm) }
    var module by rememberSaveable(initialSubject?.module) { mutableStateOf(initialSubject?.module) }
    val semester = term ?: state.activeSemester
    val modules = remember(state.rows,semester) { state.rows.filter { it.subject.semester==semester && it.subject.module>0 }.distinctBy { it.subject } }
    val subject = modules.find { it.subject.module==module }?.subject
    val selected = remember(state.rows,semester,subject) {
        state.rows.filter { (semester == null || it.subject.semester == semester) && (subject == null || it.subject == subject) }
    }
    val summary = remember(selected,state.now) { summarize(selected,state.now) }
    val savedTarget = state.settings.target(semester,subject)
    var target by rememberSaveable(semester,module,savedTarget) { mutableStateOf(targetInput(savedTarget)) }
    var remaining by rememberSaveable(semester,module,summary.remaining) { mutableStateOf(summary.remaining.toString()) }
    val scheduled = remaining.toIntOrNull()?.takeIf { it in 0..100_000 }
    var attend by rememberSaveable(semester,module,scheduled) { mutableStateOf(scheduled?.toString().orEmpty()) }
    var miss by rememberSaveable(semester,module,scheduled) { mutableStateOf("0") }
    val planAttended = attend.toIntOrNull()
    val planMissed = miss.toIntOrNull()
    val desired = basisPoints(target)
    val calculation = if (desired != null && scheduled != null)
        forecast(summary.counts.attended,summary.counts.absent,scheduled,desired) else null
    ScreenContent {
        if (state.failed) ErrorState(stringResource(R.string.ui_could_not_read_actual_attendance_and_timetable_data))
        if (state.loading) LoadingState()
        Panel {
            SectionHeader(stringResource(R.string.qa_attendance_calculator))
            CalendarChoice(stringResource(R.string.release_ui_semester), listOf(null)+state.semesters.map { it.id }, term, {term=it; module=null}) { id ->
                state.semesters.find { it.id==id }?.name ?: stringResource(R.string.settings_active_semester)
            }
            CalendarChoice(stringResource(R.string.release_ui_subject),listOf(null)+modules.map { it.subject.module },module,{module=it}) {
                modules.find { item -> item.subject.module==it }?.subjectLabel ?: stringResource(R.string.ui_all_subjects)
            }
            DetailRow(stringResource(R.string.qa_confirmed_attendance),percent(summary.counts.percentage))
            DetailRow(stringResource(R.string.ui_attended_absent),"${summary.counts.attended} / ${summary.counts.absent}")
            DetailRow(stringResource(R.string.ui_past_unresolved),summary.counts.pending.toString())
            DetailRow(stringResource(R.string.ui_remaining_timetable_sessions),summary.remaining.toString())
        }
        Panel {
            SectionHeader(stringResource(R.string.qa_what_if_assumptions))
            TargetField(target,{target=it})
            NumberField(stringResource(R.string.ui_assumed_remaining_sessions),remaining) {
                remaining=it
            }
            NumberField(stringResource(R.string.ui_planned_future_attended),attend) { input ->
                attend=input
                input.toIntOrNull()?.let { count -> scheduled?.takeIf { count<=it }?.let { miss=(it-count).toString() } }
            }
            NumberField(stringResource(R.string.ui_planned_future_missed),miss) { input ->
                miss=input
                input.toIntOrNull()?.let { count -> scheduled?.takeIf { count<=it }?.let { attend=(it-count).toString() } }
            }
            SecondaryButton(stringResource(R.string.qa_use_timetable_and_saved_goal), {
                target=targetInput(savedTarget); remaining=summary.remaining.toString(); attend=summary.remaining.toString(); miss="0"
            })
            SupportingText(stringResource(R.string.calculator_forecast_assumptions))
            if (calculation==null) ErrorState(stringResource(R.string.calculator_invalid_forecast))
        }
        if (calculation != null) Panel {
            SectionHeader(stringResource(R.string.qa_forecast))
            DetailRow(stringResource(R.string.ui_target_achievable), when {calculation.best==null -> "Unavailable"; calculation.achievable -> "Yes"; else -> "No"})
            DetailRow(stringResource(R.string.ui_minimum_future_sessions_to_attend), if (calculation.best==null) "Unavailable" else calculation.required.toString())
            calculation.canMiss?.let { DetailRow(stringResource(R.string.ui_maximum_sessions_you_can_miss), it.toString()) }
            DetailRow(stringResource(R.string.ui_consecutive_additional_attendances_needed), calculation.consecutive?.toString() ?: stringResource(R.string.ui_impossible_with_existing_absences))
            DetailRow(stringResource(R.string.ui_best_worst_final_attendance), "${percent(calculation.best)} / ${percent(calculation.worst)}")
            val scenario = if(planAttended!=null && planMissed!=null) calculation.projection(planAttended,planMissed) else null
            DetailRow(stringResource(R.string.ui_selected_scenario),percent(scenario))
            if (scenario==null && calculation.best!=null) SupportingText(stringResource(R.string.calculator_invalid_scenario))
            if (summary.counts.pending>0 && planAttended!=null && planMissed!=null) {
                val pending=summary.counts.pending
                DetailRow(stringResource(R.string.ui_if_unresolved_past_sessions_were_attended),percent(calculation.projection(planAttended,planMissed,pending,true)))
                DetailRow(stringResource(R.string.ui_if_unresolved_past_sessions_were_missed),percent(calculation.projection(planAttended,planMissed,pending,false)))
                SupportingText(stringResource(R.string.calculator_past_scenario_assumptions))
            }
        }
    }
}

@Composable
internal fun NumberField(label: String, value: String, update: (String) -> Unit) {
    OutlinedTextField(value,{update(it.filter(Char::isDigit).take(6))},Modifier.fillMaxWidth(),
        label={Text(label)}, singleLine=true, keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(
            keyboardType=androidx.compose.ui.text.input.KeyboardType.Number))
}

@Composable
internal fun TargetField(value: String, update: (String) -> Unit) {
    SelectionPills(listOf(7500,8000,8500,9000),basisPoints(value) ?: -1,{update(targetInput(it))}) {targetLabel(it)}
    OutlinedTextField(value, {update(it.filter { c -> c.isDigit() || c=='.' }.take(6))}, Modifier.fillMaxWidth(),
        label={Text(stringResource(R.string.qa_target_percentage))},singleLine=true,
        keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=androidx.compose.ui.text.input.KeyboardType.Decimal))
}

private enum class TargetScope(val label: Int) {
    Global(R.string.attendance_target_global), Semester(R.string.release_ui_semester), Module(R.string.signature_export_module)
}

@Composable
fun AttendanceTargets(model: AnalyticsViewModel, state: AnalyticsState, initialTerm: Long?, initialSubject: SubjectKey?) {
    var scope by rememberSaveable { mutableStateOf(if(initialSubject!=null) TargetScope.Module else if(initialTerm!=null) TargetScope.Semester else TargetScope.Global) }
    var term by rememberSaveable(initialTerm) { mutableStateOf(initialTerm) }
    var module by rememberSaveable(initialSubject?.module) { mutableStateOf(initialSubject?.module) }
    val semester = term ?: state.activeSemester
    val modules = remember(state.rows,semester) { state.rows.filter { it.subject.semester==semester && it.subject.module>0 }.distinctBy { it.subject } }
    val selected = modules.find { it.subject.module==module }?.subject
    val configured = when(scope) {
        TargetScope.Global -> state.settings.globalTarget
        TargetScope.Semester -> state.settings.semesterTargets[semester]
        TargetScope.Module -> state.settings.subjectTargets[selected?.preferenceKey]
    }
    val inherited = when(scope) {
        TargetScope.Global,TargetScope.Semester -> state.settings.globalTarget
        TargetScope.Module -> state.settings.target(semester)
    }
    var value by rememberSaveable(scope,semester,module,configured,inherited) {mutableStateOf(targetInput(configured ?: inherited))}
    var threshold by rememberSaveable(state.settings.warningMargin) {
        mutableStateOf(targetInput(state.settings.warningMargin))
    }
    var error by remember {mutableStateOf(false)}
    val runs = rememberCoroutineScope()
    fun save(update: (AnalyticsSettings) -> AnalyticsSettings) {
        runs.launch {
            try { model.preferences.edit(update); error=false }
            catch (e: Exception) { if(e is CancellationException) throw e; error=true }
        }
    }
    val valid = basisPoints(value)
    val canSet = when(scope) {TargetScope.Global -> true; TargetScope.Semester -> semester!=null; TargetScope.Module -> selected!=null}
    fun update(target: Int?) {
        when (scope) {
            TargetScope.Global -> if(target!=null) save {it.copy(globalTarget=target)}
            TargetScope.Semester -> semester?.let { id -> save { s ->
                s.copy(semesterTargets=if(target==null) s.semesterTargets-id else s.semesterTargets+(id to target))
            } }
            TargetScope.Module -> selected?.preferenceKey?.let { key -> save { s ->
                s.copy(subjectTargets=if(target==null) s.subjectTargets-key else s.subjectTargets+(key to target))
            } }
        }
    }
    ScreenContent {
        Panel {
            SectionHeader(stringResource(R.string.qa_attendance_targets))
            SupportingText(stringResource(R.string.attendance_target_precedence))
            SelectionPills(TargetScope.entries,scope,{scope=it}) {stringResource(it.label)}
            if(scope!=TargetScope.Global) CalendarChoice(stringResource(R.string.release_ui_semester),listOf(null)+state.semesters.map { it.id },term,{term=it; module=null}) {
                state.semesters.find { row -> row.id==it }?.name ?: stringResource(R.string.settings_active_semester)
            }
            if(scope==TargetScope.Module) CalendarChoice(stringResource(R.string.signature_export_module),listOf(null)+modules.map { it.subject.module },module,{module=it}) {
                modules.find { row -> row.subject.module==it }?.subjectLabel ?: stringResource(R.string.ui_choose_a_module)
            }
            DetailRow(stringResource(R.string.ui_current_goal), targetLabel(configured ?: inherited))
            TargetField(value,{value=it})
            PrimaryButton(stringResource(R.string.qa_save_attendance_target),{update(valid)},enabled=canSet && valid!=null)
            if(configured!=null && scope!=TargetScope.Global)
                SecondaryButton(stringResource(R.string.qa_use_inherited_target),{update(null)})
        }
        Panel {
            SectionHeader(stringResource(R.string.qa_low_attendance_warnings))
            androidx.compose.foundation.layout.Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                Text(stringResource(R.string.ui_notify_when_subject_risk_changes),Modifier.weight(1f))
                Switch(state.settings.warnings,{ on -> save {it.copy(warnings=on)} })
            }
            OutlinedTextField(threshold,{threshold=it.filter { ch -> ch.isDigit() || ch=='.' }.take(5)},Modifier.fillMaxWidth(),
                label={Text(stringResource(R.string.ui_near_target_margin_in_percentage_points))},singleLine=true)
            val margin = if (threshold == "0") 0 else basisPoints(threshold)?.takeIf { it<=2500 }
            SecondaryButton(stringResource(R.string.qa_save_warning_margin),{margin?.let { m -> save {it.copy(warningMargin=m)} }},enabled=margin!=null)
            SupportingText(stringResource(R.string.attendance_warning_guidance))
            if(error) ErrorState(stringResource(R.string.ui_could_not_save_attendance_preferences))
        }
    }
}
