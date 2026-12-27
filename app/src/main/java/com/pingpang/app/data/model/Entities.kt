package com.pingpang.app.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

fun newSyncUuid(): String = UUID.randomUUID().toString()

/** 阶段计划（如"三个月练好反手拧拉"） */
@Entity(tableName = "stage_plan")
data class StagePlan(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val goal: String,
    val startDate: String,      // yyyy-MM-dd
    val endDate: String,        // yyyy-MM-dd
    val weeklyTimes: Int,       // 每周训练次数
    val source: String,         // AI / MANUAL
    val status: String,         // ACTIVE / PAUSED / DONE / DRAFT
    val syncUuid: String = newSyncUuid(),
    val pausedAt: Long? = null,
    val deferredWeeks: Int = 0,
)

/** 周计划：隶属于某个阶段计划 */
@Entity(tableName = "week_plan", indices = [Index(value = ["stageId"])])
data class WeekPlan(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val stageId: Long,
    val weekNo: Int,
    val theme: String,
    /** 该周训练课内容列表 JSON：[{"type":"多球","content":"..."}] */
    val sessionsJson: String = "[]",
    val syncUuid: String = newSyncUuid(),
    val reviewedAt: Long? = null,
)

/** 单次训练课 / 训练记录 */
@Entity(
    tableName = "training_session",
    indices = [Index(value = ["date"]), Index(value = ["planId"])],
)
data class TrainingSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val planId: Long?,          // 关联阶段计划，可空（临时训练）
    val date: String,           // yyyy-MM-dd
    val type: String,           // MULTI_BALL / SINGLE_BALL / SERVE_RECEIVE
    val content: String,        // 训练内容描述
    val durationMin: Int,       // 训练时长（分钟）
    val completed: String,      // DONE / PARTIAL / SKIPPED
    val statsJson: String,      // 兼容旧量化数据 {groups, reps, hitRate, bestRally, buckets, hitCount, totalCount...}
    val notes: String,          // 问题与收获
    val photosJson: String,     // 照片路径数组 JSON
    val videosJson: String,     // 关联视频 id 数组 JSON
    val aiReviewJson: String = "",   // AI 复盘草稿（兼容旧单段文本 & 新四段结构）
    val syncUuid: String = newSyncUuid(),
    val source: String = "MANUAL",   // MANUAL / LIVE
    val gearId: Long? = null,        // 关联当时使用的器材组
    val cueText: String = "",        // 留给下次练前的一句话动作提示（Cue）
    val metricsJson: String = "{}",  // v3 乒乓球原生量纲扩展
)

/** 统一技术档案卡（v4 合并原 MySkill 与 SkillCard） */
@Entity(tableName = "skill_card")
data class SkillCard(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: String,       // 正手/反手/发球/接发球/台内/步法/特长
    val name: String,           // 如"反手拧拉"
    val keyPoints: String,      // 动作要点
    val progress: String,       // 入门/巩固/熟练/稳定
    val photosJson: String,     // 照片路径数组 JSON
    val problemsJson: String,   // 问题痛点数组 JSON [[q, a]]
    val syncUuid: String = newSyncUuid(),
    val role: String = "PRACTICE",   // STRENGTH(武器) / PRACTICE(主练) / WEAKNESS(短板)
    val topCue: String = "",         // 置顶练前口诀（同步显示到首页行动卡）
    val linkedVideoIdsJson: String = "[]", // 关联视频 id 数组，支持一键动作进化对比
    val updatedAt: Long = System.currentTimeMillis(),
)

/** 视频片段 */
@Entity(tableName = "video_clip", indices = [Index(value = ["date"])])
data class VideoClip(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val filePath: String,       // 应用私有目录内绝对路径
    val date: String,           // yyyy-MM-dd
    val source: String,         // RECORDED / IMPORTED
    val tagsJson: String,       // 标签数组 JSON
    val linkedType: String? = null,    // TRAINING / SKILL / MATCH
    val linkedId: Long? = null,
    val durationMs: Long,
    val thumbPath: String?,     // 缩略图路径
    val syncUuid: String = newSyncUuid(),
    val title: String = "",     // 易读标题（如"反手拧拉"）
    val isReference: Boolean = false, // true = 参考/教学视频，false = 我的视频
    val fps: Float = 30f,       // 帧率（用于精确逐帧）
    val anchorsJson: String = "[]",     // 触球点书签 JSON [{"label","ms"}]
    val annotationsJson: String = "[]", // 标注矢量 JSON
)

/** 比赛记录 */
@Entity(tableName = "match_record", indices = [Index(value = ["date"])])
data class MatchRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,           // yyyy-MM-dd
    val opponentTypeId: Long = 0L,   // 兼容旧字段
    val statsJson: String = "{}",    // 录像聚合或手动技战术数据
    val summary: String = "",        // 赛后总结
    val videosJson: String = "[]",   // 关联视频 id 数组 JSON
    val syncUuid: String = newSyncUuid(),
    val opponentId: Long? = null,    // 关联对手档案
    val opponentName: String = "",   // 冗余对手称呼（无档案也可极速记录）
    val gamesJson: String = "[]",    // 逐局比分 [{"me":11,"opp":9}]
    val result: String = "WIN",      // WIN / LOSE
    val loseTagsJson: String = "[]", // 定性失分/制胜标签
    val gearId: Long? = null,        // 当时使用的器材
    val ratingDelta: Int = 0,        // 本场自评分变化
    val ratingAfter: Int = 0,        // 赛后自评分
    val aiSummaryJson: String = "",  // AI 战术总结草稿
)

/** 旧版对手类型库（保留表结构确保 v1~v3 兼容） */
@Entity(tableName = "opponent_type")
data class OpponentType(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val notes: String,
    val tactics: String,
    val historyJson: String,
)

/** 旧版我的技术特长（保留表结构确保 v1~v3 兼容，v4 已自动融合至 skill_card） */
@Entity(tableName = "my_skill")
data class MySkill(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String,
    val updatedAt: Long = System.currentTimeMillis(),
)

/** 对手档案（含局间 3 行战术小抄 + 多选打法标签 + 估分 + 反馈） */
@Entity(tableName = "opponent")
data class Opponent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val skillsJson: String = "[]",
    val notes: String = "",
    val feedbackJson: String = "[]",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val syncUuid: String = newSyncUuid(),
    val tagsJson: String = "[]",     // 打法类型标签（左撇子/削球/长胶/生胶/弧圈...）
    val estRating: Int? = null,      // 对手估分（用于胜率预测与 Elo）
    val cheatSheet: String = "",     // 局间 3 行战术小抄（置顶大字显示）
)

/** 器材配置（底板 + 正反手胶皮独立服役寿命与拍照留档） */
@Entity(tableName = "gear")
data class Gear(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val syncUuid: String = newSyncUuid(),
    val name: String,           // 配置简称（如"主力拍 · 张继科ALC"）
    val blade: String,          // 底板
    val fhRubber: String,       // 正手胶皮
    val bhRubber: String,       // 反手胶皮
    val installedAt: String,    // yyyy-MM-dd 底板/整拍启用日期
    val fhInstalledAt: String = "", // 正手胶皮上胶日期
    val bhInstalledAt: String = "", // 反手胶皮上胶日期
    val isCurrent: Boolean = true,
    val note: String = "",
    val fhLifeHours: Int = 60,      // 正手预期寿命（小时）
    val bhLifeHours: Int = 80,      // 反手预期寿命（小时）
    val fhPhotosJson: String = "[]",// 正手胶皮拍照/留档照片路径数组 JSON
    val bhPhotosJson: String = "[]",// 反手胶皮拍照/留档照片路径数组 JSON
)

/** 视频回合片段（手动或声波检测标记） */
@Entity(tableName = "rally_clip", indices = [Index(value = ["videoId"])])
data class RallyClip(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val syncUuid: String = newSyncUuid(),
    val videoId: Long,
    val startMs: Long,
    val endMs: Long,
    val tag: String = "精彩球",
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

/** AI 周检讨记录 */
@Entity(tableName = "week_review", indices = [Index(value = ["stageId"])])
data class WeekReview(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val syncUuid: String = newSyncUuid(),
    val stageId: Long,
    val weekNo: Int,
    val generatedAt: Long = System.currentTimeMillis(),
    val rawJson: String,
    val adoptedAt: Long? = null,
)

/** 离线自评水平与 Elo 曲线历史 */
@Entity(tableName = "rating_history")
data class RatingHistory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val syncUuid: String = newSyncUuid(),
    val date: String,           // yyyy-MM-dd
    val matchId: Long? = null,  // null 表示初始自评/手动校准
    val delta: Int = 0,
    val scoreAfter: Int,
    val note: String = "",
)

/** 个人完整汇总历史留档（结合训练备注 + 比赛复盘生成的阶段成长诊断） */
@Entity(tableName = "personal_summary")
data class PersonalSummary(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val syncUuid: String = newSyncUuid(),
    val periodLabel: String,    // 近30天 / 近90天 / 今年 / 全部
    val dateRange: String,      // yyyy-MM-dd ~ yyyy-MM-dd
    val statsSnapshot: String,  // 当期数据摘要
    val content: String,        // AI 五段式个人完整汇总正文
    val createdAt: Long = System.currentTimeMillis(),
)
