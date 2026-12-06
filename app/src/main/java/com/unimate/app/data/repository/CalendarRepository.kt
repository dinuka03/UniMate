package com.unimate.app.data.repository

import androidx.room.withTransaction
import com.unimate.app.data.local.CalendarEventEntity
import com.unimate.app.data.local.HolidayCatalogEntity
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.domain.calendar.AcademicTask
import com.unimate.app.domain.calendar.TaskPriority
import com.unimate.app.domain.calendar.TaskStatus
import com.unimate.app.domain.calendar.academicTaskCategories
import com.unimate.app.domain.calendar.CalendarEvent
import com.unimate.app.domain.calendar.EventCategory
import com.unimate.app.domain.calendar.EventDetails
import com.unimate.app.domain.calendar.EventStatus
import com.unimate.app.domain.calendar.HolidayCatalog
import com.unimate.app.domain.calendar.HolidaySource
import com.unimate.app.domain.calendar.LectureImpact
import com.unimate.app.domain.calendar.RepeatFrequency
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class CatalogResult { IMPORTED, ALREADY_CURRENT, OLDER }

class CalendarRepository(private val database: UniMateDatabase) {
    private val dao = database.calendarDao()

    fun observeWindow(from: LocalDate, through: LocalDate) =
        dao.observeWindow(from.toEpochDay(), through.toEpochDay()).map { events -> events.map { it.toDomain() } }

    fun observeSaved() = dao.observeSaved().map { events -> events.map { it.toDomain() } }
    fun observeEvent(id: String) = dao.observeEvent(id).map { it?.toDomain() }
    fun observeCatalogs(): Flow<List<HolidaySource>> = dao.observeCatalogs().map { sources ->
        sources.map {
            HolidaySource(it.key, it.year, it.sourceName, it.sourceUrl, LocalDate.ofEpochDay(it.verifiedDay), it.bundled)
        }
    }

    fun observeTasks() = dao.observeTasks().map { events -> events.map { it.toDomain() } }
    val taskModules = database.scheduleDao().observeModules()

    suspend fun saveTask(details: EventDetails, task: AcademicTask, id: String? = null): String {
        require(details.category in academicTaskCategories && task.status != TaskStatus.Overdue)
        require(details.frequency == RepeatFrequency.NONE)
        require(task.reminderOffsets.size <= 10 && task.reminderOffsets.all { it in 0..525_600 })
        return save(details.copy(
            reminderMinutes = null,
            status = if (task.status == TaskStatus.Cancelled) EventStatus.CANCELLED else EventStatus.SCHEDULED,
        ), id, task)
    }

    suspend fun save(details: EventDetails, id: String? = null): String = save(details, id, null)

    private suspend fun save(details: EventDetails, id: String?, task: AcademicTask?): String {
        val normalized = details.normalized()
        require(normalized.validationError() == null)
        return database.withTransaction {
            val now = System.currentTimeMillis()
            task?.moduleId?.let {
                require(database.scheduleDao().moduleById(it)?.semesterId == normalized.semesterId &&
                    normalized.semesterId != null)
            }
            if (id == null) {
                val newId = UUID.randomUUID().toString()
                dao.insert(normalized.toEntity(newId, now, now).withTask(task, null, now))
                newId
            } else {
                val existing = checkNotNull(dao.event(id))
                check(existing.catalogKey == null)
                check((existing.taskStatus == null) == (task == null))
                check(dao.update(normalized.toEntity(id, existing.createdAt, now).withTask(task, existing, now)) == 1)
                id
            }
        }
    }

    suspend fun delete(id: String): Boolean = dao.deleteLocalEvent(id) == 1

    suspend fun importCatalog(catalog: HolidayCatalog, bundled: Boolean = false): CatalogResult =
        database.withTransaction {
            val current = dao.catalog(catalog.key)
            val verifiedDay = catalog.verifiedOn.toEpochDay()
            if (current != null && verifiedDay < current.verifiedDay) return@withTransaction CatalogResult.OLDER
            val existing = dao.catalogEvents(catalog.key).associateBy { it.id }
            val now = System.currentTimeMillis()
            val metadata = HolidayCatalogEntity(
                catalog.key, catalog.year, catalog.sourceName, catalog.sourceUrl, verifiedDay, bundled,
            )
            val entries = catalog.entries.map { entry ->
                val id = catalog.eventId(entry)
                val old = existing[id]
                val candidate = entry.details.toEntity(id, old?.createdAt ?: now, old?.updatedAt ?: now, catalog.key)
                if (old == candidate) candidate else candidate.copy(updatedAt = now)
            }
            // A repeated file keeps its existing provenance and timestamps.
            if (current?.copy(bundled = bundled) == metadata && entries.size == existing.size &&
                entries.all { existing[it.id] == it }
            ) return@withTransaction CatalogResult.ALREADY_CURRENT
            if (bundled && current != null && verifiedDay == current.verifiedDay) {
                return@withTransaction CatalogResult.ALREADY_CURRENT
            }
            dao.upsertCatalog(metadata)
            dao.deleteMissingHolidays(catalog.key, entries.map { it.id })
            dao.upsertEntries(entries)
            CatalogResult.IMPORTED
        }
}

private fun EventDetails.toEntity(id: String, createdAt: Long, updatedAt: Long, catalogKey: String? = null) =
    CalendarEventEntity(
        id = id,
        title = title,
        category = category.name,
        description = description,
        startDay = startDate.toEpochDay(),
        endDay = endDate.toEpochDay(),
        lastDay = lastPossibleDay.toEpochDay(),
        allDay = allDay,
        startMinute = startTime?.let { it.hour * 60 + it.minute },
        endMinute = endTime?.let { it.hour * 60 + it.minute },
        frequency = frequency.name,
        repeatUntilDay = repeatUntil?.toEpochDay(),
        status = status.name,
        lectureImpact = lectureImpact.name,
        lectureException = lectureException,
        reminderMinutes = reminderMinutes,
        semesterId = semesterId,
        catalogKey = catalogKey,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

private fun CalendarEventEntity.withTask(task: AcademicTask?, previous: CalendarEventEntity?, now: Long) =
    if (task == null) this else copy(
        taskStatus = task.status.name,
        taskPriority = task.priority.name,
        taskModuleId = task.moduleId,
        taskNotes = task.notes.trim(),
        taskCompletedAt = if (task.status == TaskStatus.Completed) previous?.taskCompletedAt ?: now else null,
        taskOffsets = task.reminderOffsets.distinct().sorted().joinToString(","),
    )

private fun CalendarEventEntity.toDomain() = CalendarEvent(
    id = id,
    details = EventDetails(
        title = title,
        startDate = LocalDate.ofEpochDay(startDay),
        endDate = LocalDate.ofEpochDay(endDay),
        category = EventCategory.valueOf(category),
        description = description,
        allDay = allDay,
        startTime = startMinute?.let { LocalTime.of(it / 60, it % 60) },
        endTime = endMinute?.let { LocalTime.of(it / 60, it % 60) },
        frequency = RepeatFrequency.valueOf(frequency),
        repeatUntil = repeatUntilDay?.let(LocalDate::ofEpochDay),
        status = EventStatus.valueOf(status),
        lectureImpact = LectureImpact.valueOf(lectureImpact),
        lectureException = lectureException,
        reminderMinutes = reminderMinutes,
        semesterId = semesterId,
    ),
    catalogKey = catalogKey,
    createdAt = createdAt,
    updatedAt = updatedAt,
    task = taskStatus?.let {
        AcademicTask(TaskStatus.valueOf(it), TaskPriority.valueOf(requireNotNull(taskPriority)),
            taskModuleId, taskNotes.orEmpty(), taskCompletedAt,
            taskOffsets.orEmpty().split(',').mapNotNull(String::toIntOrNull))
    },
)
