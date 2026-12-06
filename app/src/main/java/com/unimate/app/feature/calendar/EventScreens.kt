package com.unimate.app.feature.calendar

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.unimate.app.R
import com.unimate.app.domain.Semester
import com.unimate.app.domain.calendar.CalendarEvent
import com.unimate.app.domain.calendar.EventCategory
import com.unimate.app.domain.calendar.EventDetails
import com.unimate.app.domain.calendar.EventError
import com.unimate.app.domain.calendar.EventOccurrence
import com.unimate.app.domain.calendar.EventStatus
import com.unimate.app.domain.calendar.HolidaySource
import com.unimate.app.domain.calendar.LectureImpact
import com.unimate.app.domain.calendar.RepeatFrequency
import com.unimate.app.ui.components.ConfirmationDialog
import com.unimate.app.ui.components.DateField
import com.unimate.app.ui.components.DetailRow
import com.unimate.app.ui.components.EmptyState
import com.unimate.app.ui.components.ErrorState
import com.unimate.app.ui.components.LoadingState
import com.unimate.app.ui.components.Panel
import com.unimate.app.ui.components.PrimaryButton
import com.unimate.app.ui.components.ScreenContent
import com.unimate.app.ui.components.SecondaryButton
import com.unimate.app.ui.components.SectionHeader
import com.unimate.app.ui.components.SupportingText
import com.unimate.app.ui.components.friendlyDate
import com.unimate.app.domain.calendar.occurrences
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun CalendarEventEditor(
    model: CalendarViewModel,
    semesters: List<Semester>,
    date: LocalDate,
    holiday: Boolean,
    id: String?,
    onSaved: () -> Unit,
) {
    if (id == null) {
        val category = if (holiday) EventCategory.UNIVERSITY_HOLIDAY else EventCategory.PERSONAL_EVENT
        EventEditForm(model, semesters, EventDetails("", date, category = category), null, onSaved)
        return
    }

    val eventFlow = remember(model, id) { model.event(id) }
    val state by eventFlow.calendarState()
    val event = state?.getOrNull()
    if (event != null && event.catalogKey == null) {
        EventEditForm(model, semesters, event.details, event.id, onSaved)
    } else {
        ScreenContent {
            CalendarLoadState(state) { MissingEvent() }
        }
    }
}

@Composable
private fun EventEditForm(
    model: CalendarViewModel,
    semesters: List<Semester>,
    initial: EventDetails,
    id: String?,
    onSaved: () -> Unit,
) {
    var draft by rememberSaveable(id) { mutableStateOf(initial) }
    var reminder by rememberSaveable(id) { mutableStateOf(ReminderChoice.forMinutes(initial.reminderMinutes)) }
    var custom by rememberSaveable(id) {
        mutableStateOf(initial.reminderMinutes?.takeIf { reminder == ReminderChoice.CUSTOM }?.toString().orEmpty())
    }
    var attempted by rememberSaveable { mutableStateOf(false) }
    var saveFailed by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val customMinutes = custom.toIntOrNull()?.takeIf { it > 0 }
    val withReminder = draft.copy(reminderMinutes = if (reminder == ReminderChoice.CUSTOM) customMinutes else reminder.minutes)
    val error = withReminder.validationError()
        ?: EventError.REMINDER.takeIf { reminder == ReminderChoice.CUSTOM && customMinutes == null }

    ScreenContent {
        Panel {
            OutlinedTextField(
                draft.title, { draft = draft.copy(title = it) }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.cal_title)) }, singleLine = true,
                isError = attempted && error == EventError.TITLE,
            )
            CalendarChoice(stringResource(R.string.cal_category), EventCategory.entries, draft.category, { category ->
                val personal = category == EventCategory.PERSONAL_EVENT
                draft = draft.copy(
                    category = category,
                    frequency = if (personal) draft.frequency else RepeatFrequency.NONE,
                    repeatUntil = draft.repeatUntil.takeIf { personal },
                    lectureImpact = if (category.isHolidayOrSpecialDay) draft.lectureImpact else LectureImpact.UNSPECIFIED,
                )
            }) { stringResource(it.style.label) }
            OutlinedTextField(
                draft.description, { draft = draft.copy(description = it) }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.cal_description)) }, minLines = 2,
            )
            Row(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.cal_all_day))
                Switch(
                    checked = draft.allDay,
                    onCheckedChange = { allDay -> draft = draft.copy(allDay = allDay) },
                    modifier = Modifier.calendarLabel(R.string.cal_all_day),
                )
            }
            DateField(stringResource(R.string.date_select_start), draft.startDate, { date ->
                draft = draft.copy(startDate = date, endDate = maxOf(date, draft.endDate))
            }, Modifier.fillMaxWidth())
            DateField(stringResource(R.string.date_select_end), draft.endDate, { draft = draft.copy(endDate = it) }, Modifier.fillMaxWidth())
            if (!draft.allDay) {
                EventTimeField(R.string.cal_start_time, draft.startTime) { draft = draft.copy(startTime = it) }
                EventTimeField(R.string.cal_end_time, draft.endTime) { draft = draft.copy(endTime = it) }
            }
            CalendarChoice(stringResource(R.string.cal_status), EventStatus.entries, draft.status, {
                draft = draft.copy(status = it)
            }) { stringResource(it.label) }
            if (semesters.isNotEmpty() || draft.semesterId != null) {
                val ids = listOf(null) + (semesters.map { it.id } + listOfNotNull(draft.semesterId)).distinct()
                CalendarChoice(stringResource(R.string.cal_semester), ids, draft.semesterId, {
                    draft = draft.copy(semesterId = it)
                }) { selected -> semesters.firstOrNull { it.id == selected }?.name ?: stringResource(R.string.cal_no_semester) }
            }
        }
        if (draft.category == EventCategory.PERSONAL_EVENT) {
            Panel {
                CalendarChoice(stringResource(R.string.cal_repeat), RepeatFrequency.entries, draft.frequency, {
                    draft = draft.copy(frequency = it, repeatUntil = draft.repeatUntil.takeUnless { _ -> it == RepeatFrequency.NONE })
                }) { stringResource(it.label) }
                if (draft.frequency != RepeatFrequency.NONE) {
                    DateField(stringResource(R.string.cal_repeat_until), draft.repeatUntil, { draft = draft.copy(repeatUntil = it) }, Modifier.fillMaxWidth())
                    if (id != null) SupportingText(stringResource(R.string.cal_edit_series))
                }
            }
        }
        if (draft.category.isHolidayOrSpecialDay) {
            Panel {
                CalendarChoice(stringResource(R.string.cal_impact), LectureImpact.entries, draft.lectureImpact, {
                    draft = draft.copy(lectureImpact = it)
                }) { stringResource(it.label) }
                if (draft.lectureImpact == LectureImpact.EXCEPTION) {
                    OutlinedTextField(
                        draft.lectureException, { draft = draft.copy(lectureException = it) }, Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.cal_exception_note)) },
                    )
                }
                SupportingText(stringResource(R.string.cal_impact_note))
            }
        }
        Panel {
            CalendarChoice(stringResource(R.string.cal_reminder), ReminderChoice.entries, reminder, { reminder = it }) {
                stringResource(it.label)
            }
            if (reminder == ReminderChoice.CUSTOM) {
                OutlinedTextField(
                    custom, { if (it.length <= 10 && it.all(Char::isDigit)) custom = it },
                    Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.cal_reminder_minutes)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
            SupportingText(stringResource(R.string.cal_reminder_planned))
        }
        if (attempted && error != null) ErrorState(stringResource(error.label))
        if (saveFailed) ErrorState(stringResource(R.string.cal_save_failed))
        if (saving) LoadingState()
        PrimaryButton(stringResource(R.string.action_save), {
            attempted = true
            if (error == null) {
                saving = true
                saveFailed = false
                scope.launch {
                    try {
                        model.save(withReminder, id)
                        onSaved()
                    } catch (failure: Exception) {
                        if (failure is CancellationException) throw failure
                        saveFailed = true
                    } finally {
                        saving = false
                    }
                }
            }
        }, Modifier.fillMaxWidth(), enabled = !saving)
    }
}

@Composable
fun CalendarEventDetailsScreen(
    model: CalendarViewModel,
    id: String,
    occurrenceDate: LocalDate,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val eventFlow = remember(model, id) { model.event(id) }
    val state by eventFlow.calendarState()
    val catalogs by model.catalogs.calendarState()
    ScreenContent {
        CalendarLoadState(state) { event ->
            if (event == null) {
                MissingEvent()
            } else {
                val source = catalogs?.getOrNull()?.find { it.key == event.catalogKey }
                EventDetailsPanel(event, occurrenceDate, source, onEdit, onDelete, model)
            }
        }
    }
}

@Composable
private fun EventDetailsPanel(
    event: CalendarEvent,
    occurrenceDate: LocalDate,
    source: HolidaySource?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    model: CalendarViewModel,
) {
    val scope = rememberCoroutineScope()
    var confirm by rememberSaveable { mutableStateOf(false) }
    var failed by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val item = event.details
    val series = item.frequency != RepeatFrequency.NONE
    val occurrence = event.occurrences(occurrenceDate, occurrenceDate)
        .firstOrNull { it.date == occurrenceDate }
        ?: EventOccurrence(event, item.startDate)
    Panel {
        SectionHeader(item.title)
        SupportingText(occurrenceDateLabel(occurrence))
        SupportingText(occurrenceTimeLabel(occurrence))
        DetailRow(stringResource(R.string.cal_category), stringResource(item.category.style.label))
        DetailRow(stringResource(R.string.cal_status), stringResource(item.status.label))
        if (item.description.isNotBlank()) SupportingText(item.description)
        if (series) {
            DetailRow(stringResource(R.string.cal_repeat), stringResource(item.frequency.label))
            item.repeatUntil?.let {
                DetailRow(stringResource(R.string.cal_repeat_until), friendlyDate(it, FormatStyle.MEDIUM))
            }
            SupportingText(stringResource(R.string.cal_edit_series))
        }
        if (item.category.isHolidayOrSpecialDay) {
            DetailRow(stringResource(R.string.cal_impact), stringResource(item.lectureImpact.label))
            if (item.lectureException.isNotBlank()) SupportingText(item.lectureException)
        }
        if (item.reminderMinutes != null) {
            val reminder = ReminderChoice.forMinutes(item.reminderMinutes)
            DetailRow(
                stringResource(R.string.cal_reminder),
                if (reminder == ReminderChoice.CUSTOM) {
                    pluralStringResource(R.plurals.cal_reminder_value, item.reminderMinutes, item.reminderMinutes)
                }
                else stringResource(reminder.label),
            )
            SupportingText(stringResource(R.string.cal_reminder_planned))
        }
        if (source != null) {
            DetailRow(stringResource(R.string.cal_holiday_source), source.sourceName)
            DetailRow(stringResource(R.string.cal_import_source), source.sourceUrl)
            SupportingText(stringResource(R.string.cal_import_checked, friendlyDate(source.verifiedOn, FormatStyle.MEDIUM)))
        } else {
            SupportingText(stringResource(if (event.catalogKey == null) R.string.cal_manual else R.string.cal_from_catalog))
        }
    }
    if (event.catalogKey == null) {
        PrimaryButton(stringResource(R.string.cal_edit), onEdit, Modifier.fillMaxWidth(), enabled = !deleting)
        SecondaryButton(
            stringResource(if (series) R.string.cal_delete_series_action else R.string.cal_delete),
            { confirm = true }, Modifier.fillMaxWidth(), enabled = !deleting,
        )
        if (failed) ErrorState(stringResource(R.string.cal_delete_failed))
    }
    if (confirm) {
        ConfirmationDialog(
            stringResource(if (series) R.string.cal_delete_series else R.string.cal_delete_event),
            stringResource(if (series) R.string.cal_delete_series_message else R.string.cal_delete_event_message),
            stringResource(if (series) R.string.cal_delete_series_action else R.string.cal_delete),
            onDismiss = { confirm = false },
            onConfirm = {
                confirm = false
                deleting = true
                failed = false
                scope.launch {
                    try {
                        if (model.delete(event.id)) onDelete() else failed = true
                    } catch (error: Exception) {
                        if (error is CancellationException) throw error
                        failed = true
                    } finally {
                        deleting = false
                    }
                }
            },
        )
    }
}

@Composable
private fun MissingEvent() {
    EmptyState(stringResource(R.string.cal_missing), stringResource(R.string.cal_missing_body), R.drawable.ic_file)
}

private enum class ReminderChoice(val label: Int, val minutes: Int?) {
    NONE(R.string.cal_reminder_none, null), AT(R.string.cal_reminder_at, 0),
    FIFTEEN(R.string.cal_reminder_15, 15), THIRTY(R.string.cal_reminder_30, 30),
    HOUR(R.string.cal_reminder_60, 60), DAY(R.string.cal_reminder_1440, 1440),
    CUSTOM(R.string.cal_reminder_custom, null);

    companion object {
        fun forMinutes(minutes: Int?): ReminderChoice = entries.firstOrNull { it.minutes == minutes } ?: CUSTOM
    }
}

private val EventError.label: Int get() = when (this) {
    EventError.TITLE -> R.string.cal_error_title
    EventError.DATES -> R.string.cal_error_dates
    EventError.TIMES -> R.string.cal_error_times
    EventError.REPEAT -> R.string.cal_error_repeat
    EventError.EXCEPTION -> R.string.cal_error_exception
    EventError.REMINDER -> R.string.cal_error_reminder
}

@Composable
private fun Modifier.calendarLabel(label: Int): Modifier {
    val description = stringResource(label)
    return this.then(Modifier.semantics { contentDescription = description })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EventTimeField(label: Int, value: LocalTime?, onChange: (LocalTime) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val labelText = stringResource(label)
    val time = value ?: LocalTime.of(9, 0)
    SecondaryButton(
        if (value == null) labelText else stringResource(R.string.cal_time_value, labelText, localizedTime(value)),
        { open = true }, Modifier.fillMaxWidth(), R.drawable.ic_clock,
    )
    if (open) {
        val state = rememberTimePickerState(time.hour, time.minute, DateFormat.is24HourFormat(LocalContext.current))
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(labelText) },
            text = { TimeInput(state) },
            confirmButton = {
                TextButton(onClick = {
                    onChange(LocalTime.of(state.hour, state.minute))
                    open = false
                }) { Text(stringResource(R.string.action_done)) }
            },
            dismissButton = {
                TextButton(onClick = { open = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}
