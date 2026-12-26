package com.pingpang.app.ui.plan

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.pingpang.app.PingPangApp
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.TrainingTemplates
import com.pingpang.app.data.model.TrainingSession
import com.pingpang.app.data.model.VideoClip
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.CuePill
import com.pingpang.app.ui.components.SegmentedPill
import com.pingpang.app.ui.components.StepperField
import com.pingpang.app.ui.components.TopBar
import com.pingpang.app.util.LocalImage
import com.pingpang.app.util.MediaHelper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * 30 秒极速乒乓打卡（免键盘步进器 + 乒乓球原生量纲 + 上次参照复制 + PR 提示 + 语音输入 + 双向视频关联）。
 */
@Composable
fun CheckinScreen(
    planId: Long,
    prefillContent: String,
    prefillDurationMin: Int = 0,
    editSessionId: Long = -1L,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val db = (context.applicationContext as PingPangApp).database

    var content by remember { mutableStateOf(prefillContent) }
    var type by remember { mutableStateOf("MULTI_BALL") }
    var completed by remember { mutableStateOf("DONE") }
    var durationMin by remember { mutableIntStateOf(if (prefillDurationMin > 0) prefillDurationMin else 45) }
    var buckets by remember { mutableIntStateOf(4) }        // 多球筐数/组数
    var hitRate by remember { mutableIntStateOf(75) }       // 稳定度 %
    var bestRally by remember { mutableIntStateOf(0) }      // 单球最高连打板数
    var hitCount by remember { mutableIntStateOf(15) }      // 发接发达标数
    var totalCount by remember { mutableIntStateOf(20) }    // 发接发总球数
    var cueText by remember { mutableStateOf("") }          // 留给下次的一句话 Cue
    var notes by remember { mutableStateOf("") }
    var photos by remember { mutableStateOf<List<String>>(emptyList()) }
    var videoIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    var selectedGearId by remember { mutableStateOf<Long?>(null) }

    var dirty by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }
    var showVideoPicker by remember { mutableStateOf(false) }
    var showGearPicker by remember { mutableStateOf(false) }
    var allVideos by remember { mutableStateOf<List<VideoClip>>(emptyList()) }
    var previewPhoto by remember { mutableStateOf<String?>(null) }

    // 上次同类训练参照 + 历史最高记录（PR 判定）
    var lastSameSession by remember { mutableStateOf<TrainingSession?>(null) }
    var historyMaxHitRate by remember { mutableIntStateOf(0) }
    var historyMaxRally by remember { mutableIntStateOf(0) }

    val gears by db.gearDao().observeAll().collectAsState(initial = emptyList())

    LaunchedEffect(gears) {
        if (selectedGearId == null && editSessionId <= 0) {
            selectedGearId = gears.firstOrNull { it.isCurrent }?.id
        }
    }

    LaunchedEffect(editSessionId) {
        if (editSessionId > 0) {
            db.trainingSessionDao().getById(editSessionId)?.let { s ->
                content = s.content
                type = s.type
                completed = s.completed
                durationMin = s.durationMin.coerceAtLeast(0)
                val st = JsonUtils.stringToStats(s.statsJson)
                buckets = st["buckets"] ?: st["groups"] ?: 4
                hitRate = st["hitRate"] ?: 75
                bestRally = st["bestRally"] ?: 0
                hitCount = st["hitCount"] ?: 15
                totalCount = st["totalCount"] ?: 20
                cueText = s.cueText
                notes = s.notes
                selectedGearId = s.gearId
                photos = JsonUtils.stringToList(s.photosJson)
                videoIds = JsonUtils.stringToList(s.videosJson).mapNotNull { it.toLongOrNull() }
            }
        }
    }

    LaunchedEffect(content) {
        if (content.isNotBlank() && editSessionId <= 0) {
            val sameList = db.trainingSessionDao().byContent(content)
            lastSameSession = sameList.firstOrNull()
            historyMaxHitRate = sameList.mapNotNull { JsonUtils.stringToStats(it.statsJson)["hitRate"] }.maxOrNull() ?: 0
            historyMaxRally = sameList.mapNotNull { JsonUtils.stringToStats(it.statsJson)["bestRally"] }.maxOrNull() ?: 0
        } else {
            lastSameSession = null
        }
    }

    LaunchedEffect(Unit) {
        allVideos = db.videoClipDao().observeAll().first()
    }

    BackHandler(enabled = dirty) { showDiscard = true }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        scope.launch {
            val copied = uris.mapNotNull { MediaHelper.copyToInternal(context, it, "photos") }
            photos = (photos + copied).take(6)
            if (copied.isNotEmpty()) dirty = true
        }
    }

    // 系统语音输入（离线/在线由系统语音服务自动处理）
    var voiceTarget by remember { mutableStateOf("notes") }
    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                if (voiceTarget == "cue") {
                    cueText = if (cueText.isBlank()) spoken else "$cueText，$spoken"
                } else {
                    notes = if (notes.isBlank()) spoken else "$notes\n$spoken"
                }
                dirty = true
            }
        }
    }

    fun startVoice(target: String) {
        voiceTarget = target
        runCatching {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
                putExtra(RecognizerIntent.EXTRA_PROMPT, "请说出训练要点或心得")
            }
            voiceLauncher.launch(intent)
        }.onFailure {
            Toast.makeText(context, "当前设备未启用系统语音输入", Toast.LENGTH_SHORT).show()
        }
    }

    val typeKeys = listOf("MULTI_BALL", "SINGLE_BALL", "SERVE_RECEIVE")
    val typeIndex = typeKeys.indexOf(type).coerceAtLeast(0)
    val prMessage = remember(type, hitRate, bestRally, historyMaxHitRate, historyMaxRally, editSessionId) {
        if (editSessionId > 0) null
        else when {
            type == "SINGLE_BALL" && historyMaxRally > 0 && bestRally > historyMaxRally ->
                "新纪录！最高连续板数 ${historyMaxRally} → ${bestRally} 板"
            type == "MULTI_BALL" && historyMaxHitRate > 0 && hitRate > historyMaxHitRate ->
                "新纪录！稳定度 ${historyMaxHitRate}% → ${hitRate}%"
            else -> null
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TopBar(
            title = if (editSessionId > 0) "编辑训练记录" else "30 秒打卡",
            onBack = { if (dirty) showDiscard = true else onDone() },
        )

        // 训练类型分段胶囊
        SegmentedPill(
            options = listOf("多球", "单球", "发接发"),
            selectedIndex = typeIndex,
            onSelect = { idx -> type = typeKeys[idx]; dirty = true },
        )

        // 单行横向滚动模板胶囊（绝不占满整屏）
        val filteredTemplates = remember(type) { TrainingTemplates.all.filter { it.type == type } }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filteredTemplates) { t ->
                FilterChip(
                    selected = content == t.content,
                    onClick = {
                        content = t.content
                        if (t.defaultGroups > 0) buckets = t.defaultGroups
                        dirty = true
                    },
                    label = { Text(t.content, maxLines = 1) },
                )
            }
        }

        // 训练内容与完成状态
        AppCard(contentPadding = PaddingValues(14.dp)) {
            OutlinedTextField(
                value = content,
                onValueChange = { content = it; dirty = true },
                label = { Text("训练内容") },
                placeholder = { Text("如：反手拧拉定点 / 正手对拉") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("DONE" to "完成", "PARTIAL" to "部分", "SKIPPED" to "跳过").forEach { (v, label) ->
                    FilterChip(
                        selected = completed == v,
                        onClick = { completed = v; dirty = true },
                        label = { Text(label) },
                    )
                }
            }
        }

        // 上次同类训练灰字参照 + 一键复制
        lastSameSession?.let { prev ->
            val summary = JsonUtils.formatStatsChinese(prev.durationMin, prev.statsJson)
            AppCard(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "上次(${prev.date})：${summary.ifBlank { "无量化数据" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            val st = JsonUtils.stringToStats(prev.statsJson)
                            if (prev.durationMin > 0) durationMin = prev.durationMin
                            st["buckets"]?.let { buckets = it } ?: st["groups"]?.let { buckets = it }
                            st["hitRate"]?.let { hitRate = it }
                            st["bestRally"]?.let { bestRally = it }
                            st["hitCount"]?.let { hitCount = it }
                            st["totalCount"]?.let { totalCount = it }
                            dirty = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) { Text("复制上次") }
                }
            }
        }

        // 乒乓球原生量纲（全免键盘）
        AppCard(contentPadding = PaddingValues(14.dp)) {
            Text("时长（分钟）", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(20, 30, 45, 60, 90).forEach { m ->
                    FilterChip(
                        selected = durationMin == m,
                        onClick = { durationMin = m; dirty = true },
                        label = { Text("${m}分") },
                    )
                }
            }
            StepperField(
                label = "精确微调时长",
                value = durationMin,
                unit = "分",
                step = 5,
                min = 5,
                max = 300,
                onValueChange = { durationMin = it; dirty = true },
            )

            when (type) {
                "MULTI_BALL" -> {
                    StepperField(
                        label = "训练量（筐 / 组）",
                        value = buckets,
                        unit = "筐",
                        step = 1,
                        min = 1,
                        max = 30,
                        onValueChange = { buckets = it; dirty = true },
                    )
                    Text("上台稳定度（一秒快选）", style = MaterialTheme.typography.titleSmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(TrainingTemplates.stabilityTiers) { (label, pct) ->
                            FilterChip(
                                selected = hitRate == pct,
                                onClick = { hitRate = pct; dirty = true },
                                label = { Text(label) },
                            )
                        }
                    }
                }
                "SINGLE_BALL" -> {
                    StepperField(
                        label = "最高连续上台板数",
                        value = bestRally,
                        unit = "板",
                        step = 2,
                        min = 0,
                        max = 500,
                        onValueChange = { bestRally = it; dirty = true },
                    )
                }
                else -> {
                    StepperField(
                        label = "落点/二跳达标球数",
                        value = hitCount,
                        unit = "球",
                        step = 1,
                        min = 0,
                        max = totalCount.coerceAtLeast(1),
                        onValueChange = { hitCount = it; dirty = true },
                    )
                    StepperField(
                        label = "本组总发/接球数",
                        value = totalCount,
                        unit = "球",
                        step = 5,
                        min = 5,
                        max = 200,
                        onValueChange = {
                            totalCount = it
                            if (hitCount > it) hitCount = it
                            dirty = true
                        },
                    )
                }
            }
        }

        if (prMessage != null) {
            CuePill(text = prMessage, modifier = Modifier.fillMaxWidth())
        }

        // 留给下次练前的一句话提示（Cue）+ 心得（支持语音输入）
        AppCard(contentPadding = PaddingValues(14.dp)) {
            OutlinedTextField(
                value = cueText,
                onValueChange = { cueText = it; dirty = true },
                label = { Text("留给下次练前的 1 句话提示（自动置顶首页）") },
                placeholder = { Text("如：别急着发力，等球到高点再摩擦") },
                singleLine = true,
                trailingIcon = {
                    IconButton(onClick = { startVoice("cue") }) {
                        Icon(Icons.Filled.Mic, contentDescription = "语音输入提示")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it; dirty = true },
                label = { Text("问题与收获（可选）") },
                minLines = 2,
                trailingIcon = {
                    IconButton(onClick = { startVoice("notes") }) {
                        Icon(Icons.Filled.Mic, contentDescription = "语音输入心得")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // 器材、照片、视频轻量关联行
        AppCard(contentPadding = PaddingValues(14.dp)) {
            val gearName = gears.firstOrNull { it.id == selectedGearId }?.let { "${it.blade} / ${it.fhRubber}" }
                ?: "未关联器材"
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("本次器材：$gearName", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                if (gears.isNotEmpty()) {
                    TextButton(onClick = { showGearPicker = true }) { Text("切换") }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { photoPicker.launch("image/*") }, modifier = Modifier.weight(1f)) {
                    Text("照片 (${photos.size}/6)")
                }
                OutlinedButton(
                    onClick = {
                        if (allVideos.isEmpty()) Toast.makeText(context, "视频库为空，可先拍摄或导入", Toast.LENGTH_SHORT).show()
                        else showVideoPicker = true
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("关联视频 (${videoIds.size})")
                }
            }

            if (photos.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(photos.size) { i ->
                        Box {
                            LocalImage(
                                path = photos[i],
                                modifier = Modifier
                                    .size(72.dp)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { previewPhoto = photos[i] },
                                contentDescription = null,
                            )
                            IconButton(
                                onClick = { photos = photos.filterIndexed { idx, _ -> idx != i }; dirty = true },
                                modifier = Modifier.align(Alignment.TopEnd).size(22.dp),
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "删除照片", modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        }

        Button(
            onClick = {
                if (content.isBlank()) {
                    Toast.makeText(context, "请填写训练内容", Toast.LENGTH_SHORT).show()
                    return@Button
                }
                val stats = LinkedHashMap<String, Int>()
                stats["durationMin"] = durationMin
                when (type) {
                    "MULTI_BALL" -> {
                        stats["buckets"] = buckets
                        stats["groups"] = buckets
                        stats["hitRate"] = hitRate
                    }
                    "SINGLE_BALL" -> {
                        if (bestRally > 0) stats["bestRally"] = bestRally
                    }
                    else -> {
                        stats["hitCount"] = hitCount
                        stats["totalCount"] = totalCount
                        if (totalCount > 0) stats["hitRate"] = (hitCount * 100 / totalCount)
                    }
                }
                scope.launch {
                    val existing = if (editSessionId > 0) db.trainingSessionDao().getById(editSessionId) else null
                    val savedId = if (existing != null) {
                        db.trainingSessionDao().update(
                            existing.copy(
                                type = type,
                                content = content.trim(),
                                durationMin = durationMin,
                                completed = completed,
                                statsJson = JsonUtils.statsToString(stats),
                                notes = notes.trim(),
                                cueText = cueText.trim(),
                                gearId = selectedGearId,
                                photosJson = JsonUtils.listToString(photos),
                                videosJson = JsonUtils.listToString(videoIds.map { it.toString() }),
                            )
                        )
                        existing.id
                    } else {
                        db.trainingSessionDao().insert(
                            TrainingSession(
                                planId = if (planId > 0) planId else null,
                                date = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE),
                                type = type,
                                content = content.trim(),
                                durationMin = durationMin,
                                completed = completed,
                                statsJson = JsonUtils.statsToString(stats),
                                notes = notes.trim(),
                                photosJson = JsonUtils.listToString(photos),
                                videosJson = JsonUtils.listToString(videoIds.map { it.toString() }),
                                source = if (prefillDurationMin > 0) "LIVE" else "MANUAL",
                                gearId = selectedGearId,
                                cueText = cueText.trim(),
                            )
                        )
                    }
                    // 双向回写关联视频，确保首页待办同步清零
                    videoIds.forEach { vid ->
                        db.videoClipDao().getById(vid)?.let { vc ->
                            db.videoClipDao().update(vc.copy(linkedType = "TRAINING", linkedId = savedId))
                        }
                    }
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    Toast.makeText(context, if (existing != null) "已更新" else "已保存打卡", Toast.LENGTH_SHORT).show()
                    onDone()
                }
            },
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(14.dp),
        ) {
            Text("保存打卡记录", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(16.dp))
    }

    if (showDiscard) {
        AlertDialog(
            onDismissRequest = { showDiscard = false },
            title = { Text("放弃本次打卡？") },
            text = { Text("返回将丢失尚未保存的内容。") },
            confirmButton = { TextButton(onClick = onDone) { Text("放弃") } },
            dismissButton = { TextButton(onClick = { showDiscard = false }) { Text("继续填写") } },
        )
    }

    if (showVideoPicker) {
        AlertDialog(
            onDismissRequest = { showVideoPicker = false },
            title = { Text("选择关联视频") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(allVideos, key = { it.id }) { v ->
                        val selected = v.id in videoIds
                        val label = v.title.ifBlank { "${v.date} · ${v.durationMs / 1000}s" }
                        FilterChip(
                            selected = selected,
                            onClick = {
                                videoIds = if (selected) videoIds - v.id else videoIds + v.id
                                dirty = true
                            },
                            label = { Text(label) },
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showVideoPicker = false }) { Text("完成") } },
        )
    }

    if (showGearPicker) {
        AlertDialog(
            onDismissRequest = { showGearPicker = false },
            title = { Text("选择本次器材") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    gears.forEach { g ->
                        FilterChip(
                            selected = selectedGearId == g.id,
                            onClick = { selectedGearId = g.id; dirty = true; showGearPicker = false },
                            label = { Text("${g.name} (${g.blade})") },
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showGearPicker = false }) { Text("关闭") } },
        )
    }

    previewPhoto?.let { path ->
        com.pingpang.app.util.FullscreenPhotoPreview(path = path, onDismiss = { previewPhoto = null })
    }
}
