package com.pingpang.app.ui.mine

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pingpang.app.PingPangApp
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.TrainingTemplates
import com.pingpang.app.data.model.MatchRecord
import com.pingpang.app.data.model.PersonalSummary
import com.pingpang.app.data.model.TrainingSession
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.EmptyStateCard
import com.pingpang.app.ui.components.HeroActionCard
import com.pingpang.app.ui.components.SegmentedPill
import com.pingpang.app.ui.components.TagBadge
import com.pingpang.app.ui.components.TnumText
import com.pingpang.app.ui.components.TopBar
import com.pingpang.app.ui.theme.PingPangColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

private val pingPangKeywords = listOf(
    "下网", "出界", "还原", "重心", "摩擦", "引拍", "发力", "吃发球",
    "冒高", "步法", "手紧", "拧拉", "摆短", "起下旋", "正手", "反手",
    "衔接", "落点", "节奏", "发球", "接发", "长胶", "削球", "胶皮",
)

private sealed interface JournalEntry {
    val date: String
    val sortKey: Long
    val noteText: String

    data class Train(val session: TrainingSession) : JournalEntry {
        override val date: String get() = session.date
        override val sortKey: Long get() = session.id
        override val noteText: String get() = session.notes
    }

    data class Match(val record: MatchRecord) : JournalEntry {
        override val date: String get() = record.date
        override val sortKey: Long get() = record.id
        override val noteText: String get() = record.summary
    }
}

/**
 * 《我的乒乓个人完整汇总》（100% 纯本地离线版）：
 * 1. 周期全景仪表盘（近30天 / 近90天 / 今年 / 全部）
 * 2. 本期自动聚合小结 + 个人阶段总结留档（支持历史对比回看）
 * 3. 纯本地乒乓高频关键词自动聚落（点词秒筛历史笔记）
 * 4. 训赛统一笔记时间轴 + 全文检索 + 一键导出 Markdown
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PersonalSummaryScreen(
    onBack: () -> Unit,
    onOpenSession: (Long) -> Unit,
    onOpenMatch: (Long) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = (context.applicationContext as PingPangApp).database

    val allSessions by db.trainingSessionDao().observeAll().collectAsState(initial = emptyList())
    val allMatches by db.matchRecordDao().observeAll().collectAsState(initial = emptyList())
    val allSkills by db.skillCardDao().observeAll().collectAsState(initial = emptyList())
    val currentGear by db.gearDao().observeCurrent().collectAsState(initial = null)
    val savedSummaries by db.personalSummaryDao().observeAll().collectAsState(initial = emptyList())

    var periodIdx by remember { mutableIntStateOf(0) } // 0=近30天 1=近90天 2=今年 3=全部
    val periodLabels = listOf("近30天", "近90天", "今年", "全部")
    val periodLabel = periodLabels[periodIdx]

    var timelineFilter by remember { mutableIntStateOf(0) } // 0=全部 1=训练 2=比赛 3=仅看有备注
    var searchQuery by remember { mutableStateOf("") }
    var activeKeyword by remember { mutableStateOf<String?>(null) }

    var showWriteArchive by remember { mutableStateOf(false) }
    var editingSummary by remember { mutableStateOf<PersonalSummary?>(null) }
    var showArchiveDialog by remember { mutableStateOf(false) }
    var viewingSummary by remember { mutableStateOf<PersonalSummary?>(null) }

    val startDateCutoff = remember(periodIdx) {
        val today = LocalDate.now()
        when (periodIdx) {
            0 -> today.minusDays(30).toString()
            1 -> today.minusDays(90).toString()
            2 -> today.withDayOfYear(1).toString()
            else -> "1970-01-01"
        }
    }

    val periodSessions = remember(allSessions, startDateCutoff) {
        allSessions.filter { it.date >= startDateCutoff }
    }
    val periodMatches = remember(allMatches, startDateCutoff) {
        allMatches.filter { it.date >= startDateCutoff }
    }

    val totalHours = remember(periodSessions) { periodSessions.sumOf { it.durationMin } / 60.0 }
    val matchWins = remember(periodMatches) { periodMatches.count { it.result == "WIN" } }
    val matchLosses = remember(periodMatches) { periodMatches.count { it.result == "LOSE" } }
    val noteCount = remember(periodSessions, periodMatches) {
        periodSessions.count { it.notes.isNotBlank() } + periodMatches.count { it.summary.isNotBlank() }
    }

    val typeBreakdown = remember(periodSessions) {
        val total = periodSessions.size.coerceAtLeast(1)
        val mb = periodSessions.count { it.type == "MULTI_BALL" } * 100 / total
        val sb = periodSessions.count { it.type == "SINGLE_BALL" } * 100 / total
        val sr = (100 - mb - sb).coerceAtLeast(0)
        Triple(mb, sb, sr)
    }

    // 纯本地：最常练 Top 3 科目（排除纯随手记）+ 高频比赛原因 Top 3 + 乒乓高频关键词聚落
    val topDrills = remember(periodSessions) {
        periodSessions
            .filter { it.source != "NOTE" }
            .groupingBy { it.content }.eachCount()
            .entries.sortedByDescending { it.value }.take(3)
    }
    val topMatchTags = remember(periodMatches) {
        periodMatches.flatMap { JsonUtils.stringToList(it.loseTagsJson) }
            .groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.take(3)
    }
    val hotKeywords = remember(periodSessions, periodMatches) {
        val corpus = buildList {
            periodSessions.forEach { add("${it.content} ${it.notes}") }
            periodMatches.forEach { add("${it.summary} ${JsonUtils.stringToList(it.loseTagsJson).joinToString(" ")}") }
        }
        pingPangKeywords
            .map { kw -> kw to corpus.count { it.contains(kw) } }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(8)
    }

    // 纯本地自动生成的当期综合小结（零联网、零 API）
    val autoLocalDigest = remember(periodSessions, periodMatches, topDrills, topMatchTags, hotKeywords, currentGear, allSkills) {
        buildString {
            if (topDrills.isNotEmpty()) {
                append("主练焦点：${topDrills.joinToString("、") { "${it.key}(${it.value}次)" }}\n")
            }
            if (periodMatches.isNotEmpty()) {
                val rate = matchWins * 100 / periodMatches.size.coerceAtLeast(1)
                append("实战表现：${matchWins}胜${matchLosses}负（胜率 ${rate}%）")
                if (topMatchTags.isNotEmpty()) {
                    append(" · 高频标签：${topMatchTags.joinToString("、") { "${it.key}(${it.value})" }}")
                }
                append("\n")
            }
            if (hotKeywords.isNotEmpty()) {
                append("笔记反复提及：${hotKeywords.take(5).joinToString("、") { "${it.first}(${it.second}次)" }}\n")
            }
            currentGear?.let { g ->
                append("当前主力拍：${g.blade}（正手 ${g.fhRubber} / 反手 ${g.bhRubber}）")
            }
        }.trim().ifBlank { "记录几条训练随手记或比赛后，这里会自动为你提炼当期主练焦点与高频问题。" }
    }

    // 训赛统一时间轴
    val mergedTimeline = remember(periodSessions, periodMatches, timelineFilter, searchQuery, activeKeyword) {
        val all = buildList<JournalEntry> {
            periodSessions.forEach { add(JournalEntry.Train(it)) }
            periodMatches.forEach { add(JournalEntry.Match(it)) }
        }.sortedWith(compareByDescending<JournalEntry> { it.date }.thenByDescending { it.sortKey })

        val q = (activeKeyword ?: searchQuery).trim()
        all.filter { entry ->
            val typeOk = when (timelineFilter) {
                1 -> entry is JournalEntry.Train
                2 -> entry is JournalEntry.Match
                3 -> entry.noteText.isNotBlank()
                else -> true
            }
            val queryOk = if (q.isBlank()) true else when (entry) {
                is JournalEntry.Train -> entry.session.content.contains(q, true) || entry.session.notes.contains(q, true) || entry.session.date.contains(q, true)
                is JournalEntry.Match -> entry.record.opponentName.contains(q, true) || entry.record.summary.contains(q, true) || entry.record.loseTagsJson.contains(q, true) || entry.record.date.contains(q, true)
            }
            typeOk && queryOk
        }
    }

    val latestSummary = viewingSummary ?: savedSummaries.firstOrNull()

    fun exportMarkdown() {
        val md = buildString {
            append("# 我的乒乓球个人汇总（$periodLabel）\n\n")
            append("- 训练：${periodSessions.size} 次（${String.format(Locale.US, "%.1f", totalHours)} 小时）\n")
            append("- 比赛：${periodMatches.size} 场（${matchWins}胜 ${matchLosses}负）\n")
            append("\n## 本期自动聚合小结\n\n$autoLocalDigest\n")
            latestSummary?.let { s ->
                val clean = JsonUtils.sanitizeLegacyRatingText(s.content)
                if (clean.isNotBlank()) {
                    append("\n## 我的阶段归档总结（${s.periodLabel} · ${s.dateRange}）\n\n$clean\n")
                }
            }
            append("\n## 训赛笔记时间轴\n\n")
            mergedTimeline.forEach { entry ->
                when (entry) {
                    is JournalEntry.Train -> {
                        val m = JsonUtils.formatStatsChinese(entry.session.durationMin, entry.session.statsJson)
                        append("### ${entry.date} · [练] ${entry.session.content}")
                        if (m.isNotBlank()) append("（$m）")
                        append("\n")
                        if (entry.session.notes.isNotBlank()) append("${entry.session.notes}\n")
                        append("\n")
                    }
                    is JournalEntry.Match -> {
                        val games = JsonUtils.gamesFromJson(entry.record.gamesJson).joinToString(" ") { "${it.me}:${it.opp}" }
                        append("### ${entry.date} · [战] vs ${entry.record.opponentName} · ${if (entry.record.result == "WIN") "胜" else "负"} $games\n")
                        if (entry.record.summary.isNotBlank()) append("${entry.record.summary}\n")
                        append("\n")
                    }
                }
            }
        }
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "我的乒乓球个人汇总（$periodLabel）")
                putExtra(Intent.EXTRA_TEXT, md)
            }
            context.startActivity(Intent.createChooser(intent, "分享 / 导出个人汇总"))
        }.onFailure {
            Toast.makeText(context, "无法唤起系统分享", Toast.LENGTH_SHORT).show()
        }
    }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 28.dp),
    ) {
        item {
            TopBar(
                title = "个人完整汇总",
                onBack = onBack,
                actions = {
                    IconButton(onClick = { exportMarkdown() }) {
                        Icon(Icons.Filled.Share, contentDescription = "导出汇总")
                    }
                },
            )
        }

        item {
            SegmentedPill(
                options = periodLabels,
                selectedIndex = periodIdx,
                onSelect = { periodIdx = it; activeKeyword = null },
            )
        }

        // ① 全景统计主卡（实心球台蓝）
        item {
            HeroActionCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        TnumText("${periodSessions.size} 次", style = MaterialTheme.typography.titleLarge, color = Color.White)
                        Text("训练 · ${String.format(Locale.US, "%.1f", totalHours)}h", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.78f))
                    }
                    Column {
                        TnumText("${matchWins}胜 ${matchLosses}负", style = MaterialTheme.typography.titleLarge, color = Color.White)
                        Text("比赛 · ${periodMatches.size} 场", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.78f))
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        TnumText("$noteCount 笔", style = MaterialTheme.typography.titleLarge, color = PingPangColors.BallOrangeLight)
                        Text("手写笔记", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.78f))
                    }
                }
                if (periodSessions.isNotEmpty()) {
                    Text(
                        "训练分布：单球 ${typeBreakdown.second}% · 多球 ${typeBreakdown.first}% · 发接发 ${typeBreakdown.third}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }
            }
        }

        // ② 纯本地本期汇总小结 + 个人阶段归档
        item {
            AppCard(contentPadding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.EditNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Text(" 本期汇总与阶段归档", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (savedSummaries.isNotEmpty()) {
                        TextButton(
                            onClick = { showArchiveDialog = true },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        ) {
                            Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(" 归档(${savedSummaries.size})")
                        }
                    }
                }

                Text(autoLocalDigest, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                latestSummary?.let { s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "最近归档 · ${s.periodLabel}（${s.dateRange}）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = { editingSummary = s },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        ) { Text("编辑", style = MaterialTheme.typography.labelSmall) }
                    }
                    Text(JsonUtils.sanitizeLegacyRatingText(s.content), style = MaterialTheme.typography.bodyMedium)
                }

                Button(
                    onClick = { showWriteArchive = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) { Text("写本期阶段总结并归档") }
            }
        }

        // ③ 纯本地乒乓高频关键词聚落（点词秒筛笔记）
        if (hotKeywords.isNotEmpty()) {
            item {
                AppCard(contentPadding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("高频关注词（点词秒筛笔记）", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        if (activeKeyword != null) {
                            TextButton(onClick = { activeKeyword = null }, contentPadding = PaddingValues(0.dp)) {
                                Text("清除筛选")
                            }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        hotKeywords.forEach { (kw, count) ->
                            FilterChip(
                                selected = activeKeyword == kw,
                                onClick = { activeKeyword = if (activeKeyword == kw) null else kw },
                                label = { Text("$kw  $count") },
                            )
                        }
                    }
                }
            }
        }

        // ④ 训赛统一笔记时间轴搜索与筛选
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("训赛笔记时间轴（${mergedTimeline.size} 条）", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it; activeKeyword = null },
                    placeholder = { Text("全文搜索任意备注关键词（如：下网 / 老李 / 拧拉）") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "清空")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("全部", "训练", "比赛", "仅看有备注").forEachIndexed { idx, label ->
                        FilterChip(selected = timelineFilter == idx, onClick = { timelineFilter = idx }, label = { Text(label) })
                    }
                }
            }
        }

        if (mergedTimeline.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "当前筛选下暂无记录",
                    subtitle = "在「练」里随手记一笔或在「战」里记一场比赛，这里会自动汇聚成你的完整乒乓日记",
                )
            }
        }

        items(mergedTimeline, key = { "${it::class.simpleName}_${it.sortKey}" }) { entry ->
            when (entry) {
                is JournalEntry.Train -> {
                    val s = entry.session
                    val metrics = JsonUtils.formatStatsChinese(s.durationMin, s.statsJson)
                    AppCard(onClick = { onOpenSession(s.id) }, contentPadding = PaddingValues(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TagBadge(
                                text = "练 · ${s.content}",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(s.date, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (s.notes.isNotBlank()) {
                            Text(s.notes, style = MaterialTheme.typography.bodyMedium)
                        }
                        if (metrics.isNotBlank()) {
                            Text(metrics, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                is JournalEntry.Match -> {
                    val m = entry.record
                    val games = JsonUtils.gamesFromJson(m.gamesJson)
                    val score = if (games.isNotEmpty()) "${games.count { it.me > it.opp }}:${games.count { it.opp > it.me }}" else ""
                    val tags = JsonUtils.stringToList(m.loseTagsJson)
                    AppCard(onClick = { onOpenMatch(m.id) }, contentPadding = PaddingValues(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TagBadge(
                                text = "战 · ${if (m.result == "WIN") "胜" else "负"} ${m.opponentName} $score".trim(),
                                containerColor = if (m.result == "WIN") MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = if (m.result == "WIN") MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(m.date, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (m.summary.isNotBlank()) {
                            Text(m.summary, style = MaterialTheme.typography.bodyMedium)
                        }
                        if (tags.isNotEmpty()) {
                            Text(tags.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }

    // 写本期个人阶段总结并归档弹窗
    if (showWriteArchive) {
        var draftText by remember {
            mutableStateOf(
                buildString {
                    append("【本期进步】\n")
                    append("【核心短板】\n")
                    append("【下阶段重点】\n")
                }
            )
        }
        AlertDialog(
            onDismissRequest = { showWriteArchive = false },
            title = { Text("归档本期阶段总结（$periodLabel）") },
            text = {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    minLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (draftText.isBlank()) return@TextButton
                    scope.launch {
                        val today = LocalDate.now().toString()
                        val range = if (periodIdx == 3) "全部 ~ $today" else "$startDateCutoff ~ $today"
                        val snapshot = "${periodSessions.size}次训练 · ${matchWins}胜${matchLosses}负 · ${noteCount}笔笔记"
                        val saved = PersonalSummary(
                            periodLabel = periodLabel,
                            dateRange = range,
                            statsSnapshot = snapshot,
                            content = draftText.trim(),
                        )
                        val id = db.personalSummaryDao().insert(saved)
                        viewingSummary = saved.copy(id = id)
                        showWriteArchive = false
                        Toast.makeText(context, "已归档到个人成长册", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("保存归档") }
            },
            dismissButton = { TextButton(onClick = { showWriteArchive = false }) { Text("取消") } },
        )
    }

    // 编辑已有个人阶段总结弹窗
    editingSummary?.let { target ->
        var draftText by remember(target.id) { mutableStateOf(JsonUtils.sanitizeLegacyRatingText(target.content)) }
        AlertDialog(
            onDismissRequest = { editingSummary = null },
            title = { Text("编辑阶段总结（${target.periodLabel}）") },
            text = {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    minLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val trimmed = draftText.trim()
                    if (trimmed.isBlank()) return@TextButton
                    scope.launch {
                        val updated = target.copy(content = trimmed)
                        db.personalSummaryDao().update(updated)
                        if (viewingSummary?.id == target.id) viewingSummary = updated
                        editingSummary = null
                        Toast.makeText(context, "已更新阶段归档", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("保存修改") }
            },
            dismissButton = { TextButton(onClick = { editingSummary = null }) { Text("取消") } },
        )
    }

    // 历史个人汇总归档弹窗
    if (showArchiveDialog) {
        val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA) }
        AlertDialog(
            onDismissRequest = { showArchiveDialog = false },
            title = { Text("历史个人汇总归档（${savedSummaries.size}）") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(300.dp)) {
                    items(savedSummaries, key = { it.id }) { item ->
                        AppCard(
                            onClick = { viewingSummary = item; showArchiveDialog = false },
                            contentPadding = PaddingValues(12.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("${item.periodLabel} · ${fmt.format(Date(item.createdAt))}", style = MaterialTheme.typography.titleSmall)
                                    Text(JsonUtils.sanitizeLegacyRatingText(item.statsSnapshot), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    Text(JsonUtils.sanitizeLegacyRatingText(item.content), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        db.personalSummaryDao().delete(item)
                                        if (viewingSummary?.id == item.id) viewingSummary = null
                                    }
                                }) { Icon(Icons.Filled.Delete, contentDescription = "删除归档") }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showArchiveDialog = false }) { Text("关闭") } },
        )
    }
}
