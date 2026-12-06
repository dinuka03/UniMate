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
import com.unimate.app.feature.calendar.style
import com.unimate.app.ui.components.DateField
import com.unimate.app.ui.components.Panel
import com.unimate.app.ui.components.ScreenContent
import java.time.*
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private fun TaskStatus.label() = if (this == TaskStatus.InProgress) "In progress" else name

enum class TaskView(val label: String) {
    All("All tasks"), Open("Open tasks"), Today("Today"), Week("This week"), Upcoming("Upcoming"),
    Overdue("Overdue"), Completed("Completed"), Exams("Upcoming exams"), Assignments("Assignments")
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
    ScreenContent {
        Button(onClick = add) { Text(stringResource(R.string.planner_add_task)) }
        if (tasks != null) {
            Text("${scoped.count { it.task?.status == TaskStatus.Completed }} of ${scoped.size} tasks completed",
                style = MaterialTheme.typography.titleMedium)
        }
        OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.planner_search)) }, singleLine = true)
        Choice("View", view, TaskView.entries, { it.label }) { view = it }
        Choice("Semester", term, listOf(null) + terms.map { it.id }, { id -> terms.find { it.id == id }?.name ?: "All" }) {
            term = it
            module = null
        }
        val available = modules.filter { term == null || it.semesterId == term }
        Choice("Module", module, listOf(null) + available.map { it.moduleId }, { id ->
            val row = modules.find { it.moduleId == id }
            row?.let { if (term == null) "${it.code} · ${terms.find { term -> term.id == it.semesterId }?.name.orEmpty()}" else it.code } ?: "All"
        }) { module = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("Priority", priority, listOf(null) + TaskPriority.entries, { it?.name ?: "All" }) { priority = it }
            Choice("Status", status, listOf(null) + TaskStatus.entries, { it?.label() ?: "All" }) { status = it }
        }
        if (tasks == null) Text(stringResource(R.string.release_ui_loading_tasks))
        else if (rows.isEmpty()) Text(if (tasks.orEmpty().isEmpty()) "Add a task to start planning." else "No tasks match these filters.")
        rows.forEach { event ->
            Card(onClick = { open(event.id) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(event.details.title, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(event.details.category.style.label))
                    Text("${event.due.toLocalDate()} · ${event.due.toLocalTime()} · ${event.taskStatus(taskNow(terms, event.details.semesterId, now))?.label()}")
                    Text(listOfNotNull(modules.find { it.moduleId == event.task?.moduleId }?.code, event.task?.priority?.name)
                        .joinToString(" · "))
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
        ScreenContent { Text(stringResource(R.string.release_ui_academic_task_unavailable)) }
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
    ScreenContent {
        Panel {
            Text(event.details.title, style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(event.details.category.style.label))
            Text("Starts ${event.details.startDate}${event.details.startTime?.let { " at $it" }.orEmpty()}")
            Text("Due ${event.due.toLocalDate()} at ${event.due.toLocalTime()}")
            Text("${event.taskStatus(taskNow(terms, event.details.semesterId, Instant.now()))?.label()} · ${task.priority.name} priority")
            terms.find { it.id == event.details.semesterId }?.let { Text(it.name) }
            modules.find { it.moduleId == task.moduleId }?.let { Text(it.code) }
            if (event.details.description.isNotBlank()) Text(event.details.description)
            if (task.notes.isNotBlank()) Text("Notes · ${task.notes}")
            if (task.reminderOffsets.isNotEmpty()) Text("Reminders · ${task.reminderOffsets.joinToString()} minutes before due")
            task.completedAt?.let { Text("Completed ${taskNow(terms, event.details.semesterId, Instant.ofEpochMilli(it)).toLocalDate()}") }
        }
        Button(enabled = !busy, onClick = { update(if (task.open) TaskStatus.Completed else TaskStatus.Pending) }) {
            Text(stringResource(if (task.open) R.string.planner_complete else R.string.planner_reopen))
        }
        OutlinedButton(enabled = !busy, onClick = { editing = true }) { Text(stringResource(R.string.planner_edit)) }
        TextButton(enabled = !busy, onClick = { confirm = true }) { Text(stringResource(R.string.planner_delete)) }
        if (failed) Text(stringResource(R.string.release_ui_could_not_update_this_task), color = MaterialTheme.colorScheme.error)
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text(stringResource(R.string.release_ui_delete_academic_task)) },
        text = { Text("Its Calendar entry and scheduled reminders will be removed.") },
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
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val modules by repository.taskModules.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    val startDate = LocalDate.ofEpochDay(startDay)
    val endDate = LocalDate.ofEpochDay(endDay)
    val start = LocalTime.ofSecondOfDay(starts.toLong())
    val end = LocalTime.ofSecondOfDay(ends.toLong())
    ScreenContent {
        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.release_ui_title)) }, singleLine = true)
        Choice("Category", category, academicTaskCategories, { stringResource(it.style.label) }) { category = it }
        Choice("Semester", term, listOf(null) + terms.map { it.id }, { id -> terms.find { it.id == id }?.name ?: "None" }) {
            term = it
            module = null
        }
        Choice("Module", module, listOf(null) + modules.filter { it.semesterId == term }.map { it.moduleId },
            { id -> modules.find { it.moduleId == id }?.code ?: "None" }) { module = it }
        OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.release_ui_description)) })
        OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.release_ui_notes)) })
        DateTimeFields(R.string.task_start_date, R.string.task_start_time, startDate, start, {
            startDay = it.toEpochDay()
            endDay = maxOf(startDay, endDay)
        }, { starts = it.toSecondOfDay() })
        DateTimeFields(R.string.task_due_date, R.string.task_due_time, endDate, end,
            { endDay = it.toEpochDay() }, { ends = it.toSecondOfDay() })
        Choice("Priority", priority, TaskPriority.entries, { it.name }) { priority = it }
        Choice("Status", status, TaskStatus.entries.filter { it != TaskStatus.Overdue }, { it.label() }) { status = it }
        Choice("Add reminder", "", listOf("", "At due time", "15 minutes", "30 minutes", "1 hour", "1 day", "3 days", "1 week"),
            { it.ifEmpty { "Choose offset" } }) { selected ->
            val offset = mapOf("At due time" to 0, "15 minutes" to 15, "30 minutes" to 30, "1 hour" to 60,
                "1 day" to 1440, "3 days" to 4320, "1 week" to 10080)[selected]
            if (offset != null) offsets = (offsets.split(',').mapNotNull { it.trim().toIntOrNull() } + offset).distinct().joinToString(", ")
        }
        OutlinedTextField(offsets, { offsets = it }, Modifier.fillMaxWidth(),
            label = { Text("Reminder offsets in minutes") }, supportingText = { Text("Separate custom offsets with commas. Leave blank for none.") })
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(enabled = !busy, onClick = {
            val details = EventDetails(title, startDate, endDate, category, description,
                allDay = false, startTime = start, endTime = end, semesterId = term)
            val minutes = if (offsets.isBlank()) emptyList() else offsets.split(',').map { it.trim().toIntOrNull() }
            if (details.validationError() != null || !endDate.atTime(end).isAfter(startDate.atTime(start))) {
                error = "Enter a title and a due time after the start."
            } else if (minutes.size > 10 || minutes.any { it == null || it !in 0..525_600 }) {
                error = "Use up to 10 offsets between 0 and 525600 minutes."
            } else {
                busy = true
                scope.launch {
                    try {
                        repository.saveTask(details, AcademicTask(status, priority, module, notes,
                            reminderOffsets = minutes.filterNotNull()), event?.id)
                        done()
                    } catch (failure: Exception) {
                        if (failure is CancellationException) throw failure
                        error = "Could not save the task."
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
