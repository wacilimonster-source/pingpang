package com.pingpang.app.ui.video

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.pingpang.app.PingPangApp
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.TrainingTemplates
import com.pingpang.app.data.VideoThumbnailer
import com.pingpang.app.data.model.VideoClip
import com.pingpang.app.ui.theme.PingPangColors
import com.pingpang.app.util.MediaHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.ArrayDeque
import java.util.concurrent.Executors

/**
 * 拍摄与延迟回看合页（P2-CAPTURE）：
 * - 录像模式：HD 高流畅录制 + 球台水平参考线 + 优雅 stop + 拍完 3 秒轻命名打标抽屉
 * - 延迟回看模式：纯内存环形帧缓冲（5s/10s/15s），规避 MP4 moov 限制，支持冻结与逐帧回看刚才那一拍
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordScreen(
    initialMode: String = "record",
    onBack: () -> Unit,
    onSaved: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf(initialMode) } // "record" / "delay"
    var showGuide by remember { mutableStateOf(true) }
    var cameraSelector by remember { mutableStateOf(CameraSelector.DEFAULT_BACK_CAMERA) }

    val previewView = remember { PreviewView(context) }
    var recording by remember { mutableStateOf(false) }
    var stopping by remember { mutableStateOf(false) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var recordSeconds by remember { mutableIntStateOf(0) }

    // 录制或落盘期间拦截系统返回键，防止误触导致 MP4 损坏
    BackHandler(enabled = recording || stopping) {
        Toast.makeText(context, "请先点击停止录制后再返回", Toast.LENGTH_SHORT).show()
    }

    // 拍完 3 秒轻命名弹窗
    var justSavedClip by remember { mutableStateOf<VideoClip?>(null) }

    // 延迟回看环形帧缓冲状态
    var delaySec by remember { mutableIntStateOf(8) }
    var delayFrozen by remember { mutableStateOf(false) }
    val ringBuffer = remember { ArrayDeque<Pair<Long, Bitmap>>(160) }
    var frozenFrames by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var frozenIndex by remember { mutableIntStateOf(0) }
    var currentDelayedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        granted = res[Manifest.permission.CAMERA] == true
    }

    LaunchedEffect(Unit) {
        if (!granted) permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
    }

    // 保持常亮
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            runCatching { activeRecording?.stop() }
            activeRecording = null
            analysisExecutor.shutdown()
            ProcessCameraProvider.getInstance(context).addListener({
                runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() }
            }, ContextCompat.getMainExecutor(context))
        }
    }

    LaunchedEffect(recording) {
        recordSeconds = 0
        while (recording) {
            kotlinx.coroutines.delay(1000)
            recordSeconds++
        }
    }

    fun bindCameraForCurrentMode() {
        if (!granted) return
        ProcessCameraProvider.getInstance(context).addListener({
            runCatching {
                val provider = ProcessCameraProvider.getInstance(context).get()
                provider.unbindAll()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                if (mode == "delay") {
                    var lastSampleMs = 0L
                    val analyzer = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analyzer.setAnalyzer(analysisExecutor) { imageProxy ->
                        try {
                            val now = System.currentTimeMillis()
                            // 约 8fps 降采样进环形缓冲，极省内存且足够看清挥拍轨迹
                            if (!delayFrozen && now - lastSampleMs >= 120L) {
                                lastSampleMs = now
                                val rawBmp = imageProxy.toBitmap()
                                val rot = imageProxy.imageInfo.rotationDegrees.toFloat()
                                val scale = 360f / maxOf(rawBmp.width, rawBmp.height).coerceAtLeast(1)
                                val m = Matrix().apply {
                                    postScale(scale, scale)
                                    if (rot != 0f) postRotate(rot)
                                }
                                val small = Bitmap.createBitmap(rawBmp, 0, 0, rawBmp.width, rawBmp.height, m, true)
                                rawBmp.recycle()
                                synchronized(ringBuffer) {
                                    ringBuffer.addLast(now to small)
                                    val cutoff = now - (delaySec * 1000L + 2000L)
                                    while (ringBuffer.size > 96 || (ringBuffer.size > 10 && ringBuffer.first.first < cutoff)) {
                                        ringBuffer.removeFirst()
                                    }
                                    val targetTime = now - delaySec * 1000L
                                    val display = ringBuffer.firstOrNull { it.first >= targetTime }?.second
                                        ?: ringBuffer.firstOrNull()?.second
                                    if (display != null) {
                                        currentDelayedBitmap = display
                                    }
                                }
                            }
                        } catch (_: Exception) {
                        } finally {
                            imageProxy.close()
                        }
                    }
                    provider.bindToLifecycle(lifecycleOwner, cameraSelector, preview, analyzer)
                } else {
                    provider.bindToLifecycle(lifecycleOwner, cameraSelector, preview)
                }
            }
        }, ContextCompat.getMainExecutor(context))
    }

    LaunchedEffect(granted, cameraSelector, mode) {
        if (granted && !recording) {
            synchronized(ringBuffer) { ringBuffer.clear() }
            currentDelayedBitmap = null
            delayFrozen = false
            bindCameraForCurrentMode()
        }
    }

    fun saveClipAndPrompt(path: String) {
        scope.launch {
            val thumb = withContext(Dispatchers.IO) { VideoThumbnailer.generate(context, path) }
            var duration = 0L
            var fps = 30f
            withContext(Dispatchers.IO) {
                runCatching {
                    val r = MediaMetadataRetriever()
                    r.setDataSource(path)
                    duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    val frames = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toFloatOrNull()
                    if (frames != null && duration > 0) fps = (frames * 1000f / duration).coerceIn(15f, 240f)
                    r.release()
                }
            }
            val db = (context.applicationContext as PingPangApp).database
            val clip = VideoClip(
                filePath = path,
                date = java.time.LocalDate.now().toString(),
                source = "RECORDED",
                tagsJson = "[]",
                durationMs = duration,
                thumbPath = thumb,
                title = "训练录像",
                fps = fps,
            )
            val id = db.videoClipDao().insert(clip)
            justSavedClip = clip.copy(id = id)
        }
    }

    fun toggleRecording() {
        if (!granted) {
            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
            return
        }
        if (stopping) return
        if (recording) {
            runCatching { activeRecording?.stop() }
            activeRecording = null
            recording = false
            stopping = true
            return
        }
        if (!MediaHelper.ensureStorage(context, 200L * 1024 * 1024)) {
            Toast.makeText(context, "存储空间不足（需 ≥200MB）", Toast.LENGTH_SHORT).show()
            return
        }
        val dir = File(context.filesDir, "videos").apply { mkdirs() }
        val file = File(dir, "rec_${System.currentTimeMillis()}.mp4")
        ProcessCameraProvider.getInstance(context).addListener({
            val provider = ProcessCameraProvider.getInstance(context).get()
            try {
                // 优先 HD 高流畅度，避免球馆拖影
                val recorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(Quality.HD))
                    .build()
                val videoCapture = VideoCapture.withOutput(recorder)
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, cameraSelector, preview, videoCapture)
                recording = true

                val options = FileOutputOptions.Builder(file).build()
                val hasAudio = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                val pending = recorder.prepareRecording(context, options).let {
                    if (hasAudio) it.withAudioEnabled() else it
                }
                activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
                    if (event is VideoRecordEvent.Finalize) {
                        stopping = false
                        recording = false
                        activeRecording = null
                        if (event.hasError()) {
                            Toast.makeText(context, "录制出错：${event.cause?.message ?: event.error}", Toast.LENGTH_SHORT).show()
                        } else {
                            event.outputResults.outputUri.path?.let { saveClipAndPrompt(it) }
                        }
                    }
                }
            } catch (e: Exception) {
                recording = false
                Toast.makeText(context, "相机启动失败：${e.message}", Toast.LENGTH_SHORT).show()
            }
        }, ContextCompat.getMainExecutor(context))
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // 相机实时预览层（延迟模式下作为底层缓冲源）
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        // 延迟回看渲染层（覆盖在预览之上显示 N 秒前的自己）
        if (mode == "delay") {
            val bmp = if (delayFrozen) frozenFrames.getOrNull(frozenIndex) else currentDelayedBitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "延迟回看画面",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().background(Color.Black),
                )
            } else {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.65f)), contentAlignment = Alignment.Center) {
                    Text("正在缓冲 ${delaySec} 秒延迟画面…\n请先挥拍，${delaySec} 秒后抬头就能看到自己", color = Color.White)
                }
            }
        }

        // 球台水平参考线叠加层
        if (showGuide) {
            Canvas(Modifier.fillMaxSize()) {
                val guide = Color.White.copy(alpha = 0.35f)
                // 水平球台高度线
                drawLine(guide, Offset(0f, size.height * 0.62f), Offset(size.width, size.height * 0.62f), strokeWidth = 2f)
                // 中线参考
                drawLine(guide, Offset(size.width * 0.5f, size.height * 0.15f), Offset(size.width * 0.5f, size.height * 0.85f), strokeWidth = 1.5f)
            }
        }

        // 顶部状态与快捷切换栏
        Row(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(onClick = onBack, enabled = !recording && !stopping) {
                Text("‹ 返回", color = Color.White)
            }
            if (mode == "record" && recording) {
                val m = recordSeconds / 60
                val s = recordSeconds % 60
                Text(
                    "● ${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}",
                    color = PingPangColors.BallOrangeLight,
                    style = MaterialTheme.typography.titleMedium,
                )
            } else if (mode == "delay") {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(5, 8, 12).forEach { sec ->
                        FilterChip(
                            selected = delaySec == sec,
                            onClick = { delaySec = sec },
                            label = { Text("${sec}s") },
                        )
                    }
                }
            }
            TextButton(onClick = { showGuide = !showGuide }) {
                Text(if (showGuide) "隐藏参考线" else "球台参考线", color = Color.White)
            }
        }

        // 底部控制栏（模式切换 + 主操作）
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!recording && !stopping) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(
                        selected = mode == "record",
                        onClick = { mode = "record" },
                        label = { Text("高清录像") },
                    )
                    FilterChip(
                        selected = mode == "delay",
                        onClick = { mode = "delay" },
                        label = { Text("延迟回看 (${delaySec}s)") },
                    )
                }
            }

            if (mode == "record") {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Spacer(Modifier.size(64.dp))
                    // 专业相机快门环：待机红圆、录中圆角方块 + 触觉反馈
                    Box(
                        modifier = Modifier
                            .size(74.dp)
                            .clip(CircleShape)
                            .border(3.5.dp, Color.White, CircleShape)
                            .clickable(enabled = !stopping) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                toggleRecording()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (recording) 28.dp else 56.dp)
                                .clip(if (recording) RoundedCornerShape(7.dp) else CircleShape)
                                .background(PingPangColors.BallOrange),
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            cameraSelector = if (cameraSelector == CameraSelector.DEFAULT_BACK_CAMERA)
                                CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                        },
                        enabled = !recording && !stopping,
                    ) { Text("翻转", color = Color.White) }
                }
            } else {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (delayFrozen && frozenFrames.isNotEmpty()) {
                        OutlinedButton(onClick = { frozenIndex = (frozenIndex - 1).coerceAtLeast(0) }) {
                            Text("‹ 上一帧", color = Color.White)
                        }
                    }
                    Button(
                        onClick = {
                            if (!delayFrozen) {
                                synchronized(ringBuffer) {
                                    frozenFrames = ringBuffer.map { it.second }
                                }
                                frozenIndex = (frozenFrames.size - 1).coerceAtLeast(0)
                                delayFrozen = true
                            } else {
                                delayFrozen = false
                                frozenFrames = emptyList()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PingPangColors.BallOrange),
                    ) {
                        Text(if (delayFrozen) "恢复实时延迟" else "❄ 冻结细看刚才")
                    }
                    if (delayFrozen && frozenFrames.isNotEmpty()) {
                        OutlinedButton(onClick = { frozenIndex = (frozenIndex + 1).coerceAtMost(frozenFrames.lastIndex) }) {
                            Text("下一帧 ›", color = Color.White)
                        }
                    }
                }
            }
        }
    }

    // 拍完 3 秒轻归档抽屉（彻底解决视频库脸盲问题）
    justSavedClip?.let { saved ->
        var title by remember(saved.id) { mutableStateOf("") }
        var selectedTag by remember(saved.id) { mutableStateOf<String?>(null) }
        ModalBottomSheet(
            onDismissRequest = { justSavedClip = null; onSaved() },
            sheetState = rememberModalBottomSheetState(),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("已保存录像 · 1 秒命名归档", style = MaterialTheme.typography.titleMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(TrainingTemplates.videoQuickTags) { tag ->
                        FilterChip(
                            selected = selectedTag == tag,
                            onClick = {
                                selectedTag = tag
                                if (title.isBlank()) title = tag
                            },
                            label = { Text(tag) },
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("动作标题（可选）") },
                    placeholder = { Text("如：反手拧拉定点") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { justSavedClip = null; onSaved() },
                        modifier = Modifier.weight(1f),
                    ) { Text("跳过") }
                    Button(
                        onClick = {
                            scope.launch {
                                val db = (context.applicationContext as PingPangApp).database
                                db.videoClipDao().update(
                                    saved.copy(
                                        title = title.trim().ifBlank { selectedTag ?: "训练录像" },
                                        tagsJson = if (selectedTag != null) JsonUtils.listToString(listOf(selectedTag!!)) else "[]",
                                    )
                                )
                                justSavedClip = null
                                onSaved()
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("保存并返回") }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}
