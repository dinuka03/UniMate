package com.unimate.app.feature.productivity

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.unimate.app.R
import com.unimate.app.data.repository.CalendarRepository
import com.unimate.app.domain.calendar.EventCategory
import com.unimate.app.domain.calendar.due
import com.unimate.app.ui.components.Panel
import com.unimate.app.ui.components.ScreenContent
import com.unimate.app.ui.components.SettingsRow
import com.unimate.app.ui.components.UniIcon
import com.unimate.app.ui.components.ActionRow
import com.unimate.app.ui.components.IconTile
import com.unimate.app.ui.components.CompactAction
import java.time.LocalDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private val suggestions = listOf(
    R.string.assistant_next_lecture, R.string.assistant_overall_attendance, R.string.assistant_next_exam,
    R.string.assistant_overdue_tasks, R.string.assistant_tomorrow_events,
)

@Composable
fun AssistantScreen(load: suspend () -> StudentSnapshot, navigate: (AssistantLink) -> Unit) {
    val sinhala = LocalConfiguration.current.locales[0].language == "si"
    val unavailable = stringResource(R.string.assistant_unavailable)
    val readFailed = stringResource(R.string.assistant_read_failed)
    var question by rememberSaveable { mutableStateOf("") }
    var messages by remember { mutableStateOf<List<Pair<String, AssistantAnswer>>>(emptyList()) }
    val scope = rememberCoroutineScope()
    var sending by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    fun send(value: String) {
        val query = value.trim().take(300)
        if (query.isEmpty() || sending) return
        question = ""
        sending = true
        scope.launch {
            try {
                val data = withTimeoutOrNull(5_000) { load() }
                val answer = data?.let { answerQuestion(query, it, System.currentTimeMillis(), sinhala) }
                    ?: AssistantAnswer(unavailable)
                messages = (messages + (query to answer)).takeLast(40)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                messages = (messages + (query to AssistantAnswer(readFailed))).takeLast(40)
            } finally { sending = false }
        }
    }
    LaunchedEffect(messages) {
        if (messages.isNotEmpty()) list.scrollToItem(messages.size)
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UniIcon(R.drawable.ic_quiz, Modifier.size(20.dp))
            Text(stringResource(R.string.assistant_offline), Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
            TextButton(enabled = messages.isNotEmpty() && !sending, onClick = { messages = emptyList() }) { Text(stringResource(R.string.assistant_clear)) }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list,
            verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
            item {
                if (messages.isEmpty()) Panel(compact = true) {
                    Text(stringResource(R.string.assistant_greeting), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.assistant_prompt),
                        style = MaterialTheme.typography.bodyMedium)
                    ActionRow {
                        suggestions.forEach { resource ->
                            val suggestion = stringResource(resource)
                            SuggestionChip(enabled = !sending, onClick = { send(suggestion) }, label = { Text(suggestion) })
                        }
                    }
                }
            }
            items(messages) { (query, result) ->
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(modifier = Modifier.align(Alignment.End).widthIn(max = 320.dp),
                        shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(query, Modifier.padding(12.dp))
                    }
                    Panel(compact = true) {
                        Text(result.text)
                        result.link?.let { link ->
                            val title = stringResource(when (link) {
                                AssistantLink.Timetable -> R.string.nav_timetable
                                AssistantLink.Reports -> R.string.nav_reports
                                AssistantLink.Planner -> R.string.qa_academic_planner
                                AssistantLink.Calendar -> R.string.calendar_title
                            })
                            TextButton(onClick = { navigate(link) }) {
                                Text(stringResource(R.string.assistant_open_destination, title))
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(question, { question = it.take(300) }, Modifier.weight(1f), singleLine = true,
                label = { Text(stringResource(R.string.assistant_input)) }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send(question) }))
            Button(enabled = question.isNotBlank() && !sending, onClick = { send(question) }) { Text(stringResource(R.string.assistant_send)) }
        }
    }
}

@Composable
fun ProductivityHome(repository: CalendarRepository, term: Long?, now: LocalDateTime,
    showPlanner: (TaskView) -> Unit, openTask: (String) -> Unit, assistant: () -> Unit,
) {
    val tasks by remember(repository) { repository.observeTasks() }.collectAsStateWithLifecycle(null)
    val open = tasks.orEmpty().filter { it.task?.open == true && (it.details.semesterId == null || it.details.semesterId == term) }
    val nextExam = open.filter { taskMatches(it, TaskView.Exams, now) }
        .minByOrNull { it.details.startDate.atTime(it.details.startTime ?: java.time.LocalTime.MAX) }
    val nextAssignment = open.firstOrNull { it.due >= now && it.details.category == EventCategory.ASSIGNMENT }
    Panel(compact = true) {
        nextExam?.let {
            SettingsRow(stringResource(R.string.planner_upcoming_exam, it.details.title), it.details.startDate.toString(), R.drawable.ic_exam) { openTask(it.id) }
        }
        nextAssignment?.let {
            SettingsRow(stringResource(R.string.planner_next_assignment, it.details.title), it.due.toLocalDate().toString(), R.drawable.ic_assignment) { openTask(it.id) }
        }
        SettingsRow(
            tasks?.let { pluralStringResource(R.plurals.planner_open_tasks, open.size, open.size) }
                ?: stringResource(R.string.planner_open_view),
            icon = R.drawable.ic_calendar,
        ) { showPlanner(TaskView.Open) }
        SettingsRow(stringResource(R.string.qa_unimate_assistant), icon = R.drawable.ic_quiz, onClick = assistant)
    }
}

@Composable
fun WidgetsScreen() {
    val context = LocalContext.current
    val manager = remember(context) { AppWidgetManager.getInstance(context) }
    var request by remember { mutableStateOf<Int?>(null) }
    ScreenContent(compact = true) {
        Text(stringResource(R.string.qa_add_a_unimate_widget_from_your))
        StudentWidget.entries.forEach { kind ->
            Panel(compact = true) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(when (kind) {
                        StudentWidget.Next -> R.drawable.ic_clock
                        StudentWidget.Today -> R.drawable.ic_calendar
                        StudentWidget.Attendance -> R.drawable.ic_reports
                    })
                    Text(stringResource(when (kind) {
                    StudentWidget.Next -> R.string.widget_next
                    StudentWidget.Today -> R.string.widget_today
                    StudentWidget.Attendance -> R.string.widget_attendance
                    }), style = MaterialTheme.typography.titleMedium)
                }
                Text(stringResource(when (kind) {
                    StudentWidget.Next -> R.string.widget_next_description
                    StudentWidget.Today -> R.string.widget_today_description
                    StudentWidget.Attendance -> R.string.widget_attendance_description
                }), style = MaterialTheme.typography.bodyMedium)
                if (manager.isRequestPinAppWidgetSupported) {
                    CompactAction(stringResource(R.string.release_ui_add_widget), R.drawable.ic_add, {
                        request = if (manager.requestPinAppWidget(ComponentName(context, kind.receiver), null, null))
                            R.string.widget_confirm_placement else R.string.widget_picker_fallback
                    }, Modifier.fillMaxWidth())
                }
            }
        }
        request?.let { Text(stringResource(it)) }
        Text(stringResource(R.string.qa_tap_the_refresh_icon_to_request))
    }
}
