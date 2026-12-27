package com.pingpang.app.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.pingpang.app.data.model.Gear
import com.pingpang.app.data.model.MatchRecord
import com.pingpang.app.data.model.MySkill
import com.pingpang.app.data.model.Opponent
import com.pingpang.app.data.model.OpponentType
import com.pingpang.app.data.model.PersonalSummary
import com.pingpang.app.data.model.RallyClip
import com.pingpang.app.data.model.RatingHistory
import com.pingpang.app.data.model.SkillCard
import com.pingpang.app.data.model.StagePlan
import com.pingpang.app.data.model.TrainingSession
import com.pingpang.app.data.model.VideoClip
import com.pingpang.app.data.model.WeekPlan
import com.pingpang.app.data.model.WeekReview
import kotlinx.coroutines.flow.Flow

@Dao
interface StagePlanDao {
    @Insert suspend fun insert(plan: StagePlan): Long
    @Update suspend fun update(plan: StagePlan)
    @Delete suspend fun delete(plan: StagePlan)
    @Query("SELECT * FROM stage_plan WHERE id = :id")
    suspend fun getById(id: Long): StagePlan?
    @Query("SELECT * FROM stage_plan")
    suspend fun all(): List<StagePlan>
    @Query("DELETE FROM stage_plan WHERE id = :id")
    suspend fun deleteById(id: Long)
    @Query("SELECT * FROM stage_plan WHERE status != 'DONE' ORDER BY startDate DESC")
    fun observeActive(): Flow<List<StagePlan>>
    @Query("SELECT * FROM stage_plan ORDER BY startDate DESC")
    fun observeAll(): Flow<List<StagePlan>>
    @Query("SELECT * FROM stage_plan WHERE status = 'DONE' ORDER BY endDate DESC")
    fun observeDone(): Flow<List<StagePlan>>
    @Query("SELECT * FROM stage_plan WHERE id = :id")
    fun observeById(id: Long): Flow<StagePlan?>
}

@Dao
interface WeekPlanDao {
    @Insert suspend fun insert(plan: WeekPlan): Long
    @Insert suspend fun insertAll(plans: List<WeekPlan>)
    @Update suspend fun update(plan: WeekPlan)
    @Query("SELECT * FROM week_plan")
    suspend fun all(): List<WeekPlan>
    @Query("SELECT * FROM week_plan WHERE stageId = :stageId ORDER BY weekNo")
    suspend fun forStage(stageId: Long): List<WeekPlan>
    @Query("SELECT * FROM week_plan WHERE stageId = :stageId ORDER BY weekNo")
    fun observeForStage(stageId: Long): Flow<List<WeekPlan>>
    @Query("DELETE FROM week_plan WHERE stageId = :stageId")
    suspend fun deleteByStage(stageId: Long)
}

@Dao
interface TrainingSessionDao {
    @Insert suspend fun insert(session: TrainingSession): Long
    @Update suspend fun update(session: TrainingSession)
    @Query("SELECT * FROM training_session WHERE id = :id")
    suspend fun getById(id: Long): TrainingSession?
    @Query("SELECT * FROM training_session WHERE id = :id")
    fun observeById(id: Long): Flow<TrainingSession?>
    @Query("SELECT * FROM training_session ORDER BY date DESC, id DESC")
    fun observeAll(): Flow<List<TrainingSession>>
    @Query("SELECT * FROM training_session WHERE date = :date ORDER BY id DESC")
    fun observeByDate(date: String): Flow<List<TrainingSession>>
    @Query("SELECT * FROM training_session WHERE planId = :planId ORDER BY date DESC")
    suspend fun forPlan(planId: Long): List<TrainingSession>
    @Query("SELECT * FROM training_session WHERE content = :content ORDER BY date DESC, id DESC LIMIT 1")
    suspend fun latestByContent(content: String): TrainingSession?
    @Query("SELECT * FROM training_session WHERE content = :content ORDER BY date DESC, id DESC")
    suspend fun byContent(content: String): List<TrainingSession>
    @Query("SELECT * FROM training_session ORDER BY date DESC, id DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<TrainingSession>
    @Query("SELECT * FROM training_session")
    suspend fun all(): List<TrainingSession>
    @Query("DELETE FROM training_session WHERE id = :id")
    suspend fun deleteById(id: Long)
    @Query("DELETE FROM training_session WHERE planId = :planId")
    suspend fun deleteByPlan(planId: Long)

    data class MonthStat(val cnt: Int, val mins: Int)
    @Query("SELECT COUNT(*) AS cnt, COALESCE(SUM(durationMin),0) AS mins FROM training_session WHERE date >= :startDate")
    fun observeSinceDate(startDate: String): Flow<MonthStat>

    data class DateMinutes(val date: String, val mins: Int)
    @Query("SELECT date, SUM(durationMin) AS mins FROM training_session WHERE date >= :startDate GROUP BY date")
    fun observeDateMinutes(startDate: String): Flow<List<DateMinutes>>

    data class TypeCount(val type: String, val cnt: Int)
    @Query("SELECT type, COUNT(*) AS cnt FROM training_session GROUP BY type")
    fun observeTypeCounts(): Flow<List<TypeCount>>

    data class CompletionStat(val done: Int, val partial: Int, val skipped: Int)
    @Query("SELECT SUM(CASE WHEN completed='DONE' THEN 1 ELSE 0 END) AS done, SUM(CASE WHEN completed='PARTIAL' THEN 1 ELSE 0 END) AS partial, SUM(CASE WHEN completed='SKIPPED' THEN 1 ELSE 0 END) AS skipped FROM training_session WHERE date >= :startDate")
    fun observeCompletion(startDate: String): Flow<CompletionStat>

    @Query("SELECT DISTINCT date FROM training_session ORDER BY date DESC")
    fun observeDistinctDates(): Flow<List<String>>
}

@Dao
interface SkillCardDao {
    @Insert suspend fun insert(card: SkillCard): Long
    @Update suspend fun update(card: SkillCard)
    @Delete suspend fun delete(card: SkillCard)
    @Query("SELECT * FROM skill_card WHERE id = :id")
    suspend fun getById(id: Long): SkillCard?
    @Query("SELECT * FROM skill_card WHERE id = :id")
    fun observeById(id: Long): Flow<SkillCard?>
    @Query("SELECT * FROM skill_card ORDER BY updatedAt DESC, id DESC")
    fun observeAll(): Flow<List<SkillCard>>
    @Query("SELECT * FROM skill_card")
    suspend fun all(): List<SkillCard>
}

@Dao
interface VideoClipDao {
    @Insert suspend fun insert(clip: VideoClip): Long
    @Update suspend fun update(clip: VideoClip)
    @Delete suspend fun delete(clip: VideoClip)
    @Query("SELECT * FROM video_clip WHERE id = :id")
    suspend fun getById(id: Long): VideoClip?
    @Query("SELECT * FROM video_clip WHERE id = :id")
    fun observeById(id: Long): Flow<VideoClip?>
    @Query("SELECT * FROM video_clip ORDER BY date DESC, id DESC")
    fun observeAll(): Flow<List<VideoClip>>
    @Query("SELECT * FROM video_clip")
    suspend fun all(): List<VideoClip>
}

@Dao
interface MatchRecordDao {
    @Insert suspend fun insert(record: MatchRecord): Long
    @Update suspend fun update(record: MatchRecord)
    @Delete suspend fun delete(record: MatchRecord)
    @Query("SELECT * FROM match_record WHERE id = :id")
    suspend fun getById(id: Long): MatchRecord?
    @Query("SELECT * FROM match_record WHERE id = :id")
    fun observeById(id: Long): Flow<MatchRecord?>
    @Query("SELECT * FROM match_record ORDER BY date DESC, id DESC")
    fun observeAll(): Flow<List<MatchRecord>>
    @Query("SELECT * FROM match_record WHERE opponentId = :opponentId ORDER BY date DESC, id DESC")
    fun observeForOpponent(opponentId: Long): Flow<List<MatchRecord>>
    @Query("SELECT * FROM match_record")
    suspend fun all(): List<MatchRecord>
}

@Dao
interface OpponentTypeDao {
    @Insert suspend fun insert(type: OpponentType): Long
    @Query("SELECT * FROM opponent_type ORDER BY id")
    fun observeAll(): Flow<List<OpponentType>>
    @Query("SELECT * FROM opponent_type")
    suspend fun all(): List<OpponentType>
}

@Dao
interface MySkillDao {
    @Insert suspend fun insert(skill: MySkill): Long
    @Update suspend fun update(skill: MySkill)
    @Delete suspend fun delete(skill: MySkill)
    @Query("SELECT * FROM my_skill ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<MySkill>>
    @Query("SELECT * FROM my_skill")
    suspend fun all(): List<MySkill>
}

@Dao
interface OpponentDao {
    @Insert suspend fun insert(opponent: Opponent): Long
    @Update suspend fun update(opponent: Opponent)
    @Delete suspend fun delete(opponent: Opponent)
    @Query("SELECT * FROM opponent ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<Opponent>>
    @Query("SELECT * FROM opponent WHERE id = :id")
    fun observeById(id: Long): Flow<Opponent?>
    @Query("SELECT * FROM opponent WHERE id = :id")
    suspend fun getById(id: Long): Opponent?
    @Query("SELECT * FROM opponent")
    suspend fun all(): List<Opponent>
}

@Dao
interface GearDao {
    @Insert suspend fun insert(gear: Gear): Long
    @Update suspend fun update(gear: Gear)
    @Delete suspend fun delete(gear: Gear)
    @Query("SELECT * FROM gear ORDER BY isCurrent DESC, installedAt DESC, id DESC")
    fun observeAll(): Flow<List<Gear>>
    @Query("SELECT * FROM gear WHERE isCurrent = 1 LIMIT 1")
    fun observeCurrent(): Flow<Gear?>
    @Query("SELECT * FROM gear WHERE isCurrent = 1 LIMIT 1")
    suspend fun getCurrent(): Gear?
    @Query("UPDATE gear SET isCurrent = 0")
    suspend fun clearCurrent()
    @Query("SELECT * FROM gear")
    suspend fun all(): List<Gear>
}

@Dao
interface RallyClipDao {
    @Insert suspend fun insert(clip: RallyClip): Long
    @Delete suspend fun delete(clip: RallyClip)
    @Query("SELECT * FROM rally_clip WHERE videoId = :videoId ORDER BY startMs")
    fun observeForVideo(videoId: Long): Flow<List<RallyClip>>
    @Query("DELETE FROM rally_clip WHERE videoId = :videoId")
    suspend fun deleteForVideo(videoId: Long)
    @Query("SELECT * FROM rally_clip")
    suspend fun all(): List<RallyClip>
}

@Dao
interface WeekReviewDao {
    @Insert suspend fun insert(review: WeekReview): Long
    @Update suspend fun update(review: WeekReview)
    @Query("SELECT * FROM week_review WHERE stageId = :stageId AND weekNo = :weekNo ORDER BY generatedAt DESC LIMIT 1")
    suspend fun latestFor(stageId: Long, weekNo: Int): WeekReview?
    @Query("SELECT * FROM week_review")
    suspend fun all(): List<WeekReview>
}

@Dao
interface RatingHistoryDao {
    @Insert suspend fun insert(item: RatingHistory): Long
    @Delete suspend fun delete(item: RatingHistory)
    @Query("SELECT * FROM rating_history ORDER BY date ASC, id ASC")
    fun observeAll(): Flow<List<RatingHistory>>
    @Query("SELECT * FROM rating_history ORDER BY id DESC LIMIT 1")
    fun observeLatest(): Flow<RatingHistory?>
    @Query("SELECT * FROM rating_history ORDER BY id DESC LIMIT 1")
    suspend fun getLatest(): RatingHistory?
    @Query("SELECT * FROM rating_history")
    suspend fun all(): List<RatingHistory>
}

@Dao
interface PersonalSummaryDao {
    @Insert suspend fun insert(item: PersonalSummary): Long
    @Update suspend fun update(item: PersonalSummary)
    @Delete suspend fun delete(item: PersonalSummary)
    @Query("SELECT * FROM personal_summary ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<PersonalSummary>>
    @Query("SELECT * FROM personal_summary ORDER BY createdAt DESC LIMIT 1")
    fun observeLatest(): Flow<PersonalSummary?>
    @Query("SELECT * FROM personal_summary")
    suspend fun all(): List<PersonalSummary>
}
