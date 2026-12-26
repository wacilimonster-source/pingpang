package com.pingpang.app.ui.video

import android.app.Activity
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.LayoutInflater
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.ui.PlayerView
import com.pingpang.app.PingPangApp
import com.pingpang.app.R
import com.pingpang.app.data.DataCleaner
import com.pingpang.app.data.model.RallyClip
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.TnumText
import com.pingpang.app.ui.components.TopBar
import com.pingpang.app.ui.theme.PingPangColors
import com.pingpang.app.util.AudioWaveformAnalyzer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

private val detailSpeeds = listOf(0.1f, 0.25f, 0.5f, 1f, 1.5f)

/**
 * 单视频精看（P2-PLAYER）：
 * - 0.1×~1.5× 变速 + 精确逐帧
 * - 纯本地声波波形进度条（点击橙色击球声尖峰 1 秒定位触球！）
 * - 纯本地「跳过静音捡球段」开关 + 精彩回合打点与回放
 */
@Composable
fun VideoDetailScreen(
    videoId: Long,
    onBack: () -> Unit,
    onAddToCompare: (Long) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = (context.applicationContext as PingPangApp).database

    var speed by remember { mutableStateOf(1f) }
    var confirmDelete by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(false) }
    var skipSilence by remember { mutableStateOf(false) }
    var markStartMs by remember { mutableStateOf<Long?>(null) }

    var isPlaying by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(1L) }
    var waveform by remember { mutableStateOf<AudioWaveformAnalyzer.WaveformResult?>(null) }

    val clip by db.videoClipDao().observeById(videoId).collectAsState(initial = null)
    val rallies by db.rallyClipDao().observeForVideo(videoId).collectAsState(initial = emptyList())

    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            setSeekParameters(SeekParameters.EXACT)
        }
    }

    LaunchedEffect(clip?.filePath) {
        val path = clip?.filePath ?: return@LaunchedEffect
        player.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(path))))
        player.prepare()
        player.playWhenReady = true
        waveform = AudioWaveformAnalyzer.analyze(path)
    }

    // 播放进度轮询 + 自动跳过静音捡球段
    LaunchedEffect(skipSilence, waveform) {
        while (true) {
            isPlaying = player.isPlaying
            position = player.currentPosition
            if (player.duration > 0) duration = player.duration
            if (skipSilence && isPlaying) {
                val ranges = waveform?.activeRangesMs.orEmpty()
                if (ranges.isNotEmpty() && ranges.none { position in it }) {
                    val next = ranges.firstOrNull { it.first > position }
                    if (next != null) {
                        player.seekTo(next.first)
                    }
                }
            }
            delay(150)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = context as? Activity
    fun applyFullscreen(full: Boolean) {
        activity?.requestedOrientation = if (full) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.let { act ->
            val ctrl = androidx.core.view.WindowInsetsControllerCompat(act.window, act.window.decorView)
            if (full) ctrl.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            else ctrl.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
    }

    DisposableEffect(Unit) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && player.isPlaying) player.pause()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            applyFullscreen(false)
            player.release()
        }
    }

    BackHandler(enabled = isFullscreen) {
        isFullscreen = false
        applyFullscreen(false)
    }

    val c = clip
    if (c == null) {
        Column(Modifier.fillMaxSize().padding(20.dp)) {
            TopBar("视频播放", onBack = onBack)
            Text("视频不存在或已删除")
        }
        return
    }

    if (isFullscreen) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                factory = { ctx ->
                    (LayoutInflater.from(ctx).inflate(R.layout.view_texture_player, null) as PlayerView).apply {
                        this.player = player
                        useController = true
                    }
                },
                update = { it.player = player },
                modifier = Modifier.fillMaxSize(),
            )
            IconButton(
                onClick = { isFullscreen = false; applyFullscreen(false) },
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).background(Color(0x88000000), RoundedCornerShape(10.dp)),
            ) {
                Icon(Icons.Filled.FullscreenExit, contentDescription = "退出全屏", tint = Color.White)
            }
        }
        return
    }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            TopBar(
                title = c.title.ifBlank { "视频播放" },
                onBack = onBack,
                actions = {
                    IconButton(onClick = { onAddToCompare(videoId) }) {
                        Icon(Icons.Filled.Compare, contentDescription = "加入比对", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Filled.Delete, contentDescription = "删除")
                    }
                },
            )
        }

        // 播放器画面
        item {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(230.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black),
            ) {
                AndroidView(
                    factory = { ctx ->
                        (LayoutInflater.from(ctx).inflate(R.layout.view_texture_player, null) as PlayerView).apply {
                            this.player = player
                            useController = false
                        }
                    },
                    update = { it.player = player },
                    modifier = Modifier.fillMaxSize(),
                )
                IconButton(
                    onClick = { isFullscreen = true; applyFullscreen(true) },
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).background(Color(0x66000000), RoundedCornerShape(8.dp)),
                ) {
                    Icon(Icons.Filled.Fullscreen, contentDescription = "全屏", tint = Color.White)
                }
            }
        }

        // 声波波形进度条 + 精确控制
        item {
            AppCard(contentPadding = PaddingValues(14.dp)) {
                val buckets = waveform?.buckets ?: List(60) { 0.15f }
                val progressRatio = (position.toFloat() / duration.coerceAtLeast(1L)).coerceIn(0f, 1f)
                Text("声波进度条（橙柱 = 疑似击球声，点击即跳）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .pointerInput(duration) {
                            detectTapGestures { offset ->
                                val ratio = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                player.seekTo((ratio * duration).toLong())
                            }
                        }
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                ) {
                    val count = buckets.size.coerceAtLeast(1)
                    val stepW = size.width / count
                    val midY = size.height / 2f
                    buckets.forEachIndexed { idx, amp ->
                        val x = idx * stepW + stepW / 2f
                        val halfH = (amp * size.height * 0.46f).coerceAtLeast(3f)
                        val isPeak = amp >= 0.55f
                        val passed = (idx.toFloat() / count) <= progressRatio
                        val color = when {
                            isPeak -> PingPangColors.BallOrange
                            passed -> PingPangColors.TableBlue
                            else -> Color(0xFF94A3B8)
                        }
                        drawLine(color, Offset(x, midY - halfH), Offset(x, midY + halfH), strokeWidth = (stepW * 0.58f).coerceIn(2f, 6f))
                    }
                    val playX = progressRatio * size.width
                    drawLine(PingPangColors.BallOrange, Offset(playX, 0f), Offset(playX, size.height), strokeWidth = 3f)
                }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    IconButton(onClick = { if (player.isPlaying) player.pause() else player.play() }) {
                        Icon(if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = "播放/暂停")
                    }
                    IconButton(onClick = {
                        player.pause()
                        val frameMs = (1000f / (player.videoFormat?.frameRate?.takeIf { it > 0 } ?: c.fps)).toLong().coerceAtLeast(16L)
                        player.seekTo((player.currentPosition - frameMs).coerceAtLeast(0L))
                    }) { Icon(Icons.Filled.SkipPrevious, contentDescription = "上一帧") }
                    IconButton(onClick = {
                        player.pause()
                        val frameMs = (1000f / (player.videoFormat?.frameRate?.takeIf { it > 0 } ?: c.fps)).toLong().coerceAtLeast(16L)
                        player.seekTo((player.currentPosition + frameMs).coerceAtMost(duration))
                    }) { Icon(Icons.Filled.SkipNext, contentDescription = "下一帧") }
                    Spacer(Modifier.weight(1f))
                    TnumText("${formatTimeMs(position)} / ${formatTimeMs(duration)}", style = MaterialTheme.typography.labelMedium)
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(detailSpeeds) { s ->
                        FilterChip(
                            selected = speed == s,
                            onClick = { speed = s; player.setPlaybackSpeed(s) },
                            label = { Text(if (s == 1f) "1×" else "${s}×") },
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("自动跳过静音捡球段", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "检测到 ${waveform?.activeRangesMs?.size ?: 0} 段活跃击球区间",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = skipSilence, onCheckedChange = { skipSilence = it })
                }
            }
        }

        // 回合打点标记与列表
        item {
            AppCard(contentPadding = PaddingValues(14.dp)) {
                Text("回合片段标记", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            markStartMs = player.currentPosition
                            Toast.makeText(context, "已标记回合起点 ${formatTimeMs(player.currentPosition)}", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(if (markStartMs != null) "起点 ${formatTimeMs(markStartMs!!)}" else "◀ 标记回合起点") }
                    Button(
                        onClick = {
                            val start = markStartMs
                            val end = player.currentPosition
                            if (start == null || end <= start + 500L) {
                                Toast.makeText(context, "请先标记起点并播放至少 0.5 秒", Toast.LENGTH_SHORT).show()
                            } else {
                                scope.launch {
                                    db.rallyClipDao().insert(RallyClip(videoId = videoId, startMs = start, endMs = end, tag = "精彩回合"))
                                    markStartMs = null
                                    Toast.makeText(context, "已保存回合片段", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("保存回合终点 ▶") }
                }
                rallies.forEachIndexed { i, rc ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        TextButton(
                            onClick = { player.seekTo(rc.startMs); player.play() },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("#${i + 1} ${formatTimeMs(rc.startMs)}–${formatTimeMs(rc.endMs)} · ${rc.tag}")
                        }
                        IconButton(onClick = { scope.launch { db.rallyClipDao().delete(rc) } }) {
                            Icon(Icons.Filled.Delete, contentDescription = "删除片段")
                        }
                    }
                }
            }
        }

        item {
            Button(
                onClick = { onAddToCompare(videoId) },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(14.dp),
            ) { Text("加入动作比对工作台") }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除视频？") },
            text = { Text("将从本地删除该视频文件、回合片段及其记录。") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        DataCleaner.removeVideoRefs(db, videoId)
                        db.rallyClipDao().deleteForVideo(videoId)
                        db.videoClipDao().delete(c)
                        File(c.filePath).delete()
                        c.thumbPath?.let { File(it).delete() }
                        onBack()
                    }
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }
}

private fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", totalSec / 60, totalSec % 60)
}
