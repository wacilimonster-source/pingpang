package com.pingpang.app.ui.opponent

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pingpang.app.PingPangApp
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.TrainingTemplates
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.HeroActionCard
import com.pingpang.app.ui.components.TagBadge
import com.pingpang.app.ui.components.TopBar
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * 对手详情（纯本地版）：
 * - 顶部置顶高对比「局间 3 行战术小抄」（1 键编辑，换边扫一眼即用）
 * - 多选打法类型标签 + 历史交手战绩 + 技术特长 + 执行反馈
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OpponentDetailScreen(
    opponentId: Long,
    onBack: () -> Unit,
    onOpenMatch: (Long) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = (context.applicationContext as PingPangApp).database
    val dao = db.opponentDao()

    val opp by dao.observeById(opponentId).collectAsState(initial = null)
    val matches by db.matchRecordDao().observeForOpponent(opponentId).collectAsState(initial = emptyList())

    var editCheatSheet by remember { mutableStateOf<String?>(null) }
    var editNotes by remember { mutableStateOf<String?>(null) }
    var showAddSkill by remember { mutableStateOf(false) }
    var addFeedbackText by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    val o = opp
    if (o == null) {
        Column(Modifier.fillMaxSize().padding(20.dp)) {
            TopBar("对手详情", onBack = onBack)
            Text("对手不存在或已删除")
        }
        return
    }

    val skills = JsonUtils.stringToProblems(o.skillsJson)
    val feedbacks = JsonUtils.stringToProblems(o.feedbackJson)
    val styleTags = JsonUtils.stringToList(o.tagsJson).toSet()
    val wins = matches.count { it.result == "WIN" }
    val losses = matches.count { it.result == "LOSE" }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TopBar(
            title = o.name,
            onBack = onBack,
            actions = {
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, contentDescription = "删除对手") }
            },
        )

        HeroActionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("局间 3 行战术小抄", style = MaterialTheme.typography.titleSmall, color = Color.White.copy(alpha = 0.8f), modifier = Modifier.weight(1f))
                TextButton(onClick = { editCheatSheet = o.cheatSheet }) {
                    Text("编辑", color = Color.White)
                }
            }
            Text(
                o.cheatSheet.ifBlank { "① 点击右上角「编辑」，写下针对这位对手最管用的 3 条制胜口诀\n② 球馆换边休息 1 分钟扫一眼即可执行" },
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
            )
        }

        AppCard(contentPadding = PaddingValues(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("打法标签", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (matches.isNotEmpty()) TagBadge("交手 ${wins}胜${losses}负")
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TrainingTemplates.opponentStyleTags.forEach { tag ->
                    val selected = tag in styleTags
                    FilterChip(
                        selected = selected,
                        onClick = {
                            scope.launch {
                                val next = if (selected) styleTags - tag else styleTags + tag
                                dao.update(o.copy(tagsJson = JsonUtils.listToString(next.toList()), updatedAt = System.currentTimeMillis()))
                            }
                        },
                        label = { Text(tag) },
                    )
                }
            }
        }

        AppCard(contentPadding = PaddingValues(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("特点与备注", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = { editNotes = o.notes }) { Text("编辑") }
                IconButton(onClick = { showAddSkill = true }) { Icon(Icons.Filled.Add, contentDescription = "加特长") }
            }
            if (o.notes.isNotBlank()) Text(o.notes, style = MaterialTheme.typography.bodySmall)
            skills.forEach { (n, d) ->
                Text("· $n${if (d.isNotBlank()) "：$d" else ""}", style = MaterialTheme.typography.bodyMedium)
            }
        }

        AppCard(contentPadding = PaddingValues(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("交手执行反馈", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                IconButton(onClick = { addFeedbackText = "" }) { Icon(Icons.Filled.Add, contentDescription = "加反馈") }
            }
            if (feedbacks.isEmpty()) {
                Text("交手后记一句哪些战术管用、哪些吃亏", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            feedbacks.forEach { (date, c) ->
                Text("[$date] $c", style = MaterialTheme.typography.bodySmall)
            }
        }

        // 历史交手战绩列表（点击直跳比赛详情）
        if (matches.isNotEmpty()) {
            AppCard(contentPadding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("历史交手战绩（${wins}胜${losses}负）", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text("共 ${matches.size} 场", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                matches.forEach { m ->
                    val games = JsonUtils.gamesFromJson(m.gamesJson)
                    val scoreStr = if (games.isNotEmpty()) "${games.count { it.me > it.opp }}:${games.count { it.opp > it.me }}" else ""
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onOpenMatch(m.id) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TagBadge(
                            text = "${if (m.result == "WIN") "胜" else "负"} $scoreStr".trim(),
                            containerColor = if (m.result == "WIN") MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = if (m.result == "WIN") MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                        Column(Modifier.weight(1f)) {
                            Text(m.date, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (m.summary.isNotBlank()) {
                                Text(m.summary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }

    editCheatSheet?.let { cur ->
        var value by remember { mutableStateOf(cur) }
        AlertDialog(
            onDismissRequest = { editCheatSheet = null },
            title = { Text("编辑局间 3 行战术小抄") },
            text = {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    placeholder = { Text("① 发他正手短+急长偷袭\n② 别发反手长会被拧\n③ 他长胶磕回来是不转球，敢弹") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        dao.update(o.copy(cheatSheet = value.trim(), updatedAt = System.currentTimeMillis()))
                        editCheatSheet = null
                    }
                }) { Text("置顶保存") }
            },
            dismissButton = { TextButton(onClick = { editCheatSheet = null }) { Text("取消") } },
        )
    }

    editNotes?.let { cur ->
        var value by remember { mutableStateOf(cur) }
        AlertDialog(
            onDismissRequest = { editNotes = null },
            title = { Text("编辑打法备注") },
            text = { OutlinedTextField(value = value, onValueChange = { value = it }, minLines = 3, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { dao.update(o.copy(notes = value.trim(), updatedAt = System.currentTimeMillis())); editNotes = null }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { editNotes = null }) { Text("取消") } },
        )
    }

    if (showAddSkill) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddSkill = false },
            title = { Text("添加对手特长") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("特长（如：反手长胶拱）") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("描述") }, minLines = 2)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isBlank()) return@TextButton
                    scope.launch {
                        dao.update(o.copy(skillsJson = JsonUtils.problemsToString(skills + (name.trim() to desc.trim())), updatedAt = System.currentTimeMillis()))
                        showAddSkill = false
                    }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showAddSkill = false }) { Text("取消") } },
        )
    }

    addFeedbackText?.let {
        var value by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addFeedbackText = null },
            title = { Text("补充执行反馈") },
            text = { OutlinedTextField(value = value, onValueChange = { value = it }, minLines = 3, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(onClick = {
                    if (value.isBlank()) return@TextButton
                    scope.launch {
                        val d = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
                        dao.update(o.copy(feedbackJson = JsonUtils.problemsToString(feedbacks + (d to value.trim())), updatedAt = System.currentTimeMillis()))
                        addFeedbackText = null
                    }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { addFeedbackText = null }) { Text("取消") } },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除对手「${o.name}」？") },
            confirmButton = {
                TextButton(onClick = { scope.launch { dao.delete(o); onBack() } }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }
}
