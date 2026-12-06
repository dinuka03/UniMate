package com.unimate.app.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "holiday_catalogs", indices = [Index("year")])
data class HolidayCatalogEntity(
    @PrimaryKey val key: String,
    val year: Int,
    val sourceName: String,
    val sourceUrl: String,
    val verifiedDay: Long,
    val bundled: Boolean,
)

@Entity(
    tableName = "calendar_events",
    foreignKeys = [
        ForeignKey(entity = ModuleEntity::class, parentColumns = ["moduleId"], childColumns = ["taskModuleId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(entity = SemesterEntity::class, parentColumns = ["id"], childColumns = ["semesterId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(entity = HolidayCatalogEntity::class, parentColumns = ["key"], childColumns = ["catalogKey"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("semesterId"), Index("catalogKey"), Index(value = ["startDay", "lastDay"]), Index("taskModuleId"), Index("taskStatus", "endDay")],
)
data class CalendarEventEntity(
    @PrimaryKey val id: String,
    val title: String,
    val category: String,
    val description: String,
    val startDay: Long,
    val endDay: Long,
    val lastDay: Long,
    val allDay: Boolean,
    val startMinute: Int?,
    val endMinute: Int?,
    val frequency: String,
    val repeatUntilDay: Long?,
    val status: String,
    val lectureImpact: String,
    val lectureException: String,
    val reminderMinutes: Int?,
    val semesterId: Long?,
    val catalogKey: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val taskStatus: String? = null,
    val taskPriority: String? = null,
    val taskModuleId: Long? = null,
    val taskNotes: String? = null,
    val taskCompletedAt: Long? = null,
    val taskOffsets: String? = null,
)

@Dao
interface CalendarDao {
    @Query("SELECT * FROM calendar_events WHERE taskStatus IS NOT NULL ORDER BY endDay, endMinute, title")
    fun observeTasks(): Flow<List<CalendarEventEntity>>
    @Query("SELECT * FROM calendar_events WHERE startDay <= :through AND lastDay >= :from ORDER BY startDay, startMinute, title")
    fun observeWindow(from: Long, through: Long): Flow<List<CalendarEventEntity>>

    @Query("SELECT * FROM calendar_events ORDER BY startDay, startMinute, title")
    fun observeSaved(): Flow<List<CalendarEventEntity>>

    @Query("SELECT * FROM calendar_events WHERE id = :id")
    fun observeEvent(id: String): Flow<CalendarEventEntity?>

    @Query("SELECT * FROM calendar_events WHERE id = :id")
    suspend fun event(id: String): CalendarEventEntity?

    @Insert suspend fun insert(event: CalendarEventEntity)
    @Update suspend fun update(event: CalendarEventEntity): Int

    @Query("DELETE FROM calendar_events WHERE id = :id AND catalogKey IS NULL")
    suspend fun deleteLocalEvent(id: String): Int

    @Query("SELECT * FROM holiday_catalogs ORDER BY year, sourceName")
    fun observeCatalogs(): Flow<List<HolidayCatalogEntity>>

    @Query("SELECT * FROM holiday_catalogs WHERE `key` = :key")
    suspend fun catalog(key: String): HolidayCatalogEntity?

    @Upsert suspend fun upsertCatalog(catalog: HolidayCatalogEntity)

    @Query("SELECT * FROM calendar_events WHERE catalogKey = :key")
    suspend fun catalogEvents(key: String): List<CalendarEventEntity>

    @Query("DELETE FROM calendar_events WHERE catalogKey = :key AND id NOT IN (:keep)")
    suspend fun deleteMissingHolidays(key: String, keep: List<String>)

    @Upsert suspend fun upsertEntries(entries: List<CalendarEventEntity>)
}
