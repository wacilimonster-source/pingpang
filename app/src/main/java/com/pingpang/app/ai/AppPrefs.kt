package com.pingpang.app.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 本地键值存储：AI 配置（Keystore 加密）、更新检查时间戳等。
 *
 * 安全策略：
 * - 不在源码或安装包中内置任何 API Key。
 * - 用户填写的 API Key 使用 Android Keystore (AES-256-GCM) 加密后落盘，不存明文。
 * - 自动兼容旧版本（v0.01~v0.04）：首次读取时将旧版明文自定义 Key 迁移至加密存储并清除明文；
 *   若旧版处于已废弃的 BUILTIN 状态则安全回落为未配置。
 */
object AppPrefs {

    private const val NAME = "pingpang_prefs"
    private const val KEY_AI_BASE_URL = "ai_base_url"
    private const val KEY_AI_MODEL = "ai_model"
    private const val KEY_AI_API_KEY_ENC = "ai_api_key_enc"
    private const val KEY_LEGACY_API_KEY = "ai_api_key"
    private const val KEY_LEGACY_AI_SOURCE = "ai_source"
    private const val KEY_LAST_CHECK_TIME = "last_check_time"

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "pingpang_ai_key_aes_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    /** 常用 OpenAI 兼容服务商预设（仅填充地址与推荐模型，不含密钥） */
    data class AiPreset(
        val id: String,
        val label: String,
        val baseUrl: String,
        val defaultModel: String,
    )

    val AI_PRESETS: List<AiPreset> = listOf(
        AiPreset(
            id = "deepseek",
            label = "DeepSeek",
            baseUrl = "https://api.deepseek.com/v1/chat/completions",
            defaultModel = "deepseek-chat",
        ),
        AiPreset(
            id = "qwen",
            label = "通义千问",
            baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions",
            defaultModel = "qwen-plus",
        ),
        AiPreset(
            id = "zhipu",
            label = "智谱 GLM",
            baseUrl = "https://open.bigmodel.cn/api/paas/v4/chat/completions",
            defaultModel = "glm-4-flash",
        ),
        AiPreset(
            id = "opencode",
            label = "OpenCode",
            baseUrl = "https://opencode.ai/zen/go/v1/chat/completions",
            defaultModel = "mimo-v2.5",
        ),
    )

    private fun prefs(context: Context) =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    /** 清理 v0.04 已废弃的 BUILTIN 状态并完成明文 Key 迁移 */
    private fun migrateIfNeeded(context: Context) {
        val sp = prefs(context)
        if (sp.contains(KEY_LEGACY_AI_SOURCE)) {
            sp.edit().remove(KEY_LEGACY_AI_SOURCE).apply()
        }
        val legacyPlain = sp.getString(KEY_LEGACY_API_KEY, null)
        if (!legacyPlain.isNullOrBlank()) {
            val enc = encryptSecret(legacyPlain)
            sp.edit().apply {
                if (enc != null) putString(KEY_AI_API_KEY_ENC, enc)
                remove(KEY_LEGACY_API_KEY)
            }.apply()
        } else if (sp.contains(KEY_LEGACY_API_KEY)) {
            sp.edit().remove(KEY_LEGACY_API_KEY).apply()
        }
    }

    fun getAiBaseUrl(context: Context): String {
        migrateIfNeeded(context)
        return prefs(context).getString(KEY_AI_BASE_URL, "") ?: ""
    }

    fun getAiApiKey(context: Context): String {
        migrateIfNeeded(context)
        val enc = prefs(context).getString(KEY_AI_API_KEY_ENC, null) ?: return ""
        val plain = decryptSecret(enc)
        if (plain == null) {
            // 换机恢复或系统密钥失效时静默清理坏密文，避免崩溃
            prefs(context).edit().remove(KEY_AI_API_KEY_ENC).apply()
            return ""
        }
        return plain
    }

    fun getAiModel(context: Context): String {
        migrateIfNeeded(context)
        return prefs(context).getString(KEY_AI_MODEL, "") ?: ""
    }

    /** 保存用户自定义 AI 配置（API Key 经 Keystore 加密存储，同时清除任何历史明文键） */
    fun setAiConfig(context: Context, baseUrl: String, apiKey: String, model: String): Boolean {
        val encrypted = encryptSecret(apiKey) ?: return false
        prefs(context).edit()
            .putString(KEY_AI_BASE_URL, baseUrl)
            .putString(KEY_AI_API_KEY_ENC, encrypted)
            .putString(KEY_AI_MODEL, model)
            .remove(KEY_LEGACY_API_KEY)
            .remove(KEY_LEGACY_AI_SOURCE)
            .apply()
        return true
    }

    /** 清除已保存的 AI 配置 */
    fun clearAiConfig(context: Context) {
        prefs(context).edit()
            .remove(KEY_AI_BASE_URL)
            .remove(KEY_AI_API_KEY_ENC)
            .remove(KEY_AI_MODEL)
            .remove(KEY_LEGACY_API_KEY)
            .remove(KEY_LEGACY_AI_SOURCE)
            .apply()
    }

    /** AI 是否已完整配置 */
    fun isAiConfigured(context: Context): Boolean =
        getAiBaseUrl(context).isNotBlank() &&
            getAiApiKey(context).isNotBlank() &&
            getAiModel(context).isNotBlank()

    fun currentAiLabel(context: Context): String =
        if (isAiConfigured(context)) getAiModel(context) else "未配置"

    /** 上次检查更新的时间戳，避免频繁请求 GitHub */
    fun lastCheckTime(context: Context): Long =
        prefs(context).getLong(KEY_LAST_CHECK_TIME, 0L)

    fun setLastCheckTime(context: Context, time: Long) {
        prefs(context).edit().putLong(KEY_LAST_CHECK_TIME, time).apply()
    }

    // ---------- Android Keystore AES-256-GCM 加解密 ----------

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encryptSecret(plain: String): String? = try {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val body = Base64.encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        "$iv:$body"
    } catch (_: Exception) {
        null
    }

    private fun decryptSecret(encoded: String): String? {
        return try {
            val parts = encoded.split(":", limit = 2)
            if (parts.size != 2) return null
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val key = keyStore.getKey(KEY_ALIAS, null) as? SecretKey ?: return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val body = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(body), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }
}
