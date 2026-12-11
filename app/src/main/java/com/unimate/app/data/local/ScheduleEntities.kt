package com.unimate.app.data.local

import androidx.room.*
import com.unimate.app.domain.timetable.SessionRule
import kotlinx.coroutines.flow.Flow

@Entity(tableName="timetable_versions", foreignKeys=[ForeignKey(entity=SemesterEntity::class,
    parentColumns=["id"],childColumns=["semesterId"],onDelete=ForeignKey.CASCADE)],indices=[Index("semesterId")])
data class VersionEntity(@PrimaryKey(autoGenerate=true) val id: Long=0, val semesterId: Long,
    val effective: String, val source: String, val label: String, val createdAt: Long,
    val semesterStart: String, val semesterEnd: String)

@Entity(tableName="modules", foreignKeys=[ForeignKey(entity=SemesterEntity::class,parentColumns=["id"],
    childColumns=["semesterId"],onDelete=ForeignKey.CASCADE)],indices=[Index(value=["semesterId","code"],unique=true)])
data class ModuleEntity(@PrimaryKey(autoGenerate=true) val moduleId: Long=0,val semesterId: Long,val code: String)

@Entity(tableName="session_rules",primaryKeys=["versionId","ruleId"],foreignKeys=[
    ForeignKey(entity=VersionEntity::class,parentColumns=["id"],childColumns=["versionId"],onDelete=ForeignKey.CASCADE),
    ForeignKey(entity=ModuleEntity::class,parentColumns=["moduleId"],childColumns=["moduleId"])],indices=[Index("moduleId")])
data class RuleEntity(val versionId: Long,val moduleId: Long,@Embedded val rule: SessionRule)

@Entity(tableName="lecture_occurrences",foreignKeys=[ForeignKey(entity=RuleEntity::class,
    parentColumns=["versionId","ruleId"],childColumns=["versionId","ruleId"],onDelete=ForeignKey.CASCADE)],
    indices=[Index(value=["versionId","ruleId"]), Index("originalDay")])
data class OccurrenceEntity(@PrimaryKey val occurrenceId: String,val versionId: Long,val ruleId: String,val originalDay: String)

@Entity(tableName="schedule_overrides",foreignKeys=[ForeignKey(entity=SemesterEntity::class,parentColumns=["id"],
    childColumns=["semesterId"],onDelete=ForeignKey.CASCADE)],indices=[Index("semesterId")])
data class OverrideEntity(@PrimaryKey val occurrenceId: String,val semesterId: Long,val day: String,
    val newStart: String,val newEnd: String,val delivery: String,val cancelled: Boolean,val note: String)

data class ScheduledRow(val occurrenceId: String,val semesterId: Long,val originalDay: String,@Embedded val rule: SessionRule,
    val changedDay: String?,val newStart: String?,val newEnd: String?,val delivery: String?,val cancelled: Boolean?,val note: String?,val moduleId: Long = 0,
    val versionId: Long = 0)

private const val SCHEDULE_ROWS =
    "SELECT o.occurrenceId,v.semesterId,o.originalDay,r.*,x.day AS changedDay,x.newStart,x.newEnd,x.delivery,x.cancelled,x.note " +
        "FROM lecture_occurrences o JOIN session_rules r ON r.versionId=o.versionId AND r.ruleId=o.ruleId " +
        "JOIN timetable_versions v ON v.id=r.versionId LEFT JOIN schedule_overrides x ON x.occurrenceId=o.occurrenceId " +
        "WHERE (:id IS NULL OR v.semesterId=:id)"

@Dao
interface ScheduleDao {
    @Insert suspend fun insertSemester(row: SemesterEntity): Long
    @Query("SELECT id FROM semesters WHERE name=:name COLLATE NOCASE AND start=:start AND end=:end LIMIT 1")
    suspend fun matchingSemester(name: String,start: String,end: String): Long?
    @Update suspend fun updateSemester(row: SemesterEntity)
    @Query("SELECT * FROM semesters WHERE id=:id") suspend fun semester(id: Long): SemesterEntity?
    @Query("UPDATE semesters SET active=0 WHERE active=1") suspend fun deactivate()
    @Query("SELECT * FROM timetable_versions WHERE semesterId=:id ORDER BY id DESC") suspend fun versions(id: Long): List<VersionEntity>
    @Insert suspend fun insertVersion(row: VersionEntity): Long
    @Query("SELECT * FROM modules ORDER BY code")
    fun observeModules(): Flow<List<ModuleEntity>>
    @Query("SELECT * FROM modules WHERE moduleId = :id")
    suspend fun moduleById(id: Long): ModuleEntity?
    @Insert(onConflict=OnConflictStrategy.IGNORE) suspend fun insertModule(row: ModuleEntity): Long
    @Query("SELECT moduleId FROM modules WHERE semesterId=:id AND code=:code") suspend fun module(id: Long,code: String): Long
    @Insert suspend fun rules(rows: List<RuleEntity>)
    @Query("SELECT * FROM session_rules WHERE versionId=:id ORDER BY weekday,start,code") suspend fun rules(id: Long): List<RuleEntity>
    @Query("DELETE FROM lecture_occurrences WHERE originalDay >= :from AND versionId IN (SELECT id FROM timetable_versions WHERE semesterId=:id) " +
        "AND occurrenceId NOT IN (SELECT occurrenceId FROM schedule_overrides WHERE semesterId=:id AND day < :from) " +
        "AND occurrenceId NOT IN (SELECT occurrenceId FROM lecture_responses WHERE availability='on' AND actual IN ('yes','no')) " +
        "AND COALESCE((SELECT day || 'T' || newStart FROM schedule_overrides x WHERE x.occurrenceId=lecture_occurrences.occurrenceId), " +
        "originalDay || 'T' || (SELECT start FROM session_rules r WHERE r.versionId=lecture_occurrences.versionId AND r.ruleId=lecture_occurrences.ruleId)) > :cutoff")
    suspend fun clearFuture(id: Long, from: String, cutoff: String)
    @Insert(onConflict=OnConflictStrategy.IGNORE) suspend fun occurrences(rows: List<OccurrenceEntity>)
    @Upsert suspend fun saveOverride(row: OverrideEntity)
    @RewriteQueriesToDropUnusedColumns
    @Query(SCHEDULE_ROWS + " ORDER BY COALESCE(x.day,o.originalDay),COALESCE(x.newStart,r.start),r.code")
    fun schedule(id: Long?): Flow<List<ScheduledRow>>

    @RewriteQueriesToDropUnusedColumns
    @Query(SCHEDULE_ROWS + " AND (:occurrenceId IS NULL OR o.occurrenceId=:occurrenceId)")
    suspend fun currentRows(id: Long?, occurrenceId: String?): List<ScheduledRow>
}
