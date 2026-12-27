package com.pingpang.app.ui.mine

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.pingpang.app.BuildConfig
import com.pingpang.app.data.BackupManager
import com.pingpang.app.data.LanTransfer
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.SegmentedPill
import com.pingpang.app.ui.components.TnumText
import com.pingpang.app.ui.components.TopBar
import com.pingpang.app.ui.theme.PingPangColors
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/**
 * 极简「不同手机互传数据」（P4-TRANSFER）：
 * - 主通道：同 Wi-Fi / 热点扫码直传（原生临时 HTTP，流式发送不占双倍存储，支持合并去重/覆盖）
 * - 兜底通道：导出单个换机包 via 系统分享（微信/附近分享/互传）+ 一键导入恢复（兼容旧版备份）
 * - 纯本地局域网直传，零云端、零账号
 */
@Composable
fun TransferScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var modeTab by remember { mutableIntStateOf(0) } // 0 = 发送给新手机, 1 = 从旧手机接收

    // ---------- 发送端状态 ----------
    var includeVideos by remember { mutableStateOf(true) }
    var localSummary by remember { mutableStateOf<BackupManager.BundleSummary?>(null) }
    var serverEndpoint by remember { mutableStateOf<LanTransfer.EndpointInfo?>(null) }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var serverLog by remember { mutableStateOf("等待新手机扫码连接…") }
    var exportingPackage by remember { mutableStateOf(false) }

    // ---------- 接收端状态 ----------
    var showScanner by remember { mutableStateOf(false) }
    var manualAddr by remember { mutableStateOf("") }
    var manualPin by remember { mutableStateOf("") }
    var remoteEndpoint by remember { mutableStateOf<LanTransfer.EndpointInfo?>(null) }
    var remoteMeta by remember { mutableStateOf<LanTransfer.RemoteMeta?>(null) }
    var restoreMode by remember { mutableStateOf(BackupManager.RestoreMode.MERGE) }
    var busyStatus by remember { mutableStateOf<String?>(null) }
    var recvBytes by remember { mutableLongStateOf(0L) }
    var recvSpeed by remember { mutableLongStateOf(0L) }
    var resultMessage by remember { mutableStateOf<String?>(null) }

    // 刷新本地数据摘要
    LaunchedEffect(includeVideos, modeTab) {
        if (modeTab == 0) {
            localSummary = BackupManager.computeLocalSummary(context, includeVideos)
        }
    }

    // 在发送 Tab 自动启停临时局域网只读服务（离开页面立即关闭，绝不后台驻留）
    var activeServer by remember { mutableStateOf<LanTransfer.Server?>(null) }
    DisposableEffect(modeTab) {
        if (modeTab == 0) {
            val srv = LanTransfer.Server(
                context = context,
                versionName = BuildConfig.VERSION_NAME,
                versionCode = BuildConfig.VERSION_CODE,
                includeVideos = includeVideos,
                onLog = { msg -> serverLog = msg },
            )
            val ep = srv.start(scope)
            activeServer = srv
            serverEndpoint = ep
            qrBitmap = ep?.let { LanTransfer.generateQrBitmap(it.toQrPayload()) }
            serverLog = if (ep != null) "已就绪，请用新手机扫描下方二维码" else "未检测到 Wi-Fi 或热点连接，请连同一 Wi-Fi（或下方用换机包发送）"
        }
        onDispose {
            activeServer?.stop()
            activeServer = null
            serverEndpoint = null
        }
    }

    LaunchedEffect(includeVideos) {
        activeServer?.updateIncludeVideos(includeVideos)
    }

    // 兜底：从文件选择器导入换机包/旧版备份
    val importFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busyStatus = "正在导入数据包…"
            resultMessage = null
            scope.launch {
                try {
                    val res = BackupManager.importFromUri(context, uri, restoreMode) { busyStatus = it }
                    busyStatus = null
                    resultMessage = formatImportResult(res)
                } catch (e: Exception) {
                    busyStatus = null
                    Toast.makeText(context, "导入失败：${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun connectEndpoint(ep: LanTransfer.EndpointInfo) {
        remoteEndpoint = null
        remoteMeta = null
        busyStatus = "正在连接 ${ep.addressText}…"
        resultMessage = null
        scope.launch {
            try {
                val meta = LanTransfer.Client.fetchMeta(ep)
                remoteEndpoint = ep
                remoteMeta = meta
                busyStatus = null
            } catch (e: Exception) {
                busyStatus = null
                Toast.makeText(context, e.message ?: "连接失败", Toast.LENGTH_LONG).show()
            }
        }
    }

    if (showScanner) {
        InlineQrScanner(
            onFound = { raw ->
                val ep = LanTransfer.parseQrPayload(raw)
                if (ep != null) {
                    showScanner = false
                    manualAddr = ep.addressText
                    manualPin = ep.pin
                    connectEndpoint(ep)
                }
            },
            onClose = { showScanner = false },
        )
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TopBar("手机互传数据", onBack = onBack)

        SegmentedPill(
            options = listOf("发送给新手机", "从旧手机接收"),
            selectedIndex = modeTab,
            onSelect = { modeTab = it; resultMessage = null },
        )

        if (modeTab == 0) {
            // ---------- 发送端 ----------
            AppCard(contentPadding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("包含训练视频", style = MaterialTheme.typography.titleSmall)
                        Text(
                            localSummary?.let {
                                "${it.sessionCount} 条训练 · ${it.matchCount} 场比赛 · ${it.videoCount} 段视频 · 约 ${BackupManager.formatSize(it.totalBytes)}"
                            } ?: "正在统计本机数据…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = includeVideos, onCheckedChange = { includeVideos = it })
                }
                Text(
                    "安全说明：传输全程仅在局域网内点对点完成，零账号、绝不上传云端。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            AppCard(contentPadding = PaddingValues(20.dp)) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("方式一 · 同 Wi-Fi / 热点扫码极速直传", style = MaterialTheme.typography.titleMedium)
                    val ep = serverEndpoint
                    val qr = qrBitmap
                    if (ep != null && qr != null) {
                        Image(
                            bitmap = qr.asImageBitmap(),
                            contentDescription = "互传二维码",
                            modifier = Modifier
                                .size(210.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White)
                                .padding(8.dp),
                        )
                        TnumText(
                            text = "配对码：${ep.pin.chunked(1).joinToString(" ")}",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 2.sp),
                            color = MaterialTheme.colorScheme.primary,
                        )
                        TnumText(
                            text = "地址：${ep.addressText}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(serverLog, style = MaterialTheme.typography.bodySmall, color = PingPangColors.JadeGreen)
                }
            }

            // 兜底通道：单文件换机包系统直传
            AppCard(contentPadding = PaddingValues(16.dp)) {
                Text("方式二 · 换机文件包（无同 Wi-Fi 也能传）", style = MaterialTheme.typography.titleSmall)
                Text(
                    "打包成单个文件，通过微信文件传输助手、手机互传或数据线发给新手机即可导入。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = {
                        exportingPackage = true
                        scope.launch {
                            try {
                                val file = BackupManager.exportTransferFile(
                                    context = context,
                                    includeVideos = includeVideos,
                                    versionName = BuildConfig.VERSION_NAME,
                                    versionCode = BuildConfig.VERSION_CODE,
                                )
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/zip"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(share, "发送乒乓换机数据包"))
                            } catch (e: Exception) {
                                Toast.makeText(context, "打包失败：${e.message}", Toast.LENGTH_LONG).show()
                            } finally {
                                exportingPackage = false
                            }
                        }
                    },
                    enabled = !exportingPackage,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null)
                    Text(if (exportingPackage) " 正在打包…" else " 生成换机包并分享给新手机")
                }
            }
        } else {
            // ---------- 接收端 ----------
            AppCard(contentPadding = PaddingValues(16.dp)) {
                Text("导入方式", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = restoreMode == BackupManager.RestoreMode.MERGE,
                        onClick = { restoreMode = BackupManager.RestoreMode.MERGE },
                        label = { Text("智能合并（推荐，自动去重）") },
                    )
                    FilterChip(
                        selected = restoreMode == BackupManager.RestoreMode.OVERWRITE,
                        onClick = { restoreMode = BackupManager.RestoreMode.OVERWRITE },
                        label = { Text("覆盖本机") },
                    )
                }
                Text(
                    if (restoreMode == BackupManager.RestoreMode.MERGE)
                        "保留两台手机的全部数据，重复的训练/视频自动跳过。"
                    else "覆盖前会自动为本机现存数据留一份安全快照。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            AppCard(contentPadding = PaddingValues(16.dp)) {
                Text("方式一 · 扫描旧手机二维码", style = MaterialTheme.typography.titleSmall)
                Button(
                    onClick = { showScanner = true },
                    enabled = busyStatus == null,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Filled.QrCodeScanner, contentDescription = null)
                    Text(" 扫码直连旧手机")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = manualAddr,
                        onValueChange = { manualAddr = it; remoteEndpoint = null; remoteMeta = null },
                        label = { Text("或手输地址 IP:端口") },
                        placeholder = { Text("192.168.1.8:8765") },
                        singleLine = true,
                        modifier = Modifier.weight(1.5f),
                    )
                    OutlinedTextField(
                        value = manualPin,
                        onValueChange = { manualPin = it.filter { c -> c.isDigit() }.take(4); remoteEndpoint = null; remoteMeta = null },
                        label = { Text("配对码") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedButton(
                    onClick = {
                        val parsed = LanTransfer.parseManualAddress(manualAddr)
                        when {
                            parsed == null -> Toast.makeText(
                                context,
                                "地址格式应为 IP:端口，如 192.168.1.8:8765",
                                Toast.LENGTH_SHORT,
                            ).show()
                            manualPin.length != 4 -> Toast.makeText(
                                context,
                                "请输入旧手机屏幕上的 4 位配对码",
                                Toast.LENGTH_SHORT,
                            ).show()
                            else -> connectEndpoint(LanTransfer.EndpointInfo(parsed.first, parsed.second, manualPin))
                        }
                    },
                    enabled = busyStatus == null,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("连接旧手机") }
            }

            // 已连接旧手机后的确认与拉取卡片
            val meta = remoteMeta
            val ep = remoteEndpoint
            if (meta != null && ep != null) {
                AppCard(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)) {
                    Text("已连接：${meta.deviceName}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${meta.sessionCount} 条训练 · ${meta.matchCount} 场比赛 · ${meta.videoCount} 段视频 · 约 ${BackupManager.formatSize(meta.totalBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(
                        onClick = {
                            busyStatus = "正在从旧手机接收数据…"
                            recvBytes = 0L
                            recvSpeed = 0L
                            resultMessage = null
                            scope.launch {
                                try {
                                    val zip = LanTransfer.Client.downloadBundle(context, ep, meta.totalBytes) { downloaded, speed ->
                                        recvBytes = downloaded
                                        recvSpeed = speed
                                    }
                                    val res = BackupManager.importFromFile(context, zip, restoreMode) { busyStatus = it }
                                    zip.delete()
                                    busyStatus = null
                                    resultMessage = formatImportResult(res)
                                } catch (e: Exception) {
                                    busyStatus = null
                                    Toast.makeText(context, "接收失败：${e.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        enabled = busyStatus == null,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) { Text("开始接收并还原") }
                }
            }

            // 进度提示
            busyStatus?.let { status ->
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp))
                        Text(status, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (recvBytes > 0L) {
                        val total = (remoteMeta?.totalBytes ?: 1L).coerceAtLeast(1L)
                        LinearProgressIndicator(
                            progress = { (recvBytes.toFloat() / total).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TnumText(
                            "已接收 ${BackupManager.formatSize(recvBytes)} · ${BackupManager.formatSize(recvSpeed)}/s",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }

            resultMessage?.let { msg ->
                AppCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                    Text("导入完成 ✓", style = MaterialTheme.typography.titleMedium)
                    Text(msg, style = MaterialTheme.typography.bodySmall)
                }
            }

            // 兜底：从文件导入换机包或旧版 zip 备份
            AppCard(contentPadding = PaddingValues(16.dp)) {
                Text("方式二 · 从文件导入换机包 / 旧版备份", style = MaterialTheme.typography.titleSmall)
                Text(
                    "兼容本 App 全历史版本导出的 zip 备份包，自动升级数据结构并重映射媒体路径。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = { importFileLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                    enabled = busyStatus == null,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                ) { Text("选择 zip 备份 / 换机包导入") }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

private fun formatImportResult(res: BackupManager.ImportResult): String = buildString {
    append(if (res.mode == BackupManager.RestoreMode.MERGE) "智能合并完成：" else "覆盖恢复完成：")
    append("训练 ${res.sessionsAdded} 条、比赛 ${res.matchesAdded} 场、计划 ${res.plansAdded} 个、")
    append("技术卡 ${res.skillsAdded} 项、对手 ${res.opponentsAdded} 位、器材 ${res.gearsAdded} 套、视频 ${res.videosAdded} 段。")
}

/** 轻量内置二维码扫码器（直接复用 CameraX + ZXing） */
@Composable
private fun InlineQrScanner(
    onFound: (String) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    var handled by remember { mutableStateOf(false) }

    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) permLauncher.launch(Manifest.permission.CAMERA) }

    DisposableEffect(granted) {
        if (granted) {
            ProcessCameraProvider.getInstance(context).addListener({
                runCatching {
                    val provider = ProcessCameraProvider.getInstance(context).get()
                    val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(executor) { image ->
                        try {
                            if (!handled) {
                                val yPlane = image.planes[0].buffer
                                val bytes = ByteArray(yPlane.remaining())
                                yPlane.get(bytes)
                                val decoded = LanTransfer.decodeQrFromYuv(bytes, image.width, image.height)
                                if (decoded != null && decoded.startsWith("pp://")) {
                                    handled = true
                                    ContextCompat.getMainExecutor(context).execute { onFound(decoded) }
                                }
                            }
                        } finally {
                            image.close()
                        }
                    }
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                }
            }, ContextCompat.getMainExecutor(context))
        }
        onDispose {
            executor.shutdown()
            ProcessCameraProvider.getInstance(context).addListener({
                runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() }
            }, ContextCompat.getMainExecutor(context))
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        // 居中取景框引导
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(230.dp)
                .border(2.dp, PingPangColors.TableBlueVivid, RoundedCornerShape(18.dp)),
        )
        Text(
            "将旧手机二维码放入框内",
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 48.dp)
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
        TextButton(
            onClick = onClose,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 36.dp)
                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(12.dp)),
        ) { Text("取消扫码", color = Color.White) }
    }
}
