package com.unimate.app.data.local

import androidx.room.AutoMigration
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "semesters")
data class SemesterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val start: String? = null,
    val end: String? = null,
    val zone: String? = null,
    val institution: String? = null,
    val faculty: String? = null,
    val batch: String? = null,
    val year: String? = null,
    @ColumnInfo(defaultValue="0") val active: Boolean = false,
    @ColumnInfo(defaultValue="0") val archived: Boolean = false,
)

@Dao
interface SemesterDao {
    @Query("SELECT * FROM semesters ORDER BY id DESC")
    fun observeSemesters(): Flow<List<SemesterEntity>>
}

@Database(
    entities = [SemesterEntity::class, HolidayCatalogEntity::class, CalendarEventEntity::class,
        VersionEntity::class,ModuleEntity::class,RuleEntity::class,OccurrenceEntity::class,OverrideEntity::class,
        LectureResponse::class, ReminderDelivery::class, AttendanceRevision::class, SignatureRevision::class],
    version = 7,
    autoMigrations = [AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5), AutoMigration(from = 5, to = 6), AutoMigration(from = 6, to = 7)],
    exportSchema = true,
)
abstract class UniMateDatabase : RoomDatabase() {
    abstract fun attendanceDao(): AttendanceDao
    abstract fun signatureDao(): SignatureDao
    abstract fun reminderDao(): ReminderDao
    abstract fun scheduleDao(): ScheduleDao
    abstract fun semesterDao(): SemesterDao
    abstract fun calendarDao(): CalendarDao
}
