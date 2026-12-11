package com.unimate.app.data.local

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import com.unimate.app.domain.reminder.Answers
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "lecture_responses")
data class LectureResponse(
    @PrimaryKey val occurrenceId: String,
    val timing: String,
    @Embedded val answers: Answers = Answers(),
    val updated: Long,
)

@Entity(tableName = "reminder_deliveries", indices = [Index("occurrenceId"), Index("updated")])
data class ReminderDelivery(
    @PrimaryKey val key: String,
    val occurrenceId: String?,
    val title: String,
    val kind: String,
    val scheduled: Long,
    val attempts: Int = 0,
    val lastAttempt: Long? = null,
    val snoozedUntil: Long? = null,
    val status: String = "Pending",
    val updated: Long,
)

@Dao
interface ReminderDao {
    @Query("SELECT * FROM lecture_responses") suspend fun responses(): List<LectureResponse>
    @Query("SELECT * FROM lecture_responses WHERE availability='cancelled'")
    suspend fun cancelledResponses(): List<LectureResponse>
    @Query("SELECT * FROM lecture_responses") fun observeResponses(): Flow<List<LectureResponse>>
    @Query("SELECT * FROM lecture_responses r WHERE NOT EXISTS (SELECT 1 FROM attendance_history h WHERE h.occurrenceId=r.occurrenceId)")
    suspend fun unauditedResponses(): List<LectureResponse>
    @Query("SELECT * FROM lecture_responses WHERE occurrenceId=:id") suspend fun response(id: String): LectureResponse?
    @Upsert suspend fun saveResponse(row: LectureResponse)
    @Query("SELECT * FROM reminder_deliveries WHERE updated >= :since OR occurrenceId IS NOT NULL OR (kind='Risk' AND status='Completed')")
    suspend fun deliveries(since: Long): List<ReminderDelivery>
    @Query("SELECT * FROM reminder_deliveries WHERE `key`=:key") suspend fun delivery(key: String): ReminderDelivery?
    @Query("SELECT * FROM reminder_deliveries ORDER BY updated DESC LIMIT 200") fun history(): Flow<List<ReminderDelivery>>
    @Upsert suspend fun save(row: ReminderDelivery)
}
