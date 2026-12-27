package com.pingpang.app.data

import org.json.JSONArray
import org.json.JSONObject

/** 简单 JSON 序列化工具（100% 兼容旧版 v1~v3 格式，并扩展 v3.0 比赛/锚点/标注/周检讨） */
object JsonUtils {

    data class GameScore(val me: Int, val opp: Int)
    data class VideoAnchor(val label: String, val ms: Long)
    data class AnnotationStroke(
        val kind: String,        // LINE / ANGLE
        val points: List<Pair<Float, Float>>, // 归一化坐标 0..1
        val colorHex: Long = 0xFFE85D2AL,
    )

    fun listToString(items: List<String>): String {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        return arr.toString()
    }

    fun stringToList(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotEmpty() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** 问题痛点 / 执行反馈 [[q,a]] */
    fun problemsToString(problems: List<Pair<String, String>>): String {
        val arr = JSONArray()
        problems.forEach { (q, a) ->
            arr.put(JSONArray().put(q).put(a))
        }
        return arr.toString()
    }

    fun stringToProblems(json: String?): List<Pair<String, String>> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { i ->
                val item = arr.optJSONArray(i) ?: return@mapNotNull null
                item.optString(0) to item.optString(1)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** 训练量化数据 map（兼容旧版 groups/reps/hitRate 与新版 buckets/bestRally/hitCount/totalCount） */
    fun statsToString(stats: Map<String, Int>): String {
        val obj = JSONObject()
        stats.forEach { (k, v) -> obj.put(k, v) }
        return obj.toString()
    }

    fun stringToStats(json: String?): Map<String, Int> {
        if (json.isNullOrBlank()) return emptyMap()
        return try {
            val obj = JSONObject(json)
            val keys = obj.keys()
            val map = LinkedHashMap<String, Int>()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = obj.optInt(k, 0)
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /** 将训练量化指标格式化为易读中文摘要（修复旧版直接输出英文 key 的问题） */
    fun formatStatsChinese(durationMin: Int, statsJson: String?): String {
        val stats = stringToStats(statsJson)
        val parts = mutableListOf<String>()
        if (durationMin > 0) parts += "${durationMin}分钟"
        stats["buckets"]?.takeIf { it > 0 }?.let { parts += "${it}筐" }
        stats["groups"]?.takeIf { it > 0 }?.let { parts += "${it}组" }
        stats["reps"]?.takeIf { it > 0 }?.let { parts += "${it}次" }
        stats["bestRally"]?.takeIf { it > 0 }?.let { parts += "最高连打${it}板" }
        val hit = stats["hitCount"]
        val total = stats["totalCount"]
        if (hit != null && total != null && total > 0) {
            parts += "达标 ${hit}/${total}"
        }
        stats["hitRate"]?.takeIf { it > 0 }?.let { parts += "稳定度 ${it}%" }
        return parts.joinToString(" · ")
    }

    /** 周计划训练课 [{type, content}] → (type, content) 列表 */
    fun sessionsFromJson(json: String?): List<Pair<String, String>> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                (obj.optString("type") to obj.optString("content")).takeIf { it.second.isNotBlank() }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun sessionsToJson(sessions: List<Pair<String, String>>): String {
        val arr = JSONArray()
        sessions.forEach { (t, c) ->
            arr.put(JSONObject().put("type", t).put("content", c))
        }
        return arr.toString()
    }

    /** AI 复盘草稿序列化 */
    fun aiReviewToJson(content: String, generatedAt: Long = System.currentTimeMillis()): String =
        JSONObject()
            .put("content", content)
            .put("generatedAt", generatedAt)
            .toString()

    /** 解析 AI 复盘草稿正文（兼容旧版与新版），无效 JSON 或空草稿返回 null */
    fun aiReviewContent(json: String?): String? {
        if (json.isNullOrBlank()) return null
        return try {
            JSONObject(json).optString("content").takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    /** 逐局比分序列化 */
    fun gamesToJson(games: List<GameScore>): String {
        val arr = JSONArray()
        games.forEach { g -> arr.put(JSONObject().put("me", g.me).put("opp", g.opp)) }
        return arr.toString()
    }

    fun gamesFromJson(json: String?): List<GameScore> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                GameScore(obj.optInt("me", 0), obj.optInt("opp", 0))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** 视频触球点锚点书签 */
    fun anchorsToJson(anchors: List<VideoAnchor>): String {
        val arr = JSONArray()
        anchors.forEach { a -> arr.put(JSONObject().put("label", a.label).put("ms", a.ms)) }
        return arr.toString()
    }

    fun anchorsFromJson(json: String?): List<VideoAnchor> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                VideoAnchor(obj.optString("label", "触球"), obj.optLong("ms", 0L))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** 比对标注矢量序列化（归一化坐标 0..1） */
    fun annotationsToJson(strokes: List<AnnotationStroke>): String {
        val arr = JSONArray()
        strokes.forEach { s ->
            val pts = JSONArray()
            s.points.forEach { (x, y) ->
                pts.put(JSONArray().put(x.toDouble()).put(y.toDouble()))
            }
            arr.put(
                JSONObject()
                    .put("kind", s.kind)
                    .put("color", s.colorHex)
                    .put("points", pts)
            )
        }
        return arr.toString()
    }

    private val legacyRatingClauseRegex = Regex("[，,、·；;\\s]*[^，,。；;：:\\n]*自评(?:分)?[^，,。；;\\n]*")

    /** 清洗早期版本归档中遗留的「自评分/本地自评」分句，保留其余真实训练与比赛记录内容 */
    fun sanitizeLegacyRatingText(raw: String): String {
        if (!raw.contains("自评")) return raw
        return raw.lines().joinToString("\n") { line ->
            if (!line.contains("自评")) {
                line
            } else {
                line.replace(legacyRatingClauseRegex, "")
                    .replace(Regex("([：:])[，,、·；;\\s]+"), "$1")
                    .replace(Regex("^[，,、·；;。\\s]+"), "")
                    .replace(Regex("[，,、·；;]{2,}"), "，")
                    .replace(Regex("[，,、·；;]\\s*。"), "。")
                    .trim()
            }
        }.trim()
    }

    fun annotationsFromJson(json: String?): List<AnnotationStroke> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val ptsArr = obj.optJSONArray("points") ?: return@mapNotNull null
                val pts = (0 until ptsArr.length()).mapNotNull mapPts@{ j ->
                    val p = ptsArr.optJSONArray(j) ?: return@mapPts null
                    p.optDouble(0, 0.0).toFloat() to p.optDouble(1, 0.0).toFloat()
                }
                AnnotationStroke(
                    kind = obj.optString("kind", "LINE"),
                    points = pts,
                    colorHex = obj.optLong("color", 0xFFE85D2AL),
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
