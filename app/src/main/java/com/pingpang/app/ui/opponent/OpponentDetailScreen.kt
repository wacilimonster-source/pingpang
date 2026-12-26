package com.pingpang.app.ui.opponent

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pingpang.app.PingPangApp
import com.pingpang.app.ai.AiPlanService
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
 * 对手详情（v3 升级）：
 * - 顶部置顶超大高对比「局间 3 行战术小抄」卡片（球馆换边 1 分钟扫一眼即用）
 * - 多选打法类型标签 + 历史交手战绩聚合 + 技术特长 + 执行反馈 + AI 战术建议一键提炼入小抄
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OpponentDetailScreen(
    opponentId: Long,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = (context.applicationContext as PingPangApp).database
    val dao = db.opponentDao()

    val opp by dao.observeById(opponentId).collectAsState(initial = null)
    val mySkills by db.skillCardDao().observeAll().collectAsState(initial = emptyList())
    val matches by db.matchRecordDao().observeForOpponent(opponentId).collectAsState(initial = emptyList())

    var editCheatSheet by remember { mutableStateOf<String?>(null) }
    var editNotes by remember { mutableStateOf<String?>(null) }
    var showAddSkill by remember { mutableStateOf(false) }
    var addFeedbackText by remember { mutableStateOf<String?>(null) }
    var showTactics by remember { mutableStateOf(false) }
    var tacticsText by remember { mutableStateOf<String?>(null) }
    var tacticsLoading by remember { mutableStateOf(false) }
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

        // 置顶高对比「局间 3 行战术小抄」
        HeroActionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("局间 3 行战术小抄", style = MaterialTheme.typography.titleSmall, color = Color.White.copy(alpha = 0.8f), modifier = Modifier.weight(1f))
                TextButton(onClick = { editCheatSheet = o.cheatSheet }) {
                    Text("编辑", color = Color.White)
                }
            }
            Text(
                o.cheatSheet.ifBlank { "① 点击右上角「编辑」或下方 AI 生成，写下最关键的 3 条制胜口诀\n② 球馆换边休息 1 分钟扫一眼即可执行" },
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
            )
        }

        // 打法标签（多选直改，零额外管理页）
        AppCard(contentPadding = PaddingValues(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("打法标签", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                o.estRating?.let { TagBadge("估分 $it") }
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

        // 备注与特长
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

        // 历史交手反馈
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

        if (tacticsLoading) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.padding(end = 8.dp))
                Text("AI 正在结合双方特点生成应对策略…")
            }
        } else {
            Button(
                onClick = {
                    val config = AiPlanService.configOrNull(context)
                    if (config == null) {
                        Toast.makeText(context, "尚未配置 AI，请到「我 → AI 设置」填入 API Key", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    tacticsLoading = true
                    showTactics = true
                    scope.launch {
                        try {
                            tacticsText = AiPlanService.generateTactics(
                                config = config,
                                mySkills = mySkills.map { it.name to "${TrainingTemplates.roleLabel(it.role)}：${it.keyPoints}" },
                                opponentName = o.name,
                                opponentSkills = skills + styleTags.map { "打法" to it },
                                opponentNotes = o.notes,
                                feedbacks = feedbacks,
                            )
                        } catch (e: Exception) {
                            tacticsText = "AI 请求失败：${e.message}"
                        } finally {
                            tacticsLoading = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(14.dp),
            ) { Text("✨ AI 分析对策并提炼 3 行小抄") }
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

    if (showTactics) {
        AlertDialog(
            onDismissRequest = { showTactics = false },
            title = { Text("AI 应对建议 · ${o.name}") },
            text = {
                if (tacticsLoading) CircularProgressIndicator()
                else Text(tacticsText ?: "无结果", style = MaterialTheme.typography.bodyMedium)
            },
            confirmButton = {
                Row {
                    val txt = tacticsText
                    if (!tacticsLoading && !txt.isNullOrBlank()) {
                        TextButton(onClick = {
                            scope.launch {
                                val topLines = txt.lines().filter { it.trim().startsWith("①") || it.trim().startsWith("②") || it.trim().startsWith("③") }
                                    .take(3).joinToString("\n").ifBlank { txt.take(120) }
                                dao.update(o.copy(cheatSheet = topLines, updatedAt = System.currentTimeMillis()))
                                showTactics = false
                                Toast.makeText(context, "已置顶到局间 3 行战术小抄", Toast.LENGTH_SHORT).show()
                            }
                        }) { Text("一键写入小抄") }
                    }
                    TextButton(onClick = { showTactics = false }) { Text("关闭") }
                }
            },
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
