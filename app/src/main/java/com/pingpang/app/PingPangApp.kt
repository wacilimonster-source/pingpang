package com.pingpang.app

import android.app.Application
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.db.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PingPangApp : Application() {
    @Volatile
    lateinit var database: AppDatabase
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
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
            }
        }
    }
}
