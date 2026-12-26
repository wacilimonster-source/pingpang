package com.pingpang.app.ui.video

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.net.Uri
import android.view.LayoutInflater
import android.view.TextureView
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Anchor
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.ui.PlayerView
import com.pingpang.app.PingPangApp
import com.pingpang.app.R
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.model.VideoClip
import com.pingpang.app.ui.common.PingPangViewModelFactory
import com.pingpang.app.ui.theme.PingPangColors
import com.pingpang.app.util.AudioWaveformAnalyzer
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot

private val compareSpeeds = listOf(0.15f, 0.25f, 0.5f, 1f)

private enum class DrawTool { NONE, LINE, ANGLE }

/**
 * 旗舰沉浸横屏动作比对工作台（P2-COMPARE）：
 * - 自动横屏沉浸 + 轻点画面切换悬浮工具条
 * - TextureView 渲染（杜绝黑屏截图与缩放裁剪异常）
 * - 独立缩放/平移/双击复位（严格隔离视频层，UI 永不飞出屏幕）
 * - 每路独立一键水平镜像（左右手互照、前置自拍纠偏）
 * - 声波寻峰 + 触球锚点偏移锁定同步（posB = posA + Δt，≤40ms 精度 + EXACT seek）
 * - 极简 3 工具标注（直线/箭头、三点量角实时度数、撤销/清除）
 * - 双屏合图截图并支持直接分享
 */
@Composable
fun CompareScreen(
    initialIds: List<Long>,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val db = (context.applicationContext as PingPangApp).database
    val dao = db.videoClipDao()
    val vm: VideoViewModel = viewModel(factory = PingPangViewModelFactory(videoClipDao = dao))
    val allClips by vm.clips.collectAsState(initial = emptyList())

    var selectedIds by remember { mutableStateOf(initialIds.distinct().take(3)) }
    var showAdd by remember { mutableStateOf(false) }
    var syncEnabled by remember { mutableStateOf(true) }
    var speed by remember { mutableFloatStateOf(0.25f) }
    var isPlaying by remember { mutableStateOf(false) }
    var showToolbar by remember { mutableStateOf(true) }
    var drawTool by remember { mutableStateOf(DrawTool.NONE) }

    // 每路锚点（触球瞬间 ms）、标注列表、镜像状态、PlayerView 引用
    val anchors = remember { mutableStateMapOf<Long, Long>() }
    val annotations = remember { mutableStateMapOf<Long, List<JsonUtils.AnnotationStroke>>() }
    val mirroredMap = remember { mutableStateMapOf<Long, Boolean>() }
    val playerViews = remember { mutableMapOf<Int, PlayerView>() }

    // 自动横屏 + 隐藏系统栏，退出恢复
    val activity = context as? Activity
    DisposableEffect(Unit) {
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        activity?.let { act ->
            androidx.core.view.WindowInsetsControllerCompat(act.window, act.window.decorView)
                .hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.let { act ->
                androidx.core.view.WindowInsetsControllerCompat(act.window, act.window.decorView)
                    .show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    val clips = selectedIds.mapNotNull { id -> allClips.find { it.id == id } }

    // 播放器实例与媒体绑定（修复异步依赖：同时监听 players 和 allClips！）
    var players by remember { mutableStateOf(emptyList<ExoPlayer>()) }
    LaunchedEffect(selectedIds) {
        players.forEach { it.release() }
        players = selectedIds.map {
            ExoPlayer.Builder(context).build().apply {
                setSeekParameters(SeekParameters.EXACT)
                setPlaybackSpeed(speed)
            }
        }
    }
    LaunchedEffect(players, allClips) {
        players.forEachIndexed { i, p ->
            val id = selectedIds.getOrNull(i) ?: return@forEachIndexed
            val clip = allClips.find { it.id == id } ?: return@forEachIndexed
            if (p.currentMediaItem == null) {
                p.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(clip.filePath))))
                p.prepare()
            }
            if (id !in anchors) {
                JsonUtils.anchorsFromJson(clip.anchorsJson).firstOrNull()?.let { anchors[id] = it.ms }
            }
            if (id !in annotations) {
                annotations[id] = JsonUtils.annotationsFromJson(clip.annotationsJson)
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(Unit) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                players.forEach { it.pause() }
                isPlaying = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            players.forEach { it.release() }
        }
    }

    // 偏移锁定同步循环（posB = posA + (anchorB - anchorA)，容差收紧至 40ms）
    LaunchedEffect(syncEnabled, players, selectedIds) {
        while (isActive) {
            if (players.isNotEmpty()) {
                val master = players[0]
                isPlaying = master.isPlaying
                if (syncEnabled && players.size > 1) {
                    val masterId = selectedIds.getOrNull(0) ?: -1L
                    val masterAnchor = anchors[masterId] ?: 0L
                    val masterPos = master.currentPosition
                    players.drop(1).forEachIndexed { idx, p ->
                        val slaveId = selectedIds.getOrNull(idx + 1) ?: return@forEachIndexed
                        val slaveAnchor = anchors[slaveId] ?: 0L
                        val targetPos = (masterPos + (slaveAnchor - masterAnchor))
                            .coerceIn(0L, p.duration.takeIf { it > 0 } ?: Long.MAX_VALUE)
                        if (abs(p.currentPosition - targetPos) > 45L) {
                            p.seekTo(targetPos)
                        }
                        if (master.isPlaying && !p.isPlaying) p.play()
                        if (!master.isPlaying && p.isPlaying) p.pause()
                    }
                }
            }
            delay(40)
        }
    }

    LaunchedEffect(speed, players) {
        players.forEach { it.setPlaybackSpeed(speed) }
    }

    fun stepAllFrames(deltaFrames: Int) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        players.forEachIndexed { idx, p ->
            p.pause()
            val clip = clips.getOrNull(idx)
            val fps = p.videoFormat?.frameRate?.takeIf { it > 0f } ?: clip?.fps ?: 30f
            val frameMs = (1000f / fps).toLong().coerceAtLeast(16L)
            val maxPos = p.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
            p.seekTo((p.currentPosition + deltaFrames * frameMs).coerceIn(0L, maxPos))
        }
        isPlaying = false
    }

    fun alignToAnchorsAndPause() {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        players.forEachIndexed { idx, p ->
            p.pause()
            val id = selectedIds.getOrNull(idx) ?: return@forEachIndexed
            val a = anchors[id] ?: 0L
            p.seekTo(a)
        }
        isPlaying = false
        syncEnabled = true
        Toast.makeText(context, "已对齐各路触球锚点并锁定偏移同步", Toast.LENGTH_SHORT).show()
    }

    fun captureCompositeAndShare() {
        val bitmaps = clips.indices.mapNotNull { i ->
            val tv = playerViews[i]?.videoSurfaceView as? TextureView
            tv?.bitmap
        }
        if (bitmaps.isEmpty()) {
            Toast.makeText(context, "画面尚未就绪，请稍后再试", Toast.LENGTH_SHORT).show()
            return
        }
        val targetH = bitmaps.maxOf { it.height }.coerceAtMost(1080)
        val scaled = bitmaps.map { bmp ->
            val w = (bmp.width.toFloat() * targetH / bmp.height.coerceAtLeast(1)).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(bmp, w, targetH, true)
        }
        val totalW = scaled.sumOf { it.width }
        val composite = Bitmap.createBitmap(totalW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(composite)
        var xCursor = 0f
        scaled.forEachIndexed { idx, bmp ->
            canvas.drawBitmap(bmp, xCursor, 0f, null)
            // 把对应路的标注也绘到截图上
            val id = selectedIds.getOrNull(idx) ?: -1L
            val strokes = annotations[id].orEmpty()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.parseColor("#E85D2A")
                strokeWidth = 6f
                style = Paint.Style.STROKE
            }
            strokes.forEach { s ->
                if (s.points.size >= 2) {
                    for (k in 0 until s.points.lastIndex) {
                        canvas.drawLine(
                            xCursor + s.points[k].first * bmp.width,
                            s.points[k].second * bmp.height,
                            xCursor + s.points[k + 1].first * bmp.width,
                            s.points[k + 1].second * bmp.height,
                            paint,
                        )
                    }
                }
            }
            xCursor += bmp.width
        }
        val dir = File(context.filesDir, "screenshots").apply { mkdirs() }
        val file = File(dir, "cmp_${System.currentTimeMillis()}.png")
        file.outputStream().use { composite.compress(Bitmap.CompressFormat.PNG, 95, it) }
        Toast.makeText(context, "已保存双屏对比截图", Toast.LENGTH_SHORT).show()
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(share, "分享对比截图"))
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // 主画面区（≥85% 沉浸空间）
        if (clips.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("请选择 2~3 段视频进行同屏动作比对", color = Color.White, style = MaterialTheme.typography.titleMedium)
                    Surface(
                        onClick = { showAdd = true },
                        shape = RoundedCornerShape(12.dp),
                        color = PingPangColors.TableBlue,
                    ) {
                        Text("＋ 选择视频（支持我的 + 参考跨区对比）", color = Color.White, modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp))
                    }
                }
            }
        } else {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                clips.forEachIndexed { idx, clip ->
                    ComparePaneV3(
                        clip = clip,
                        player = players.getOrNull(idx),
                        mirrored = mirroredMap[clip.id] == true,
                        anchorMs = anchors[clip.id],
                        strokes = annotations[clip.id].orEmpty(),
                        drawTool = drawTool,
                        onToggleMirror = { mirroredMap[clip.id] = !(mirroredMap[clip.id] == true) },
                        onSetAnchor = { posMs ->
                            anchors[clip.id] = posMs
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            scope.launch {
                                dao.update(clip.copy(anchorsJson = JsonUtils.anchorsToJson(listOf(JsonUtils.VideoAnchor("触球", posMs)))))
                            }
                            Toast.makeText(context, "${clip.title.ifBlank { "第${idx + 1}路" }} 已定触球锚点", Toast.LENGTH_SHORT).show()
                        },
                        onAddStroke = { stroke ->
                            val updated = annotations[clip.id].orEmpty() + stroke
                            annotations[clip.id] = updated
                            scope.launch { dao.update(clip.copy(annotationsJson = JsonUtils.annotationsToJson(updated))) }
                        },
                        onUndoStroke = {
                            val list = annotations[clip.id].orEmpty()
                            if (list.isNotEmpty()) {
                                val updated = list.dropLast(1)
                                annotations[clip.id] = updated
                                scope.launch { dao.update(clip.copy(annotationsJson = JsonUtils.annotationsToJson(updated))) }
                            }
                        },
                        onToggleToolbar = { showToolbar = !showToolbar },
                        onRemove = { selectedIds = selectedIds - clip.id },
                        onRegisterView = { v -> playerViews[idx] = v },
                        modifier = Modifier.weight(1f).fillMaxSize(),
                    )
                }
            }
        }

        // 半透明顶部悬浮工具条
        if (showToolbar || clips.isEmpty()) {
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.Close, contentDescription = "退出", tint = Color.White)
                }
                if (clips.size < 3) {
                    IconButton(onClick = { showAdd = true }) {
                        Icon(Icons.Filled.Add, contentDescription = "添加视频", tint = Color.White)
                    }
                }
                IconButton(onClick = {
                    if (players.isEmpty()) return@IconButton
                    val nextPlay = !isPlaying
                    if (nextPlay) players.forEach { it.play() } else players.forEach { it.pause() }
                    isPlaying = nextPlay
                }) {
                    Icon(if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = "同步播放", tint = Color.White)
                }
                IconButton(onClick = { stepAllFrames(-1) }) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = "同步退一帧", tint = Color.White)
                }
                IconButton(onClick = { stepAllFrames(1) }) {
                    Icon(Icons.Filled.SkipNext, contentDescription = "同步进一帧", tint = Color.White)
                }
                FilterChip(
                    selected = syncEnabled,
                    onClick = { if (anchors.size >= 2) alignToAnchorsAndPause() else syncEnabled = !syncEnabled },
                    label = { Text(if (syncEnabled) "偏移同步" else "独立", style = MaterialTheme.typography.labelSmall) },
                )
                compareSpeeds.forEach { s ->
                    FilterChip(
                        selected = speed == s,
                        onClick = { speed = s },
                        label = { Text(if (s == 1f) "1×" else "${s}×", style = MaterialTheme.typography.labelSmall) },
                    )
                }
                Spacer(Modifier.weight(1f))
                // 极简 3 工具标注开关（关 / 直线 / 量角）
                FilterChip(
                    selected = drawTool != DrawTool.NONE,
                    onClick = {
                        drawTool = when (drawTool) {
                            DrawTool.NONE -> DrawTool.LINE
                            DrawTool.LINE -> DrawTool.ANGLE
                            DrawTool.ANGLE -> DrawTool.NONE
                        }
                    },
                    label = {
                        Text(
                            when (drawTool) {
                                DrawTool.NONE -> "标注"
                                DrawTool.LINE -> "✎ 直线"
                                DrawTool.ANGLE -> "∠ 量角"
                            },
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
                )
                IconButton(onClick = { captureCompositeAndShare() }) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = "合图截图", tint = PingPangColors.BallOrangeLight)
                }
            }
        }
    }

    if (showAdd) {
        val candidates = allClips.filter { it.id !in selectedIds }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("添加比对视频（最多 3 段）") },
            text = {
                if (candidates.isEmpty()) {
                    Text("视频库中没有更多可选视频")
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(candidates, key = { it.id }) { c ->
                            val prefix = if (c.isReference) "[参考] " else "[我的] "
                            val name = c.title.ifBlank { c.date }
                            TextButton(onClick = {
                                selectedIds = (selectedIds + c.id).take(3)
                                showAdd = false
                            }) { Text("$prefix$name · ${c.durationMs / 1000}s") }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAdd = false }) { Text("关闭") } },
        )
    }
}

/**
 * 单路比对面板：
 * - 视频渲染 + 标注层位于独立变换容器内（支持双指缩放、单指平移、双击复位、水平镜像）
 * - 顶部控制与底部声波锚点条位于外层，永不随缩放飞出屏幕
 */
@Composable
private fun ComparePaneV3(
    clip: VideoClip,
    player: ExoPlayer?,
    mirrored: Boolean,
    anchorMs: Long?,
    strokes: List<JsonUtils.AnnotationStroke>,
    drawTool: DrawTool,
    onToggleMirror: () -> Unit,
    onSetAnchor: (Long) -> Unit,
    onAddStroke: (JsonUtils.AnnotationStroke) -> Unit,
    onUndoStroke: () -> Unit,
    onToggleToolbar: () -> Unit,
    onRemove: () -> Unit,
    onRegisterView: (PlayerView) -> Unit,
    modifier: Modifier = Modifier,
) {
    var scale by remember(clip.id) { mutableFloatStateOf(1f) }
    var offsetX by remember(clip.id) { mutableFloatStateOf(0f) }
    var offsetY by remember(clip.id) { mutableFloatStateOf(0f) }
    var positionMs by remember(clip.id) { mutableLongStateOf(0L) }
    var durationMs by remember(clip.id) { mutableLongStateOf(clip.durationMs.coerceAtLeast(1L)) }
    var waveform by remember(clip.id) { mutableStateOf<AudioWaveformAnalyzer.WaveformResult?>(null) }

    // 临时绘制状态
    var lineStart by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var lineEnd by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var anglePoints by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }

    LaunchedEffect(clip.filePath) {
        waveform = AudioWaveformAnalyzer.analyze(clip.filePath, bucketCount = 72)
    }

    LaunchedEffect(player) {
        while (player != null) {
            positionMs = player.currentPosition
            if (player.duration > 0) durationMs = player.duration
            delay(80)
        }
    }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        if (drawTool == DrawTool.NONE) {
            scale = (scale * zoomChange).coerceIn(1f, 8f)
            offsetX += panChange.x
            offsetY += panChange.y
        }
    }

    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF0A0D12))
            .clipToBounds(),
    ) {
        // 1. 隔离的视频 + 标注变换层（缩放/平移/镜像只作用在此层！）
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = if (mirrored) -scale else scale
                    scaleY = scale
                    translationX = offsetX
                    translationY = offsetY
                }
                .then(
                    if (drawTool == DrawTool.NONE) {
                        Modifier
                            .transformable(transformState)
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onTap = { onToggleToolbar() },
                                    onDoubleTap = {
                                        scale = 1f
                                        offsetX = 0f
                                        offsetY = 0f
                                    },
                                )
                            }
                    } else if (drawTool == DrawTool.LINE) {
                        Modifier.pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { pos ->
                                    val p = (pos.x / size.width.coerceAtLeast(1)) to (pos.y / size.height.coerceAtLeast(1))
                                    lineStart = p
                                    lineEnd = p
                                },
                                onDrag = { change, _ ->
                                    val pos = change.position
                                    lineEnd = (pos.x / size.width.coerceAtLeast(1)) to (pos.y / size.height.coerceAtLeast(1))
                                },
                                onDragEnd = {
                                    val a = lineStart
                                    val b = lineEnd
                                    if (a != null && b != null) {
                                        onAddStroke(JsonUtils.AnnotationStroke("LINE", listOf(a, b)))
                                    }
                                    lineStart = null
                                    lineEnd = null
                                },
                            )
                        }
                    } else {
                        Modifier.pointerInput(Unit) {
                            detectTapGestures { pos ->
                                val pt = (pos.x / size.width.coerceAtLeast(1)) to (pos.y / size.height.coerceAtLeast(1))
                                val next = anglePoints + pt
                                if (next.size == 3) {
                                    onAddStroke(JsonUtils.AnnotationStroke("ANGLE", next))
                                    anglePoints = emptyList()
                                } else {
                                    anglePoints = next
                                }
                            }
                        }
                    }
                )
        ) {
            AndroidView(
                factory = { ctx ->
                    (LayoutInflater.from(ctx).inflate(R.layout.view_texture_player, null) as PlayerView).apply {
                        this.player = player
                        useController = false
                        onRegisterView(this)
                    }
                },
                update = { view ->
                    if (view.player !== player) view.player = player
                    onRegisterView(view)
                },
                modifier = Modifier.fillMaxSize(),
            )

            // 极简矢量标注叠加层（直线 + 三点量角度数）
            Canvas(Modifier.fillMaxSize()) {
                val drawStroke = { s: JsonUtils.AnnotationStroke ->
                    val color = Color(s.colorHex)
                    if (s.kind == "LINE" && s.points.size >= 2) {
                        val p1 = Offset(s.points[0].first * size.width, s.points[0].second * size.height)
                        val p2 = Offset(s.points[1].first * size.width, s.points[1].second * size.height)
                        drawLine(color, p1, p2, strokeWidth = 5f, cap = StrokeCap.Round)
                        drawCircle(color, radius = 6f, center = p2)
                    } else if (s.kind == "ANGLE" && s.points.size == 3) {
                        val a = Offset(s.points[0].first * size.width, s.points[0].second * size.height)
                        val v = Offset(s.points[1].first * size.width, s.points[1].second * size.height)
                        val b = Offset(s.points[2].first * size.width, s.points[2].second * size.height)
                        drawLine(Color(0xFF34D399), v, a, strokeWidth = 5f, cap = StrokeCap.Round)
                        drawLine(Color(0xFF34D399), v, b, strokeWidth = 5f, cap = StrokeCap.Round)
                        drawCircle(Color.White, radius = 7f, center = v)
                        val deg = computeAngleDeg(a, v, b)
                        drawContext.canvas.nativeCanvas.drawText(
                            "${deg}°",
                            v.x + 14f,
                            v.y - 12f,
                            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                this.color = android.graphics.Color.WHITE
                                textSize = 34f
                                isFakeBoldText = true
                            },
                        )
                    }
                }
                strokes.forEach(drawStroke)
                val ls = lineStart
                val le = lineEnd
                if (ls != null && le != null) {
                    drawLine(
                        PingPangColors.BallOrange,
                        Offset(ls.first * size.width, ls.second * size.height),
                        Offset(le.first * size.width, le.second * size.height),
                        strokeWidth = 5f,
                        cap = StrokeCap.Round,
                    )
                }
                anglePoints.forEach { p ->
                    drawCircle(Color(0xFF34D399), radius = 8f, center = Offset(p.first * size.width, p.second * size.height))
                }
            }
        }

        // 2. 独立外层悬浮标签条（绝不随缩放飞出！）
        Row(
            Modifier
                .align(Alignment.TopStart)
                .padding(top = 48.dp, start = 6.dp, end = 6.dp)
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                clip.title.ifBlank { clip.date },
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
            )
            IconButton(onClick = onToggleMirror, modifier = Modifier.size(28.dp)) {
                Icon(
                    Icons.Filled.Flip,
                    contentDescription = "水平镜像",
                    tint = if (mirrored) PingPangColors.BallOrangeLight else Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }
            IconButton(onClick = { onSetAnchor(positionMs) }, modifier = Modifier.size(28.dp)) {
                Icon(
                    Icons.Filled.Anchor,
                    contentDescription = "定触球锚点",
                    tint = if (anchorMs != null) Color(0xFF34D399) else Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }
            if (scale > 1.05f || offsetX != 0f || offsetY != 0f) {
                IconButton(onClick = { scale = 1f; offsetX = 0f; offsetY = 0f }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Filled.Refresh, contentDescription = "复位缩放", tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
            if (strokes.isNotEmpty()) {
                IconButton(onClick = onUndoStroke, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Filled.Undo, contentDescription = "撤销标注", tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
            IconButton(onClick = onRemove, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Filled.Close, contentDescription = "移除", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(15.dp))
            }
        }

        // 3. 底部迷你声波进度条（点橙色击球声尖峰 1 秒找触球帧！）
        val buckets = waveform?.buckets ?: List(48) { 0.15f }
        val ratio = (positionMs.toFloat() / durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
        val anchorRatio = anchorMs?.let { (it.toFloat() / durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f) }
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.62f))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Canvas(
                Modifier
                    .weight(1f)
                    .height(26.dp)
                    .pointerInput(durationMs) {
                        detectTapGestures { off ->
                            val r = (off.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            player?.seekTo((r * durationMs).toLong())
                        }
                    }
            ) {
                val n = buckets.size.coerceAtLeast(1)
                val sw = size.width / n
                val mid = size.height / 2f
                buckets.forEachIndexed { idx, amp ->
                    val x = idx * sw + sw / 2f
                    val h = (amp * size.height * 0.45f).coerceAtLeast(2f)
                    val color = when {
                        amp >= 0.55f -> PingPangColors.BallOrangeLight
                        idx.toFloat() / n <= ratio -> PingPangColors.TableBlueLight
                        else -> Color.White.copy(alpha = 0.35f)
                    }
                    drawLine(color, Offset(x, mid - h), Offset(x, mid + h), strokeWidth = (sw * 0.55f).coerceIn(1.5f, 4f))
                }
                anchorRatio?.let { ar ->
                    drawLine(Color(0xFF34D399), Offset(ar * size.width, 0f), Offset(ar * size.width, size.height), strokeWidth = 3f)
                }
                drawLine(Color.White, Offset(ratio * size.width, 0f), Offset(ratio * size.width, size.height), strokeWidth = 2.5f)
            }
            Text(
                String.format(Locale.US, "%.2fs", positionMs / 1000f),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

private fun computeAngleDeg(a: Offset, vertex: Offset, b: Offset): Int {
    val v1x = a.x - vertex.x
    val v1y = a.y - vertex.y
    val v2x = b.x - vertex.x
    val v2y = b.y - vertex.y
    val mag = hypot(v1x, v1y) * hypot(v2x, v2y)
    if (mag < 1e-4f) return 0
    val cos = ((v1x * v2x + v1y * v2y) / mag).coerceIn(-1f, 1f)
    return Math.toDegrees(acos(cos.toDouble())).toInt()
}
