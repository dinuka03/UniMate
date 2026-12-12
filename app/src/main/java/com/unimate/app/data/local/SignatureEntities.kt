package com.unimate.app.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

enum class SignatureStatus { SIGNED, NOT_SIGNED, PENDING, NOT_APPLICABLE }

// Audit entries outlive schedule revisions that remove or replace an occurrence.
@Entity(tableName = "signature_history", indices = [Index(value = ["occurrenceId", "id"])])
data class SignatureRevision(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val occurrenceId: String,
    val versionId: Long,
    val timing: String,
    val status: SignatureStatus,
    val correction: Boolean,
    val note: String,
    val recordedAt: Long,
)

@Dao
interface SignatureDao {
    @Insert suspend fun append(revision: SignatureRevision)

    @Query("SELECT COUNT(*) FROM signature_history")
    fun observeRevisionCount(): Flow<Int>

    @Query("SELECT * FROM signature_history WHERE id IN (SELECT MAX(id) FROM signature_history GROUP BY occurrenceId)")
    suspend fun latest(): List<SignatureRevision>

    @Query("SELECT * FROM signature_history WHERE occurrenceId=:occurrenceId ORDER BY id DESC LIMIT 1")
    suspend fun latest(occurrenceId: String): SignatureRevision?

    @Query("SELECT * FROM signature_history WHERE occurrenceId=:occurrenceId ORDER BY id DESC")
    fun history(occurrenceId: String): Flow<List<SignatureRevision>>
}
