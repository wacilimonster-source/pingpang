package com.pingpang.app.ui.battle

import android.widget.Toast
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Compare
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pingpang.app.PingPangApp
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.RatingScale
import com.pingpang.app.data.TrainingTemplates
import com.pingpang.app.data.model.Gear
import com.pingpang.app.data.model.Opponent
import com.pingpang.app.data.model.RatingHistory
import com.pingpang.app.data.model.SkillCard
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.CuePill
import com.pingpang.app.ui.components.EmptyStateCard
import com.pingpang.app.ui.components.SectionTitle
import com.pingpang.app.ui.components.SegmentedPill
import com.pingpang.app.ui.components.TagBadge
import com.pingpang.app.ui.components.TnumText
import com.pingpang.app.ui.theme.PingPangColors
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Tab 3 ·「战」实战与档案中枢：
 * 同页三段胶囊切换「比赛 | 对手 | 技术与器材」，零多层迷宫。
 */
@Composable
fun BattleHubScreen(
    onNewMatch: () -> Unit,
    onOpenMatch: (Long) -> Unit,
    onOpenOpponent: (Long) -> Unit,
    onOpenSkill: (Long) -> Unit,
    onCompareVideos: (List<Long>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = (context.applicationContext as PingPangApp).database

    var segment by remember { mutableIntStateOf(0) } // 0=比赛 1=对手 2=技术与器材
    var showAddOpponent by remember { mutableStateOf(false) }
    var showAddSkill by remember { mutableStateOf(false) }
    var showAddGear by remember { mutableStateOf(false) }
    var showCalibrateRating by remember { mutableStateOf(false) }
    var skillRoleFilter by remember { mutableStateOf<String?>(null) }

    val matches by db.matchRecordDao().observeAll().collectAsState(initial = emptyList())
    val opponents by db.opponentDao().observeAll().collectAsState(initial = emptyList())
    val skills by db.skillCardDao().observeAll().collectAsState(initial = emptyList())
    val gears by db.gearDao().observeAll().collectAsState(initial = emptyList())
    val sessions by db.trainingSessionDao().observeAll().collectAsState(initial = emptyList())
    val ratings by db.ratingHistoryDao().observeAll().collectAsState(initial = emptyList())

    val currentRating = ratings.lastOrNull()?.scoreAfter ?: 1400
    val currentTier = RatingScale.tierFor(currentRating)
    val wins = matches.count { it.result == "WIN" }
    val losses = matches.count { it.result == "LOSE" }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("实战与档案", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            IconButton(onClick = {
                when (segment) {
                    0 -> onNewMatch()
                    1 -> showAddOpponent = true
                    else -> showAddSkill = true
                }
            }) {
                Icon(Icons.Filled.Add, contentDescription = "新增")
            }
        }

        SegmentedPill(
            options = listOf("比赛", "对手", "技术与器材"),
            selectedIndex = segment,
            onSelect = { segment = it },
        )

        when (segment) {
            0 -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                    // 自评水平 & 胜负总览卡
                    item {
                        AppCard(onClick = { showCalibrateRating = true }, contentPadding = PaddingValues(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("本地自评分（非官方积分）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TnumText("$currentRating", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                                        TagBadge("${currentTier.code} · ${currentTier.title}")
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    TnumText("${wins}胜 ${losses}负", style = MaterialTheme.typography.titleMedium)
                                    Text("点击自评校准 ›", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            if (ratings.size >= 2) {
                                val pts = ratings.takeLast(14).map { it.scoreAfter.toFloat() }
                                val minV = (pts.minOrNull() ?: 1200f) - 20f
                                val maxV = (pts.maxOrNull() ?: 1600f) + 20f
                                val span = (maxV - minV).coerceAtLeast(10f)
                                Canvas(Modifier.fillMaxWidth().height(36.dp)) {
                                    val path = Path()
                                    pts.forEachIndexed { i, v ->
                                        val x = if (pts.size == 1) size.width / 2f else i * size.width / (pts.size - 1)
                                        val y = size.height - ((v - minV) / span) * size.height
                                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                                    }
                                    drawPath(path, PingPangColors.TableBlue, style = Stroke(width = 4f, cap = StrokeCap.Round))
                                }
                            }
                        }
                    }
                    item {
                        Button(
                            onClick = onNewMatch,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("＋ 30 秒记录一场比赛") }
                    }
                    if (matches.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "还没有比赛记录",
                                subtitle = "赛后 30 秒点选局分与失分标签，自动跟踪你的离线自评分与胜率变化",
                            )
                        }
                    }
                    items(matches, key = { it.id }) { m ->
                        val games = JsonUtils.gamesFromJson(m.gamesJson)
                        val myGames = games.count { it.me > it.opp }
                        val oppGames = games.count { it.opp > it.me }
                        val scoreStr = if (games.isNotEmpty()) "$myGames:$oppGames" else if (m.result == "WIN") "胜" else "负"
                        val loseTags = JsonUtils.stringToList(m.loseTagsJson)
                        AppCard(onClick = { onOpenMatch(m.id) }, contentPadding = PaddingValues(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        TagBadge(
                                            text = if (m.result == "WIN") "胜 $scoreStr" else "负 $scoreStr",
                                            containerColor = if (m.result == "WIN") MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
                                            contentColor = if (m.result == "WIN") MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onTertiaryContainer,
                                        )
                                        Text(m.opponentName.ifBlank { "对手" }, style = MaterialTheme.typography.titleSmall)
                                        Text(m.date, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (loseTags.isNotEmpty()) {
                                        Text(
                                            loseTags.joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (m.ratingDelta != 0) {
                                    TnumText(
                                        text = if (m.ratingDelta > 0) "+${m.ratingDelta}" else "${m.ratingDelta}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (m.ratingDelta > 0) PingPangColors.JadeGreen else PingPangColors.BallOrange,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                    if (opponents.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "还没有对手档案",
                                subtitle = "把球馆常交手的球友记下来，置顶 3 行局间小抄，换边擦汗扫一眼就能打赢",
                                actionLabel = "＋ 添加第一位对手",
                                onAction = { showAddOpponent = true },
                            )
                        }
                    }
                    items(opponents, key = { it.id }) { opp ->
                        val oppMatches = matches.filter { it.opponentId == opp.id }
                        val w = oppMatches.count { it.result == "WIN" }
                        val l = oppMatches.count { it.result == "LOSE" }
                        val tags = JsonUtils.stringToList(opp.tagsJson)
                        AppCard(onClick = { onOpenOpponent(opp.id) }, contentPadding = PaddingValues(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(opp.name, style = MaterialTheme.typography.titleMedium)
                                        opp.estRating?.let { TagBadge("估分 $it") }
                                        if (oppMatches.isNotEmpty()) {
                                            TagBadge("${w}胜${l}负")
                                        }
                                    }
                                    if (tags.isNotEmpty()) {
                                        Text(tags.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                    if (opp.cheatSheet.isNotBlank()) {
                                        Text(
                                            opp.cheatSheet.lines().firstOrNull().orEmpty(),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            else -> {
                val currentGear = gears.firstOrNull { it.isCurrent } ?: gears.firstOrNull()
                // 计算当前胶皮累计服役小时数与天数
                val gearHours = remember(currentGear, sessions, matches) {
                    if (currentGear == null) 0.0
                    else {
                        val since = currentGear.fhInstalledAt.ifBlank { currentGear.installedAt }
                        val trainMin = sessions.filter {
                            (it.gearId == currentGear.id || it.gearId == null) && it.date >= since
                        }.sumOf { it.durationMin }
                        val matchMin = matches.filter {
                            (it.gearId == currentGear.id || it.gearId == null) && it.date >= since
                        }.size * 25
                        (trainMin + matchMin) / 60.0
                    }
                }
                val gearDays = remember(currentGear) {
                    if (currentGear == null) 0L
                    else runCatching {
                        ChronoUnit.DAYS.between(LocalDate.parse(currentGear.installedAt), LocalDate.now()).coerceAtLeast(0)
                    }.getOrDefault(0L)
                }

                val filteredSkills = remember(skills, skillRoleFilter) {
                    skills.filter { skillRoleFilter == null || it.role == skillRoleFilter }
                }

                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                    // 器材与胶皮寿命追踪卡
                    item {
                        SectionTitle("主力器材与胶皮寿命", actionLabel = "＋ 换装", onAction = { showAddGear = true })
                    }
                    item {
                        if (currentGear == null) {
                            EmptyStateCard(
                                title = "还没登记主力球拍",
                                subtitle = "登记底板与正反手胶皮，自动累计服役小时数并在海绵老化时轻提醒",
                                actionLabel = "＋ 登记我的球拍",
                                onAction = { showAddGear = true },
                            )
                        } else {
                            AppCard(contentPadding = PaddingValues(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(currentGear.blade, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                    TnumText(
                                        String.format("%.1f h · %d 天", gearHours, gearDays),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Text(
                                    "正手：${currentGear.fhRubber}   |   反手：${currentGear.bhRubber}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (gearHours >= 60.0 || gearDays >= 90L) {
                                    CuePill("当前套胶已服役较久，建议检查胶面粘性与海绵弹性")
                                }
                                if (gears.size > 1) {
                                    Text("历史配置共 ${gears.size} 套", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }

                    // 统一技术档案卡（含角色筛选 + 一键动作进化对比）
                    item {
                        Spacer(Modifier.height(4.dp))
                        SectionTitle("技术档案（武器 / 主练 / 短板）", actionLabel = "＋ 新增", onAction = { showAddSkill = true })
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(null to "全部", "STRENGTH" to "武器", "PRACTICE" to "主练", "WEAKNESS" to "短板").forEach { (k, label) ->
                                FilterChip(selected = skillRoleFilter == k, onClick = { skillRoleFilter = k }, label = { Text(label) })
                            }
                        }
                    }
                    if (filteredSkills.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "暂无技术档案",
                                subtitle = "记录正反手动作要点与置顶口诀，关联不同时期的录像可一键看「动作进化对比」",
                                actionLabel = "＋ 添加一项技术",
                                onAction = { showAddSkill = true },
                            )
                        }
                    }
                    items(filteredSkills, key = { it.id }) { sc ->
                        val vids = JsonUtils.stringToList(sc.linkedVideoIdsJson).mapNotNull { it.toLongOrNull() }
                        AppCard(onClick = { onOpenSkill(sc.id) }, contentPadding = PaddingValues(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        TagBadge(
                                            text = TrainingTemplates.roleLabel(sc.role),
                                            containerColor = when (sc.role) {
                                                "STRENGTH" -> MaterialTheme.colorScheme.secondaryContainer
                                                "WEAKNESS" -> MaterialTheme.colorScheme.tertiaryContainer
                                                else -> MaterialTheme.colorScheme.primaryContainer
                                            },
                                        )
                                        Text(sc.name, style = MaterialTheme.typography.titleMedium)
                                        TagBadge(sc.progress)
                                    }
                                    if (sc.topCue.isNotBlank()) {
                                        Text("口诀：${sc.topCue}", style = MaterialTheme.typography.bodySmall, color = PingPangColors.BallOrange, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    } else if (sc.keyPoints.isNotBlank()) {
                                        Text(sc.keyPoints, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                if (vids.size >= 2) {
                                    IconButton(onClick = { onCompareVideos(listOf(vids.first(), vids.last())) }) {
                                        Icon(Icons.Filled.Compare, contentDescription = "动作进化对比", tint = MaterialTheme.colorScheme.primary)
                                    }
                                } else {
                                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 新建对手对话框
    if (showAddOpponent) {
        var name by remember { mutableStateOf("") }
        var est by remember { mutableStateOf("1500") }
        var tags by remember { mutableStateOf<Set<String>>(emptySet()) }
        AlertDialog(
            onDismissRequest = { showAddOpponent = false },
            title = { Text("新建对手") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("称呼（如：球馆老李）") }, singleLine = true)
                    OutlinedTextField(value = est, onValueChange = { est = it.filter { c -> c.isDigit() }.take(4) }, label = { Text("估分（如 1600，可选）") }, singleLine = true)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(TrainingTemplates.opponentStyleTags) { t ->
                            FilterChip(
                                selected = t in tags,
                                onClick = { tags = if (t in tags) tags - t else tags + t },
                                label = { Text(t) },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val id = db.opponentDao().insert(
                            Opponent(
                                name = name.trim().ifBlank { "未命名对手" },
                                tagsJson = JsonUtils.listToString(tags.toList()),
                                estRating = est.toIntOrNull(),
                            )
                        )
                        showAddOpponent = false
                        onOpenOpponent(id)
                    }
                }) { Text("创建") }
            },
            dismissButton = { TextButton(onClick = { showAddOpponent = false }) { Text("取消") } },
        )
    }

    // 新建技术卡对话框
    if (showAddSkill) {
        var name by remember { mutableStateOf("") }
        var role by remember { mutableStateOf("PRACTICE") }
        var topCue by remember { mutableStateOf("") }
        var points by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddSkill = false },
            title = { Text("新增技术档案") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("技术名称（如：反手拧拉）") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TrainingTemplates.skillRoles.forEach { (k, label) ->
                            FilterChip(selected = role == k, onClick = { role = k }, label = { Text(label) })
                        }
                    }
                    OutlinedTextField(value = topCue, onValueChange = { topCue = it }, label = { Text("置顶练前口诀（同步首页）") }, singleLine = true)
                    OutlinedTextField(value = points, onValueChange = { points = it }, label = { Text("动作要点（可选）") }, minLines = 2)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isBlank()) return@TextButton
                    scope.launch {
                        db.skillCardDao().insert(
                            SkillCard(
                                category = "专项",
                                name = name.trim(),
                                keyPoints = points.trim(),
                                progress = "巩固",
                                photosJson = "[]",
                                problemsJson = "[]",
                                role = role,
                                topCue = topCue.trim(),
                            )
                        )
                        showAddSkill = false
                    }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showAddSkill = false }) { Text("取消") } },
        )
    }

    // 登记/换装器材对话框
    if (showAddGear) {
        var blade by remember { mutableStateOf("") }
        var fh by remember { mutableStateOf("") }
        var bh by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddGear = false },
            title = { Text("登记 / 更换主力器材") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = blade, onValueChange = { blade = it }, label = { Text("底板（如：蝴蝶超级张继科）") }, singleLine = true)
                    OutlinedTextField(value = fh, onValueChange = { fh = it }, label = { Text("正手胶皮（如：狂飙3 39度）") }, singleLine = true)
                    OutlinedTextField(value = bh, onValueChange = { bh = it }, label = { Text("反手胶皮（如：D05 / 岸度）") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (blade.isBlank()) return@TextButton
                    scope.launch {
                        val today = LocalDate.now().toString()
                        db.gearDao().clearCurrent()
                        db.gearDao().insert(
                            Gear(
                                name = blade.trim(),
                                blade = blade.trim(),
                                fhRubber = fh.trim().ifBlank { "未填" },
                                bhRubber = bh.trim().ifBlank { "未填" },
                                installedAt = today,
                                fhInstalledAt = today,
                                bhInstalledAt = today,
                                isCurrent = true,
                            )
                        )
                        showAddGear = false
                        Toast.makeText(context, "已设为主力配置并开始累计服役时长", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("保存为主力") }
            },
            dismissButton = { TextButton(onClick = { showAddGear = false }) { Text("取消") } },
        )
    }

    // 14 档 ChinaTT 能力标尺自评校准弹窗
    if (showCalibrateRating) {
        AlertDialog(
            onDismissRequest = { showCalibrateRating = false },
            title = { Text("离线自评水平标尺（14 档）") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(RatingScale.tiers) { tier ->
                        AppCard(
                            onClick = {
                                scope.launch {
                                    db.ratingHistoryDao().insert(
                                        RatingHistory(
                                            date = LocalDate.now().toString(),
                                            delta = tier.score - currentRating,
                                            scoreAfter = tier.score,
                                            note = "自评校准：${tier.code} ${tier.title}",
                                        )
                                    )
                                    showCalibrateRating = false
                                    Toast.makeText(context, "当前自评分已设为 ${tier.score}", Toast.LENGTH_SHORT).show()
                                }
                            },
                            contentPadding = PaddingValues(10.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                TnumText("${tier.score}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                Text("${tier.code} · ${tier.title}", style = MaterialTheme.typography.titleSmall)
                            }
                            Text(tier.desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showCalibrateRating = false }) { Text("关闭") } },
        )
    }
}
