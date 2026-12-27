package com.pingpang.app.ai

import android.content.Context

/**
 * 本地轻量偏好存储（仅保留更新检查时间戳；启动时自动清理早期版本的遗留 AI 键值）。
 */
object AppPrefs {

    private const val NAME = "pingpang_prefs"
    private const val KEY_LAST_CHECK_TIME = "last_check_time"

    private fun prefs(context: Context) =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    /** 清理旧版本遗留的任何 AI 配置键值 */
    fun purgeLegacyAiKeys(context: Context) {
        val sp = prefs(context)
        val legacyKeys = listOf("ai_base_url", "ai_api_key", "ai_api_key_enc", "ai_model", "ai_source")
        if (legacyKeys.any { sp.contains(it) }) {
            sp.edit().apply {
                legacyKeys.forEach { remove(it) }
            }.apply()
        }
    }

    /** 上次检查更新的时间戳，避免频繁请求 GitHub */
    fun lastCheckTime(context: Context): Long =
        prefs(context).getLong(KEY_LAST_CHECK_TIME, 0L)

    fun setLastCheckTime(context: Context, time: Long) {
        prefs(context).edit().putLong(KEY_LAST_CHECK_TIME, time).apply()
    }
}
