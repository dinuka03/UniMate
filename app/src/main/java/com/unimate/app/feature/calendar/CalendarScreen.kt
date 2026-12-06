package com.unimate.app.feature.calendar

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.unimate.app.R
import com.unimate.app.data.repository.CatalogResult
import com.unimate.app.domain.calendar.EventCategory
import com.unimate.app.domain.calendar.EventOccurrence
import com.unimate.app.domain.calendar.EventStatus
import com.unimate.app.domain.calendar.HolidayCatalog
import com.unimate.app.domain.calendar.HolidayCatalogParser
import com.unimate.app.domain.calendar.HolidayFormatException
import com.unimate.app.domain.calendar.calendarYears
import com.unimate.app.feature.timetable.DateNavigator
import com.unimate.app.ui.components.DetailRow
import com.unimate.app.ui.components.EmptyState
import com.unimate.app.ui.components.ErrorState
import com.unimate.app.ui.components.InfoStrip
import com.unimate.app.ui.components.LoadingState
import com.unimate.app.ui.components.Panel
import com.unimate.app.ui.components.SecondaryButton
import com.unimate.app.ui.components.SectionHeader
import com.unimate.app.ui.components.SelectionPills
import com.unimate.app.ui.components.SupportingText
import com.unimate.app.ui.components.friendlyDate
import java.io.InputStreamReader
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.FormatStyle
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class CalendarTab(val label: Int) {
    CALENDAR(R.string.cal_tab_calendar), EVENTS(R.string.cal_tab_events), HOLIDAYS(R.string.cal_tab_holidays),
}

@Composable
internal fun AdvancedCalendarScreen(
    model: CalendarViewModel,
    lectures: List<EventOccurrence> = emptyList(),
    attendance: Map<String, com.unimate.app.domain.AttendanceStatus> = emptyMap(),
    rescheduled: Set<String> = emptySet(),
    selectedDay: LocalDate,
    onSelectDay: (LocalDate) -> Unit,
    tab: CalendarTab,
    onTab: (CalendarTab) -> Unit,
    onAdd: () -> Unit,
    onOpen: (EventOccurrence) -> Unit,
) {
    val today = LocalDate.now()
    val selection = CalendarSelection(selectedDay)
    val month = selection.month
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<EventCategory?>(null) }
    var holidayCategory by rememberSaveable { mutableStateOf<EventCategory?>(null) }
    var chooseMonth by rememberSaveable { mutableStateOf(false) }
    var scrollTab by rememberSaveable { mutableStateOf(tab) }
    val seedFailed by model.seedFailed.collectAsStateWithLifecycle()
    val scroll = rememberLazyListState()
    LaunchedEffect(tab) {
        if (scrollTab != tab) {
            scrollTab = tab
            scroll.scrollToItem(0)
        }
    }

    if (chooseMonth) {
        MonthPicker(month, onDismiss = { chooseMonth = false }) {
            onSelectDay(selection.withMonth(it).day)
            chooseMonth = false
        }
    }
    val rangeStart = if (tab == CalendarTab.HOLIDAYS) LocalDate.of(month.year, 1, 1) else month.atDay(1)
    val rangeEnd = if (tab == CalendarTab.HOLIDAYS) LocalDate.of(month.year, 12, 31) else month.atEndOfMonth()
    val windowFlow = remember(model, rangeStart, rangeEnd) { model.window(rangeStart, rangeEnd) }
    val upcomingFlow = remember(model, today) { model.window(today, today.plusDays(89)) }
    val window = if (tab != CalendarTab.EVENTS) windowFlow.calendarState().value else null
    val upcoming = if (tab == CalendarTab.CALENDAR) upcomingFlow.calendarState().value else null
    val saved = if (tab == CalendarTab.EVENTS) model.savedEvents.calendarState().value else null
    val catalogs = if (tab == CalendarTab.HOLIDAYS) model.catalogs.calendarState().value else null
    val dateEvents = remember(window,lectures,rangeStart,rangeEnd) {
        (window?.getOrNull().orEmpty()+lectures.filter { it.date in rangeStart..rangeEnd }).sortedWith(compareBy({it.date},{it.event.details.startTime}))
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = scroll,
            modifier = Modifier.widthIn(max = 680.dp).fillMaxSize().testTag("calendar:content"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                SelectionPills(CalendarTab.entries, tab, onTab) { stringResource(it.label) }
            }
            if (seedFailed) item { ErrorState(stringResource(R.string.cal_holiday_load_failed)) }
            when (tab) {
                CalendarTab.CALENDAR -> {
                    item {
                        Panel {
                            DateNavigator(
                                monthLabel(month),
                                { if (month.minusMonths(1).year in calendarYears) onSelectDay(selection.moveMonth(-1).day) },
                                { if (month.plusMonths(1).year in calendarYears) onSelectDay(selection.moveMonth(1).day) },
                                onLabelClick = { chooseMonth = true },
                            )
                            MonthGrid(selection.day, today, dateEvents, onSelectDay)
                            MonthLegend(dateEvents)
                            TextButton({ onSelectDay(today) }, Modifier.align(Alignment.End)) {
                                Text(stringResource(R.string.cal_today))
                            }
                        }
                    }
                    val day = dateEvents.filter { selection.day in it.date..it.lastOccupiedDate }
                    item {
                        SelectedDayHeader(selection.day, day.size)
                    }
                    item {
                        CalendarLoadState(window) {
                            if (day.isEmpty()) SupportingText(stringResource(R.string.cal_no_day_events))
                        }
                    }
                    items(day, key = { "day:${it.event.id}:${it.date}" }) {
                        EventCard(it, { onOpen(it) }, showDate = it.date != it.endDate, attendance = attendance[it.event.id], rescheduled = it.event.id in rescheduled)
                    }
                    item {
                        SectionHeader(stringResource(R.string.cal_upcoming))
                        SupportingText(stringResource(R.string.cal_upcoming_range))
                    }
                    val next = (upcoming?.getOrNull().orEmpty()+lectures.filter { it.date in today..today.plusDays(89) }).sortedWith(compareBy({it.date},{it.event.details.startTime}))
                    item {
                        CalendarLoadState(upcoming) {
                            if (next.isEmpty()) SupportingText(stringResource(R.string.cal_no_upcoming))
                        }
                    }
                    items(next, key = { "upcoming:${it.event.id}:${it.date}" }) { EventCard(it, { onOpen(it) }, attendance = attendance[it.event.id], rescheduled = it.event.id in rescheduled) }
                }
                CalendarTab.EVENTS -> {
                    item { CalendarFilter(query, { query = it }, category, { category = it }) }
                    val filtered = filterEvents(saved?.getOrNull().orEmpty()+lectures.map { it.event }, query, category)
                    item {
                        CalendarLoadState(saved) {
                            if (filtered.isEmpty() && query.isBlank() && category == null) {
                                EmptyState(
                                    stringResource(R.string.cal_no_events), stringResource(R.string.cal_no_events_body),
                                    R.drawable.ic_month_grid, stringResource(R.string.cal_add), onAdd,
                                )
                            } else if (filtered.isEmpty()) {
                                SupportingText(stringResource(R.string.cal_no_matches))
                            }
                        }
                    }
                    items(filtered, key = { it.id }) { event ->
                        val occurrence = EventOccurrence(event, if (event.task != null) event.details.endDate else event.details.startDate)
                        EventCard(occurrence, { onOpen(occurrence) }, attendance = attendance[occurrence.event.id], rescheduled = occurrence.event.id in rescheduled)
                    }
                }
                CalendarTab.HOLIDAYS -> {
                    item {
                        Panel {
                            DateNavigator(
                                month.year.toString(),
                                { if (month.year > calendarYears.first) onSelectDay(selection.withMonth(month.minusYears(1)).day) },
                                { if (month.year < calendarYears.last) onSelectDay(selection.withMonth(month.plusYears(1)).day) },
                                onLabelClick = { chooseMonth = true },
                            )
                            CalendarLoadState(catalogs) { sources ->
                                val current = sources.filter { it.year == month.year }
                                if (current.isEmpty()) {
                                    InfoStrip(stringResource(R.string.cal_year_unavailable, month.year))
                                } else {
                                    current.forEach { source ->
                                        DetailRow(
                                            stringResource(if (source.bundled) R.string.cal_catalog_bundled else R.string.cal_catalog_local),
                                            source.sourceName,
                                        )
                                        SupportingText(
                                            stringResource(R.string.cal_import_checked, friendlyDate(source.verifiedOn, FormatStyle.MEDIUM)),
                                        )
                                    }
                                }
                            }
                            HolidayImportButton(model) { year ->
                                onSelectDay(selection.withMonth(YearMonth.of(year, month.month)).day)
                            }
                        }
                    }
                    item {
                        CalendarFilter(
                            query, { query = it }, holidayCategory, { holidayCategory = it },
                            EventCategory.holidayCategories.toList(),
                        )
                    }
                    val holidays = dateEvents.filter {
                        val details = it.event.details
                        details.category.isHolidayOrSpecialDay &&
                            (holidayCategory == null || holidayCategory == details.category) && details.matches(query)
                    }
                    item {
                        CalendarLoadState(window) {
                            if (holidays.isEmpty()) SupportingText(stringResource(R.string.cal_no_holidays))
                        }
                    }
                    items(holidays, key = { "${it.event.id}:${it.date}" }) { EventCard(it, { onOpen(it) }, attendance = attendance[it.event.id], rescheduled = it.event.id in rescheduled) }
                }
            }
        }
    }
}

@Composable
private fun SelectedDayHeader(day: LocalDate, count: Int) {
    Panel {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = MaterialTheme.shapes.medium,
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(day.format(DateTimeFormatter.ofPattern("EEE")), style = MaterialTheme.typography.labelMedium)
                    Text(day.format(DateTimeFormatter.ofPattern("d")), style = MaterialTheme.typography.titleLarge)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                SectionHeader(stringResource(R.string.cal_selected_day))
                SupportingText(friendlyDate(day))
                SupportingText(pluralStringResource(R.plurals.cal_event_count, count, count))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonthLegend(events: List<EventOccurrence>) {
    val entries = events.map { event ->
        val details = event.event.details
        (if (details.status == EventStatus.CANCELLED) R.string.cal_cancelled else details.category.style.label) to event.color
    }.distinct()
    if (entries.isNotEmpty()) {
        SupportingText(stringResource(R.string.cal_legend))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            entries.forEach { (label, color) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(8.dp).background(color.display(), CircleShape))
                    SupportingText(stringResource(label))
                }
            }
        }
    }
}

@Composable
internal fun <T> Flow<T>.calendarState(): State<Result<T>?> {
    val resultFlow = remember(this) { map { Result.success(it) }.catch { emit(Result.failure(it)) } }
    return resultFlow.collectAsStateWithLifecycle(initialValue = null)
}

@Composable
internal fun <T> CalendarLoadState(value: Result<T>?, content: @Composable (T) -> Unit) {
    when {
        value == null -> LoadingState()
        value.isFailure -> ErrorState(stringResource(R.string.cal_load_failed))
        else -> content(value.getOrThrow())
    }
}

@Composable
private fun CalendarFilter(
    query: String,
    onQuery: (String) -> Unit,
    category: EventCategory?,
    onCategory: (EventCategory?) -> Unit,
    options: List<EventCategory> = EventCategory.entries,
) {
    Panel {
        OutlinedTextField(
            query, onQuery, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.cal_search)) }, singleLine = true,
        )
        CalendarChoice(
            stringResource(R.string.cal_category), listOf(null) + options, category, onCategory,
        ) { stringResource(it?.style?.label ?: R.string.cal_all_categories) }
    }
}

@Composable
private fun HolidayImportButton(model: CalendarViewModel, onImported: (Int) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<HolidayCatalog?>(null) }
    var working by remember { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var failed by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            working = true
            message = null
            scope.launch {
                try {
                    pending = withContext(Dispatchers.IO) {
                        val input = context.contentResolver.openInputStream(uri) ?: error("Document is unavailable")
                        InputStreamReader(input, Charsets.UTF_8.newDecoder()).buffered().use(HolidayCatalogParser::parse)
                    }
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    failed = true
                    message = when (error) {
                        is HolidayFormatException -> if (error.line == 0) context.getString(R.string.cal_import_too_large)
                            else context.getString(R.string.cal_import_invalid, error.line)
                        else -> context.getString(R.string.cal_import_failed)
                    }
                } finally {
                    working = false
                }
            }
        }
    }
    SecondaryButton(
        stringResource(R.string.cal_import),
        { picker.launch(arrayOf("text/*", "application/octet-stream", "application/x-tab-separated-values")) },
        Modifier.fillMaxWidth(), R.drawable.ic_upload, enabled = !working,
    )
    if (working) LoadingState()
    message?.let { if (failed) ErrorState(it) else SupportingText(it) }
    pending?.let { catalog ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(stringResource(R.string.cal_import_title)) },
            text = {
                androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val entries = pluralStringResource(R.plurals.cal_import_entries, catalog.entries.size, catalog.entries.size)
                    Text(stringResource(R.string.cal_import_details, catalog.sourceName, catalog.year, entries))
                    SupportingText(catalog.sourceUrl)
                    SupportingText(stringResource(R.string.cal_import_explain))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    working = true
                    scope.launch {
                        try {
                            val result = model.import(catalog)
                            failed = result == CatalogResult.OLDER
                            message = when (result) {
                                CatalogResult.IMPORTED -> context.getString(R.string.cal_import_success, catalog.year)
                                CatalogResult.ALREADY_CURRENT -> context.getString(R.string.cal_import_same)
                                CatalogResult.OLDER -> context.getString(R.string.cal_import_older)
                            }
                            if (!failed) onImported(catalog.year)
                        } catch (error: Exception) {
                            if (error is CancellationException) throw error
                            failed = true
                            message = context.getString(R.string.cal_import_failed)
                        } finally {
                            working = false
                        }
                    }
                }) { Text(stringResource(R.string.cal_import_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}
