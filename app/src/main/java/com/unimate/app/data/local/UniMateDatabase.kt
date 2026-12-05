package com.unimate.app.data.local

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
)

@Dao
interface SemesterDao {
    @Query("SELECT * FROM semesters ORDER BY id DESC")
    fun observeSemesters(): Flow<List<SemesterEntity>>
}

@Database(
    entities = [SemesterEntity::class, HolidayCatalogEntity::class, CalendarEventEntity::class],
    version = 2,
    exportSchema = true,
)
abstract class UniMateDatabase : RoomDatabase() {
    abstract fun semesterDao(): SemesterDao
    abstract fun calendarDao(): CalendarDao
}
