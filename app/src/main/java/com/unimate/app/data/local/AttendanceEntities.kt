package com.unimate.app.data.local

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import com.unimate.app.domain.reminder.Answers
import kotlinx.coroutines.flow.Flow

data class AttendanceSlot(
    val semesterId: Long,
    val moduleId: Long,
    val code: String,
    val title: String,
    val day: String,
    val originalDay: String,
    val start: String,
    val end: String,
    val timing: String,
    val kind: String,
    val mode: String,
    val room: String,
    val disposition: String,
)

@Entity(tableName = "attendance_history", indices = [Index(value = ["occurrenceId", "id"]), Index("semesterId")])
data class AttendanceRevision(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val occurrenceId: String,
    @Embedded val slot: AttendanceSlot,
    @Embedded val answers: Answers,
    val source: String,
    val recordedAt: Long,
)

@Dao
interface AttendanceDao {
    @Insert suspend fun append(record: AttendanceRevision)
    @Query("SELECT * FROM attendance_history WHERE id IN (SELECT MAX(id) FROM attendance_history GROUP BY occurrenceId)")
    fun latest(): Flow<List<AttendanceRevision>>
    @Query("SELECT * FROM attendance_history WHERE occurrenceId=:id ORDER BY id DESC")
    fun history(id: String): Flow<List<AttendanceRevision>>
    @Query("SELECT * FROM attendance_history WHERE occurrenceId=:id ORDER BY id DESC LIMIT 1")
    suspend fun last(id: String): AttendanceRevision?
}
