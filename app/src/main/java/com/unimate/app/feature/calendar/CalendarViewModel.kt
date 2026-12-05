package com.unimate.app.feature.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.unimate.app.data.repository.CalendarRepository
import com.unimate.app.domain.calendar.CalendarEvent
import com.unimate.app.domain.calendar.EventCategory
import com.unimate.app.domain.calendar.EventDetails
import com.unimate.app.domain.calendar.HolidayCatalog
import com.unimate.app.domain.calendar.HolidaySource
import com.unimate.app.domain.calendar.occurrences
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class CalendarViewModel(
    private val repository: CalendarRepository,
    loadBundled: suspend () -> List<HolidayCatalog>,
) : ViewModel() {
    private val _seedFailed = MutableStateFlow(false)
    val seedFailed = _seedFailed.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                loadBundled().forEach { repository.importCatalog(it, bundled = true) }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _seedFailed.value = true
            }
        }
    }

    val savedEvents = repository.observeSaved()
    val catalogs: Flow<List<HolidaySource>> = repository.observeCatalogs()

    fun event(id: String) = repository.observeEvent(id)
    fun window(from: LocalDate, through: LocalDate) = repository.observeWindow(from, through).map { events ->
        events.asSequence().flatMap { it.occurrences(from, through) }.sortedWith(
            compareBy({ it.date }, { it.event.details.startTime }, { it.event.details.title }),
        ).toList()
    }.flowOn(Dispatchers.Default)

    suspend fun save(details: EventDetails, id: String?) = repository.save(details, id)
    suspend fun delete(id: String) = repository.delete(id)
    suspend fun import(catalog: HolidayCatalog) = repository.importCatalog(catalog)
}

data class CalendarSelection(val day: LocalDate) {
    val month: YearMonth get() = YearMonth.from(day)
    fun moveMonth(delta: Long) = withMonth(month.plusMonths(delta))
    fun withMonth(newMonth: YearMonth) = CalendarSelection(newMonth.atDay(day.dayOfMonth.coerceAtMost(newMonth.lengthOfMonth())))
}

internal fun filterEvents(events: List<CalendarEvent>, query: String, category: EventCategory?) =
    events.filter { (category == null || it.details.category == category) && it.details.matches(query) }

internal fun EventDetails.matches(query: String): Boolean {
    val term = query.trim()
    return title.contains(term, ignoreCase = true) || description.contains(term, ignoreCase = true)
}
