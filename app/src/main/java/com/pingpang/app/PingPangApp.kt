package com.pingpang.app

import android.app.Application
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.db.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class PingPangApp : Application() {
    @Volatile
    lateinit var database: AppDatabase
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        com.pingpang.app.ai.AppPrefs.purgeLegacyAiKeys(this)
        database = AppDatabase.build(this)
        runStartupHygiene()
    }

    /** 覆盖恢复或换机重载数据库实例 */
    fun reloadDatabase() {
        database = AppDatabase.reopen(this)
        runStartupHygiene()
    }

    /**
     * 启动数据自检与低版本回填：
     * - 静默回写旧打卡已关联视频的 VideoClip.linkedType/linkedId，消除历史假待办
     */
    private fun runStartupHygiene() {
        appScope.launch {
            runCatching {
                val db = database
                com.pingpang.app.data.ReferenceVideoSeeder.seedIfNeeded(this@PingPangApp, db)
                val sessions = db.trainingSessionDao().all()
                val videos = db.videoClipDao().all().associateBy { it.id }
                sessions.forEach { s ->
                    val linkedIds = JsonUtils.stringToList(s.videosJson).mapNotNull { it.toLongOrNull() }
                    linkedIds.forEach { vid ->
                        val clip = videos[vid]
                        if (clip != null && clip.linkedType == null) {
                            db.videoClipDao().update(
                                clip.copy(linkedType = "TRAINING", linkedId = s.id)
                            )
                        }
                    }
                }
                // 清洗早期版本归档中残留的「自评分」表述
                db.personalSummaryDao().all().forEach { summary ->
                    if (summary.content.contains("自评") || summary.statsSnapshot.contains("自评")) {
                        val cleanContent = JsonUtils.sanitizeLegacyRatingText(summary.content)
                        val cleanSnapshot = JsonUtils.sanitizeLegacyRatingText(summary.statsSnapshot)
                        if (cleanContent != summary.content || cleanSnapshot != summary.statsSnapshot) {
                            db.personalSummaryDao().update(
                                summary.copy(content = cleanContent, statsSnapshot = cleanSnapshot)
                            )
                        }
                    }
                }
                // 清理超过 2 小时的临时换机 zip 缓存，避免长期占用存储
                val transferDir = File(filesDir, "transfers")
                val cutoffMs = System.currentTimeMillis() - 2L * 60 * 60 * 1000
                transferDir.listFiles()?.forEach { f ->
                    if (f.isFile && f.lastModified() < cutoffMs) {
                        runCatching { f.delete() }
                    }
                }
            }
        }
    }
}
