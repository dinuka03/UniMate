package com.unimate.app.feature.productivity

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.unimate.app.R
import com.unimate.app.data.local.SemesterEntity
import com.unimate.app.data.repository.CalendarRepository
import com.unimate.app.domain.calendar.*
import com.unimate.app.feature.calendar.EventTimeField
import com.unimate.app.feature.calendar.localizedTime
import com.unimate.app.feature.calendar.style
import com.unimate.app.ui.components.DateField
import com.unimate.app.ui.components.CompactAction
import com.unimate.app.ui.components.SecondaryButton
import com.unimate.app.ui.components.UniIcon
import com.unimate.app.ui.components.IconTile
import com.unimate.app.ui.components.Panel
import com.unimate.app.ui.components.ScreenContent
import com.unimate.app.ui.components.friendlyDate
import java.time.*
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal val TaskStatus.label: Int get() = when (this) {
    TaskStatus.Pending -> R.string.ui_pending
    TaskStatus.InProgress -> R.string.planner_in_progress
    TaskStatus.Completed -> R.string.ui_completed
    TaskStatus.Cancelled -> R.string.cal_cancelled
    TaskStatus.Overdue -> R.string.planner_overdue
}

private val TaskPriority.label: Int get() = when (this) {
    TaskPriority.Low -> R.string.planner_priority_low
    TaskPriority.Normal -> R.string.planner_priority_normal
    TaskPriority.High -> R.string.planner_priority_high
    TaskPriority.Urgent -> R.string.planner_priority_urgent
}

enum class TaskView(@StringRes val label: Int) {
    All(R.string.planner_all_tasks), Open(R.string.planner_open_view), Today(R.string.cal_today),
    Week(R.string.planner_this_week), Upcoming(R.string.reminder_upcoming), Overdue(R.string.planner_overdue),
    Completed(R.string.ui_completed), Exams(R.string.planner_upcoming_exams), Assignments(R.string.planner_assignments)
}

fun taskMatches(event: CalendarEvent, view: TaskView, now: LocalDateTime): Boolean {
    val task = event.task ?: return false
    val today = now.toLocalDate()
    val day = event.due.toLocalDate()
    return when (view) {
        TaskView.All -> true
        TaskView.Open -> task.open
        TaskView.Today -> day == today
        TaskView.Week -> day in today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))..
            today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        TaskView.Upcoming -> task.open && event.due >= now
        TaskView.Overdue -> event.taskStatus(now) == TaskStatus.Overdue
        TaskView.Completed -> task.status == TaskStatus.Completed
        TaskView.Exams -> task.open && event.details.category == EventCategory.EXAMINATION &&
            event.details.startDate.atTime(event.details.startTime ?: LocalTime.MAX) >= now
        TaskView.Assignments -> event.details.category == EventCategory.ASSIGNMENT
    }
}

private fun taskNow(terms: List<SemesterEntity>, id: Long?, instant: Instant) =
    instant.atZone(terms.find { it.id == id }?.zone?.let(ZoneId::of)
        ?: terms.find { it.active }?.zone?.let(ZoneId::of) ?: ZoneId.systemDefault()).toLocalDateTime()

@Composable
fun AcademicPlanner(repository: CalendarRepository, terms: List<SemesterEntity>, initialView: TaskView,
    add: () -> Unit, open: (String) -> Unit,
) {
    val tasks by remember(repository) { repository.observeTasks() }.collectAsStateWithLifecycle(null)
    val modules by repository.taskModules.collectAsStateWithLifecycle(emptyList())
    var search by rememberSaveable { mutableStateOf("") }
    var view by rememberSaveable { mutableStateOf(initialView) }
    var term by rememberSaveable { mutableStateOf<Long?>(null) }
    var module by rememberSaveable { mutableStateOf<Long?>(null) }
    var priority by rememberSaveable { mutableStateOf<TaskPriority?>(null) }
    var status by rememberSaveable { mutableStateOf<TaskStatus?>(null) }
    var filters by rememberSaveable { mutableStateOf(false) }
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30_000)
            now = Instant.now()
        }
    }
    val scoped = tasks.orEmpty().filter { (term == null || it.details.semesterId == term) &&
        (module == null || it.task?.moduleId == module) }
    val rows = scoped.filter { event ->
        val task = requireNotNull(event.task)
        val local = taskNow(terms, event.details.semesterId, now)
        taskMatches(event, view, local) && (priority == null || task.priority == priority) &&
            (status == null || event.taskStatus(local) == status) &&
            listOf(event.details.title, event.details.description, task.notes,
                modules.find { it.moduleId == task.moduleId }?.code.orEmpty()).any { it.contains(search.trim(), true) }
    }
    ScreenContent(compact = true) {
        CompactAction(stringResource(R.string.planner_add_task), R.drawable.ic_add, add, Modifier.fillMaxWidth())
        if (tasks != null) {
            Text(stringResource(R.string.planner_completed_count, scoped.count { it.task?.status == TaskStatus.Completed }, scoped.size),
                style = MaterialTheme.typography.labelLarge)
        }
        OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.planner_search)) },
            singleLine = true, leadingIcon = { UniIcon(R.drawable.ic_search) })
        Choice(stringResource(R.string.planner_view), view, TaskView.entries, { stringResource(it.label) }) { view = it }
        val activeFilters = listOf(term, module, priority, status).count { it != null }
        val filterLabel = stringResource(R.string.records_filters)
        SecondaryButton(if (activeFilters == 0) filterLabel else "$filterLabel · $activeFilters",
            { filters = !filters }, icon = R.drawable.ic_filter)
        if (filters) Panel(compact = true) {
            Choice(stringResource(R.string.release_ui_semester), term, listOf(null) + terms.map { it.id }, { id -> terms.find { it.id == id }?.name ?: stringResource(R.string.ui_all) }) {
                term = it
                module = null
            }
            val available = modules.filter { term == null || it.semesterId == term }
            Choice(stringResource(R.string.signature_export_module), module, listOf(null) + available.map { it.moduleId }, { id ->
                val row = modules.find { it.moduleId == id }
                row?.let { if (term == null) "${it.code} · ${terms.find { term -> term.id == it.semesterId }?.name.orEmpty()}" else it.code }
                    ?: stringResource(R.string.ui_all)
            }) { module = it }
            Choice(stringResource(R.string.ui_priority), priority, listOf(null) + TaskPriority.entries,
                { stringResource(it?.label ?: R.string.ui_all) }) { priority = it }
            Choice(stringResource(R.string.cal_status), status, listOf(null) + TaskStatus.entries,
                { stringResource(it?.label ?: R.string.ui_all) }) { status = it }
            if (activeFilters > 0) SecondaryButton(stringResource(R.string.action_clear), {
                term = null; module = null; priority = null; status = null
            })
        }
        if (tasks == null) Text(stringResource(R.string.release_ui_loading_tasks))
        else if (rows.isEmpty()) Text(if (tasks.orEmpty().isEmpty()) stringResource(R.string.ui_add_a_task_to_start_planning) else stringResource(R.string.ui_no_tasks_match_these_filters))
        rows.forEach { event ->
            Card(onClick = { open(event.id) }, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconTile(event.details.category.style.icon)
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(event.details.title, style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(event.details.category.style.label), style = MaterialTheme.typography.labelMedium)
                        val taskStatus = event.taskStatus(taskNow(terms, event.details.semesterId, now))
                        Text(listOfNotNull(friendlyDate(event.due.toLocalDate(), java.time.format.FormatStyle.MEDIUM),
                            localizedTime(event.due.toLocalTime()), taskStatus?.let { stringResource(it.label) }).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall)
                        val metadata = listOfNotNull(modules.find { it.moduleId == event.task?.moduleId }?.code,
                            event.task?.let { stringResource(it.priority.label) })
                        if (metadata.isNotEmpty()) Text(metadata.joinToString(" · "), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
fun AcademicTaskScreen(repository: CalendarRepository, terms: List<SemesterEntity>, id: String?,
    initialDay: LocalDate, close: () -> Unit,
) {
    if (id == null) {
        TaskEditor(repository, terms, null, initialDay, close)
        return
    }
    val item by remember(repository, id) { repository.observeEvent(id) }.collectAsStateWithLifecycle(null)
    val event = item
    if (event?.task == null) {
        ScreenContent(compact = true) { Text(stringResource(R.string.release_ui_academic_task_unavailable)) }
        return
    }
    var editing by rememberSaveable { mutableStateOf(false) }
    if (editing) {
        TaskEditor(repository, terms, event, initialDay) { editing = false }
        return
    }
    val scope = rememberCoroutineScope()
    val modules by repository.taskModules.collectAsStateWithLifecycle(emptyList())
    var confirm by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val task = event.task
    fun update(status: TaskStatus) {
        busy = true
        scope.launch {
            try { repository.saveTask(event.details, task.copy(status = status), id); failed = false }
            catch (error: Exception) { if (error is CancellationException) throw error; failed = true }
            finally { busy = false }
        }
    }
    ScreenContent(compact = true) {
        Panel(compact = true) {
            Text(event.details.title, style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(event.details.category.style.label))
            val dateStyle = java.time.format.FormatStyle.MEDIUM
            val start = listOfNotNull(friendlyDate(event.details.startDate, dateStyle),
                event.details.startTime?.let { localizedTime(it) }).joinToString(" · ")
            Text(stringResource(R.string.planner_starts, start))
            Text(stringResource(R.string.planner_due, "${friendlyDate(event.due.toLocalDate(), dateStyle)} · ${localizedTime(event.due.toLocalTime())}"))
            val status = event.taskStatus(taskNow(terms, event.details.semesterId, Instant.now()))
            val priority = stringResource(R.string.planner_priority_value, stringResource(task.priority.label))
            Text(listOfNotNull(status?.let { stringResource(it.label) }, priority).joinToString(" · "))
            terms.find { it.id == event.details.semesterId }?.let { Text(it.name) }
            modules.find { it.moduleId == task.moduleId }?.let { Text(it.code) }
            if (event.details.description.isNotBlank()) Text(event.details.description)
            if (task.notes.isNotBlank()) Text(stringResource(R.string.planner_notes_value, task.notes))
            if (task.reminderOffsets.isNotEmpty()) Text(stringResource(R.string.planner_reminder_offsets, task.reminderOffsets.joinToString()))
            task.completedAt?.let {
                val date = taskNow(terms, event.details.semesterId, Instant.ofEpochMilli(it)).toLocalDate()
                Text(stringResource(R.string.planner_completed_date, friendlyDate(date, dateStyle)))
            }
        }
        Button(enabled = !busy, onClick = { update(if (task.open) TaskStatus.Completed else TaskStatus.Pending) }) {
            Text(stringResource(if (task.open) R.string.planner_complete else R.string.planner_reopen))
        }
        OutlinedButton(enabled = !busy, onClick = { editing = true }) { Text(stringResource(R.string.planner_edit)) }
        TextButton(enabled = !busy, onClick = { confirm = true }) { Text(stringResource(R.string.planner_delete)) }
        if (failed) Text(stringResource(R.string.release_ui_could_not_update_this_task), color = MaterialTheme.colorScheme.error)
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text(stringResource(R.string.release_ui_delete_academic_task)) },
        text = { Text(stringResource(R.string.planner_delete_guidance)) },
        confirmButton = { TextButton(onClick = {
            confirm = false
            busy = true
            scope.launch {
                try { repository.delete(id); close() }
                catch (error: Exception) { if (error is CancellationException) throw error; failed = true }
                finally { busy = false }
            }
        }) { Text(stringResource(R.string.release_ui_delete)) } }, dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.release_ui_keep_task)) } })
}

@Composable
private fun TaskEditor(repository: CalendarRepository, terms: List<SemesterEntity>, event: CalendarEvent?,
    day: LocalDate, done: () -> Unit,
) {
    val saved = event?.details
    val task = event?.task
    var title by rememberSaveable { mutableStateOf(saved?.title.orEmpty()) }
    var description by rememberSaveable { mutableStateOf(saved?.description.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(task?.notes.orEmpty()) }
    var category by rememberSaveable { mutableStateOf(saved?.category ?: EventCategory.ASSIGNMENT) }
    var status by rememberSaveable { mutableStateOf(task?.status ?: TaskStatus.Pending) }
    var priority by rememberSaveable { mutableStateOf(task?.priority ?: TaskPriority.Normal) }
    var term by rememberSaveable { mutableStateOf(if (event == null) terms.find { it.active }?.id else saved?.semesterId) }
    var module by rememberSaveable { mutableStateOf(task?.moduleId) }
    var startDay by rememberSaveable { mutableStateOf((saved?.startDate ?: day).toEpochDay()) }
    var endDay by rememberSaveable { mutableStateOf((saved?.endDate ?: day).toEpochDay()) }
    var starts by rememberSaveable { mutableStateOf((saved?.startTime ?: LocalTime.of(9, 0)).toSecondOfDay()) }
    var ends by rememberSaveable { mutableStateOf((saved?.endTime ?: LocalTime.of(17, 0)).toSecondOfDay()) }
    var offsets by rememberSaveable { mutableStateOf(task?.reminderOffsets.orEmpty().joinToString(", ")) }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    val modules by repository.taskModules.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    val startDate = LocalDate.ofEpochDay(startDay)
    val endDate = LocalDate.ofEpochDay(endDay)
    val start = LocalTime.ofSecondOfDay(starts.toLong())
    val end = LocalTime.ofSecondOfDay(ends.toLong())
    ScreenContent(compact = true) {
        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.release_ui_title)) }, singleLine = true)
        Choice(stringResource(R.string.cal_category), category, academicTaskCategories, { stringResource(it.style.label) }) { category = it }
        Choice(stringResource(R.string.release_ui_semester), term, listOf(null) + terms.map { it.id }, { id -> terms.find { it.id == id }?.name ?: stringResource(R.string.ui_none) }) {
            term = it
            module = null
        }
        Choice(stringResource(R.string.signature_export_module), module, listOf(null) + modules.filter { it.semesterId == term }.map { it.moduleId },
            { id -> modules.find { it.moduleId == id }?.code ?: stringResource(R.string.ui_none) }) { module = it }
        OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.release_ui_description)) })
        OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.release_ui_notes)) })
        DateTimeFields(R.string.task_start_date, R.string.task_start_time, startDate, start, {
            startDay = it.toEpochDay()
            endDay = maxOf(startDay, endDay)
        }, { starts = it.toSecondOfDay() })
        DateTimeFields(R.string.task_due_date, R.string.task_due_time, endDate, end,
            { endDay = it.toEpochDay() }, { ends = it.toSecondOfDay() })
        Choice(stringResource(R.string.ui_priority), priority, TaskPriority.entries, { stringResource(it.label) }) { priority = it }
        Choice(stringResource(R.string.cal_status), status, TaskStatus.entries.filter { it != TaskStatus.Overdue },
            { stringResource(it.label) }) { status = it }
        val reminderLabels = mapOf(null to R.string.ui_choose_offset, 0 to R.string.ui_at_due_time,
            15 to R.string.planner_offset_15, 30 to R.string.planner_offset_30, 60 to R.string.planner_offset_hour,
            1440 to R.string.planner_offset_day, 4320 to R.string.planner_offset_three_days, 10080 to R.string.planner_offset_week)
        Choice(stringResource(R.string.ui_add_reminder), null, reminderLabels.keys.toList(),
            { stringResource(reminderLabels.getValue(it)) }) { offset ->
            if (offset != null) offsets = (offsets.split(',').mapNotNull { it.trim().toIntOrNull() } + offset).distinct().joinToString(", ")
        }
        OutlinedTextField(offsets, { offsets = it }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.ui_reminder_offsets_in_minutes)) }, supportingText = { Text(stringResource(R.string.planner_offset_guidance)) })
        error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
        Button(enabled = !busy, onClick = {
            val details = EventDetails(title, startDate, endDate, category, description,
                allDay = false, startTime = start, endTime = end, semesterId = term)
            val minutes = if (offsets.isBlank()) emptyList() else offsets.split(',').map { it.trim().toIntOrNull() }
            if (details.validationError() != null || !endDate.atTime(end).isAfter(startDate.atTime(start))) {
                error = R.string.planner_invalid_title_or_due
            } else if (minutes.size > 10 || minutes.any { it == null || it !in 0..525_600 }) {
                error = R.string.planner_invalid_offsets
            } else {
                busy = true
                scope.launch {
                    try {
                        repository.saveTask(details, AcademicTask(status, priority, module, notes,
                            reminderOffsets = minutes.filterNotNull()), event?.id)
                        done()
                    } catch (failure: Exception) {
                        if (failure is CancellationException) throw failure
                        error = R.string.planner_save_failed
                    } finally { busy = false }
                }
            }
        }) { Text(stringResource(R.string.planner_save)) }
        if (event != null) TextButton(onClick = done) { Text(stringResource(R.string.release_ui_cancel_editing)) }
    }
}

@Composable
private fun DateTimeFields(@StringRes dateLabel: Int, @StringRes timeLabel: Int, date: LocalDate, time: LocalTime,
    changeDate: (LocalDate) -> Unit, changeTime: (LocalTime) -> Unit,
) {
    DateField(stringResource(dateLabel), date, changeDate, Modifier.fillMaxWidth())
    EventTimeField(timeLabel, time, changeTime)
}

@Composable
private fun <T> Choice(label: String, current: T, choices: List<T>, text: @Composable (T) -> String, select: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }) { Text("$label · ${text(current)}") }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            choices.forEach { value ->
                DropdownMenuItem(text = { Text(text(value)) }, onClick = { expanded = false; select(value) })
            }
        }
    }
}
