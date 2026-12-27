package com.pingpang.app.ui.battle

import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pingpang.app.PingPangApp
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.TrainingTemplates
import com.pingpang.app.data.model.Gear
import com.pingpang.app.data.model.Opponent
import com.pingpang.app.data.model.SkillCard
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.CuePill
import com.pingpang.app.ui.components.EmptyStateCard
import com.pingpang.app.ui.components.SectionTitle
import com.pingpang.app.ui.components.SegmentedPill
import com.pingpang.app.ui.components.TagBadge
import com.pingpang.app.ui.components.TnumText
import com.pingpang.app.ui.theme.PingPangColors
import com.pingpang.app.util.FullscreenPhotoPreview
import kotlinx.coroutines.launch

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

    var segment by rememberSaveable { mutableIntStateOf(0) } // 0=比赛 1=对手 2=技术与器材
    var showAddOpponent by remember { mutableStateOf(false) }
    var showAddSkill by remember { mutableStateOf(false) }
    var showAddGear by remember { mutableStateOf(false) }
    var editingRubberSide by remember { mutableStateOf<RubberSide?>(null) }
    var previewGearPhoto by remember { mutableStateOf<String?>(null) }
    var skillRoleFilter by rememberSaveable { mutableStateOf<String?>(null) }

    val matches by db.matchRecordDao().observeAll().collectAsState(initial = emptyList())
    val opponents by db.opponentDao().observeAll().collectAsState(initial = emptyList())
    val skills by db.skillCardDao().observeAll().collectAsState(initial = emptyList())
    val gears by db.gearDao().observeAll().collectAsState(initial = emptyList())
    val sessions by db.trainingSessionDao().observeAll().collectAsState(initial = emptyList())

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
            Text("实战与档案", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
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
                    // 实战战绩总览卡
                    item {
                        val totalMatches = matches.size
                        val winRate = if (totalMatches > 0) (wins * 100 / totalMatches) else 0
                        AppCard(contentPadding = PaddingValues(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("实战战绩总览", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TnumText("${wins}胜 ${losses}负", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                                        if (totalMatches > 0) {
                                            TagBadge("胜率 $winRate%")
                                        }
                                    }
                                }
                                TnumText(
                                    "共 $totalMatches 场",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (matches.isNotEmpty()) {
                                // 胜负占比双色运动进度条
                                val winFraction = (wins.toFloat() / totalMatches.coerceAtLeast(1)).coerceIn(0f, 1f)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(PingPangColors.BallOrange.copy(alpha = 0.78f)),
                                ) {
                                    if (winFraction > 0f) {
                                        Box(
                                            Modifier
                                                .fillMaxWidth(winFraction)
                                                .height(6.dp)
                                                .background(PingPangColors.JadeGreen)
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("近期", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    matches.take(10).reversed().forEach { m ->
                                        val isWin = m.result == "WIN"
                                        TagBadge(
                                            text = if (isWin) "胜" else "负",
                                            containerColor = if (isWin) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
                                            contentColor = if (isWin) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onTertiaryContainer,
                                            horizontalPadding = 6.dp,
                                        )
                                    }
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
                                subtitle = "赛后 30 秒点选局分、胜负标签与一句复盘，自动汇入个人完整汇总",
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
                                    if (m.summary.isNotBlank()) {
                                        Text(
                                            m.summary,
                                            style = MaterialTheme.typography.bodySmall,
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
                val filteredSkills = remember(skills, skillRoleFilter) {
                    skills.filter { skillRoleFilter == null || it.role == skillRoleFilter }
                }

                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                    // 器材与正反手胶皮独立寿命追踪卡
                    item {
                        SectionTitle("主力器材与胶皮寿命", actionLabel = "＋ 换整拍", onAction = { showAddGear = true })
                    }
                    item {
                        if (currentGear == null) {
                            EmptyStateCard(
                                title = "还没登记主力球拍",
                                subtitle = "分别登记底板、正手与反手胶皮，各自计算寿命并支持拍照留档",
                                actionLabel = "＋ 登记我的球拍",
                                onAction = { showAddGear = true },
                            )
                        } else {
                            MainGearCard(
                                gear = currentGear,
                                totalGearCount = gears.size,
                                sessions = sessions,
                                matches = matches,
                                onUpdateGear = { updated ->
                                    scope.launch { db.gearDao().update(updated) }
                                },
                                onEditSide = { side -> editingRubberSide = side },
                                onPreviewPhoto = { path -> previewGearPhoto = path },
                            )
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
        var tags by remember { mutableStateOf<Set<String>>(emptySet()) }
        AlertDialog(
            onDismissRequest = { showAddOpponent = false },
            title = { Text("新建对手") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("称呼（如：球馆老李）") }, singleLine = true)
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

    // 登记/更换主力整拍抽屉（正反手胶皮分开填写 + 拍照留档）
    if (showAddGear) {
        NewFullGearSheet(
            onSave = { newGear ->
                scope.launch {
                    db.gearDao().clearCurrent()
                    db.gearDao().insert(newGear)
                }
            },
            onDismiss = { showAddGear = false },
        )
    }

    // 单面胶皮（正手/反手）独立编辑与换胶抽屉
    val activeGearForEdit = gears.firstOrNull { it.isCurrent } ?: gears.firstOrNull()
    val sideToEdit = editingRubberSide
    if (activeGearForEdit != null && sideToEdit != null) {
        EditRubberSheet(
            gear = activeGearForEdit,
            side = sideToEdit,
            onSave = { updated ->
                scope.launch { db.gearDao().update(updated) }
            },
            onDismiss = { editingRubberSide = null },
        )
    }

    // 胶皮照片全屏对比预览
    previewGearPhoto?.let { path ->
        FullscreenPhotoPreview(path = path, onDismiss = { previewGearPhoto = null })
    }
}
