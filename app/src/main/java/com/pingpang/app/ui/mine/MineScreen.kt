package com.pingpang.app.ui.mine

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pingpang.app.BuildConfig
import com.pingpang.app.PingPangApp
import com.pingpang.app.ai.AppPrefs
import com.pingpang.app.data.BackupManager
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.HeroActionCard
import com.pingpang.app.ui.components.TnumText
import com.pingpang.app.ui.theme.PingPangColors
import com.pingpang.app.update.UpdateChecker
import com.pingpang.app.update.UpdateInstaller
import kotlinx.coroutines.launch

private sealed interface UpdateState {
    data object Idle : UpdateState
    data class Checking(val sourceName: String = "") : UpdateState
    data class UpToDate(val sourceName: String = "") : UpdateState
    data class Available(val info: UpdateChecker.VersionInfo) : UpdateState
    data class Downloading(val percent: Int, val sourceName: String = "") : UpdateState
    data object Installing : UpdateState
    data class Failed(val reason: String) : UpdateState
}

/**
 * Tab 4 ·「我」（修复小屏滚动裁切 + 极简分组卡片 + 洞察/AI顾问/手机互传/完整备份与旧版恢复/安全AI设置/更新）。
 */
@Composable
fun MineScreen(
    onOpenSummary: () -> Unit,
    onOpenInsights: () -> Unit,
    onOpenTransfer: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = (context.applicationContext as PingPangApp).database

    val sessions by db.trainingSessionDao().observeAll().collectAsState(initial = emptyList())
    val matches by db.matchRecordDao().observeAll().collectAsState(initial = emptyList())
    val latestSummary by db.personalSummaryDao().observeLatest().collectAsState(initial = null)
    val notesTotal = remember(sessions, matches) {
        sessions.count { it.notes.isNotBlank() } + matches.count { it.summary.isNotBlank() }
    }
    val totalHours = remember(sessions) { sessions.sumOf { it.durationMin } / 60.0 }

    var state by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }
    var backupProgress by remember { mutableStateOf<String?>(null) }

    fun checkUpdate() {
        if (state is UpdateState.Checking || state is UpdateState.Downloading || state is UpdateState.Installing) return
        state = UpdateState.Checking("国内加速源")
        AppPrefs.setLastCheckTime(context, System.currentTimeMillis())
        scope.launch {
            val info = UpdateChecker.fetchVersion(
                onTryingSource = { name -> state = UpdateState.Checking(name) }
            )
            state = when {
                info == null -> UpdateState.Failed("全部国内源及 GitHub 源均暂不可达，请稍后重试")
                UpdateChecker.hasNewVersion(info, BuildConfig.VERSION_CODE) -> UpdateState.Available(info)
                else -> UpdateState.UpToDate(info.sourceName)
            }
        }
    }

    LaunchedEffect(Unit) {
        val last = AppPrefs.lastCheckTime(context)
        if (state == UpdateState.Idle && System.currentTimeMillis() - last > 24 * 60 * 60 * 1000L) {
            checkUpdate()
        }
    }

    val backupExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            backupProgress = "正在打包全部数据（含照片与视频）…"
            scope.launch {
                try {
                    val count = BackupManager.export(
                        context = context,
                        uri = uri,
                        onProgress = { d, t -> backupProgress = "正在打包… $d/$t" },
                        versionName = BuildConfig.VERSION_NAME,
                        versionCode = BuildConfig.VERSION_CODE,
                        includeVideos = true,
                    )
                    backupProgress = null
                    Toast.makeText(context, "完整备份成功（$count 个文件）", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    backupProgress = null
                    Toast.makeText(context, "备份失败：${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val backupImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            backupProgress = "正在兼容恢复数据包…"
            scope.launch {
                try {
                    val res = BackupManager.importFromUri(context, uri, BackupManager.RestoreMode.MERGE) { backupProgress = it }
                    backupProgress = null
                    Toast.makeText(
                        context,
                        "合并恢复完成：新增训练 ${res.sessionsAdded} 条、视频 ${res.videosAdded} 段",
                        Toast.LENGTH_LONG,
                    ).show()
                } catch (e: Exception) {
                    backupProgress = null
                    Toast.makeText(context, "恢复失败：${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("我", style = MaterialTheme.typography.headlineMedium)

        // 核心主线 Hero 入口：《我的乒乓个人完整汇总》
        HeroActionCard(modifier = Modifier.clickable(onClick = onOpenSummary)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.AutoStories, contentDescription = null, tint = Color.White)
                Spacer(Modifier.width(8.dp))
                Text("我的乒乓个人完整汇总", style = MaterialTheme.typography.titleMedium, color = Color.White, modifier = Modifier.weight(1f))
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = Color.White.copy(alpha = 0.8f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    TnumText("$notesTotal", style = MaterialTheme.typography.titleLarge, color = PingPangColors.BallOrangeLight)
                    Text("手写笔记", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.78f))
                }
                Box(Modifier.width(0.5.dp).height(26.dp).background(Color.White.copy(alpha = 0.18f)))
                Column {
                    TnumText("${sessions.size}", style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Text("训练记录", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.78f))
                }
                Box(Modifier.width(0.5.dp).height(26.dp).background(Color.White.copy(alpha = 0.18f)))
                Column {
                    TnumText("${matches.size}", style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Text("比赛场次", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.78f))
                }
                Box(Modifier.width(0.5.dp).height(26.dp).background(Color.White.copy(alpha = 0.18f)))
                Column {
                    TnumText(String.format("%.1fh", totalHours), style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Text("累计时长", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.78f))
                }
            }
            val latestPreview = latestSummary?.content
                ?.let { JsonUtils.sanitizeLegacyRatingText(it) }
                ?.lines()?.firstOrNull()?.take(48)
                ?.takeIf { it.isNotBlank() }
            Text(
                latestPreview
                    ?: "点击进入：训赛笔记时间轴 · 高频词聚合 · 阶段个人成长归档 ›",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // 核心功能分组卡
        AppCard(contentPadding = PaddingValues(0.dp)) {
            Column {
                MineRow(
                    icon = Icons.Filled.BarChart,
                    tint = MaterialTheme.colorScheme.primary,
                    title = "数据图表洞察",
                    subtitle = "近 8 周频次柱状图 · 个人纪录 · 对手打法胜率",
                    onClick = onOpenInsights,
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                )
                MineRow(
                    icon = Icons.Filled.Devices,
                    tint = PingPangColors.JadeGreen,
                    title = "手机互传数据",
                    subtitle = "同 Wi-Fi 扫码极速直传 / 换机包，支持智能合并去重",
                    onClick = onOpenTransfer,
                )
            }
        }

        // 本地备份与低版本恢复
        AppCard(contentPadding = PaddingValues(0.dp)) {
            Column {
                MineRow(
                    icon = Icons.Filled.Storage,
                    tint = MaterialTheme.colorScheme.primary,
                    title = "导出完整本地备份",
                    subtitle = backupProgress ?: "打包数据库 + 视频 + 照片 + 截图到本地 zip",
                    onClick = { if (backupProgress == null) backupExportLauncher.launch(BackupManager.suggestFileName()) },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                )
                MineRow(
                    icon = Icons.Filled.CloudDownload,
                    tint = MaterialTheme.colorScheme.secondary,
                    title = "导入 / 恢复历史备份包",
                    subtitle = "兼容全历史版本备份包，智能去重合并",
                    onClick = {
                        if (backupProgress == null) {
                            backupImportLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                        }
                    },
                )
            }
        }

        // 版本与更新
        AppCard(contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("版本 v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.titleSmall)
                    val statusMsg = when (val s = state) {
                        UpdateState.Idle -> "纯本地存储 · 无账号 · 国内多源优先更新"
                        is UpdateState.Checking -> if (s.sourceName.isNotBlank()) "正在检查更新（${s.sourceName}）…" else "正在检查更新…"
                        is UpdateState.UpToDate -> if (s.sourceName.isNotBlank()) "已是最新版本 ✓（${s.sourceName}）" else "已是最新版本 ✓"
                        is UpdateState.Available -> "发现新版本 v${s.info.versionName}"
                        is UpdateState.Downloading -> if (s.sourceName.isNotBlank()) "正在从 ${s.sourceName} 下载… ${s.percent}%" else "正在下载更新… ${s.percent}%"
                        UpdateState.Installing -> "下载完成，正在拉起系统安装器…"
                        is UpdateState.Failed -> "检查失败：${s.reason}"
                    }
                    Text(statusMsg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { checkUpdate() }) { Text("检查更新") }
            }
            val dl = state as? UpdateState.Downloading
            if (dl != null) {
                LinearProgressIndicator(progress = { dl.percent / 100f }, modifier = Modifier.fillMaxWidth())
            }
            TextButton(
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/wacilimonster-source/pingpang")))
                    }
                },
                contentPadding = PaddingValues(0.dp),
            ) { Text("查看 GitHub 仓库 ›", style = MaterialTheme.typography.labelMedium) }
        }
        Spacer(Modifier.height(16.dp))
    }

    val available = (state as? UpdateState.Available)?.info
    if (available != null) {
        AlertDialog(
            onDismissRequest = { state = UpdateState.Idle },
            title = { Text("发现新版本 v${available.versionName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (available.sourceName.isNotBlank()) {
                        Text(
                            "优先通道：${available.sourceName}（失败自动切换备用源）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        available.updateMessage.ifBlank { "有新的改进版本可供安装。" },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val candidates = UpdateChecker.buildCandidateDownloadUrls(
                        apkDownloadUrl = available.apkDownloadUrl,
                        preferredSourceIndex = available.sourceIndex,
                    )
                    var currentSource = candidates.firstOrNull()?.first.orEmpty()
                    state = UpdateState.Downloading(0, currentSource)
                    scope.launch {
                        try {
                            if (android.os.Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
                                UpdateInstaller.openInstallPermissionSettings(context, context.packageName)
                                state = UpdateState.Idle
                                Toast.makeText(context, "请允许安装未知应用后再点检查更新", Toast.LENGTH_LONG).show()
                                return@launch
                            }
                            val fileName = available.apkDownloadUrl.substringAfterLast('/').ifBlank { "pingpang.apk" }
                            val apk = UpdateInstaller.downloadApkWithFallback(
                                context = context,
                                candidates = candidates,
                                fileName = fileName,
                                onSourceSwitch = { src ->
                                    currentSource = src
                                    state = UpdateState.Downloading(0, src)
                                },
                                onProgress = { p ->
                                    state = UpdateState.Downloading(p, currentSource)
                                },
                            )
                            state = UpdateState.Installing
                            UpdateInstaller.installApk(context, apk)
                            state = UpdateState.Idle
                        } catch (e: Exception) {
                            state = UpdateState.Failed(e.message ?: "下载失败")
                        }
                    }
                }) { Text("立即更新") }
            },
            dismissButton = { TextButton(onClick = { state = UpdateState.Idle }) { Text("稍后") } },
        )
    }
}

@Composable
private fun MineRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}
