package com.pingpang.app.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * 多源自动降级检查更新（国内加速源优先 → 多个备用 CDN/镜像依次切换 → GitHub 官方源兜底）。
 *
 * 发版流程：
 *  1. app/build.gradle.kts 修改 versionCode(+1)/versionName
 *  2. 构建 APK 上传到仓库（如 0.08/pingpang_v0.08.apk）
 *  3. 更新仓库根 version.txt 的 versionCode/versionName/updateMessage/apkDownloadUrl
 *  4. 推送 GitHub
 *
 * 判更新唯一依据：远程 versionCode > 本地 BuildConfig.VERSION_CODE。
 */
object UpdateChecker {

    /** 发布仓库（version.txt 所在仓库） */
    const val GITHUB_REPO = "wacilimonster-source/pingpang"
    const val GITHUB_BRANCH = "main"

    data class UpdateSource(
        val name: String,
        val isChinaMirror: Boolean,
        val buildUrl: (repoRelativePath: String) -> String,
    )

    private fun rawGithubUrl(repoRelativePath: String): String {
        val clean = repoRelativePath.trimStart('/')
        return "https://raw.githubusercontent.com/$GITHUB_REPO/$GITHUB_BRANCH/$clean"
    }

    /**
     * 按优先级排序的更新源列表（均为实测 HTTPS 可用且支持二进制 APK 下载的节点）：
     * 国内代理与多厂商 CDN 优先，任一源超时/状态异常/内容非法即自动切换下一个，直至 GitHub 官方源。
     */
    val SOURCES: List<UpdateSource> = listOf(
        UpdateSource("国内加速源 1 (gh-proxy)", true) { path ->
            "https://gh-proxy.com/${rawGithubUrl(path)}"
        },
        UpdateSource("香港加速源 (hk.gh-proxy)", true) { path ->
            "https://hk.gh-proxy.com/${rawGithubUrl(path)}"
        },
        UpdateSource("国内 CDN 源 1 (Gcore)", true) { path ->
            "https://gcore.jsdelivr.net/gh/$GITHUB_REPO@$GITHUB_BRANCH/${path.trimStart('/')}"
        },
        UpdateSource("国内 CDN 源 2 (Fastly)", true) { path ->
            "https://fastly.jsdelivr.net/gh/$GITHUB_REPO@$GITHUB_BRANCH/${path.trimStart('/')}"
        },
        UpdateSource("国内 CDN 源 3 (CF)", true) { path ->
            "https://testingcf.jsdelivr.net/gh/$GITHUB_REPO@$GITHUB_BRANCH/${path.trimStart('/')}"
        },
        UpdateSource("国内备用源 (ghproxy.net)", true) { path ->
            "https://ghproxy.net/${rawGithubUrl(path)}"
        },
        UpdateSource("GitHub 官方源", false) { path ->
            rawGithubUrl(path)
        },
    )

    /** 单个源快速失败超时，避免卡在不可达节点太久影响自动切换体验 */
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    data class VersionInfo(
        val versionCode: Int,
        val versionName: String,
        val updateMessage: String,
        val apkDownloadUrl: String,
        val sourceName: String = "",
        val sourceIndex: Int = -1,
    )

    /**
     * 依次尝试各国内源并最终降级至 GitHub 官方源拉取 version.txt。
     * [onTryingSource] 会在切换每个源时回调，便于界面展示当前正在尝试的节点名。
     */
    suspend fun fetchVersion(
        onTryingSource: (String) -> Unit = {},
    ): VersionInfo? = withContext(Dispatchers.IO) {
        for ((idx, src) in SOURCES.withIndex()) {
            onTryingSource(src.name)
            val url = src.buildUrl("version.txt")
            val parsed = tryFetchFromUrl(url, src.name, idx)
            if (parsed != null) return@withContext parsed
        }
        null
    }

    private fun tryFetchFromUrl(url: String, sourceName: String, sourceIndex: Int): VersionInfo? {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "PingPang-App")
                .header("Cache-Control", "no-cache")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string()?.trim() ?: return null
                if (!body.startsWith("{")) return null // 过滤镜像维护页/HTML 拦截页
                val json = JSONObject(body)
                val code = json.optInt("versionCode", -1)
                val name = json.optString("versionName", "").trim()
                val apkUrl = json.optString("apkDownloadUrl", "").trim()
                if (code <= 0 || name.isBlank() || apkUrl.isBlank()) return null
                VersionInfo(
                    versionCode = code,
                    versionName = name,
                    updateMessage = json.optString("updateMessage", ""),
                    apkDownloadUrl = apkUrl,
                    sourceName = sourceName,
                    sourceIndex = sourceIndex,
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    /** 从任意 GitHub Raw / 镜像 / jsDelivr 链接提取仓库内相对路径（如 `0.08/pingpang_v0.08.apk`） */
    fun extractRepoRelativePath(url: String): String? {
        val trimmed = url.trim()
        val rawMarker = "raw.githubusercontent.com/$GITHUB_REPO/$GITHUB_BRANCH/"
        val rawIdx = trimmed.indexOf(rawMarker)
        if (rawIdx >= 0) {
            return trimmed.substring(rawIdx + rawMarker.length).substringBefore('?').trimStart('/').takeIf { it.isNotBlank() }
        }
        val jsdMarker = "jsdelivr.net/gh/$GITHUB_REPO@$GITHUB_BRANCH/"
        val jsdIdx = trimmed.indexOf(jsdMarker)
        if (jsdIdx >= 0) {
            return trimmed.substring(jsdIdx + jsdMarker.length).substringBefore('?').trimStart('/').takeIf { it.isNotBlank() }
        }
        return null
    }

    /**
     * 为 APK 下载生成按优先级排列的候选 `(源名称, URL)` 队列：
     * - 优先使用刚在检查更新中测通的国内源（若命中）
     * - 其次依次排列其余国内镜像与 CDN 源
     * - 最后兜底 GitHub 官方源（若为外部自定义 URL 则直接返回）
     */
    fun buildCandidateDownloadUrls(
        apkDownloadUrl: String,
        preferredSourceIndex: Int = -1,
    ): List<Pair<String, String>> {
        val relPath = extractRepoRelativePath(apkDownloadUrl)
            ?: return listOf("默认下载源" to apkDownloadUrl)

        val orderedIndices = buildList {
            if (preferredSourceIndex in SOURCES.indices) {
                add(preferredSourceIndex)
            }
            for (i in SOURCES.indices) {
                if (i != preferredSourceIndex) add(i)
            }
        }
        val seen = LinkedHashSet<String>()
        val result = mutableListOf<Pair<String, String>>()
        for (i in orderedIndices) {
            val src = SOURCES[i]
            val candidateUrl = src.buildUrl(relPath)
            if (seen.add(candidateUrl)) {
                result += src.name to candidateUrl
            }
        }
        return result
    }

    /** 是否有新版本：远程 versionCode > 本地 versionCode */
    fun hasNewVersion(remote: VersionInfo, localVersionCode: Int): Boolean =
        remote.versionCode > localVersionCode
}
