package com.pingpang.app.ai

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * AI 能力服务（OpenAI 兼容协议）：
 * - 计划生成 / 四段式训练复盘 / AI 周检讨（可回写计划）/ 比赛战术总结 / 对手小抄 / 多轮 AI 顾问
 * - 所有输出仅为草稿，用户确认后入库；只发送文字摘要，视频与照片永不上传
 */
object AiPlanService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    data class Config(
        val baseUrl: String,
        val apiKey: String,
        val model: String,
    )

    data class WeekSuggestion(
        val type: String,        // THEME / ADD_SESSION
        val title: String,
        val detail: String,
        val sessionType: String = "MULTI_BALL",
    )

    data class WeekReviewDraft(
        val comment: String,
        val suggestions: List<WeekSuggestion>,
    )

    data class ChatMessage(val role: String, val content: String)

    fun configOrNull(context: Context): Config? {
        if (!AppPrefs.isAiConfigured(context)) return null
        return Config(
            baseUrl = AppPrefs.getAiBaseUrl(context),
            apiKey = AppPrefs.getAiApiKey(context),
            model = AppPrefs.getAiModel(context),
        )
    }

    /** 测试连接 */
    suspend fun testConnection(config: Config): String =
        chat(config, "你是乒乓球助手，请只回复：连接成功", "测试")

    /** 生成阶段计划草稿（严格 JSON） */
    suspend fun generateStagePlan(
        config: Config,
        goal: String,
        weeklyTimes: Int,
        types: String,
        level: String,
        totalWeeks: Int = 6,
    ): String = chat(
        config,
        systemPlanPrompt,
        "目标：$goal\n总周数：约 $totalWeeks 周\n每周训练次数：$weeklyTimes\n训练类型偏好：$types\n当前水平：$level",
    )

    /** 四段式结构化训练复盘（技术纠正/战术调整/训练安排/心理与节奏） */
    suspend fun generateReview(config: Config, sessionInfo: String): String =
        chat(config, systemReviewPrompt, "训练记录：\n$sessionInfo")

    /** AI 周检讨：返回可勾选写回下周计划的结构化建议 */
    suspend fun generateWeekReview(config: Config, weekSummary: String): WeekReviewDraft {
        val raw = chat(config, systemWeekReviewPrompt, weekSummary)
        return parseWeekReview(raw)
    }

    /** 比赛战术总结 */
    suspend fun generateMatchSummary(config: Config, matchInfo: String): String =
        chat(config, systemMatchPrompt, matchInfo)

    /** 对手应对战术 + 3 行局间小抄 */
    suspend fun generateTactics(
        config: Config,
        mySkills: List<Pair<String, String>>,
        opponentName: String,
        opponentSkills: List<Pair<String, String>>,
        opponentNotes: String,
        feedbacks: List<Pair<String, String>>,
    ): String {
        val my = mySkills.joinToString("\n") { (n, d) -> "- $n：$d" }.ifBlank { "- （未填写）" }
        val opp = opponentSkills.joinToString("\n") { (n, d) -> "- $n：$d" }.ifBlank { "- （未填写）" }
        val fb = feedbacks.joinToString("\n") { (d, c) -> "- $d：$c" }.ifBlank { "- （暂无）" }
        val user = buildString {
            append("我的技术档案：\n$my\n\n")
            append("对手（$opponentName）特点：\n$opp\n\n")
            if (opponentNotes.isNotBlank()) append("对手备注：$opponentNotes\n\n")
            append("历史交手反馈：\n$fb")
        }
        return chat(config, systemTacticsPrompt, user)
    }

    /** 多轮对话式 AI 训练顾问（注入可控本地上下文） */
    suspend fun chatWithCoach(
        config: Config,
        localContext: String,
        history: List<ChatMessage>,
    ): String = withContext(Dispatchers.IO) {
        val messages = JSONArray()
        messages.put(
            JSONObject()
                .put("role", "system")
                .put(
                    "content",
                    "你是一名资深乒乓球私人教练。以下是该球友的本机训练上下文（仅文字摘要），" +
                        "请结合真实数据给出具体、克制、可直接上台执行的建议（每次 250 字以内，避免空话）：\n\n$localContext"
                )
        )
        history.takeLast(8).forEach { msg ->
            messages.put(JSONObject().put("role", msg.role).put("content", msg.content))
        }
        executeChatRequest(config, messages)
    }

    private fun parseWeekReview(raw: String): WeekReviewDraft {
        val cleaned = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        return try {
            val obj = JSONObject(cleaned)
            val comment = obj.optString("weekComment").ifBlank { raw }
            val arr = obj.optJSONArray("suggestions")
            val list = mutableListOf<WeekSuggestion>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val s = arr.optJSONObject(i) ?: continue
                    list += WeekSuggestion(
                        type = s.optString("type", "ADD_SESSION"),
                        title = s.optString("title", "训练调整"),
                        detail = s.optString("detail", ""),
                        sessionType = s.optString("sessionType", "MULTI_BALL"),
                    )
                }
            }
            WeekReviewDraft(comment, list)
        } catch (_: Exception) {
            WeekReviewDraft(raw, emptyList())
        }
    }

    private val systemPlanPrompt = """
        你是一名专业乒乓球教练。请根据球员目标制定一份阶段训练计划。
        输出必须是严格的 JSON，不要输出其他文字或代码围栏。格式：
        {"title":"计划标题","weeks":[{"week":1,"theme":"本周主题","sessions":[{"type":"多球","content":"具体训练内容"}]}]}
        要求：每周训练次数不超过用户要求；每周至少 1 次训练；训练内容具体可执行。
    """.trimIndent()

    private val systemReviewPrompt = """
        你是一名专业乒乓球教练。请根据本次训练记录输出简洁复盘（250 字以内），必须包含四部分：
        1. 技术纠正（具体动作细节）
        2. 战术调整（落点/线路衔接）
        3. 训练安排（下次练什么、练几筐/几组）
        4. 心理与节奏（呼吸、还原与盯球）
    """.trimIndent()

    private val systemWeekReviewPrompt = """
        你是一名乒乓球教练，请根据球友本周训练汇总输出严格 JSON（不要代码围栏）：
        {"weekComment":"100字以内本周评价","suggestions":[{"type":"THEME","title":"修改下周主题","detail":"建议的新主题名","sessionType":"MULTI_BALL"},{"type":"ADD_SESSION","title":"下周补充训练课","detail":"具体训练内容（如：多球反手拧拉衔接 6 筐）","sessionType":"MULTI_BALL"}]}
        suggestions 给出 2-3 条具体可执行的下周调整建议。
    """.trimIndent()

    private val systemMatchPrompt = """
        你是一名乒乓球战术分析师。请根据本场比赛局分、定性失分标签与对手特点，给出 220 字以内简洁复盘：
        1. 胜负关键点
        2. 下一场再打他的 3 条直接对策
        3. 建议下周针对性加练的 1 项训练
    """.trimIndent()

    private val systemTacticsPrompt = """
        你是一名专业乒乓球教练兼战术分析师。请结合双方特点与交手反馈给出简洁应对方案（260 字以内）：
        最前面先给出【局间3行小抄】（用 ① ② ③ 开头，每行不超过 18 字，局间换边一眼看完），
        再分点简述发接发策略与相持落点建议。
    """.trimIndent()

    private suspend fun chat(config: Config, system: String, user: String): String =
        withContext(Dispatchers.IO) {
            val messages = JSONArray()
                .put(JSONObject().put("role", "system").put("content", system))
                .put(JSONObject().put("role", "user").put("content", user))
            executeChatRequest(config, messages)
        }

    private fun executeChatRequest(config: Config, messages: JSONArray): String {
        val body = JSONObject()
            .put("model", config.model)
            .put("messages", messages)
            .put("temperature", 0.6)
            .put("stream", false)

        val request = Request.Builder()
            .url(config.baseUrl)
            .header("Authorization", "Bearer ${config.apiKey}")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("AI 请求失败：HTTP ${response.code}")
            }
            val json = JSONObject(response.body?.string() ?: error("空响应"))
            return json.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
        }
    }
}
