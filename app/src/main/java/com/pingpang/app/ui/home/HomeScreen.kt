package com.pingpang.app.ui.home

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pingpang.app.PingPangApp
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.TrainingTemplates
import com.pingpang.app.data.model.TrainingSession
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.CuePill
import com.pingpang.app.ui.components.SectionTitle
import com.pingpang.app.ui.components.SegmentedPill
import com.pingpang.app.ui.components.StepperField
import com.pingpang.app.ui.components.TagBadge
import com.pingpang.app.ui.components.TnumText
import com.pingpang.app.ui.theme.PingPangColors
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val quickNoteTags = listOf(
    "正手" to "SINGLE_BALL",
    "反手" to "SINGLE_BALL",
    "衔接步法" to "SINGLE_BALL",
    "发接发" to "SERVE_RECEIVE",
    "实战感悟" to "SINGLE_BALL",
)

/** 统一打卡目标：既兼容内置 25 项标准基本功，也兼容用户从「最近练过」点开的自定义科目 */
private data class QuickDrillTarget(
    val key: String,
    val name: String,
    val defaultType: String,
    val cue: String,
    val defaultBuckets: Int = 4,
)

/** 顶部横滑快选条目 */
private data class RecentQuickItem(
    val target: QuickDrillTarget,
    val lastType: String,
    val recencyLabel: String,
    val doneToday: Boolean,
    val isFromHistory: Boolean,
)

/**
 * Tab 1 ·「练」单球优先极速打卡 + 最近练过置顶 + 可展开随手记：
 * - 第一眼：最近练过横向极速栏（自动把最近记录过的标准/自定义科目排在最前，1 点开抽屉；无记录时呈现高频单球推荐）
 * - 紧邻：可折叠「随手记一笔」紧凑卡（平时不占首屏，点开或语音秒记，0 数字负担直入个人完整汇总）
 * - 下方：单球为主的 5 大基本功紧凑分组列表（抽屉内随时 1 键切换 单球 / 多球 / 发接发，并自动记忆上次模式与备注）
 */
@Composable
fun HomeScreen(
    onCustomCheckin: () -> Unit,
    onOpenSummary: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSession: (Long) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val app = context.applicationContext as PingPangApp
    val db = app.database

    val vm: DashboardViewModel = viewModel(factory = PingPangViewModelFactoryStub.create(db))
    val month by vm.month.collectAsState()
    val heatmap by vm.heatmap.collectAsState()
    val allSessions by db.trainingSessionDao().observeAll().collectAsState(initial = emptyList())
    val allSkills by db.skillCardDao().observeAll().collectAsState(initial = emptyList())
    val currentGear by db.gearDao().observeCurrent().collectAsState(initial = null)

    // 置顶练前口诀轮播（优先「主练」技术卡的 topCue，实现「战 → 技术卡」与「练」首页实时联动）
    val pinnedCues = remember(allSkills) {
        val order = mapOf("PRACTICE" to 0, "WEAKNESS" to 1, "STRENGTH" to 2)
        allSkills
            .filter { it.topCue.isNotBlank() }
            .sortedBy { order[it.role] ?: 9 }
            .map { "${it.name}：${it.topCue}" }
    }
    var cueIndex by remember(pinnedCues.size) { mutableIntStateOf(0) }

    // 可展开「随手记一笔」状态（默认紧凑收起，不遮挡最近练过与基本功）
    var noteExpanded by remember { mutableStateOf(false) }
    var quickNote by remember { mutableStateOf("") }
    var quickNoteTag by remember { mutableStateOf<Pair<String, String>?>(null) }
    var savingQuickNote by remember { mutableStateOf(false) }
    val quickNoteFocus = remember { FocusRequester() }

    LaunchedEffect(noteExpanded) {
        if (noteExpanded) {
            runCatching { quickNoteFocus.requestFocus() }
        }
    }

    var selectedCatIdx by rememberSaveable { mutableIntStateOf(0) }
    var activeTarget by remember { mutableStateOf<QuickDrillTarget?>(null) }

    val drillsByName = remember { TrainingTemplates.fundamentalDrills.associateBy { it.name } }
    val categories = TrainingTemplates.fundamentalCategories
    val currentCategory = categories[selectedCatIdx]
    val drills = remember(currentCategory) {
        TrainingTemplates.fundamentalDrills.filter { it.category == currentCategory }
    }

    val sessionsByName = remember(allSessions) { allSessions.groupBy { it.content } }
    val today = remember { LocalDate.now() }
    val todayStr = remember { today.format(DateTimeFormatter.ISO_LOCAL_DATE) }
    val todaySessions = remember(allSessions, todayStr) { allSessions.filter { it.date == todayStr } }
    val todayDoneNames = remember(todaySessions) { todaySessions.map { it.content }.toSet() }
    val todayTotalMin = remember(todaySessions) { todaySessions.sumOf { it.durationMin } }
    val todayLabel = remember {
        today.format(DateTimeFormatter.ofPattern("M月d日 E", Locale.CHINA))
    }

    // 最近练过（去重按最新时间排最前，过滤纯随手记 NOTE；无历史时给出高频单球推荐）
    val recentQuickItems = remember(allSessions, todayStr) {
        val seen = LinkedHashSet<String>()
        val fromHistory = mutableListOf<RecentQuickItem>()
        for (s in allSessions) {
            if (s.source == "NOTE") continue
            val name = s.content.trim()
            if (name.isBlank() || !seen.add(name)) continue
            val matched = drillsByName[name]
            val target = QuickDrillTarget(
                key = matched?.id ?: "custom_$name",
                name = name,
                defaultType = s.type.ifBlank { matched?.type ?: "SINGLE_BALL" },
                cue = matched?.cue ?: s.cueText,
                defaultBuckets = matched?.defaultBuckets ?: 4,
            )
            fromHistory += RecentQuickItem(
                target = target,
                lastType = s.type.ifBlank { "SINGLE_BALL" },
                recencyLabel = formatRecency(s.date, today),
                doneToday = name in todayDoneNames,
                isFromHistory = true,
            )
            if (fromHistory.size >= 8) break
        }
        if (fromHistory.isNotEmpty()) {
            fromHistory
        } else {
            val idMap = TrainingTemplates.fundamentalDrills.associateBy { it.id }
            TrainingTemplates.starterDrillIds.mapNotNull { idMap[it] }.map { d ->
                RecentQuickItem(
                    target = QuickDrillTarget(d.id, d.name, d.type, d.cue, d.defaultBuckets),
                    lastType = d.type,
                    recencyLabel = "高频单球",
                    doneToday = false,
                    isFromHistory = false,
                )
            }
        }
    }
    val hasHistoryQuick = recentQuickItems.firstOrNull()?.isFromHistory == true
    val recentListState = rememberLazyListState()
    val topRecentKey = recentQuickItems.firstOrNull()?.target?.key
    LaunchedEffect(topRecentKey) {
        if (topRecentKey != null) {
            recentListState.animateScrollToItem(0)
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
        // 顶栏：大号粗体标题 + 右侧汇总/历史入口，次行满宽展示日期与今日/连续状态徽章（永不换行挤压）
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("练球", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = onOpenSummary) {
                    Icon(Icons.Filled.AutoStories, contentDescription = "个人完整汇总", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = onOpenHistory) {
                    Icon(Icons.Filled.History, contentDescription = "全部记录")
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(todayLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (todayTotalMin > 0) {
                    TagBadge(
                        text = "今日已练 ${todayTotalMin}分",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                if (month.streak > 0) {
                    TagBadge(
                        text = "连续 ${month.streak} 天",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }

        // 置顶练前口诀条（同步自技术档案 topCue，上台扫一眼激活肌肉记忆；多条时轻点切换）
        if (pinnedCues.isNotEmpty()) {
            val activeCue = pinnedCues[cueIndex % pinnedCues.size]
            val suffix = if (pinnedCues.size > 1) "  (${(cueIndex % pinnedCues.size) + 1}/${pinnedCues.size} 轻点切换)" else ""
            CuePill(
                text = "练前口诀 · $activeCue$suffix",
                onClick = if (pinnedCues.size > 1) {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        cueIndex = (cueIndex + 1) % pinnedCues.size
                    }
                } else null,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // 第一视觉：最近练过横向极速选择栏（始终置顶，1 点弹抽屉直接记）
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (hasHistoryQuick) "最近练过 · 快捷继续" else "高频单球 · 一键打卡",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    if (hasHistoryQuick) "按最近排序" else "默认单球",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LazyRow(
                state = recentListState,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(recentQuickItems, key = { it.target.key }) { item ->
                    RecentQuickCard(
                        item = item,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeTarget = item.target
                        },
                    )
                }
            }
        }

        // 紧凑可展开「随手记一笔」：平时 1 行不占首屏，点开直接自动弹输入法书写/语音输入
        AppCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
            if (!noteExpanded && quickNote.isBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { noteExpanded = true }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Filled.EditNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        "随手记一笔：球感、毛病或顿悟…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            AnimatedVisibility(visible = noteExpanded || quickNote.isNotBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("随手记一笔", style = MaterialTheme.typography.titleSmall)

                    OutlinedTextField(
                        value = quickNote,
                        onValueChange = { quickNote = it },
                        placeholder = { Text("打完球有什么感觉、卡在什么毛病、或悟到了什么？直接记下来…") },
                        minLines = 2,
                        maxLines = 5,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(quickNoteFocus),
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(quickNoteTags) { tag ->
                            FilterChip(
                                selected = quickNoteTag?.first == tag.first,
                                onClick = { quickNoteTag = if (quickNoteTag?.first == tag.first) null else tag },
                                label = { Text("#${tag.first}") },
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = {
                                if (quickNote.isBlank()) noteExpanded = false
                                else {
                                    quickNote = ""
                                    quickNoteTag = null
                                    noteExpanded = false
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        ) { Text("收起") }
                        Spacer(Modifier.weight(1f))
                        Button(
                            onClick = {
                                val txt = quickNote.trim()
                                if (txt.isBlank() || savingQuickNote) return@Button
                                savingQuickNote = true
                                scope.launch {
                                    val picked = quickNoteTag
                                    val title = if (picked != null) "${picked.first}随手记" else "训练随手记"
                                    db.trainingSessionDao().insert(
                                        TrainingSession(
                                            planId = null,
                                            date = todayStr,
                                            type = picked?.second ?: "SINGLE_BALL",
                                            content = title,
                                            durationMin = 0,
                                            completed = "DONE",
                                            statsJson = "{}",
                                            notes = txt,
                                            photosJson = "[]",
                                            videosJson = "[]",
                                            source = "NOTE",
                                            gearId = currentGear?.id,
                                            cueText = txt.lines().firstOrNull()?.take(36).orEmpty(),
                                        )
                                    )
                                    quickNote = ""
                                    quickNoteTag = null
                                    noteExpanded = false
                                    savingQuickNote = false
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    Toast.makeText(context, "已存入个人笔记流", Toast.LENGTH_SHORT).show()
                                }
                            },
                            enabled = quickNote.isNotBlank() && !savingQuickNote,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                        ) { Text("保存笔记") }
                    }
                }
            }
        }

        // 基本功科目：单球为主，5 大分类 + 紧凑统一分组卡片（一屏扫完不费手）
        SectionTitle("基本功科目（单球为主）", actionLabel = "自定义 / 附视频 ›", onAction = onCustomCheckin)
        SegmentedPill(
            options = categories,
            selectedIndex = selectedCatIdx,
            onSelect = { selectedCatIdx = it },
        )

        AppCard(contentPadding = PaddingValues(0.dp)) {
            Column {
                drills.forEachIndexed { idx, drill ->
                    val history = sessionsByName[drill.name].orEmpty()
                    val latest = history.firstOrNull()
                    val doneToday = drill.name in todayDoneNames
                    val displayType = latest?.type?.ifBlank { drill.type } ?: drill.type
                    val lastNotePreview = latest?.notes?.takeIf { it.isNotBlank() }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                activeTarget = QuickDrillTarget(
                                    key = drill.id,
                                    name = drill.name,
                                    defaultType = displayType,
                                    cue = drill.cue,
                                    defaultBuckets = drill.defaultBuckets,
                                )
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    drill.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (doneToday) {
                                    Icon(
                                        Icons.Filled.CheckCircle,
                                        contentDescription = "今日已打",
                                        tint = PingPangColors.JadeGreen,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            }
                            val subtitle = when {
                                lastNotePreview != null -> "上次：$lastNotePreview"
                                history.isNotEmpty() -> {
                                    val m = JsonUtils.formatStatsChinese(latest?.durationMin ?: 0, latest?.statsJson)
                                    "已练 ${history.size} 次${if (m.isNotBlank()) " · $m" else ""}"
                                }
                                else -> drill.cue
                            }
                            Text(
                                subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (lastNotePreview != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            TagBadge(
                                text = TrainingTemplates.typeLabel(displayType),
                                containerColor = if (displayType == "SINGLE_BALL") {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                contentColor = if (displayType == "SINGLE_BALL") {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            if (history.isNotEmpty()) {
                                Text(
                                    "${history.size}次",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Icon(
                            Icons.Filled.ChevronRight,
                            contentDescription = "快捷打卡",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    if (idx < drills.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                        )
                    }
                }
            }
        }

        // 紧凑本月节奏 & 14 天点阵
        AppCard(onClick = onOpenSummary, contentPadding = PaddingValues(14.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("近 14 天节奏", style = MaterialTheme.typography.titleSmall)
                TnumText(
                    text = "本月 ${month.cnt} 笔 · ${month.mins / 60}h${month.mins % 60}m · 连续 ${month.streak} 天 ›",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            val activeDates = remember(allSessions) { allSessions.map { it.date }.toSet() }
            Row(
                Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                heatmap.forEachIndexed { idx, mins ->
                    val dStr = today.minusDays((13 - idx).toLong()).toString()
                    val hasAny = dStr in activeDates
                    val dotColor = when {
                        mins <= 0 && !hasAny -> MaterialTheme.colorScheme.surfaceVariant
                        mins < 30 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                        mins < 60 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
                        else -> MaterialTheme.colorScheme.primary
                    }
                    Box(
                        Modifier
                            .size(width = 16.dp, height = 16.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(dotColor),
                    )
                }
            }
        }

        // 最近 3 条记录（展示备注正文）
        if (allSessions.isNotEmpty()) {
            SectionTitle(title = "最近记录", actionLabel = "汇总时间轴 ›", onAction = onOpenSummary)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                allSessions.take(3).forEach { s ->
                    val metricSummary = JsonUtils.formatStatsChinese(s.durationMin, s.statsJson)
                    AppCard(onClick = { onOpenSession(s.id) }, contentPadding = PaddingValues(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                s.content,
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            TagBadge(TrainingTemplates.typeLabel(s.type))
                            Text(s.date, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (s.notes.isNotBlank()) {
                            Text(
                                s.notes,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (metricSummary.isNotBlank()) {
                            Text(metricSummary, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }

        OutlinedButton(
            onClick = onCustomCheckin,
            modifier = Modifier.fillMaxWidth().height(46.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(" 自定义项目 / 附加照片与视频")
        }
        Spacer(Modifier.height(12.dp))
    }

    activeTarget?.let { target ->
        val history = sessionsByName[target.name].orEmpty()
        QuickDrillCheckinSheet(
            target = target,
            previousSessions = history,
            onDismiss = { activeTarget = null },
        )
    }
}

@Composable
private fun RecentQuickCard(
    item: RecentQuickItem,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (item.doneToday) 1.dp else 0.5.dp,
            color = if (item.doneToday) PingPangColors.JadeGreen.copy(alpha = 0.65f)
            else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.widthIn(min = 128.dp, max = 188.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    item.target.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (item.doneToday) {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = "今日已练",
                        tint = PingPangColors.JadeGreen,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    TrainingTemplates.typeLabel(item.lastType),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    "· ${item.recencyLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun formatRecency(dateStr: String, today: LocalDate): String {
    return runCatching {
        val d = LocalDate.parse(dateStr)
        val days = ChronoUnit.DAYS.between(d, today)
        when {
            days <= 0L -> "今天"
            days == 1L -> "昨天"
            days < 7L -> "${days}天前"
            days < 30L -> "${days / 7}周前"
            else -> dateStr.substring(5)
        }
    }.getOrDefault(dateStr)
}

private object PingPangViewModelFactoryStub {
    fun create(db: com.pingpang.app.data.db.AppDatabase) =
        com.pingpang.app.ui.common.PingPangViewModelFactory(
            stagePlanDao = db.stagePlanDao(),
            trainingDao = db.trainingSessionDao(),
            weekPlanDao = db.weekPlanDao(),
            videoClipDao = db.videoClipDao(),
        )
}

/**
 * 极速打卡底部抽屉：
 * - 顶部 1 键切换「单球 | 多球 | 发接发」（自动记忆该科目上次使用的模式，无历史默认单球）
 * - 上次备注回显 + 舒适多行备注/语音输入置顶
 * - 单球默认给出时长 + 一键稳定度手感 + 可选最高连板（默认 0 不强填，破纪录自动 PR 提示）
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickDrillCheckinSheet(
    target: QuickDrillTarget,
    previousSessions: List<TrainingSession>,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val db = (context.applicationContext as PingPangApp).database

    val latest = previousSessions.firstOrNull()
    val latestStats = remember(latest) { JsonUtils.stringToStats(latest?.statsJson) }
    val currentGear by db.gearDao().observeCurrent().collectAsState(initial = null)

    val typeKeys = TrainingTemplates.trainingTypeOrder
    var modeType by remember(target.key) {
        mutableStateOf(
            latest?.type?.takeIf { it in typeKeys }
                ?: target.defaultType.takeIf { it in typeKeys }
                ?: "SINGLE_BALL"
        )
    }
    var note by remember(target.key) { mutableStateOf("") }
    var durationMin by remember(target.key) { mutableIntStateOf(latest?.durationMin?.takeIf { it > 0 } ?: 30) }
    var buckets by remember(target.key) { mutableIntStateOf(latestStats["buckets"] ?: latestStats["groups"] ?: target.defaultBuckets) }
    var hitRate by remember(target.key) { mutableIntStateOf(latestStats["hitRate"] ?: 75) }
    var bestRally by remember(target.key) { mutableIntStateOf(0) }
    var hitCount by remember(target.key) { mutableIntStateOf(latestStats["hitCount"] ?: 15) }
    var totalCount by remember(target.key) { mutableIntStateOf(latestStats["totalCount"] ?: 20) }
    var saving by remember { mutableStateOf(false) }

    val maxHitRate = remember(previousSessions) {
        previousSessions.mapNotNull { JsonUtils.stringToStats(it.statsJson)["hitRate"] }.maxOrNull() ?: 0
    }
    val maxRally = remember(previousSessions) {
        previousSessions.mapNotNull { JsonUtils.stringToStats(it.statsJson)["bestRally"] }.maxOrNull() ?: 0
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(target.name, style = MaterialTheme.typography.titleLarge)

            // 随时 1 键切换 单球 / 多球 / 发接发（默认单球，且自动记忆上次模式）
            SegmentedPill(
                options = listOf("单球", "多球", "发接发"),
                selectedIndex = typeKeys.indexOf(modeType).coerceAtLeast(0),
                onSelect = { idx -> modeType = typeKeys[idx] },
            )

            if (target.cue.isNotBlank()) {
                CuePill(text = "动作要点：${target.cue}", modifier = Modifier.fillMaxWidth())
            }

            // 上次针对这项亲手写下的笔记回显
            latest?.notes?.takeIf { it.isNotBlank() }?.let { prevNote ->
                AppCard(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    contentPadding = PaddingValues(12.dp),
                ) {
                    Text("上次笔记（${latest.date}）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text(prevNote, style = MaterialTheme.typography.bodySmall)
                }
            }

            // 头等公民：舒适多行备注书写区
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("本次备注 / 手感 / 发现的毛病") },
                placeholder = { Text("写两句大白话，自动汇总到你的个人成长档案…") },
                minLines = 3,
                maxLines = 5,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            // 时长快选胶囊（紧凑单排不裁切）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(15, 20, 30, 45, 60).forEach { m ->
                    val selected = durationMin == m
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            durationMin = m
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        border = BorderStroke(
                            0.5.dp,
                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            TnumText(
                                text = "${m}分",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            when (modeType) {
                "SINGLE_BALL" -> {
                    Text("今日手感 / 稳定度", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(TrainingTemplates.stabilityTiers) { (label, pct) ->
                            FilterChip(
                                selected = hitRate == pct,
                                onClick = { hitRate = if (hitRate == pct) 0 else pct },
                                label = { Text(label) },
                            )
                        }
                    }
                    StepperField(
                        label = if (maxRally > 0) "最高连打（历史最高 ${maxRally} 板）" else "最高连续板数（可选）",
                        value = bestRally,
                        unit = "板",
                        step = 2,
                        min = 0,
                        max = 500,
                        onValueChange = { bestRally = it },
                    )
                    if (maxRally > 0 && bestRally > maxRally) {
                        CuePill("突破纪录！最高连打 ${maxRally} → ${bestRally} 板")
                    }
                }
                "MULTI_BALL" -> {
                    StepperField("训练量（筐 / 组）", buckets, "筐", step = 1, min = 1, max = 30, onValueChange = { buckets = it })
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(TrainingTemplates.stabilityTiers) { (label, pct) ->
                            FilterChip(selected = hitRate == pct, onClick = { hitRate = pct }, label = { Text(label) })
                        }
                    }
                    if (maxHitRate > 0 && hitRate > maxHitRate) {
                        CuePill("突破纪录！稳定度 ${maxHitRate}% → ${hitRate}%")
                    }
                }
                else -> {
                    StepperField("达标球数", hitCount, "球", step = 1, min = 0, max = totalCount.coerceAtLeast(1), onValueChange = { hitCount = it })
                    StepperField("本组总球数", totalCount, "球", step = 5, min = 5, max = 200, onValueChange = {
                        totalCount = it
                        if (hitCount > it) hitCount = it
                    })
                }
            }

            Button(
                onClick = {
                    if (saving) return@Button
                    saving = true
                    val stats = LinkedHashMap<String, Int>()
                    stats["durationMin"] = durationMin
                    when (modeType) {
                        "SINGLE_BALL" -> {
                            if (hitRate > 0) stats["hitRate"] = hitRate
                            if (bestRally > 0) stats["bestRally"] = bestRally
                        }
                        "MULTI_BALL" -> {
                            stats["buckets"] = buckets
                            stats["groups"] = buckets
                            if (hitRate > 0) stats["hitRate"] = hitRate
                        }
                        else -> {
                            stats["hitCount"] = hitCount
                            stats["totalCount"] = totalCount
                            if (totalCount > 0) stats["hitRate"] = (hitCount * 100 / totalCount)
                        }
                    }
                    scope.launch {
                        db.trainingSessionDao().insert(
                            TrainingSession(
                                planId = null,
                                date = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE),
                                type = modeType,
                                content = target.name,
                                durationMin = durationMin,
                                completed = "DONE",
                                statsJson = JsonUtils.statsToString(stats),
                                notes = note.trim(),
                                photosJson = "[]",
                                videosJson = "[]",
                                source = "MANUAL",
                                gearId = currentGear?.id,
                                cueText = note.trim().lines().firstOrNull()?.take(36)?.ifBlank { target.cue } ?: target.cue,
                            )
                        )
                        saving = false
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        Toast.makeText(context, "已打卡 · ${target.name}（${TrainingTemplates.typeLabel(modeType)}）", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    }
                },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp),
            ) { Text(if (saving) "保存中…" else "完成打卡", style = MaterialTheme.typography.titleMedium) }
        }
    }
}
