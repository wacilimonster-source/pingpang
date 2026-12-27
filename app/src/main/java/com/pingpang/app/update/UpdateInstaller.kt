package com.pingpang.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * APK 多源自动降级下载与安装。
 * - 按国内源优先顺序依次尝试，任一源超时、失败或下到非 APK 错误页立即自动切换下一个源直到 GitHub 官方源
 * - 下载到 cache/updates/ 目录（FileProvider 已声明该路径），通过系统安装器拉起安装
 */
object UpdateInstaller {

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()
    private val mainHandler = Handler(Looper.getMainLooper())

    /**
     * 按候选源顺序下载 APK，单个源失败自动切换下一个，直至成功或全部源均失败。
     * - [onSourceSwitch] 回调当前切换到的源名称（主线程）
     * - [onProgress] 回调 0-100 下载进度（主线程）
     */
    suspend fun downloadApkWithFallback(
        context: Context,
        candidates: List<Pair<String, String>>,
        fileName: String,
        onSourceSwitch: (String) -> Unit = {},
        onProgress: (Int) -> Unit = {},
    ): File = withContext(Dispatchers.IO) {
        if (candidates.isEmpty()) error("未找到可用的下载源")
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, fileName)
        var lastError: String? = null

        for ((sourceName, url) in candidates) {
            mainHandler.post {
                onSourceSwitch(sourceName)
                onProgress(0)
            }
            val tmp = File(dir, "$fileName.part")
            try {
                downloadSingle(url, tmp, onProgress)
                if (!isValidApkZip(tmp)) {
                    tmp.delete()
                    lastError = "$sourceName 返回内容异常"
                    continue
                }
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                return@withContext target
            } catch (e: Exception) {
                runCatching { tmp.delete() }
                lastError = "$sourceName：${e.message ?: "连接失败"}"
            }
        }
        error("所有国内源及 GitHub 源均下载失败（$lastError）")
    }

    /** 兼容单 URL 下载调用 */
    suspend fun downloadApk(
        context: Context,
        url: String,
        fileName: String,
        onProgress: (Int) -> Unit,
    ): File = downloadApkWithFallback(
        context = context,
        candidates = listOf("默认下载源" to url),
        fileName = fileName,
        onProgress = onProgress,
    )

    private fun downloadSingle(
        url: String,
        target: File,
        onProgress: (Int) -> Unit,
    ) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "PingPang-App")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            val body = response.body ?: error("空响应体")
            val total = body.contentLength()
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var read = 0L
                    var progress = 0
                    while (true) {
                        val n = input.read(buffer)
                        if (n == -1) break
                        output.write(buffer, 0, n)
                        read += n
                        if (total > 0) {
                            val p = ((read * 100) / total).toInt().coerceIn(0, 100)
                            if (p != progress) {
                                progress = p
                                mainHandler.post { onProgress(p) }
                            }
                        }
                    }
                    output.flush()
                    if (total > 0 && read != total) {
                        error("下载不完整（$read/$total）")
                    }
                }
            }
        }
    }

    /** 校验是否为合法 APK（ZIP 魔数 PK\x03\x04 且大于 500KB），防止代理返回 HTML 错误页 */
    private fun isValidApkZip(file: File): Boolean {
        if (!file.exists() || file.length() < 500_000L) return false
        val header = ByteArray(4)
        val n = file.inputStream().use { it.read(header) }
        return n == 4 &&
            header[0] == 0x50.toByte() &&
            header[1] == 0x4B.toByte() &&
            header[2] == 0x03.toByte() &&
            header[3] == 0x04.toByte()
    }

    /**
     * 通过系统安装器安装 APK。
     * 注意：Android 8+ 首次安装前需引导用户到设置页授权"安装未知应用"。
     */
    fun installApk(context: Context, apkFile: File) {
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }

    /** 跳转系统设置页，授权"安装未知应用" */
    fun openInstallPermissionSettings(context: Context, packageName: String) {
        val intent = Intent(
            android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:$packageName"),
        )
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
