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
        if (state.failed) ErrorState("Could not read actual attendance and timetable data.")
        if (state.loading) LoadingState()
        Panel {
            SectionHeader(stringResource(R.string.qa_attendance_calculator))
            CalendarChoice("Semester", listOf(null)+state.semesters.map { it.id }, term, {term=it; module=null}) { id ->
                state.semesters.find { it.id==id }?.name ?: "Active semester"
            }
            CalendarChoice("Subject",listOf(null)+modules.map { it.subject.module },module,{module=it}) {
                modules.find { item -> item.subject.module==it }?.subjectLabel ?: "All subjects"
            }
            DetailRow("Confirmed attendance",percent(summary.counts.percentage))
            DetailRow("Attended / absent","${summary.counts.attended} / ${summary.counts.absent}")
            DetailRow("Past unresolved",summary.counts.pending.toString())
            DetailRow("Remaining timetable sessions",summary.remaining.toString())
        }
        Panel {
            SectionHeader(stringResource(R.string.qa_what_if_assumptions))
            TargetField(target,{target=it})
            NumberField("Assumed remaining sessions",remaining) {
                remaining=it
            }
            NumberField("Planned future attended",attend) { input ->
                attend=input
                input.toIntOrNull()?.let { count -> scheduled?.takeIf { count<=it }?.let { miss=(it-count).toString() } }
            }
            NumberField("Planned future missed",miss) { input ->
                miss=input
                input.toIntOrNull()?.let { count -> scheduled?.takeIf { count<=it }?.let { attend=(it-count).toString() } }
            }
            SecondaryButton(stringResource(R.string.qa_use_timetable_and_saved_goal), {
                target=targetInput(savedTarget); remaining=summary.remaining.toString(); attend=summary.remaining.toString(); miss="0"
            })
            SupportingText("Forecasts assume the selected future sessions take place. Timetables can change.")
            if (calculation==null) ErrorState("Enter a target from 0.01% to 100% and up to 100,000 remaining sessions.")
        }
        if (calculation != null) Panel {
            SectionHeader(stringResource(R.string.qa_forecast))
            DetailRow("Target achievable", when {calculation.best==null -> "Unavailable"; calculation.achievable -> "Yes"; else -> "No"})
            DetailRow("Minimum future sessions to attend", if (calculation.best==null) "Unavailable" else calculation.required.toString())
            calculation.canMiss?.let { DetailRow("Maximum sessions you can miss", it.toString()) }
            DetailRow("Consecutive additional attendances needed", calculation.consecutive?.toString() ?: "Impossible with existing absences")
            DetailRow("Best / worst final attendance", "${percent(calculation.best)} / ${percent(calculation.worst)}")
            val scenario = if(planAttended!=null && planMissed!=null) calculation.projection(planAttended,planMissed) else null
            DetailRow("Selected scenario",percent(scenario))
            if (scenario==null && calculation.best!=null) SupportingText("Planned attended and missed counts must add up to the assumed remaining sessions.")
            if (summary.counts.pending>0 && planAttended!=null && planMissed!=null) {
                val pending=summary.counts.pending
                DetailRow("If unresolved past sessions were attended",percent(calculation.projection(planAttended,planMissed,pending,true)))
                DetailRow("If unresolved past sessions were missed",percent(calculation.projection(planAttended,planMissed,pending,false)))
                SupportingText("The two bounds assume all unresolved past sessions took place.")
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

private enum class TargetScope { Global, Semester, Module }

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
            SupportingText("Module targets take precedence over semester targets, then the global default. These are personal goals.")
            SelectionPills(TargetScope.entries,scope,{scope=it}) {it.name}
            if(scope!=TargetScope.Global) CalendarChoice("Semester",listOf(null)+state.semesters.map { it.id },term,{term=it; module=null}) {
                state.semesters.find { row -> row.id==it }?.name ?: "Active semester"
            }
            if(scope==TargetScope.Module) CalendarChoice("Module",listOf(null)+modules.map { it.subject.module },module,{module=it}) {
                modules.find { row -> row.subject.module==it }?.subjectLabel ?: "Choose a module"
            }
            DetailRow("Current goal", targetLabel(configured ?: inherited))
            TargetField(value,{value=it})
            PrimaryButton(stringResource(R.string.qa_save_attendance_target),{update(valid)},enabled=canSet && valid!=null)
            if(configured!=null && scope!=TargetScope.Global)
                SecondaryButton(stringResource(R.string.qa_use_inherited_target),{update(null)})
        }
        Panel {
            SectionHeader(stringResource(R.string.qa_low_attendance_warnings))
            androidx.compose.foundation.layout.Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                Text("Notify when subject risk changes",Modifier.weight(1f))
                Switch(state.settings.warnings,{ on -> save {it.copy(warnings=on)} })
            }
            OutlinedTextField(threshold,{threshold=it.filter { ch -> ch.isDigit() || ch=='.' }.take(5)},Modifier.fillMaxWidth(),
                label={Text("Near-target margin in percentage points")},singleLine=true)
            val margin = if (threshold == "0") 0 else basisPoints(threshold)?.takeIf { it<=2500 }
            SecondaryButton(stringResource(R.string.qa_save_warning_margin),{margin?.let { m -> save {it.copy(warningMargin=m)} }},enabled=margin!=null)
            SupportingText("Warnings respect Android permissions, notification settings, quiet hours, and a 24-hour cooldown per module.")
            if(error) ErrorState("Could not save attendance preferences.")
        }
    }
}
