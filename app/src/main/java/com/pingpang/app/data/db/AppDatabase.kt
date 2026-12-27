package com.pingpang.app.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** v1→v2：训练记录增加 AI 复盘草稿字段，并为高频查询列建索引 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE training_session ADD COLUMN aiReviewJson TEXT NOT NULL DEFAULT ''")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_training_session_date ON training_session(date)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_training_session_planId ON training_session(planId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_week_plan_stageId ON week_plan(stageId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_video_clip_date ON video_clip(date)")
    }
}

/** v2→v3：新增「我的技术特长」与「对手档案」表 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS my_skill (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "name TEXT NOT NULL, " +
                "description TEXT NOT NULL, " +
                "updatedAt INTEGER NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS opponent (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "name TEXT NOT NULL, " +
                "skillsJson TEXT NOT NULL, " +
                "notes TEXT NOT NULL, " +
                "feedbackJson TEXT NOT NULL, " +
                "createdAt INTEGER NOT NULL, " +
                "updatedAt INTEGER NOT NULL)"
        )
    }
}

/**
 * v3→v4（v3.0 极简重构无损迁移）：
 * - 所有既有表只增带 DEFAULT 的列，零破坏性变更
 * - 自动将旧 my_skill 融合至 skill_card（去重）
 * - 新增 gear / rally_clip / week_review / rating_history
 * - 为所有既有行补齐确定性 syncUuid，支持跨手机去重合并
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // stage_plan
        db.execSQL("ALTER TABLE stage_plan ADD COLUMN syncUuid TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE stage_plan ADD COLUMN pausedAt INTEGER")
        db.execSQL("ALTER TABLE stage_plan ADD COLUMN deferredWeeks INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE stage_plan SET syncUuid = 'sp-' || id || '-' || startDate WHERE syncUuid = ''")

        // week_plan
        db.execSQL("ALTER TABLE week_plan ADD COLUMN syncUuid TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE week_plan ADD COLUMN reviewedAt INTEGER")
        db.execSQL("UPDATE week_plan SET syncUuid = 'wp-' || stageId || '-' || weekNo WHERE syncUuid = ''")

        // training_session
        db.execSQL("ALTER TABLE training_session ADD COLUMN syncUuid TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE training_session ADD COLUMN source TEXT NOT NULL DEFAULT 'MANUAL'")
        db.execSQL("ALTER TABLE training_session ADD COLUMN gearId INTEGER")
        db.execSQL("ALTER TABLE training_session ADD COLUMN cueText TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE training_session ADD COLUMN metricsJson TEXT NOT NULL DEFAULT '{}'")
        db.execSQL("UPDATE training_session SET syncUuid = 'ts-' || id || '-' || date WHERE syncUuid = ''")

        // skill_card
        db.execSQL("ALTER TABLE skill_card ADD COLUMN syncUuid TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE skill_card ADD COLUMN role TEXT NOT NULL DEFAULT 'PRACTICE'")
        db.execSQL("ALTER TABLE skill_card ADD COLUMN topCue TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE skill_card ADD COLUMN linkedVideoIdsJson TEXT NOT NULL DEFAULT '[]'")
        db.execSQL("ALTER TABLE skill_card ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE skill_card SET syncUuid = 'sc-' || id || '-' || name WHERE syncUuid = ''")

        // 无损融合旧 my_skill → skill_card（按名称去重）
        db.execSQL(
            """
            INSERT INTO skill_card (category, name, keyPoints, progress, photosJson, problemsJson, syncUuid, role, topCue, linkedVideoIdsJson, updatedAt)
            SELECT '特长', ms.name, ms.description, '熟练', '[]', '[]', 'ms-' || ms.id || '-' || ms.name, 'STRENGTH', '', '[]', ms.updatedAt
            FROM my_skill ms
            WHERE NOT EXISTS (SELECT 1 FROM skill_card sc WHERE sc.name = ms.name)
            """.trimIndent()
        )

        // video_clip
        db.execSQL("ALTER TABLE video_clip ADD COLUMN syncUuid TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE video_clip ADD COLUMN title TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE video_clip ADD COLUMN isReference INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE video_clip ADD COLUMN fps REAL NOT NULL DEFAULT 30.0")
        db.execSQL("ALTER TABLE video_clip ADD COLUMN anchorsJson TEXT NOT NULL DEFAULT '[]'")
        db.execSQL("ALTER TABLE video_clip ADD COLUMN annotationsJson TEXT NOT NULL DEFAULT '[]'")
        db.execSQL("UPDATE video_clip SET syncUuid = 'vc-' || id || '-' || date || '-' || durationMs WHERE syncUuid = ''")

        // match_record
        db.execSQL("ALTER TABLE match_record ADD COLUMN syncUuid TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE match_record ADD COLUMN opponentId INTEGER")
        db.execSQL("ALTER TABLE match_record ADD COLUMN opponentName TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE match_record ADD COLUMN gamesJson TEXT NOT NULL DEFAULT '[]'")
        db.execSQL("ALTER TABLE match_record ADD COLUMN result TEXT NOT NULL DEFAULT 'WIN'")
        db.execSQL("ALTER TABLE match_record ADD COLUMN loseTagsJson TEXT NOT NULL DEFAULT '[]'")
        db.execSQL("ALTER TABLE match_record ADD COLUMN gearId INTEGER")
        db.execSQL("ALTER TABLE match_record ADD COLUMN ratingDelta INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE match_record ADD COLUMN ratingAfter INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE match_record ADD COLUMN aiSummaryJson TEXT NOT NULL DEFAULT ''")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_match_record_date ON match_record(date)")
        db.execSQL("UPDATE match_record SET syncUuid = 'mr-' || id || '-' || date WHERE syncUuid = ''")

        // opponent
        db.execSQL("ALTER TABLE opponent ADD COLUMN syncUuid TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE opponent ADD COLUMN tagsJson TEXT NOT NULL DEFAULT '[]'")
        db.execSQL("ALTER TABLE opponent ADD COLUMN estRating INTEGER")
        db.execSQL("ALTER TABLE opponent ADD COLUMN cheatSheet TEXT NOT NULL DEFAULT ''")
        db.execSQL("UPDATE opponent SET syncUuid = 'op-' || id || '-' || name WHERE syncUuid = ''")

        // 新表：gear
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS gear (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                syncUuid TEXT NOT NULL,
                name TEXT NOT NULL,
                blade TEXT NOT NULL,
                fhRubber TEXT NOT NULL,
                bhRubber TEXT NOT NULL,
                installedAt TEXT NOT NULL,
                fhInstalledAt TEXT NOT NULL,
                bhInstalledAt TEXT NOT NULL,
                isCurrent INTEGER NOT NULL,
                note TEXT NOT NULL
            )
            """.trimIndent()
        )

        // 新表：rally_clip
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS rally_clip (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                syncUuid TEXT NOT NULL,
                videoId INTEGER NOT NULL,
                startMs INTEGER NOT NULL,
                endMs INTEGER NOT NULL,
                tag TEXT NOT NULL,
                note TEXT NOT NULL,
                createdAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_rally_clip_videoId ON rally_clip(videoId)")

        // 新表：week_review
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS week_review (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                syncUuid TEXT NOT NULL,
                stageId INTEGER NOT NULL,
                weekNo INTEGER NOT NULL,
                generatedAt INTEGER NOT NULL,
                rawJson TEXT NOT NULL,
                adoptedAt INTEGER
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_week_review_stageId ON week_review(stageId)")

        // 新表：rating_history
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS rating_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                syncUuid TEXT NOT NULL,
                date TEXT NOT NULL,
                matchId INTEGER,
                delta INTEGER NOT NULL,
                scoreAfter INTEGER NOT NULL,
                note TEXT NOT NULL
            )
            """.trimIndent()
        )
    }
}

/** v4→v5：新增 personal_summary（个人完整汇总历史留档表） */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS personal_summary (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                syncUuid TEXT NOT NULL,
                periodLabel TEXT NOT NULL,
                dateRange TEXT NOT NULL,
                statsSnapshot TEXT NOT NULL,
                content TEXT NOT NULL,
                createdAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }
}

/** v5→v6：Gear 器材表支持正/反手胶皮独立寿命阈值与拍照留档 */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE gear ADD COLUMN fhLifeHours INTEGER NOT NULL DEFAULT 60")
        db.execSQL("ALTER TABLE gear ADD COLUMN bhLifeHours INTEGER NOT NULL DEFAULT 80")
        db.execSQL("ALTER TABLE gear ADD COLUMN fhPhotosJson TEXT NOT NULL DEFAULT '[]'")
        db.execSQL("ALTER TABLE gear ADD COLUMN bhPhotosJson TEXT NOT NULL DEFAULT '[]'")
    }
}

@Database(
    entities = [
        StagePlan::class,
        WeekPlan::class,
        TrainingSession::class,
        SkillCard::class,
        VideoClip::class,
        MatchRecord::class,
        OpponentType::class,
        MySkill::class,
        Opponent::class,
        Gear::class,
        RallyClip::class,
        WeekReview::class,
        RatingHistory::class,
        PersonalSummary::class,
    ],
    version = 6,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun stagePlanDao(): StagePlanDao
    abstract fun weekPlanDao(): WeekPlanDao
    abstract fun trainingSessionDao(): TrainingSessionDao
    abstract fun skillCardDao(): SkillCardDao
    abstract fun videoClipDao(): VideoClipDao
    abstract fun matchRecordDao(): MatchRecordDao
    abstract fun opponentTypeDao(): OpponentTypeDao
    abstract fun mySkillDao(): MySkillDao
    abstract fun opponentDao(): OpponentDao
    abstract fun gearDao(): GearDao
    abstract fun rallyClipDao(): RallyClipDao
    abstract fun weekReviewDao(): WeekReviewDao
    abstract fun ratingHistoryDao(): RatingHistoryDao
    abstract fun personalSummaryDao(): PersonalSummaryDao

    companion object {
        const val DB_NAME = "pingpang.db"
        const val CURRENT_SCHEMA_VERSION = 6

        @Volatile
        private var instance: AppDatabase? = null

        fun build(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: run {
                    recoverCorruptDatabase(context)
                    snapshotBeforeUpgradeIfNeeded(context)
                    Room.databaseBuilder(
                        context.applicationContext,
                        AppDatabase::class.java,
                        DB_NAME,
                    )
                        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                        .build()
                        .also { instance = it }
                }
            }

        /** 覆盖恢复后重建连接 */
        fun reopen(context: Context): AppDatabase = synchronized(this) {
            runCatching { instance?.close() }
            instance = null
            build(context)
        }

        /** 临时打开指定路径的数据库并自动跑完低版本迁移（供换机/旧备份导入使用） */
        fun openAtPath(context: Context, dbFile: File): AppDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                dbFile.absolutePath,
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                .build()

        /** 低版本（v1~v3）升级到 v4 前静默保存快照，确保任何极端机型都可回滚 */
        private fun snapshotBeforeUpgradeIfNeeded(context: Context) {
            val dbFile = context.getDatabasePath(DB_NAME)
            if (!dbFile.exists()) return
            try {
                var userVersion = 0
                SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
                    .use { db ->
                        db.rawQuery("PRAGMA user_version", null).use { c ->
                            if (c.moveToFirst()) userVersion = c.getInt(0)
                        }
                        if (userVersion in 1 until CURRENT_SCHEMA_VERSION) {
                            db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { c -> c.moveToFirst() }
                        }
                    }
                if (userVersion in 1 until CURRENT_SCHEMA_VERSION) {
                    val backupDir = File(context.filesDir, "backups").apply { mkdirs() }
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                    val snap = File(backupDir, "pingpang_pre_v${CURRENT_SCHEMA_VERSION}_from_v${userVersion}_$stamp.db.bak")
                    dbFile.copyTo(snap, overwrite = true)
                }
            } catch (_: Exception) {
            }
        }

        private fun recoverCorruptDatabase(context: Context) {
            val dbFile = context.getDatabasePath(DB_NAME)
            if (!dbFile.exists()) return
            var healthy: Boolean
            try {
                SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
                    .use { db ->
                        db.rawQuery("PRAGMA quick_check(1)", null).use { c ->
                            healthy = c.moveToFirst() && c.getString(0) == "ok"
                        }
                    }
            } catch (_: Exception) {
                healthy = false
            }
            if (healthy) return

            try {
                val backupDir = File(context.filesDir, "backups").apply { mkdirs() }
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val backup = File(backupDir, "pingpang_$stamp.db.corrupt")
                dbFile.copyTo(backup, overwrite = true)
                dbFile.delete()
                File(dbFile.absolutePath + "-wal").let { if (it.exists()) it.delete() }
                File(dbFile.absolutePath + "-shm").let { if (it.exists()) it.delete() }
            } catch (_: Exception) {
            }
        }
    }
}
