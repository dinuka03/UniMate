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
import java.time.LocalDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private val suggestions = listOf("What is my next lecture?", "What is my overall attendance?", "When is my next exam?",
    "Which tasks are overdue?", "What events do I have tomorrow?")

@Composable
fun AssistantScreen(load: suspend () -> StudentSnapshot, navigate: (AssistantLink) -> Unit) {
    val sinhala = LocalConfiguration.current.locales[0].language == "si"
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
                    ?: AssistantAnswer("Local records are temporarily unavailable.")
                messages = (messages + (query to answer)).takeLast(40)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                messages = (messages + (query to AssistantAnswer("Could not read local records."))).takeLast(40)
            } finally { sending = false }
        }
    }
    LaunchedEffect(messages) {
        if (messages.isNotEmpty()) list.scrollToItem(messages.size)
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UniIcon(R.drawable.ic_unimate_brand, Modifier.size(32.dp))
            Text(stringResource(R.string.assistant_offline), Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
            TextButton(enabled = messages.isNotEmpty() && !sending, onClick = { messages = emptyList() }) { Text(stringResource(R.string.assistant_clear)) }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list,
            verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
            item {
                if (messages.isEmpty()) Panel {
                    Text(stringResource(R.string.assistant_greeting), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.assistant_prompt),
                        style = MaterialTheme.typography.titleMedium)
                    Column {
                        suggestions.forEach { suggestion ->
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
                    Panel {
                        Text(result.text)
                        result.link?.let { link ->
                            TextButton(onClick = { navigate(link) }) { Text("Open ${link.name}") }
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
    Panel {
        nextExam?.let {
            SettingsRow("Upcoming exam · ${it.details.title}", it.details.startDate.toString(), R.drawable.ic_exam) { openTask(it.id) }
        }
        nextAssignment?.let {
            SettingsRow("Next assignment · ${it.details.title}", it.due.toLocalDate().toString(), R.drawable.ic_assignment) { openTask(it.id) }
        }
        SettingsRow("Academic Planner", tasks?.let { "${open.size} open academic tasks" }, R.drawable.ic_calendar) { showPlanner(TaskView.Open) }
        SettingsRow("UniMate Assistant", icon = R.drawable.ic_unimate_brand, onClick = assistant)
    }
}

@Composable
fun WidgetsScreen() {
    val context = LocalContext.current
    val manager = remember(context) { AppWidgetManager.getInstance(context) }
    var request by remember { mutableStateOf<String?>(null) }
    ScreenContent {
        Text("Add a UniMate widget from your launcher’s widget picker or use Add when your launcher supports it.")
        StudentWidget.entries.forEach { kind ->
            Panel {
                Text(kind.title, style = MaterialTheme.typography.titleLarge)
                Text(when (kind) {
                    StudentWidget.Next -> "Next applicable lecture and time remaining."
                    StudentWidget.Today -> "Today’s lecture times and pending confirmations."
                    StudentWidget.Attendance -> "Active semester attendance and target."
                })
                if (manager.isRequestPinAppWidgetSupported) {
                    OutlinedButton(onClick = {
                        request = if (manager.requestPinAppWidget(ComponentName(context, kind.receiver), null, null))
                            "Confirm placement in your launcher." else "Open your launcher’s widget picker to add this widget."
                    }) { Text("Add widget") }
                }
            }
        }
        request?.let { Text(it) }
        Text("Tap the refresh icon to request updated information. Automatic updates depend on Android and your launcher.")
    }
}
