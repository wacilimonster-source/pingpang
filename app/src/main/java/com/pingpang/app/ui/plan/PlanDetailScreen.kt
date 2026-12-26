package com.pingpang.app.ui.plan

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pingpang.app.PingPangApp
import com.pingpang.app.ai.AiPlanService
import com.pingpang.app.data.DataCleaner
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.TrainingTemplates
import com.pingpang.app.data.model.TrainingSession
import com.pingpang.app.data.model.WeekReview
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.EmptyStateCard
import com.pingpang.app.ui.components.StepperField
import com.pingpang.app.ui.components.TagBadge
import com.pingpang.app.ui.components.TopBar
import com.pingpang.app.ui.theme.PingPangColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * 阶段计划详情：周切换 + 训练课快速打卡（已修复不覆盖既有指标）+ AI 周检讨写回下周计划。
 */
@Composable
fun PlanDetailScreen(
    stageId: Long,
    onEdit: () -> Unit,
    onCheckin: (planId: Long, content: String) -> Unit,
    onStartLive: (planId: Long, content: String) -> Unit = { _, _ -> },
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = (context.applicationContext as PingPangApp).database

    var weekIndex by remember { mutableIntStateOf(0) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var quickCheckin by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showWeekReview by remember { mutableStateOf(false) }

    val stage by db.stagePlanDao().observeById(stageId).collectAsState(initial = null)
    val weeks by db.weekPlanDao().observeForStage(stageId).collectAsState(initial = emptyList())
    val allSessions by db.trainingSessionDao().observeAll().collectAsState(initial = emptyList())

    LaunchedEffect(weeks.size) {
        if (weekIndex >= weeks.size) weekIndex = (weeks.size - 1).coerceAtLeast(0)
    }

    val currentWeek = weeks.getOrNull(weekIndex)
    val weekRange = remember(stage, currentWeek) {
        if (stage == null || currentWeek == null) null
        else {
            val start = runCatching {
                LocalDate.parse(stage!!.startDate).plusWeeks((currentWeek.weekNo - 1).toLong())
            }.getOrDefault(LocalDate.now())
            start to start.plusDays(6)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TopBar(
            title = stage?.title ?: "阶段计划",
            onBack = onBack,
            actions = {
                IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, contentDescription = "编辑") }
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, contentDescription = "删除") }
            },
        )

        stage?.let { s ->
            AppCard(contentPadding = PaddingValues(14.dp)) {
                Text(s.goal, style = MaterialTheme.typography.bodyMedium)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TagBadge(if (s.status == "PAUSED") "已暂停" else "进行中")
                    Text(
                        "${s.startDate} ~ ${s.endDate} · 每周 ${s.weeklyTimes} 次",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            scope.launch {
                                val nextStatus = if (s.status == "PAUSED") "ACTIVE" else "PAUSED"
                                db.stagePlanDao().update(s.copy(status = nextStatus, pausedAt = if (nextStatus == "PAUSED") System.currentTimeMillis() else null))
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    ) { Text(if (s.status == "PAUSED") "恢复" else "暂停") }
                }
            }
        }

        if (weeks.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(weeks) { i, w ->
                    FilterChip(
                        selected = i == weekIndex,
                        onClick = { weekIndex = i },
                        label = { Text("第 ${w.weekNo} 周") },
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(currentWeek?.theme ?: "暂无周计划", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (currentWeek != null) {
                TextButton(onClick = { showWeekReview = true }) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = PingPangColors.BallOrange)
                    Text(" AI 周检讨", color = PingPangColors.BallOrange)
                }
            }
        }

        val sessions = currentWeek?.let { JsonUtils.sessionsFromJson(it.sessionsJson) } ?: emptyList()
        if (sessions.isEmpty()) {
            EmptyStateCard(
                title = "本周还没有训练课",
                subtitle = "点击下方添加训练课，或点右上角用 AI 周检讨生成下周安排",
            )
        } else {
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(sessions) { (type, content) ->
                    val doneSession = findExisting(allSessions, content, weekRange)
                    AppCard(onClick = { quickCheckin = type to content }, contentPadding = PaddingValues(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("[$type] $content", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    statusText(doneSession),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (doneSession?.completed == "DONE") PingPangColors.JadeGreen
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = { onStartLive(stageId, content) }) { Text("开练") }
                            TextButton(onClick = { onCheckin(stageId, content) }) { Text("打卡") }
                        }
                    }
                }
            }
        }

        OutlinedButton(
            onClick = { showAddDialog = true },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Text("添加训练课")
        }
    }

    // 快速打卡抽屉（修复：保留已有 groups/reps/buckets 等字段不覆盖清空！）
    quickCheckin?.let { (type, content) ->
        QuickCheckinSheet(
            stageId = stageId,
            type = type,
            content = content,
            existing = findExisting(allSessions, content, weekRange),
            onDismiss = { quickCheckin = null },
            onFull = { quickCheckin = null; onCheckin(stageId, content) },
        )
    }

    // AI 周检讨抽屉：汇总本周 → AI 建议 → 勾选写回下周 WeekPlan
    if (showWeekReview && currentWeek != null) {
        val nextWeek = weeks.getOrNull(weekIndex + 1) ?: currentWeek
        WeekReviewSheet(
            stageId = stageId,
            weekNo = currentWeek.weekNo,
            weekTheme = currentWeek.theme,
            weekSessions = allSessions.filter { s ->
                weekRange != null && runCatching {
                    val d = LocalDate.parse(s.date)
                    !d.isBefore(weekRange.first) && !d.isAfter(weekRange.second)
                }.getOrDefault(false)
            },
            targetWeek = nextWeek,
            onDismiss = { showWeekReview = false },
        )
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("添加训练课") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(TrainingTemplates.all) { t ->
                        TextButton(onClick = {
                            scope.launch {
                                val w = currentWeek ?: return@launch
                                val list = JsonUtils.sessionsFromJson(w.sessionsJson).toMutableList()
                                list.add(TrainingTemplates.typeLabel(t.type) to t.content)
                                db.weekPlanDao().update(w.copy(sessionsJson = JsonUtils.sessionsToJson(list)))
                                showAddDialog = false
                            }
                        }) { Text("${TrainingTemplates.typeLabel(t.type)} · ${t.content}") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAddDialog = false }) { Text("关闭") } },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除阶段计划？") },
            text = { Text("将同时删除该计划下的周计划与关联训练记录，不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            db.trainingSessionDao().forPlan(stageId).forEach { DataCleaner.deleteSessionPhotos(it) }
                        }
                        db.trainingSessionDao().deleteByPlan(stageId)
                        db.weekPlanDao().deleteByStage(stageId)
                        db.stagePlanDao().deleteById(stageId)
                        onBack()
                    }
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickCheckinSheet(
    stageId: Long,
    type: String,
    content: String,
    existing: TrainingSession?,
    onDismiss: () -> Unit,
    onFull: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = (context.applicationContext as PingPangApp).database
    val existingStats = remember(existing) { JsonUtils.stringToStats(existing?.statsJson) }

    var completed by remember { mutableStateOf(existing?.completed ?: "DONE") }
    var duration by remember { mutableIntStateOf(existing?.durationMin?.takeIf { it > 0 } ?: 45) }
    var hitRate by remember { mutableIntStateOf(existingStats["hitRate"] ?: 75) }
    var saving by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState()) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("快速打卡 · $content", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("DONE" to "完成", "PARTIAL" to "部分", "SKIPPED" to "跳过").forEach { (v, label) ->
                    FilterChip(selected = completed == v, onClick = { completed = v }, label = { Text(label) })
                }
            }
            StepperField("时长", duration, "分", step = 5, min = 5, max = 240, onValueChange = { duration = it })
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(TrainingTemplates.stabilityTiers) { (label, pct) ->
                    FilterChip(selected = hitRate == pct, onClick = { hitRate = pct }, label = { Text(label) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        if (saving) return@Button
                        saving = true
                        scope.launch {
                            // 增量保留已有 stats 字段，彻底修复覆盖清空 groups/reps/bestRally 的 Bug
                            val mergedStats = existingStats.toMutableMap()
                            mergedStats["durationMin"] = duration
                            mergedStats["hitRate"] = hitRate
                            val normType = when (type) {
                                "多球", "MULTI_BALL" -> "MULTI_BALL"
                                "单球", "SINGLE_BALL" -> "SINGLE_BALL"
                                else -> "SERVE_RECEIVE"
                            }
                            if (existing != null) {
                                db.trainingSessionDao().update(
                                    existing.copy(
                                        completed = completed,
                                        durationMin = duration,
                                        statsJson = JsonUtils.statsToString(mergedStats),
                                    )
                                )
                            } else {
                                db.trainingSessionDao().insert(
                                    TrainingSession(
                                        planId = stageId,
                                        date = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE),
                                        type = normType,
                                        content = content,
                                        durationMin = duration,
                                        completed = completed,
                                        statsJson = JsonUtils.statsToString(mergedStats),
                                        notes = "",
                                        photosJson = "[]",
                                        videosJson = "[]",
                                    )
                                )
                            }
                            saving = false
                            Toast.makeText(context, "已打卡", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(if (saving) "保存中…" else "保存") }
                OutlinedButton(onClick = onFull, modifier = Modifier.weight(1f)) { Text("完整记录") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WeekReviewSheet(
    stageId: Long,
    weekNo: Int,
    weekTheme: String,
    weekSessions: List<TrainingSession>,
    targetWeek: com.pingpang.app.data.model.WeekPlan,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = (context.applicationContext as PingPangApp).database

    var loading by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf<AiPlanService.WeekReviewDraft?>(null) }
    var checked by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var error by remember { mutableStateOf<String?>(null) }

    val localSummary = remember(weekSessions) {
        buildString {
            append("第 $weekNo 周主题：$weekTheme\n")
            append("本周训练 ${weekSessions.size} 次，累计 ${weekSessions.sumOf { it.durationMin }} 分钟\n")
            weekSessions.forEach { s ->
                append("- ${s.date} ${s.content}（${JsonUtils.formatStatsChinese(s.durationMin, s.statsJson)}）")
                if (s.notes.isNotBlank()) append(" 备注：${s.notes}")
                append("\n")
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("AI 周检讨 · 第 $weekNo 周", style = MaterialTheme.typography.titleLarge)
            AppCard(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)) {
                Text("本地汇总（发送给 AI 的文字）", style = MaterialTheme.typography.labelMedium)
                Text(localSummary.trim(), style = MaterialTheme.typography.bodySmall)
            }
            when {
                loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.padding(end = 10.dp))
                    Text("AI 正在生成周检讨与下周建议…")
                }
                draft != null -> {
                    val d = draft!!
                    Text(d.comment, style = MaterialTheme.typography.bodyMedium)
                    if (d.suggestions.isNotEmpty()) {
                        Text("勾选要写入「第 ${targetWeek.weekNo} 周」的调整：", style = MaterialTheme.typography.titleSmall)
                        d.suggestions.forEachIndexed { idx, s ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = idx in checked,
                                    onCheckedChange = { c -> checked = if (c) checked + idx else checked - idx },
                                )
                                Column {
                                    Text(s.title, style = MaterialTheme.typography.titleSmall)
                                    Text(s.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        Button(
                            onClick = {
                                scope.launch {
                                    var updatedTheme = targetWeek.theme
                                    val updatedSessions = JsonUtils.sessionsFromJson(targetWeek.sessionsJson).toMutableList()
                                    d.suggestions.forEachIndexed { idx, s ->
                                        if (idx in checked) {
                                            if (s.type == "THEME" && s.detail.isNotBlank()) updatedTheme = s.detail
                                            else if (s.detail.isNotBlank()) updatedSessions.add(TrainingTemplates.typeLabel(s.sessionType) to s.detail)
                                        }
                                    }
                                    db.weekPlanDao().update(
                                        targetWeek.copy(
                                            theme = updatedTheme,
                                            sessionsJson = JsonUtils.sessionsToJson(updatedSessions),
                                            reviewedAt = System.currentTimeMillis(),
                                        )
                                    )
                                    db.weekReviewDao().insert(
                                        WeekReview(
                                            stageId = stageId,
                                            weekNo = weekNo,
                                            rawJson = d.comment,
                                            adoptedAt = System.currentTimeMillis(),
                                        )
                                    )
                                    Toast.makeText(context, "已写入第 ${targetWeek.weekNo} 周计划", Toast.LENGTH_SHORT).show()
                                    onDismiss()
                                }
                            },
                            enabled = checked.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("采纳勾选项并写回第 ${targetWeek.weekNo} 周") }
                    }
                }
                else -> {
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    Button(
                        onClick = {
                            val cfg = AiPlanService.configOrNull(context)
                            if (cfg == null) {
                                error = "请先在「我 → AI 设置」配置 API Key"
                                return@Button
                            }
                            loading = true
                            error = null
                            scope.launch {
                                try {
                                    val res = AiPlanService.generateWeekReview(cfg, localSummary)
                                    draft = res
                                    checked = res.suggestions.indices.toSet()
                                } catch (e: Exception) {
                                    error = "AI 请求失败：${e.message}"
                                } finally {
                                    loading = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("✨ 生成本周检讨") }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

private fun findExisting(
    sessions: List<TrainingSession>,
    content: String,
    weekRange: Pair<LocalDate, LocalDate>?,
): TrainingSession? {
    if (weekRange == null) return null
    return sessions.firstOrNull { s ->
        s.content == content && runCatching {
            val d = LocalDate.parse(s.date)
            !d.isBefore(weekRange.first) && !d.isAfter(weekRange.second)
        }.getOrDefault(false)
    }
}

private fun statusText(s: TrainingSession?): String = when (s?.completed) {
    "DONE" -> "已完成 ✓"
    "PARTIAL" -> "部分完成 ◐"
    "SKIPPED" -> "已跳过"
    else -> "未打卡 · 点击快速打卡"
}
